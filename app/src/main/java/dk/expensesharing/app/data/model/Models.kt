package dk.expensesharing.app.data.model

/** The signed-in account, as returned by sign-in and sign-up. */
data class User(val id: String, val name: String, val email: String)

data class GroupSummary(
    val id: String,
    val name: String,
    val memberCount: Int,
    val balanceText: String,
    val description: String = ""
)

data class GroupMember(
    val id: String,
    val name: String,
    val isAdmin: Boolean = false,
    // The signed-in user.
    val isMe: Boolean = false,
    // An invite waiting to be uploaded (id is "pending:<group>|<email>").
    val isPending: Boolean = false,
    val isFailed: Boolean = false
)

data class Expense(
    val id: String,
    val groupId: String,
    val title: String,
    val amountInCents: Long,
    val paidBy: String,
    val splitBetween: List<String>
)

data class RemoteExpense(
    val id: String,
    val description: String,
    val amountInCents: Long,
    val paidBy: String,
    val paidByName: String,
    val myShareInCents: Long,
    val createdAtEpochMs: Long = 0L
)

data class RemoteExpenseMeta(val createdBy: String, val splits: Map<String, Long>)

/**
 * One row of the server's balance list. [amountInCents] > 0: the other person owes
 * the signed-in user; < 0: the signed-in user owes them.
 */
data class RemoteBalance(
    val groupId: String,
    val groupName: String,
    val otherUserId: String,
    val otherName: String,
    val amountInCents: Long
)

data class AppNotification(
    val id: String,
    val title: String,
    val message: String,
    val timeLabel: String,
    val isUnread: Boolean = false,
    // What opens when the notification is tapped (server ids).
    val groupId: String? = null,
    val expenseId: String? = null,
    // The server's creation time, cached locally so the label stays correct.
    val createdAtEpochMs: Long = 0L
)

/** Aggregated balances for the Balances screen. */
data class BalancesSummary(val totalText: String, val groups: List<GroupBalances>)

/** One group's balance entries. */
data class GroupBalances(val groupName: String, val entries: List<BalanceEntry>)

/** One person in a group's balance. */
data class BalanceEntry(
    val id: String, // "<groupId>/<userId>"
    val personName: String,
    val amountText: String, // "150 DKK"
    val direction: BalanceDirection,
    val amountInCents: Long = 0L,
    // A reminder for this person is waiting to be sent.
    val isPending: Boolean = false,
    val isFailed: Boolean = false
) {
    val groupId: String get() = id.substringBefore("/")
    val userId: String get() = id.substringAfter("/")
}

enum class BalanceDirection { OwedToYou, YouOwe }
