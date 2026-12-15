package dk.expensesharing.app.data.remote

import dk.expensesharing.app.data.model.AppNotification
import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.data.model.RemoteBalance
import dk.expensesharing.app.data.model.RemoteExpense
import dk.expensesharing.app.data.model.RemoteExpenseMeta
import dk.expensesharing.app.feature.profile.UserProfile

/**
 * The read operations [dk.expensesharing.app.data.sync.SyncCoordinator] pulls from the
 * backend. [AppRepository] is the production implementation; tests substitute a fake to
 * exercise the sync logic without network or a real Supabase project.
 */
interface RemoteSource {
    suspend fun getGroups(): List<GroupSummary>

    suspend fun getGroupMembers(groupId: String): List<GroupMember>

    suspend fun getGroupExpenses(groupId: String): List<RemoteExpense>

    suspend fun getGroupExpenseMeta(groupId: String): Map<String, RemoteExpenseMeta>

    suspend fun getBalances(): List<RemoteBalance>

    suspend fun getProfile(): UserProfile

    suspend fun getNotifications(): List<AppNotification>
}
