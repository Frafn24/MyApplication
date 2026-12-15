package dk.expensesharing.app.data.local

import android.content.Context
import androidx.core.content.edit

/**
 * Clears the local cache when a different account signs in, so one user's
 * groups and expenses are never shown to another.
 */
class LocalUserData(private val database: AppDatabase, context: Context) {
    private val prefs = context.getSharedPreferences("local_user", Context.MODE_PRIVATE)

    suspend fun clear() {
        database.clearUserData()
        prefs.edit { remove(KEY_OWNER) }
    }

    /**
     * Wipes the cache when the signed-in user differs from the one it was
     * filled for. Must run after every sign-in, so the owner is always known
     * and a later app start never wipes the user's own unsynced changes.
     */
    suspend fun ensureOwner(userId: String?) {
        if (userId == null) return
        if (prefs.getString(KEY_OWNER, null) != userId) {
            database.clearUserData()
            prefs.edit { putString(KEY_OWNER, userId) }
        }
    }

    /** True if this phone has changes the server does not know about yet. */
    suspend fun hasUnsyncedChanges(): Boolean =
        database.syncMetadataDao().countPending() > 0 || database.expenseDao().countUnsynced() > 0

    private companion object {
        const val KEY_OWNER = "owner_id"
    }
}
