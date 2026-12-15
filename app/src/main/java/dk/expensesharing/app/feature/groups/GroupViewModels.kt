package dk.expensesharing.app.feature.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupsUiState(
    val groups: List<GroupSummary> = emptyList(),
    // True until the first load from the phone has finished.
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

class GroupsViewModel(
    private val groupRepository: GroupRepository,
    private val syncCoordinator: SyncCoordinator? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(GroupsUiState())
    val uiState: StateFlow<GroupsUiState> = _uiState.asStateFlow()

    /** Shows the cached groups right away, then refreshes them from the server. */
    fun loadGroups() {
        viewModelScope.launch {
            showLocal()
            // Best effort: offline, the cached list stays.
            syncCoordinator?.syncGroups()
            showLocal()
        }
    }

    private suspend fun showLocal() {
        groupRepository.getGroups().fold(
            onSuccess = { groups -> _uiState.value = GroupsUiState(groups = groups, isLoading = false) },
            onFailure = { error ->
                _uiState.update { it.copy(isLoading = false, errorMessage = error.toUserMessage()) }
            }
        )
    }
}
