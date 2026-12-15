package dk.expensesharing.app.feature.auth

import dk.expensesharing.app.data.model.User
import dk.expensesharing.app.data.repository.AuthRepository
import dk.expensesharing.app.testutil.MainDispatcherRule
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AuthViewModelsTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeAuthRepository()

    @Test
    fun `login with an invalid email does not call the server`() {
        val vm = LoginViewModel(repository)
        vm.updateEmail("not-an-email")
        vm.updatePassword("secret123")

        vm.login()

        assertEquals(0, repository.loginCalls)
        assertFalse(vm.uiState.value.loginSuccessful)
    }

    @Test
    fun `successful login moves on`() {
        val vm = LoginViewModel(repository)
        vm.updateEmail("lucas@example.com")
        vm.updatePassword("secret123")

        vm.login()

        assertTrue(vm.uiState.value.loginSuccessful)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `login errors are shown in plain words`() {
        repository.loginResult = Result.failure(IOException("Unable to resolve host jbnkvycqrijqbjmstner.supabase.co"))
        val vm = LoginViewModel(repository)
        vm.updateEmail("lucas@example.com")
        vm.updatePassword("secret123")

        vm.login()

        assertEquals("No connection. Check your internet and try again.", vm.uiState.value.errorMessage)
    }

    @Test
    fun `sign-up that needs email confirmation stays on the screen with a message`() {
        repository.registerResult = Result.success(null)
        val vm = SignUpViewModel(repository)
        vm.updateName("Mette Hansen")
        vm.updateEmail("mette@example.com")
        vm.updatePassword("secret123")
        vm.updateConfirmPassword("secret123")
        vm.updateAcceptTerms(true)

        vm.signUp()

        assertFalse(vm.uiState.value.signUpSuccessful)
        assertTrue(vm.uiState.value.confirmationEmailSent)
        assertTrue(vm.uiState.value.errorMessage.orEmpty().contains("Confirm your email"))
    }

    @Test
    fun `sign-up needs matching passwords`() {
        val vm = SignUpViewModel(repository)
        vm.updateName("Mette Hansen")
        vm.updateEmail("mette@example.com")
        vm.updatePassword("secret123")
        vm.updateConfirmPassword("secret124")
        vm.updateAcceptTerms(true)

        assertFalse(vm.uiState.value.canSubmit)
    }

    private class FakeAuthRepository : AuthRepository {
        var loginCalls = 0
        var loginResult: Result<User> = Result.success(User("user-1", "Lucas Barlach", "lucas@example.com"))
        var registerResult: Result<User?> = Result.success(User("user-2", "Mette Hansen", "mette@example.com"))

        override suspend fun isSignedIn() = false
        override fun currentUserIdOrNull(): String? = null
        override suspend fun login(email: String, password: String): Result<User> {
            loginCalls++
            return loginResult
        }
        override suspend fun register(name: String, email: String, password: String) = registerResult
        override suspend fun sendPasswordReset(email: String) = Result.success(Unit)
        override suspend fun signOut() = Unit
    }
}
