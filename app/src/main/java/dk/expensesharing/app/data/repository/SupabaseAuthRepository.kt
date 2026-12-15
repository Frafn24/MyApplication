package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.model.User
import dk.expensesharing.app.data.remote.AppRepository
import dk.expensesharing.app.data.remote.runCatchingCancellable

/**
 * [onSignedIn] runs after every successful sign-in or sign-up with the user's id,
 * so the local cache always knows which account it belongs to.
 */
class SupabaseAuthRepository(private val onSignedIn: suspend (userId: String) -> Unit = {}) : AuthRepository {
    override suspend fun isSignedIn(): Boolean = AppRepository.isSignedIn()

    override fun currentUserIdOrNull(): String? = AppRepository.currentUserIdOrNull()

    override suspend fun login(email: String, password: String): Result<User> = runCatchingCancellable {
        AppRepository.signIn(email, password).also { onSignedIn(it.id) }
    }

    override suspend fun register(name: String, email: String, password: String): Result<User?> =
        runCatchingCancellable {
            AppRepository.signUp(name, email, password)?.also { onSignedIn(it.id) }
        }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = runCatchingCancellable {
        AppRepository.sendPasswordReset(email)
    }

    override suspend fun signOut() = AppRepository.signOut()
}
