package dk.expensesharing.app.feature.balances

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.model.BalanceDirection
import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.data.model.BalancesSummary
import dk.expensesharing.app.data.repository.BalanceRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BalancesUiState(
    // Null until the first load from the phone has finished.
    val summary: BalancesSummary? = null,
    val isLoading: Boolean = false,
    val message: String? = null
)

class BalancesViewModel(private val balanceRepository: BalanceRepository, syncCoordinator: SyncCoordinator) :
    ViewModel() {
    private val request = MutableStateFlow(RequestState())

    val uiState: StateFlow<BalancesUiState> = combine(
        balanceRepository.observeBalances(),
        request
    ) { summary, request ->
        BalancesUiState(summary, request.isLoading, request.message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BalancesUiState())

    init {
        // Best effort: offline, the cached balances stay on screen.
        viewModelScope.launch { syncCoordinator.syncBalances() }
    }

    fun remind(entry: BalanceEntry, isOnline: Boolean) = launchRequest(request) {
        balanceRepository.sendPaymentReminder(entry).getOrThrow()
        if (isOnline) {
            "Reminder sent to ${entry.personName}"
        } else {
            "Reminder queued. It is sent to ${entry.personName} when you're online."
        }
    }

    /**
     * Settles the balance with [entry]'s person: "Received" (they paid you). "Pay"
     * has its own screen (PayViewModel), which also offers "I paid another way".
     */
    fun recordPayment(entry: BalanceEntry) = launchRequest(request) {
        balanceRepository.recordPayment(entry).getOrThrow()
        when (entry.direction) {
            BalanceDirection.YouOwe -> "Payment of ${entry.amountText} to ${entry.personName} recorded."
            BalanceDirection.OwedToYou -> "Recorded that ${entry.personName} paid you ${entry.amountText}."
        }
    }
}
