package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.local.AppDatabase
import dk.expensesharing.app.data.local.BalanceEntity
import dk.expensesharing.app.data.local.ExpenseEntity
import dk.expensesharing.app.data.local.GroupEntity
import dk.expensesharing.app.data.local.GroupMemberEntity
import dk.expensesharing.app.data.local.NotificationEntity
import dk.expensesharing.app.data.local.SyncMetadataEntity
import dk.expensesharing.app.data.local.SyncOperation
import dk.expensesharing.app.data.local.SyncState
import dk.expensesharing.app.data.local.SyncStatus
import dk.expensesharing.app.data.local.UserEntity
import dk.expensesharing.app.data.model.AppNotification
import dk.expensesharing.app.data.model.BalanceDirection
import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.data.model.BalancesSummary
import dk.expensesharing.app.data.model.Expense
import dk.expensesharing.app.data.model.GroupBalances
import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.data.remote.AppRepository
import dk.expensesharing.app.data.remote.runCatchingCancellable
import dk.expensesharing.app.data.sync.NoOpSyncScheduler
import dk.expensesharing.app.data.sync.SyncScheduler
import dk.expensesharing.app.data.sync.decodeSplits
import dk.expensesharing.app.data.sync.encodeSplits
import dk.expensesharing.app.data.sync.equalSplit
import dk.expensesharing.app.feature.auth.AuthValidation
import dk.expensesharing.app.feature.expenses.ExpenseDetails
import dk.expensesharing.app.feature.expenses.ExpenseDraft
import dk.expensesharing.app.feature.expenses.ExpenseEdit
import dk.expensesharing.app.feature.expenses.ExpenseMember
import dk.expensesharing.app.feature.expenses.ExpenseSplit
import dk.expensesharing.app.feature.expenses.SharedExpenses
import dk.expensesharing.app.feature.groups.GroupDetails
import dk.expensesharing.app.feature.groups.GroupExpenseItem
import dk.expensesharing.app.feature.profile.UserProfile
import dk.expensesharing.app.ui.Format
import java.math.BigDecimal
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private fun Expense.toEntity() = ExpenseEntity(
    id = id,
    groupId = groupId,
    title = title,
    amountInCents = amountInCents,
    paidBy = paidBy,
    splitBetween = splitBetween.joinToString("|")
)

private fun ExpenseEntity.people(): List<String> = splitBetween.split("|").filter(String::isNotBlank)

/** The cents each person owes for this expense; rows cached without splits fall back to an equal split. */
private fun ExpenseEntity.splits(): Map<String, Long> = decodeSplits(splitAmounts).ifEmpty {
    equalSplit(amountInCents, people())
}

/**
 * What the expense moves for [me]: what they paid, minus their own share.
 * Mirrors the server's balance calculation so offline changes show up right away.
 */
private fun ExpenseEntity.netInCents(me: String?): Long {
    if (me == null) return 0L
    val share = decodeSplits(splitAmounts)[me]
        ?: myShareInCents
        ?: equalSplit(amountInCents, people())[me]
        ?: 0L
    return (if (paidBy == me) amountInCents else 0L) - share
}

/** Rows queued for deletion no longer count. */
private fun List<ExpenseEntity>.netBalanceInCents(me: String?): Long =
    filter { it.syncStatus != SyncStatus.DELETED }.sumOf { it.netInCents(me) }

/** Only recompute locally once this phone has changes the server does not know about. */
private fun List<ExpenseEntity>.hasLocalChanges(): Boolean = any { it.syncStatus != SyncStatus.SYNCED }

private fun ExpenseEntity.dateText(): String = if (createdAtEpochMs > 0) Format.shortDate(createdAtEpochMs) else ""

private fun NotificationEntity.toModel() = AppNotification(
    id = id,
    title = title,
    message = message,
    timeLabel = if (createdAtEpochMs > 0) {
        Format.relativeTime(
            kotlin.time.Instant.fromEpochMilliseconds(createdAtEpochMs),
            kotlin.time.Clock.System.now()
        )
    } else {
        // Rows cached before creation times were stored.
        "Earlier"
    },
    isUnread = isUnread,
    groupId = groupId,
    expenseId = expenseId,
    createdAtEpochMs = createdAtEpochMs
)

class RoomGroupRepository(
    database: AppDatabase,
    private val currentUserId: () -> String? = { null },
    private val syncScheduler: SyncScheduler = NoOpSyncScheduler()
) : GroupRepository {
    private val dao = database.groupDao()
    private val syncDao = database.syncMetadataDao()
    private val expenseDao = database.expenseDao()
    private val userDao = database.userDao()

    override suspend fun getGroups(): Result<List<GroupSummary>> = runCatchingCancellable {
        val me = currentUserId()
        val expensesByGroup = expenseDao.getAll().groupBy { it.groupId }

        dao.getAll().map { group ->
            val expenses = expensesByGroup[group.id].orEmpty()

            GroupSummary(
                id = group.id,
                name = group.name,
                memberCount = group.memberCount,
                balanceText = if (expenses.hasLocalChanges()) {
                    Format.groupBalance(expenses.netBalanceInCents(me) / 100.0)
                } else {
                    group.balanceText
                },
                description = group.description
            )
        }
    }

    override fun observeDetails(groupId: String): Flow<GroupDetails?> = combine(
        dao.observeById(groupId),
        dao.observeMembers(groupId),
        expenseDao.observeAllForGroup(groupId)
    ) { group, members, expenses ->
        group?.let { buildDetails(it, members, expenses) }
    }

    private fun buildDetails(
        group: GroupEntity,
        members: List<GroupMemberEntity>,
        expenses: List<ExpenseEntity>
    ): GroupDetails {
        val me = currentUserId()
        val namesByUserId = members.associate { it.userId to it.name }

        // Rows queued for deletion are hidden, but still counted above.
        val items = expenses.filter { it.syncStatus != SyncStatus.DELETED }.map { expense ->
            val payerName = when {
                expense.paidBy == me -> "You"
                expense.paidByName.isNotBlank() -> expense.paidByName
                else -> namesByUserId[expense.paidBy] ?: "Unknown"
            }

            val myShareInCents = me?.let { expense.splits()[it] } ?: expense.myShareInCents ?: 0L
            val shareText = if (myShareInCents > 0) {
                "your share ${Format.dkkCents(myShareInCents)}"
            } else {
                "not in the split"
            }

            GroupExpenseItem(
                id = expense.id,
                title = expense.title,
                amountText = Format.dkkCents(expense.amountInCents),
                detailText = "$payerName paid · $shareText",
                dateText = expense.dateText(),
                isPending = expense.syncStatus != SyncStatus.SYNCED,
                syncFailed = expense.syncStatus == SyncStatus.FAILED
            )
        }

        return GroupDetails(
            id = group.id,
            name = group.name,
            description = group.description,
            balanceText = if (expenses.hasLocalChanges()) {
                Format.groupBalance(expenses.netBalanceInCents(me) / 100.0)
            } else {
                group.balanceText
            },
            expenses = items
        )
    }

    override suspend fun getMembers(groupId: String): Result<List<GroupMember>> = runCatchingCancellable {
        val me = currentUserId()
        dao.getMembers(groupId).map { it.toModel(me) }
    }

    private fun GroupMemberEntity.toModel(me: String?) = GroupMember(
        id = userId,
        name = name,
        isAdmin = isAdmin,
        isMe = userId == me
    )

    override suspend fun createGroup(
        title: String,
        description: String,
        invitedEmails: List<String>
    ): Result<GroupSummary> = runCatchingCancellable {
        val creatorId = currentUserId() ?: error("You are not signed in.")
        require(title.isNotBlank()) { "Enter a title for the group." }
        val now = System.currentTimeMillis()
        val emails = invitedEmails
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(String::lowercase)

        val group = GroupEntity(
            id = "group-$now",
            name = title.trim(),
            description = description.trim(),
            memberCount = 1,
            balanceText = Format.groupBalance(0.0)
        )
        dao.insert(group)
        val myName = userDao.getById(creatorId)?.name?.ifBlank { null } ?: "You"
        dao.insertMember(GroupMemberEntity(group.id, creatorId, myName, true))

        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "group",
                entityId = group.id,
                state = SyncState.PENDING_UPLOAD,
                operation = SyncOperation.CREATE,
                localUpdatedAt = now
            )
        )

        emails.forEach { email ->
            syncDao.upsert(
                SyncMetadataEntity(
                    entityType = "member_invite",
                    entityId = "${group.id}|$email",
                    state = SyncState.PENDING_UPLOAD,
                    operation = SyncOperation.CREATE,
                    localUpdatedAt = now
                )
            )
        }
        syncScheduler.enqueueSync()
        GroupSummary(group.id, group.name, group.memberCount, group.balanceText, group.description)
    }

    override suspend fun inviteMember(groupId: String, email: String): Result<Unit> = runCatchingCancellable {
        val normalized = email.trim()
        require(AuthValidation.isValidEmail(normalized)) { "Enter a valid email address." }

        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "member_invite",
                entityId = "$groupId|$normalized",
                state = SyncState.PENDING_UPLOAD,
                operation = SyncOperation.CREATE,
                localUpdatedAt = System.currentTimeMillis()
            )
        )
        syncScheduler.enqueueSync()
    }

    override suspend fun removeMember(groupId: String, userId: String): Result<Unit> = runCatchingCancellable {
        dao.deleteMember(groupId, userId)
        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "member_remove",
                entityId = "$groupId|$userId",
                state = SyncState.PENDING_UPLOAD,
                operation = SyncOperation.DELETE,
                localUpdatedAt = System.currentTimeMillis()
            )
        )
        syncScheduler.enqueueSync()
    }

    override fun observeMembers(groupId: String): Flow<List<GroupMember>> = combine(
        dao.observeMembers(groupId),
        syncDao.observePendingInvites("$groupId|")
    ) { entities, invites ->
        val me = currentUserId()
        entities.map { it.toModel(me) } +
            invites.map { metadata ->
                GroupMember(
                    id = "pending:${metadata.entityId}",
                    name = metadata.entityId.substringAfter("|"),
                    isPending = true,
                    isFailed = metadata.state == SyncState.FAILED
                )
            }
    }

    override suspend fun cancelInvite(groupId: String, email: String): Result<Unit> = runCatchingCancellable {
        syncDao.delete("member_invite", "$groupId|${email.trim()}")
    }
}

class RoomExpenseRepository(
    database: AppDatabase,
    private val currentUserId: () -> String? = { null },
    private val syncScheduler: SyncScheduler = NoOpSyncScheduler()
) : ExpenseRepository {
    private val dao = database.expenseDao()
    private val groupDao = database.groupDao()
    private val syncDao = database.syncMetadataDao()

    /** Finds an expense by its local id, or by the server's id (notifications carry those). */
    private suspend fun findExpense(expenseId: String): ExpenseEntity? = dao.getById(expenseId)
        ?: syncDao.getByRemoteId("expense", expenseId)?.let { dao.getById(it.entityId) }

    override suspend fun getExpenseDetails(expenseId: String): Result<ExpenseDetails> = runCatchingCancellable {
        val expense = findExpense(expenseId)
            ?: error("This expense was deleted or is not available offline yet.")

        val me = currentUserId()
        val names = groupDao.getMembers(expense.groupId).associate { it.userId to it.name }

        ExpenseDetails(
            id = expense.id,
            title = expense.title,
            amount = BigDecimal.valueOf(expense.amountInCents, 2),
            paidBy = when {
                expense.paidBy == me -> "You"
                expense.paidByName.isNotBlank() -> expense.paidByName
                else -> names[expense.paidBy] ?: "Unknown"
            },
            splits = expense.splits().map { (userId, cents) ->
                ExpenseSplit(
                    memberName = if (userId == me) "You" else names[userId] ?: "Unknown",
                    amount = BigDecimal.valueOf(cents, 2)
                )
            },
            dateText = expense.dateText(),
            canEdit = if (expense.createdById.isNotBlank()) {
                expense.createdById == me
            } else {
                // Locally created rows have no server value yet.
                expense.syncStatus == SyncStatus.PENDING
            },
            canDelete = expense.paidBy == me,
            isPending = expense.syncStatus != SyncStatus.SYNCED,
            syncFailed = expense.syncStatus == SyncStatus.FAILED
        )
    }

    override suspend fun getExpenseEdit(expenseId: String): Result<ExpenseEdit> = runCatchingCancellable {
        val expense = findExpense(expenseId)
            ?: error("This expense was deleted or is not available offline yet.")

        val me = currentUserId()
        val members = groupDao.getMembers(expense.groupId)
        val memberIds = members.map { it.userId }.toSet()

        ExpenseEdit(
            groupId = expense.groupId,
            draft = ExpenseDraft(
                title = expense.title,
                amount = BigDecimal.valueOf(expense.amountInCents, 2),
                paidBy = expense.paidBy,
                // People who have left the group can no longer be in the split.
                splitBetween = expense.people().filter { it in memberIds }
            ),
            members = members
                .sortedByDescending { it.userId == me }
                .map { ExpenseMember(it.userId, if (it.userId == me) "You" else it.name) }
        )
    }

    override suspend fun addExpense(expense: Expense): Result<Expense> = runCatchingCancellable {
        dao.insert(
            expense.toEntity().copy(
                createdById = currentUserId().orEmpty(),
                splitAmounts = encodeSplits(equalSplit(expense.amountInCents, expense.splitBetween)),
                syncStatus = SyncStatus.PENDING,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
        syncScheduler.enqueueSync()
        expense
    }

    override suspend fun updateExpense(expense: Expense): Result<Expense> = runCatchingCancellable {
        val existing = dao.getById(expense.id) ?: error("This expense was deleted.")
        val metadata = syncDao.get("expense", expense.id)

        dao.update(
            expense.toEntity().copy(
                paidByName = existing.paidByName.takeIf { expense.paidBy == existing.paidBy }.orEmpty(),
                createdById = existing.createdById.ifBlank { currentUserId().orEmpty() },
                splitAmounts = encodeSplits(equalSplit(expense.amountInCents, expense.splitBetween)),
                syncStatus = SyncStatus.PENDING,
                createdAtEpochMs = existing.createdAtEpochMs
            )
        )
        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "expense",
                entityId = expense.id,
                state = SyncState.PENDING_UPLOAD,
                // Not uploaded yet: keep it as a create, not an update.
                operation = if (metadata?.remoteId == null) {
                    SyncOperation.CREATE
                } else {
                    SyncOperation.UPDATE
                },
                localUpdatedAt = System.currentTimeMillis(),
                remoteId = metadata?.remoteId
            )
        )
        syncScheduler.enqueueSync()
        expense
    }

    /**
     * The expenses behind one balance entry: everything between the signed-in
     * user and [userId] in that group, computed from the local cache. The group
     * id may be the server's (as stored in the balances table) or a local one.
     */
    override fun observeSharedExpenses(groupId: String, userId: String): Flow<SharedExpenses?> = flow {
        // Balances store the server's group id; groups made offline live under a local one.
        val localGroupId = syncDao.getByRemoteId("group", groupId)?.entityId ?: groupId

        emitAll(
            combine(
                groupDao.observeById(localGroupId),
                groupDao.observeMembers(localGroupId),
                dao.observeAllForGroup(localGroupId)
            ) { group, members, expenses ->
                if (group == null) return@combine null

                val me = currentUserId()
                val personName = members.firstOrNull { it.userId == userId }?.name ?: "Unknown"

                var totalCents = 0L
                val items = expenses
                    .filter { it.syncStatus != SyncStatus.DELETED }
                    .mapNotNull { expense ->
                        val splits = expense.splits()
                        val share = when (expense.paidBy) {
                            me -> splits[userId]
                            userId -> splits[me]
                            else -> null
                        } ?: return@mapNotNull null

                        totalCents += if (expense.paidBy == me) share else -share

                        GroupExpenseItem(
                            id = expense.id,
                            title = expense.title,
                            amountText = Format.dkkCents(expense.amountInCents),
                            detailText = if (expense.paidBy == me) {
                                "You paid · $personName's share ${Format.dkkCents(share)}"
                            } else {
                                "$personName paid · your share ${Format.dkkCents(share)}"
                            },
                            dateText = expense.dateText(),
                            isPending = expense.syncStatus != SyncStatus.SYNCED,
                            syncFailed = expense.syncStatus == SyncStatus.FAILED
                        )
                    }

                SharedExpenses(
                    title = "You and $personName · ${group.name}",
                    totalText = when {
                        totalCents > 0 -> "$personName owes you ${Format.dkkCents(totalCents)}"
                        totalCents < 0 -> "You owe $personName ${Format.dkkCents(totalCents)}"
                        else -> "You are settled up"
                    },
                    expenses = items
                )
            }
        )
    }

    override suspend fun deleteExpense(expenseId: String): Result<Unit> = runCatchingCancellable {
        val expense = dao.getById(expenseId) ?: return@runCatchingCancellable
        val metadata = syncDao.get("expense", expenseId)

        if (metadata?.remoteId == null) {
            // Never reached the server, so there is nothing to upload.
            dao.delete(expense)
            syncDao.delete("expense", expenseId)
        } else {
            dao.update(expense.copy(syncStatus = SyncStatus.DELETED))
            syncDao.upsert(
                metadata.copy(
                    state = SyncState.PENDING_DELETE,
                    operation = SyncOperation.DELETE,
                    localUpdatedAt = System.currentTimeMillis()
                )
            )
            syncScheduler.enqueueSync()
        }
    }
}

class RoomBalanceRepository(
    database: AppDatabase,
    private val currentUserId: () -> String? = { null },
    private val syncScheduler: SyncScheduler = NoOpSyncScheduler()
) : BalanceRepository {
    private val dao = database.balanceDao()
    private val syncDao = database.syncMetadataDao()
    private val expenseDao = database.expenseDao()
    private val groupDao = database.groupDao()

    /**
     * The server's balances, plus the effect of expenses the server has not seen
     * yet (added or deleted on this phone), so offline changes and payments show
     * up right away. Edits of uploaded expenses show once they are synced.
     */
    override fun observeBalances(): Flow<BalancesSummary> = combine(
        dao.observeAll(),
        syncDao.observePendingByType("payment_reminder"),
        expenseDao.observeUnsynced(),
        syncDao.observeByType("expense"),
        syncDao.observeByType("group")
    ) { balances, reminders, unsynced, expenseMeta, groupMeta ->
        val me = currentUserId()
        val adjusted = if (me == null) {
            balances
        } else {
            applyLocalChanges(me, balances, unsynced, expenseMeta, groupMeta)
        }
        adjusted.toSummary(reminders)
    }

    private suspend fun applyLocalChanges(
        me: String,
        balances: List<BalanceEntity>,
        unsynced: List<ExpenseEntity>,
        expenseMeta: List<SyncMetadataEntity>,
        groupMeta: List<SyncMetadataEntity>
    ): List<BalanceEntity> {
        val uploaded = expenseMeta.filter { it.remoteId != null }.map { it.entityId }.toSet()
        val serverGroupId = groupMeta.associate { it.entityId to (it.remoteId ?: it.entityId) }

        // Signed cents per (group, person): > 0 they owe me.
        val amounts = balances.associate {
            (it.groupId to it.userId) to if (it.owedToMe) it.amountCents else -it.amountCents
        }.toMutableMap()
        val rows = balances.associateBy { it.groupId to it.userId }.toMutableMap()

        unsynced.forEach { expense ->
            val sign = when {
                expense.syncStatus == SyncStatus.DELETED -> -1L
                expense.id !in uploaded -> 1L
                else -> return@forEach
            }
            val groupId = serverGroupId[expense.groupId] ?: expense.groupId
            val splits = expense.splits()
            val effects: Map<String, Long> = if (expense.paidBy == me) {
                splits.filterKeys { it != me }
            } else {
                splits[me]?.let { mapOf(expense.paidBy to -it) }.orEmpty()
            }
            if (effects.isEmpty()) return@forEach

            val group = groupDao.getById(expense.groupId)
            val names = groupDao.getMembers(expense.groupId).associate { it.userId to it.name }
            effects.forEach { (userId, cents) ->
                val key = groupId to userId
                amounts[key] = (amounts[key] ?: 0L) + sign * cents
                if (key !in rows) {
                    rows[key] = BalanceEntity(
                        groupId = groupId,
                        userId = userId,
                        groupName = group?.name ?: "Group",
                        personName = names[userId] ?: expense.paidByName.ifBlank { "Unknown" },
                        amountCents = 0L,
                        owedToMe = true
                    )
                }
            }
        }

        return rows.mapNotNull { (key, row) ->
            val cents = amounts[key] ?: 0L
            if (cents == 0L) null else row.copy(amountCents = abs(cents), owedToMe = cents > 0)
        }.sortedWith(compareBy({ it.groupName }, { it.personName }))
    }

    /** Marks entries that have a reminder waiting to be sent. */
    private fun List<BalanceEntity>.toSummary(pendingReminders: List<SyncMetadataEntity>): BalancesSummary {
        val groups = groupBy { it.groupId }.map { (_, entries) ->
            val groupName = entries.first().groupName
            val balanceEntries = entries.map { e ->
                val matching = pendingReminders.filter { it.entityId.startsWith("${e.groupId}|${e.userId}|") }
                BalanceEntry(
                    id = "${e.groupId}/${e.userId}",
                    personName = e.personName,
                    amountText = Format.dkkCents(e.amountCents),
                    direction = if (e.owedToMe) BalanceDirection.OwedToYou else BalanceDirection.YouOwe,
                    amountInCents = e.amountCents,
                    isPending = matching.isNotEmpty(),
                    isFailed = matching.any { it.state == SyncState.FAILED }
                )
            }
            GroupBalances(groupName, balanceEntries)
        }
        val totalCents = sumOf { if (it.owedToMe) it.amountCents else -it.amountCents }
        return BalancesSummary(Format.signedDkk(totalCents / 100.0), groups)
    }

    override suspend fun sendPaymentReminder(entry: BalanceEntry): Result<Unit> = runCatchingCancellable {
        require(entry.direction == BalanceDirection.OwedToYou) { "${entry.personName} does not owe you anything." }
        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "payment_reminder",
                entityId = "${entry.groupId}|${entry.userId}|${System.currentTimeMillis()}",
                state = SyncState.PENDING_UPLOAD,
                operation = SyncOperation.CREATE,
                localUpdatedAt = System.currentTimeMillis()
            )
        )
        syncScheduler.enqueueSync()
    }

    override suspend fun recordPayment(entry: BalanceEntry): Result<Unit> = runCatchingCancellable {
        val me = currentUserId() ?: error("You are not signed in.")
        require(entry.amountInCents > 0) { "There is nothing to pay." }

        // Balances store the server's group id; groups made offline live under a local one.
        val localGroupId = syncDao.getByRemoteId("group", entry.groupId)?.entityId ?: entry.groupId
        groupDao.getById(localGroupId) ?: error("This group is not available offline yet.")

        val youPay = entry.direction == BalanceDirection.YouOwe
        val payer = if (youPay) me else entry.userId
        val receiver = if (youPay) entry.userId else me
        val now = System.currentTimeMillis()

        // The payer "pays" the receiver's whole share, which cancels out the debt.
        expenseDao.insert(
            ExpenseEntity(
                id = "expense-$now",
                groupId = localGroupId,
                title = if (youPay) "Payment to ${entry.personName}" else "Payment from ${entry.personName}",
                amountInCents = entry.amountInCents,
                paidBy = payer,
                splitBetween = receiver,
                paidByName = if (youPay) "" else entry.personName,
                myShareInCents = if (receiver == me) entry.amountInCents else 0L,
                createdById = me,
                splitAmounts = encodeSplits(mapOf(receiver to entry.amountInCents)),
                syncStatus = SyncStatus.PENDING,
                createdAtEpochMs = now
            )
        )
        syncScheduler.enqueueSync()
    }
}

class RoomNotificationRepository(
    database: AppDatabase,
    private val syncScheduler: SyncScheduler = NoOpSyncScheduler()
) : NotificationRepository {
    private val dao = database.notificationDao()
    private val syncDao = database.syncMetadataDao()

    override fun observeNotifications(): Flow<List<AppNotification>> = dao.observeAll().map {
        it.map(NotificationEntity::toModel)
    }

    override fun observeUnreadCount(): Flow<Int> = dao.observeUnreadCount()

    override suspend fun markNotificationRead(id: String): Result<Unit> = runCatchingCancellable {
        dao.markRead(id)
        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "notification",
                entityId = id,
                state = SyncState.PENDING_UPLOAD,
                operation = SyncOperation.UPDATE,
                localUpdatedAt = System.currentTimeMillis()
            )
        )
        syncScheduler.enqueueSync()
    }
}

class RoomProfileRepository(
    database: AppDatabase,
    private val currentUserId: () -> String?,
    private val syncScheduler: SyncScheduler = NoOpSyncScheduler()
) : ProfileRepository {
    private val dao = database.userDao()
    private val syncDao = database.syncMetadataDao()

    override fun observeProfile(): Flow<UserProfile?> {
        val id = currentUserId() ?: return flowOf(null)
        return combine(
            dao.observeById(id),
            syncDao.observePendingByType("profile")
        ) { user, pending ->
            user?.let {
                UserProfile(
                    name = it.name,
                    email = it.email,
                    phone = it.phone,
                    notificationsEnabled = it.notificationsEnabled,
                    isPending = pending.isNotEmpty(),
                    syncFailed = pending.any { metadata -> metadata.state == SyncState.FAILED }
                )
            }
        }
    }

    override suspend fun updateProfile(profile: UserProfile): Result<Unit> = runCatchingCancellable {
        val id = currentUserId() ?: error("You are not signed in.")
        val existing = dao.getById(id)
        dao.insert(
            UserEntity(
                id = id,
                name = profile.name.trim(),
                // The email only changes once the user confirms it (see requestEmailChange).
                email = existing?.email ?: profile.email,
                phone = profile.phone.trim(),
                notificationsEnabled = profile.notificationsEnabled
            )
        )
        syncDao.upsert(
            SyncMetadataEntity(
                entityType = "profile",
                entityId = id,
                state = SyncState.PENDING_UPLOAD,
                operation = SyncOperation.UPDATE,
                localUpdatedAt = System.currentTimeMillis()
            )
        )
        syncScheduler.enqueueSync()
    }

    override suspend fun requestEmailChange(email: String): Result<Unit> = runCatchingCancellable {
        require(AuthValidation.isValidEmail(email)) { "Enter a valid email address." }
        AppRepository.requestEmailChange(email)
    }
}
