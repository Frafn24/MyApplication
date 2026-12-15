package dk.expensesharing.app.data.remote

import dk.expensesharing.app.data.model.AppNotification
import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.data.model.RemoteBalance
import dk.expensesharing.app.data.model.RemoteExpense
import dk.expensesharing.app.data.model.RemoteExpenseMeta
import dk.expensesharing.app.data.model.User
import dk.expensesharing.app.feature.expenses.ExpenseDraft
import dk.expensesharing.app.feature.profile.UserProfile
import dk.expensesharing.app.ui.Format
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import java.io.IOException
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * All database and auth calls, on top of [SupabaseProvider.client].
 * Row Level Security makes sure each user only gets their own data.
 */
object AppRepository : RemoteSource {
    private val client get() = SupabaseProvider.client
    private const val NOTIFICATION_LIMIT = 50L

    // --- Auth (Splash, Login, Sign up, Forgot password, Profile) ---

    suspend fun isSignedIn(): Boolean = awaitCurrentUserId() != null

    /**
     * The signed-in user's id once the saved session has been loaded from the
     * phone, or null when nobody is signed in. Use this in background work, where
     * the session may not be loaded yet when the process starts.
     */
    suspend fun awaitCurrentUserId(): String? {
        client.auth.awaitInitialization()
        return client.auth.currentSessionOrNull()?.user?.id ?: currentUserIdOrNull()
    }

    suspend fun signIn(email: String, password: String): User {
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
        return currentUser() ?: error("Sign-in failed. Please try again.")
    }

    /** Returns the new user if signed in, or null if they must confirm their email first. */
    suspend fun signUp(name: String, email: String, password: String): User? {
        client.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            // Copied to profiles.full_name by the handle_new_user trigger.
            data = buildJsonObject { put("full_name", name.trim()) }
        }
        if (client.auth.currentSessionOrNull() == null) return null
        return currentUser()
    }

    private fun currentUser(): User? {
        val user = client.auth.currentUserOrNull() ?: return null
        val name = user.userMetadata?.get("full_name")?.jsonPrimitive?.content.orEmpty()
        return User(id = user.id, name = name, email = user.email.orEmpty())
    }

    suspend fun sendPasswordReset(email: String) {
        client.auth.resetPasswordForEmail(email.trim())
    }

    /** Always signs out on this phone, also when the server can't be reached. */
    suspend fun signOut() {
        try {
            client.auth.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Network error: forget the session locally anyway.
            client.auth.clearSession()
        }
    }

    fun currentUserIdOrNull(): String? = client.auth.currentUserOrNull()?.id
    private fun myUserId(): String = checkNotNull(currentUserIdOrNull()) { "You are not signed in." }

    // --- Groups ---

    /** The user's groups, with their descriptions (get_my_groups does not return them). */
    override suspend fun getGroups(): List<GroupSummary> {
        val rows = client.postgrest.rpc("get_my_groups").decodeList<GroupRow>()
        if (rows.isEmpty()) return emptyList()
        val descriptions = client.from("groups")
            .select(Columns.list("id", "name", "description")) {
                filter { isIn("id", rows.map { it.id }) }
            }
            .decodeList<GroupInfoRow>()
            .associate { it.id to it.description.orEmpty() }
        return rows.map {
            GroupSummary(
                id = it.id,
                name = it.name,
                memberCount = it.memberCount,
                balanceText = Format.groupBalance(it.myBalance),
                description = descriptions[it.id].orEmpty()
            )
        }
    }

    /** Creates the group with the given members (email addresses). Returns the new group's id. */
    suspend fun createGroup(name: String, description: String, members: List<String>): String = client.postgrest.rpc(
        "create_group",
        buildJsonObject {
            put("p_name", name.trim())
            put("p_description", description.trim())
            putJsonArray("p_members") { members.forEach { add(it.trim()) } }
        }
    ).decodeAs<String>()

    // --- Members ---

    override suspend fun getGroupMembers(groupId: String): List<GroupMember> =
        client.postgrest.rpc("get_group_members", buildJsonObject { put("p_group_id", groupId) })
            .decodeList<GroupMemberRow>()
            .map { GroupMember(it.userId, it.name, isAdmin = it.isAdmin, isMe = it.isMe) }

    /** Adds a user by email address. Only admins can do this. */
    suspend fun addGroupMember(groupId: String, email: String) {
        client.postgrest.rpc(
            "add_group_member",
            buildJsonObject {
                put("p_group_id", groupId)
                put("p_identifier", email.trim())
            }
        )
    }

    /** Removes a member (admins only, checked by the database). */
    suspend fun removeGroupMember(groupId: String, userId: String) {
        client.from("group_members").delete {
            filter {
                eq("group_id", groupId)
                eq("user_id", userId)
            }
        }
    }

    // --- Expenses ---

    override suspend fun getGroupExpenses(groupId: String): List<RemoteExpense> =
        client.postgrest.rpc("get_group_expenses", buildJsonObject { put("p_group_id", groupId) })
            .decodeList<GroupExpenseRow>()
            .map {
                RemoteExpense(
                    id = it.id,
                    description = it.description,
                    amountInCents = it.amount.toCents(),
                    paidBy = it.paidBy,
                    paidByName = it.paidByName,
                    myShareInCents = it.myShare.toCents(),
                    createdAtEpochMs = it.createdAt?.toEpochMilliseconds() ?: 0L
                )
            }

    override suspend fun getGroupExpenseMeta(groupId: String): Map<String, RemoteExpenseMeta> = client.from("expenses")
        .select(Columns.raw("id, created_by, expense_splits(user_id, amount)")) {
            filter { eq("group_id", groupId) }
        }
        .decodeList<ExpenseMetaRow>()
        .associate { row ->
            row.id to RemoteExpenseMeta(
                createdBy = row.createdBy.orEmpty(),
                splits = row.splits.associate { it.userId to it.amount.toCents() }
            )
        }

    /** Saves the expense split equally between [ExpenseDraft.splitBetween]. Returns its id. */
    suspend fun createExpense(groupId: String, draft: ExpenseDraft): String = client.postgrest.rpc(
        "create_expense",
        buildJsonObject {
            put("p_group_id", groupId)
            putExpense(draft)
        }
    ).decodeAs<String>()

    suspend fun updateExpense(expenseId: String, draft: ExpenseDraft) {
        client.postgrest.rpc(
            "update_expense",
            buildJsonObject {
                put("p_expense_id", expenseId)
                putExpense(draft)
            }
        )
    }

    private fun JsonObjectBuilder.putExpense(draft: ExpenseDraft) {
        put("p_description", draft.title.trim())
        // As text so the amount is not rounded through a Double.
        put("p_amount", draft.amount.toPlainString())
        put("p_paid_by", draft.paidBy)
        putJsonArray("p_split_with") { draft.splitBetween.forEach { add(it) } }
    }

    /** Only the person who paid the expense can delete it (checked by the database too). */
    suspend fun deleteExpense(expenseId: String) {
        client.postgrest.rpc("delete_expense", buildJsonObject { put("p_expense_id", expenseId) })
    }

    // --- Balances ---

    override suspend fun getBalances(): List<RemoteBalance> = client.postgrest.rpc("get_my_balances")
        .decodeList<BalanceRow>()
        .map {
            RemoteBalance(
                groupId = it.groupId,
                groupName = it.groupName,
                otherUserId = it.otherUserId,
                otherName = it.otherName,
                amountInCents = it.amount.toCents()
            )
        }

    suspend fun sendPaymentReminder(groupId: String, userId: String) {
        client.postgrest.rpc(
            "send_payment_reminder",
            buildJsonObject {
                put("p_group_id", groupId)
                put("p_debtor_id", userId)
            }
        )
    }

    // --- Notifications ---

    override suspend fun getNotifications(): List<AppNotification> {
        val now = Clock.System.now()
        return client.from("notifications")
            .select {
                order("created_at", Order.DESCENDING)
                limit(NOTIFICATION_LIMIT)
            }
            .decodeList<NotificationRow>()
            .map {
                AppNotification(
                    id = it.id,
                    title = it.title,
                    message = it.message,
                    timeLabel = Format.relativeTime(it.createdAt, now),
                    isUnread = it.readAt == null,
                    groupId = it.groupId,
                    expenseId = it.expenseId,
                    createdAtEpochMs = it.createdAt.toEpochMilliseconds()
                )
            }
    }

    suspend fun markNotificationRead(id: String) {
        client.postgrest.rpc("mark_notifications_read", buildJsonObject { putJsonArray("p_ids") { add(id) } })
    }

    // --- Profile ---

    override suspend fun getProfile(): UserProfile {
        val user = checkNotNull(client.auth.currentUserOrNull()) { "You are not signed in." }
        val row = client.from("profiles")
            .select { filter { eq("id", user.id) } }
            .decodeSingleOrNull<ProfileRow>()
        return UserProfile(
            name = row?.fullName.orEmpty(),
            email = user.email.orEmpty(),
            phone = row?.phone.orEmpty(),
            notificationsEnabled = row?.notificationsEnabled ?: true
        )
    }

    /**
     * Saves name, phone and the notifications switch, the fields that can be
     * queued while offline. Email changes go through [requestEmailChange].
     */
    suspend fun saveProfileFields(new: UserProfile) {
        val userId = myUserId()
        // A JSON object, not ProfileRow: the client leaves out values equal to a
        // property's default, so turning notifications back on or clearing the
        // name/phone would otherwise never be saved.
        client.from("profiles").update(
            buildJsonObject {
                put("full_name", new.name.trim().ifBlank { null })
                put("phone", new.phone.trim().ifBlank { null })
                put("notifications_enabled", new.notificationsEnabled)
            }
        ) { filter { eq("id", userId) } }
    }

    /** Supabase emails a confirmation link; the email only changes once it is clicked. */
    suspend fun requestEmailChange(email: String) {
        client.auth.updateUser { this.email = email.trim() }
    }
}

/** Server amounts are numeric(12, 2); rounding avoids 1.15 * 100 = 114.999... */
private fun Double.toCents(): Long = (this * 100).roundToLong()

@Serializable
private data class GroupRow(
    val id: String,
    val name: String,
    @SerialName("member_count") val memberCount: Int,
    @SerialName("my_balance") val myBalance: Double
)

@Serializable
private data class BalanceRow(
    @SerialName("group_id") val groupId: String,
    @SerialName("group_name") val groupName: String,
    @SerialName("other_user_id") val otherUserId: String,
    @SerialName("other_name") val otherName: String,
    val amount: Double
)

@Serializable
private data class GroupInfoRow(val id: String, val name: String, val description: String? = null)

@Serializable
private data class GroupExpenseRow(
    val id: String,
    val description: String,
    val amount: Double,
    @SerialName("paid_by") val paidBy: String,
    @SerialName("paid_by_name") val paidByName: String,
    @SerialName("my_share") val myShare: Double,
    @SerialName("created_at") val createdAt: Instant? = null
)

@Serializable
private data class GroupMemberRow(
    @SerialName("user_id") val userId: String,
    val name: String,
    @SerialName("is_admin") val isAdmin: Boolean,
    @SerialName("is_me") val isMe: Boolean
)

@Serializable
private data class NotificationRow(
    val id: String,
    val title: String,
    val message: String,
    @SerialName("created_at") val createdAt: Instant,
    @SerialName("read_at") val readAt: Instant? = null,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("expense_id") val expenseId: String? = null
)

@Serializable
private data class ProfileRow(
    @SerialName("full_name") val fullName: String? = null,
    val phone: String? = null,
    @SerialName("notifications_enabled") val notificationsEnabled: Boolean = true
)

@Serializable
private data class ExpenseMetaRow(
    val id: String,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("expense_splits") val splits: List<ExpenseSplitAmountRow> = emptyList()
)

@Serializable
private data class ExpenseSplitAmountRow(@SerialName("user_id") val userId: String, val amount: Double)

/** Turns an error from Supabase (or the network) into a message for the user. */
fun Throwable.toUserMessage(): String = when (this) {
    is AuthRestException -> when (errorCode) {
        AuthErrorCode.InvalidCredentials -> "Wrong email or password."
        AuthErrorCode.EmailNotConfirmed -> "Please confirm your email before signing in."
        AuthErrorCode.UserAlreadyExists -> "An account with this email already exists."
        AuthErrorCode.WeakPassword -> "The password is too weak."
        AuthErrorCode.OverEmailSendRateLimit -> "Too many emails sent. Please try again later."
        else -> description.orEmpty().ifBlank { GENERIC_ERROR }
    }
    // Errors raised on purpose by our database functions have a readable message.
    is PostgrestRestException -> if (code == "P0001") error else GENERIC_ERROR
    is HttpRequestException, is IOException -> "No connection. Check your internet and try again."
    is IllegalStateException, is IllegalArgumentException -> message ?: GENERIC_ERROR
    else -> GENERIC_ERROR
}

/** True if the request failed because the server could not be reached (worth retrying). */
fun Throwable.isNetworkError(): Boolean = this is HttpRequestException || this is IOException

private const val GENERIC_ERROR = "Something went wrong. Please try again."

/** Like [runCatching], but does not swallow coroutine cancellation. */
suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
