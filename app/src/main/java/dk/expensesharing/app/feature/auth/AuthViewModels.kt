package dk.expensesharing.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val loginSuccessful: Boolean = false
) {
    val canSubmit: Boolean get() = AuthValidation.isValidEmail(email) && password.isNotEmpty() && !isLoading
}

class LoginViewModel(private val repository: AuthRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun updateEmail(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    fun updatePassword(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    /** Shown when returning from Forgot password. */
    fun showMessage(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun login() {
        val state = _uiState.value
        if (state.isLoading) return
        if (!state.canSubmit) {
            _uiState.value = state.copy(errorMessage = "Enter a valid email and your password.")
            return
        }

        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            _uiState.value = repository.login(state.email, state.password).fold(
                onSuccess = { state.copy(isLoading = false, loginSuccessful = true) },
                onFailure = { state.copy(isLoading = false, errorMessage = it.toUserMessage()) }
            )
        }
    }
}

data class SignUpUiState(
    val name: String = "",
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val acceptTerms: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val signUpSuccessful: Boolean = false,
    // The account was created, but the email must be confirmed before signing in.
    val confirmationEmailSent: Boolean = false
) {
    val canSubmit: Boolean
        get() = AuthValidation.canSubmitSignUp(name, email, password, confirmPassword, acceptTerms)
}

private const val CONFIRM_EMAIL_MESSAGE =
    "Account created. Confirm your email with the link we sent you, then sign in."

class SignUpViewModel(private val repository: AuthRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(SignUpUiState())
    val uiState: StateFlow<SignUpUiState> = _uiState.asStateFlow()

    fun updateName(value: String) = _uiState.update { it.copy(name = value, errorMessage = null) }
    fun updateEmail(value: String) = _uiState.update { it.copy(email = value, errorMessage = null) }
    fun updatePassword(value: String) = _uiState.update { it.copy(password = value, errorMessage = null) }
    fun updateConfirmPassword(value: String) = _uiState.update { it.copy(confirmPassword = value, errorMessage = null) }
    fun updateAcceptTerms(value: Boolean) = _uiState.update { it.copy(acceptTerms = value) }

    fun signUp() {
        val state = _uiState.value
        if (state.isLoading) return
        if (!state.canSubmit) {
            _uiState.value = state.copy(errorMessage = "Please complete all required fields.")
            return
        }

        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            _uiState.value = repository.register(state.name, state.email, state.password).fold(
                onSuccess = { user ->
                    if (user != null) {
                        state.copy(isLoading = false, signUpSuccessful = true)
                    } else {
                        state.copy(
                            isLoading = false,
                            confirmationEmailSent = true,
                            errorMessage = CONFIRM_EMAIL_MESSAGE
                        )
                    }
                },
                onFailure = { state.copy(isLoading = false, errorMessage = it.toUserMessage()) }
            )
        }
    }
}

data class ForgotPasswordUiState(
    val email: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val emailSent: Boolean = false
)

class ForgotPasswordViewModel(private val repository: AuthRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(ForgotPasswordUiState())
    val uiState: StateFlow<ForgotPasswordUiState> = _uiState.asStateFlow()

    fun updateEmail(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    fun sendPasswordReset() {
        val state = _uiState.value
        if (state.isLoading) return
        if (!AuthValidation.isValidEmail(state.email)) {
            _uiState.value = state.copy(errorMessage = "Enter a valid email address.")
            return
        }

        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            _uiState.value = repository.sendPasswordReset(state.email).fold(
                onSuccess = { state.copy(isLoading = false, emailSent = true) },
                onFailure = { state.copy(isLoading = false, errorMessage = it.toUserMessage()) }
            )
        }
    }
}
