package dk.expensesharing.app.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.ProfileRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
    // Null until the profile is on the phone.
    val profile: UserProfile? = null,
    val isLoading: Boolean = false,
    val message: String? = null,
    // Asks before signing out, because unsynced changes would be lost.
    val confirmSignOut: Boolean = false,
    val signedOut: Boolean = false,
    // Shown when the profile is not on the phone and could not be pulled.
    val loadError: String? = null
)

class ProfileViewModel(
    private val profileRepository: ProfileRepository,
    syncCoordinator: SyncCoordinator,
    private val hasUnsyncedChanges: suspend () -> Boolean,
    private val signOut: suspend () -> Unit
) : ViewModel() {
    private val request = MutableStateFlow(RequestState())
    private val signOutState = MutableStateFlow(SignOutState())
    private val loadError = MutableStateFlow<String?>(null)

    private data class SignOutState(val confirm: Boolean = false, val done: Boolean = false)

    val uiState: StateFlow<ProfileUiState> = combine(
        profileRepository.observeProfile(),
        request,
        signOutState,
        loadError
    ) { profile, request, signOut, error ->
        ProfileUiState(profile, request.isLoading, request.message, signOut.confirm, signOut.done, error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    init {
        // Best effort: offline, the cached profile stays on screen.
        viewModelScope.launch {
            syncCoordinator.syncProfile().onFailure { loadError.value = it.toUserMessage() }
        }
    }

    fun save(updated: UserProfile, isOnline: Boolean) = launchRequest(request) {
        val current = checkNotNull(uiState.value.profile) { "Your profile is not loaded yet." }
        val emailChanged = !updated.email.trim().equals(current.email, ignoreCase = true)
        if (emailChanged && !isOnline) error("Email can only be changed when you're online.")

        profileRepository.updateProfile(updated).getOrThrow()
        if (emailChanged) {
            profileRepository.requestEmailChange(updated.email).getOrThrow()
            "Profile saved. Click the link we sent to ${updated.email.trim()} to change your email."
        } else {
            "Profile saved"
        }
    }

    /** Signs out right away, or asks first when changes are still waiting to be uploaded. */
    fun requestSignOut() {
        viewModelScope.launch {
            if (hasUnsyncedChanges()) {
                signOutState.value = SignOutState(confirm = true)
            } else {
                confirmSignOut()
            }
        }
    }

    fun dismissSignOut() {
        signOutState.value = SignOutState()
    }

    fun confirmSignOut() = launchRequest(request) {
        signOutState.value = SignOutState()
        signOut()
        signOutState.value = SignOutState(done = true)
        null
    }
}
