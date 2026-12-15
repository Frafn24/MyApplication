package dk.expensesharing.app.feature.groups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.navigation.Routes
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ManageMembersUiState(
    val members: List<GroupMember> = emptyList(),
    val isLoading: Boolean = false,
    val message: String? = null
)

class ManageMembersViewModel(
    savedStateHandle: SavedStateHandle,
    private val groupRepository: GroupRepository,
    syncCoordinator: SyncCoordinator
) : ViewModel() {
    private val groupId: String = checkNotNull(savedStateHandle[Routes.GROUP_ID])
    private val request = MutableStateFlow(RequestState())

    val uiState: StateFlow<ManageMembersUiState> = combine(
        groupRepository.observeMembers(groupId),
        request
    ) { members, request ->
        ManageMembersUiState(members, request.isLoading, request.message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ManageMembersUiState())

    init {
        // Best effort: offline, the cached list stays on screen.
        viewModelScope.launch { syncCoordinator.syncGroup(groupId) }
    }

    fun addMember(email: String) = launchRequest(request) {
        groupRepository.inviteMember(groupId, email).getOrThrow()
        null
    }

    fun removeMember(member: GroupMember) = launchRequest(request) {
        groupRepository.removeMember(groupId, member.id).getOrThrow()
        "${member.name} was removed from the group."
    }

    fun cancelInvite(member: GroupMember) = launchRequest(request) {
        groupRepository.cancelInvite(groupId, member.name).getOrThrow()
        null
    }
}
