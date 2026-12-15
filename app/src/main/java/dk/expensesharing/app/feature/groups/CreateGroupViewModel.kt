package dk.expensesharing.app.feature.groups

import androidx.lifecycle.ViewModel
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CreateGroupViewModel(private val groupRepository: GroupRepository) : ViewModel() {
    private val _request = MutableStateFlow(RequestState())
    val request: StateFlow<RequestState> = _request.asStateFlow()

    /** Becomes true once the group is saved; the screen then closes. */
    private val _created = MutableStateFlow(false)
    val created: StateFlow<Boolean> = _created.asStateFlow()

    /** [members]: email addresses. Saved on the phone first and uploaded when online. */
    fun createGroup(title: String, description: String, members: List<String>) = launchRequest(_request) {
        groupRepository.createGroup(title, description, members).getOrThrow()
        _created.value = true
        null
    }
}
