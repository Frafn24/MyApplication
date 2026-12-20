package dk.expensesharing.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import dk.expensesharing.app.data.model.BalanceDirection
import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.data.model.BalancesSummary
import dk.expensesharing.app.data.model.GroupBalances
import dk.expensesharing.app.data.repository.BalanceRepository
import dk.expensesharing.app.data.repository.PaymentConfirmation
import dk.expensesharing.app.data.repository.PaymentRepository
import dk.expensesharing.app.data.repository.PaymentStart
import dk.expensesharing.app.navigation.Routes
import dk.expensesharing.app.testutil.MainDispatcherRule
import dk.expensesharing.app.ui.Format
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PayViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val owed = BalanceEntry("g1/u2", "John Smith", "100 DKK", BalanceDirection.YouOwe, 10_000)
    private val cardForm = PaymentStart.RequiresPayment("pi_1", "pi_1_secret", "pk_test_1", 10_000, "John Smith")

    @Test
    fun `shows what is owed and the group`() {
        val vm = viewModel()

        assertEquals(owed, vm.uiState.value.entry)
        assertEquals("Roommates", vm.uiState.value.groupName)
    }

    @Test
    fun `a balance owed to you is not something to pay`() {
        val vm = viewModel(balances = listOf(owed.copy(direction = BalanceDirection.OwedToYou)))

        assertTrue(vm.uiState.value.notFound)
    }

    @Test
    fun `paying opens the card form with the server's payment`() {
        val payments = FakePayments(start = Result.success(cardForm.copy(amountInCents = 15_000)))
        val vm = viewModel(payments = payments)

        vm.payByCard(isOnline = true)

        assertEquals(PayStep.CardForm, vm.uiState.value.step)
        assertEquals("pi_1_secret", vm.uiState.value.cardForm?.clientSecret)
        // The server's amount replaces the one cached on the phone.
        assertEquals(Format.dkkCents(15_000), vm.uiState.value.entry?.amountText)
        assertEquals(listOf("g1" to "u2"), payments.created)

        vm.onCardFormShown()
        assertNull(vm.uiState.value.cardForm)
    }

    @Test
    fun `offline, nothing is sent`() {
        val payments = FakePayments()
        val vm = viewModel(payments = payments)

        vm.payByCard(isOnline = false)

        assertEquals(PayStep.Ready, vm.uiState.value.step)
        assertNotNull(vm.uiState.value.message)
        assertTrue(payments.created.isEmpty())
    }

    @Test
    fun `a completed card payment is confirmed, refreshed and shown as paid`() {
        val refreshed = mutableListOf<String>()
        val payments = FakePayments()
        val vm = viewModel(payments = payments, refresh = { refreshed += it })

        vm.payByCard(isOnline = true)
        vm.onCardPaymentCompleted()

        assertEquals(listOf("pi_1"), payments.confirmed)
        assertEquals(listOf("g1"), refreshed)
        assertEquals(PayStep.Paid("100 DKK", byCard = true), vm.uiState.value.step)
    }

    @Test
    fun `if saving a charged payment fails, it can be retried without paying again`() {
        val payments = FakePayments(confirm = Result.failure(IOException()))
        val vm = viewModel(payments = payments)

        vm.payByCard(isOnline = true)
        vm.onCardPaymentCompleted()
        assertEquals(PayStep.ConfirmFailed, vm.uiState.value.step)

        payments.confirm = Result.success(PaymentConfirmation.Recorded)
        vm.retryConfirm()

        assertEquals(listOf("pi_1", "pi_1"), payments.confirmed)
        assertEquals(1, payments.created.size)
        assertTrue(vm.uiState.value.step is PayStep.Paid)
    }

    @Test
    fun `canceling the card form goes back to the summary`() {
        val vm = viewModel()

        vm.payByCard(isOnline = true)
        vm.onCardPaymentCanceled()

        assertEquals(PayStep.Ready, vm.uiState.value.step)
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun `a declined card shows the reason`() {
        val vm = viewModel()

        vm.payByCard(isOnline = true)
        vm.onCardPaymentFailed("Your card was declined.")

        assertEquals(PayStep.Ready, vm.uiState.value.step)
        assertEquals("Your card was declined.", vm.uiState.value.message)
    }

    @Test
    fun `a server error is shown and nothing is charged`() {
        val payments = FakePayments(start = Result.failure(IllegalStateException("You don't owe this person.")))
        val vm = viewModel(payments = payments)

        vm.payByCard(isOnline = true)

        assertEquals(PayStep.Ready, vm.uiState.value.step)
        assertEquals("You don't owe this person.", vm.uiState.value.message)
    }

    @Test
    fun `paying another way records the payment locally`() {
        val balances = FakeBalances(listOf(owed))
        val payments = FakePayments()
        val vm = viewModel(balanceRepository = balances, payments = payments)

        vm.recordPaidElsewhere()

        assertEquals(listOf(owed), balances.recorded)
        assertTrue(payments.created.isEmpty())
        assertEquals(PayStep.Paid("100 DKK", byCard = false), vm.uiState.value.step)
    }

    private fun viewModel(
        balances: List<BalanceEntry> = listOf(owed),
        balanceRepository: FakeBalances = FakeBalances(balances),
        payments: FakePayments = FakePayments(),
        refresh: suspend (String) -> Unit = {}
    ) = PayViewModel(
        SavedStateHandle(mapOf(Routes.GROUP_ID to "g1", Routes.USER_ID to "u2")),
        balanceRepository,
        payments,
        refresh
    )

    private class FakeBalances(entries: List<BalanceEntry>) : BalanceRepository {
        private val summary = BalancesSummary("- 100 DKK", listOf(GroupBalances("Roommates", entries)))
        val recorded = mutableListOf<BalanceEntry>()

        override fun observeBalances(): Flow<BalancesSummary> = flowOf(summary)
        override suspend fun sendPaymentReminder(entry: BalanceEntry) = Result.success(Unit)
        override suspend fun recordPayment(entry: BalanceEntry): Result<Unit> {
            recorded += entry
            return Result.success(Unit)
        }
    }

    private inner class FakePayments(
        var start: Result<PaymentStart> = Result.success(cardForm),
        var confirm: Result<PaymentConfirmation> = Result.success(PaymentConfirmation.Recorded)
    ) : PaymentRepository {
        val created = mutableListOf<Pair<String, String>>()
        val confirmed = mutableListOf<String>()

        override suspend fun createPayment(groupId: String, toUserId: String): Result<PaymentStart> {
            created += groupId to toUserId
            return start
        }

        override suspend fun confirmPayment(paymentIntentId: String): Result<PaymentConfirmation> {
            confirmed += paymentIntentId
            return confirm
        }
    }
}
