package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.data.model.BalancesSummary
import kotlinx.coroutines.flow.Flow

interface BalanceRepository {
    fun observeBalances(): Flow<BalancesSummary>
    suspend fun sendPaymentReminder(entry: BalanceEntry): Result<Unit>

    /**
     * Settles [entry]: records that the money was paid, as an expense paid by the
     * person who owed it and split only with the other person. Works offline.
     */
    suspend fun recordPayment(entry: BalanceEntry): Result<Unit>
}
