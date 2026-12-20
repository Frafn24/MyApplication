package dk.expensesharing.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.model.BalanceDirection
import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.BalanceRepository
import dk.expensesharing.app.data.repository.PaymentConfirmation
import dk.expensesharing.app.data.repository.PaymentRepository
import dk.expensesharing.app.data.repository.PaymentStart
import dk.expensesharing.app.navigation.Routes
import dk.expensesharing.app.ui.Format
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the Pay screen shows. */
sealed interface PayStep {
    /** The summary and the "Pay by card" button. */
    data object Ready : PayStep

    /** Asking the server for a payment, or checking a finished one with Stripe. */
    data object Working : PayStep

    /** Stripe's card form is open. */
    data object CardForm : PayStep

    /** The card was charged, but the app could not tell the server yet. */
    data object ConfirmFailed : PayStep

    /** Stripe is still processing the payment. */
    data object Processing : PayStep

    /** Settled. [amountText] is what was paid. */
    data class Paid(val amountText: String, val byCard: Boolean) : PayStep
}

data class PayUiState(
    // Null until the balance is read from the phone; see [notFound].
    val entry: BalanceEntry? = null,
    val groupName: String = "",
    val notFound: Boolean = false,
    val step: PayStep = PayStep.Ready,
    val message: String? = null,
    // Set when the card form should open; the screen opens it and calls onCardFormShown().
    val cardForm: PaymentStart.RequiresPayment? = null
)

/**
 * Balances -> Pay: pays what the user owes one person in a group by card
 * (Stripe, test mode), or records that it was paid another way.
 *
 * [refresh] pulls the group's expenses and the balances after a card payment,
 * which the server has recorded.
 */
class PayViewModel(
    savedStateHandle: SavedStateHandle,
    private val balanceRepository: BalanceRepository,
    private val paymentRepository: PaymentRepository,
    private val refresh: suspend (groupId: String) -> Unit
) : ViewModel() {
    // Server ids, as stored with the balance.
    private val groupId: String = checkNotNull(savedStateHandle[Routes.GROUP_ID])
    private val userId: String = checkNotNull(savedStateHandle[Routes.USER_ID])

    private val _uiState = MutableStateFlow(PayUiState())
    val uiState: StateFlow<PayUiState> = _uiState.asStateFlow()

    private var paymentIntentId: String? = null

    init {
        viewModelScope.launch {
            // Read once: after paying, the balance disappears but the screen keeps showing it.
            val summary = balanceRepository.observeBalances().first()
            val group = summary.groups.firstOrNull { g -> g.entries.any { it.id == "$groupId/$userId" } }
            val entry = group?.entries?.first { it.id == "$groupId/$userId" }
            _uiState.update {
                if (entry == null || entry.direction != BalanceDirection.YouOwe) {
                    it.copy(notFound = true)
                } else {
                    it.copy(entry = entry, groupName = group.groupName)
                }
            }
        }
    }

    fun payByCard(isOnline: Boolean) {
        val state = _uiState.value
        if (state.entry == null || state.step != PayStep.Ready) return
        if (!isOnline) {
            _uiState.update { it.copy(message = "You are offline. Card payments need a connection.") }
            return
        }
        _uiState.update { it.copy(step = PayStep.Working, message = null) }
        viewModelScope.launch {
            paymentRepository.createPayment(groupId, userId).fold(
                onSuccess = { start ->
                    when (start) {
                        is PaymentStart.RequiresPayment -> {
                            paymentIntentId = start.paymentIntentId
                            _uiState.update {
                                it.copy(
                                    step = PayStep.CardForm,
                                    cardForm = start,
                                    // The server's amount wins, e.g. when an expense was added meanwhile.
                                    entry = it.entry?.copy(
                                        amountInCents = start.amountInCents,
                                        amountText = Format.dkkCents(start.amountInCents)
                                    )
                                )
                            }
                        }
                        PaymentStart.AlreadyPaid -> {
                            refresh(groupId)
                            _uiState.update {
                                it.copy(
                                    step = PayStep.Paid(it.entry?.amountText.orEmpty(), byCard = true),
                                    message = "Your earlier card payment went through. Nothing more to pay."
                                )
                            }
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(step = PayStep.Ready, message = error.toUserMessage()) }
                }
            )
        }
    }

    fun onCardFormShown() {
        _uiState.update { it.copy(cardForm = null) }
    }

    fun onCardPaymentCompleted() = confirm()

    fun onCardPaymentCanceled() {
        _uiState.update { it.copy(step = PayStep.Ready, message = null) }
    }

    fun onCardPaymentFailed(reason: String?) {
        _uiState.update {
            it.copy(step = PayStep.Ready, message = reason ?: "The payment did not go through. Please try again.")
        }
    }

    /** ConfirmFailed: the card was charged; try telling the server again. */
    fun retryConfirm() = confirm()

    private fun confirm() {
        val id = paymentIntentId ?: return
        _uiState.update { it.copy(step = PayStep.Working, message = null) }
        viewModelScope.launch {
            paymentRepository.confirmPayment(id).fold(
                onSuccess = { confirmation ->
                    when (confirmation) {
                        PaymentConfirmation.Recorded -> {
                            refresh(groupId)
                            _uiState.update {
                                it.copy(step = PayStep.Paid(it.entry?.amountText.orEmpty(), byCard = true))
                            }
                        }
                        PaymentConfirmation.Processing -> _uiState.update { it.copy(step = PayStep.Processing) }
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(step = PayStep.ConfirmFailed, message = error.toUserMessage()) }
                }
            )
        }
    }

    /** "I paid another way": records the payment like before (cash, MobilePay); works offline. */
    fun recordPaidElsewhere() {
        val entry = _uiState.value.entry ?: return
        if (_uiState.value.step != PayStep.Ready) return
        _uiState.update { it.copy(step = PayStep.Working, message = null) }
        viewModelScope.launch {
            balanceRepository.recordPayment(entry).fold(
                onSuccess = {
                    _uiState.update { it.copy(step = PayStep.Paid(entry.amountText, byCard = false)) }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(step = PayStep.Ready, message = error.toUserMessage()) }
                }
            )
        }
    }
}
