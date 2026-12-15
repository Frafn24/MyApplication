package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.model.User

interface AuthRepository {
    suspend fun isSignedIn(): Boolean
    fun currentUserIdOrNull(): String?
    suspend fun login(email: String, password: String): Result<User>

    /** The new user, or null if they must confirm their email before they can sign in. */
    suspend fun register(name: String, email: String, password: String): Result<User?>
    suspend fun sendPasswordReset(email: String): Result<Unit>
    suspend fun signOut()
}
