package dk.expensesharing.app.data.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dk.expensesharing.app.data.local.AppDatabase
import dk.expensesharing.app.data.local.ExpenseEntity
import dk.expensesharing.app.data.local.SyncMetadataEntity
import dk.expensesharing.app.data.local.SyncOperation
import dk.expensesharing.app.data.local.SyncState
import dk.expensesharing.app.data.local.SyncStatus
import dk.expensesharing.app.data.remote.AppRepository
import dk.expensesharing.app.data.remote.isNetworkError
import dk.expensesharing.app.data.remote.runCatchingCancellable
import dk.expensesharing.app.feature.expenses.ExpenseDraft
import dk.expensesharing.app.feature.profile.UserProfile
import dk.expensesharing.app.notifications.SystemNotifier
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock

class SyncWorker(appContext: Context, workerParams: WorkerParameters) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "Sync started")
        val database = AppDatabase.getInstance(applicationContext)

        return try {
            // In a process started just for this worker the saved session may not be
            // loaded yet; without it every request would fail or return nothing.
            val userId = AppRepository.awaitCurrentUserId()
            if (userId == null) {
                Log.d(TAG, "Nobody is signed in, nothing to sync")
                return Result.success()
            }

            val touchedGroups = SyncLock.mutex.withLock {
                val groups = pendingGroupIds(database)
                uploadGroups(database)
                uploadInvites(database)
                uploadRemovals(database)
                uploadExpenseDeletes(database)
                uploadExpenses(database)
                uploadProfiles(database)
                uploadPaymentReminders(database)
                uploadNotificationReads(database)
                groups
            }
            refresh(database, userId, touchedGroups)
            Log.d(TAG, "Sync finished")
            Result.success()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Sync failed, will retry", exception)
            Result.retry()
        }
    }

    private companion object {
        const val TAG = "SyncWorker"
    }

    /** Creates groups that were made offline and stores their server id. */
    private suspend fun uploadGroups(database: AppDatabase) {
        val syncDao = database.syncMetadataDao()
        val groupDao = database.groupDao()

        syncDao.getPending()
            .filter { it.entityType == "group" && it.operation == SyncOperation.CREATE }
            .forEach { metadata ->
                val group = groupDao.getById(metadata.entityId) ?: return@forEach

                runCatchingCancellable {
                    AppRepository.createGroup(
                        name = group.name,
                        description = group.description,
                        members = emptyList()
                    )
                }.onSuccess { remoteId ->
                    syncDao.upsert(
                        metadata.copy(
                            state = SyncState.SYNCED,
                            remoteId = remoteId,
                            serverUpdatedAt = System.currentTimeMillis()
                        )
                    )
                }
                // On failure the group stays pending and is tried again next run.
            }
    }

    /** Adds invited members once their group has a server id. */
    private suspend fun uploadInvites(database: AppDatabase) {
        val syncDao = database.syncMetadataDao()

        syncDao.getPending()
            // A failed invite (e.g. no account with that email) is not retried;
            // the user can cancel it on the Manage Members screen.
            .filter { it.entityType == "member_invite" && it.state == SyncState.PENDING_UPLOAD }
            .forEach { metadata ->
                val parts = metadata.entityId.split("|", limit = 2)
                if (parts.size != 2) {
                    syncDao.upsert(metadata.copy(state = SyncState.FAILED))
                    return@forEach
                }

                val (localGroupId, email) = parts
                val remoteGroupId = syncDao.get("group", localGroupId)?.remoteId ?: return@forEach

                runCatchingCancellable { AppRepository.addGroupMember(remoteGroupId, email) }
                    .onSuccess {
                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.SYNCED,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                    .onFailure { error ->
                        // A lost connection is retried; a refusal from the server is final.
                        if (error.isNetworkError()) return@onFailure
                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.FAILED,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }
            }
    }

    /** Removes members that were removed on this phone. */
    private suspend fun uploadRemovals(database: AppDatabase) {
        val syncDao = database.syncMetadataDao()

        syncDao.getPending()
            .filter { it.entityType == "member_remove" }
            .forEach { metadata ->
                val parts = metadata.entityId.split("|", limit = 2)
                if (parts.size != 2) return@forEach

                val (localGroupId, userId) = parts
                val remoteGroupId = syncDao.get("group", localGroupId)?.remoteId ?: return@forEach

                runCatchingCancellable { AppRepository.removeGroupMember(remoteGroupId, userId) }
                    .onSuccess {
                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.SYNCED,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                // On failure it stays pending and is tried again next run.
            }
    }

    private suspend fun uploadExpenseDeletes(database: AppDatabase) {
        val expenseDao = database.expenseDao()
        val syncDao = database.syncMetadataDao()

        expenseDao.getDeleted().forEach { expense ->
            val metadata = syncDao.get("expense", expense.id) ?: return@forEach
            val remoteId = metadata.remoteId ?: return@forEach

            runCatchingCancellable { AppRepository.deleteExpense(remoteId) }
                .onSuccess {
                    expenseDao.delete(expense)
                    syncDao.delete("expense", expense.id)
                }
            // On failure it stays queued and is retried next run.
        }
    }

    /** Uploads expenses that were created or edited on this phone. */
    private suspend fun uploadExpenses(database: AppDatabase) {
        val expenseDao = database.expenseDao()
        val syncDao = database.syncMetadataDao()

        expenseDao.getPending().forEach { expense ->
            // A group made offline must be uploaded first; until then, wait.
            val groupMetadata = syncDao.get("group", expense.groupId)
            if (groupMetadata != null && groupMetadata.remoteId == null) return@forEach

            runCatchingCancellable {
                val metadata = syncDao.get("expense", expense.id)
                    ?: SyncMetadataEntity(
                        entityType = "expense",
                        entityId = expense.id,
                        state = SyncState.PENDING_UPLOAD,
                        operation = SyncOperation.CREATE,
                        localUpdatedAt = System.currentTimeMillis()
                    )

                // A group created offline gets its server id uploaded first.
                val remoteGroupId = syncDao.get("group", expense.groupId)?.remoteId
                    ?: expense.groupId

                val draft = expense.toDraft()

                when (metadata.operation) {
                    SyncOperation.CREATE -> {
                        val remoteId = AppRepository.createExpense(remoteGroupId, draft)

                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.SYNCED,
                                remoteId = remoteId,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }

                    SyncOperation.UPDATE -> {
                        val remoteId = metadata.remoteId
                            ?: error("Expense ${expense.id} has no server id yet")

                        AppRepository.updateExpense(remoteId, draft)

                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.SYNCED,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }

                    else -> error("Unsupported expense operation: ${metadata.operation}")
                }
            }.onSuccess {
                expenseDao.updateSyncStatus(expense.id, SyncStatus.SYNCED)
            }.onFailure {
                expenseDao.updateSyncStatus(expense.id, SyncStatus.FAILED)
            }
            // A failed expense is tried again on the next run.
        }
    }

    private fun ExpenseEntity.toDraft(): ExpenseDraft = ExpenseDraft(
        title = title,
        amount = BigDecimal.valueOf(amountInCents, 2),
        paidBy = paidBy,
        splitBetween = splitBetween
            .split("|")
            .filter(String::isNotBlank)
    )

    /** The local groups that have changes waiting, so they can be re-pulled after upload. */
    private suspend fun pendingGroupIds(database: AppDatabase): Set<String> {
        val syncDao = database.syncMetadataDao()
        val expenseDao = database.expenseDao()

        return syncDao.getPending().mapNotNull { metadata ->
            when (metadata.entityType) {
                "group" -> metadata.entityId
                "member_invite", "member_remove" -> metadata.entityId.substringBefore("|")
                "expense" -> expenseDao.getById(metadata.entityId)?.groupId
                else -> null
            }
        }.toSet()
    }

    /** Uploads profile changes made on this phone. */
    private suspend fun uploadProfiles(database: AppDatabase) {
        val syncDao = database.syncMetadataDao()
        val userDao = database.userDao()

        syncDao.getPending()
            .filter { it.entityType == "profile" }
            .forEach { metadata ->
                val user = userDao.getById(metadata.entityId) ?: return@forEach

                runCatchingCancellable {
                    AppRepository.saveProfileFields(
                        UserProfile(
                            name = user.name,
                            email = user.email,
                            phone = user.phone,
                            notificationsEnabled = user.notificationsEnabled
                        )
                    )
                }.onSuccess {
                    Log.d(TAG, "Profile uploaded")
                    syncDao.delete("profile", metadata.entityId)
                }.onFailure {
                    Log.w(TAG, "Profile upload failed", it)
                    syncDao.upsert(
                        metadata.copy(
                            state = SyncState.FAILED,
                            serverUpdatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
    }

    /** Sends queued payment reminders. */
    private suspend fun uploadPaymentReminders(database: AppDatabase) {
        val syncDao = database.syncMetadataDao()

        syncDao.getPending()
            .filter { it.entityType == "payment_reminder" }
            .forEach { metadata ->
                val parts = metadata.entityId.split("|", limit = 3)
                if (parts.size < 2) {
                    syncDao.upsert(metadata.copy(state = SyncState.FAILED))
                    return@forEach
                }

                // Balance rows (where reminders start) store the server's group id.
                val (remoteGroupId, userId) = parts

                runCatchingCancellable { AppRepository.sendPaymentReminder(remoteGroupId, userId) }
                    .onSuccess {
                        Log.d(TAG, "Reminder uploaded")
                        syncDao.delete("payment_reminder", metadata.entityId)
                    }
                    .onFailure {
                        // Note: the server silently skips (no error) when a reminder
                        // was sent within the last hour, or the receiver has
                        // notifications turned off in their profile.
                        Log.w(TAG, "Reminder upload failed", it)
                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.FAILED,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }
            }
    }

    /** Marks notifications as read on the server. */
    private suspend fun uploadNotificationReads(database: AppDatabase) {
        val syncDao = database.syncMetadataDao()

        syncDao.getPending()
            .filter { it.entityType == "notification" }
            .forEach { metadata ->
                runCatchingCancellable { AppRepository.markNotificationRead(metadata.entityId) }
                    .onSuccess {
                        syncDao.delete("notification", metadata.entityId)
                    }
                    .onFailure {
                        syncDao.upsert(
                            metadata.copy(
                                state = SyncState.FAILED,
                                serverUpdatedAt = System.currentTimeMillis()
                            )
                        )
                    }
            }
    }

    /** Fills Room with what the server now has, so the screens update by themselves. */
    private suspend fun refresh(database: AppDatabase, userId: String, groupIds: Set<String>) {
        val coordinator = SyncCoordinator(database = database, currentUserId = { userId })
        SystemNotifier.postNew(applicationContext, coordinator.pullNews())
        groupIds.forEach { coordinator.syncGroup(it) }
    }
}
