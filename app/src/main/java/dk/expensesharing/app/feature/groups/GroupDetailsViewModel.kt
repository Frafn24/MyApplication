package dk.expensesharing.app.feature.groups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.navigation.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GroupDetailsUiState(
    val group: GroupDetails? = null,
    // Shown instead of the group when it can't be found, not even after syncing.
    val error: String? = null
)

class GroupDetailsViewModel(
    savedStateHandle: SavedStateHandle,
    groupRepository: GroupRepository,
    private val syncCoordinator: SyncCoordinator
) : ViewModel() {
    private val groupId: String = checkNotNull(savedStateHandle[Routes.GROUP_ID])
    private val syncing = MutableStateFlow(true)
    private val syncError = MutableStateFlow<String?>(null)

    /** The cached group right away; the server's copy replaces it once it is pulled. */
    val uiState: StateFlow<GroupDetailsUiState> = combine(
        groupRepository.observeDetails(groupId),
        syncing,
        syncError
    ) { group, isSyncing, error ->
        when {
            group != null -> GroupDetailsUiState(group = group)
            isSyncing -> GroupDetailsUiState()
            else -> GroupDetailsUiState(error = error ?: "This group is not available. You may no longer be a member.")
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupDetailsUiState())

    init {
        viewModelScope.launch {
            // Best effort: offline, the cached copy stays on screen.
            syncCoordinator.syncGroup(groupId).onFailure { syncError.value = it.toUserMessage() }
            syncing.value = false
        }
    }
}
