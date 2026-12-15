package dk.expensesharing.app.feature.groups

import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.testutil.MainDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GroupsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `starts loading, then shows the groups`() {
        val repository =
            FakeGroupRepository(Result.success(listOf(GroupSummary("1", "Summer Trip", 4, "All settled up"))))
        val vm = GroupsViewModel(repository)
        assertTrue(vm.uiState.value.isLoading)

        vm.loadGroups()

        assertFalse(vm.uiState.value.isLoading)
        assertEquals(listOf("Summer Trip"), vm.uiState.value.groups.map { it.name })
    }

    @Test
    fun `a failure is shown as a readable message`() {
        val vm = GroupsViewModel(FakeGroupRepository(Result.failure(IllegalStateException("You are not signed in."))))

        vm.loadGroups()

        assertEquals("You are not signed in.", vm.uiState.value.errorMessage)
    }

    private class FakeGroupRepository(private val groups: Result<List<GroupSummary>>) : GroupRepository {
        override suspend fun getGroups() = groups
        override fun observeDetails(groupId: String): Flow<GroupDetails?> = emptyFlow()
        override suspend fun getMembers(groupId: String): Result<List<GroupMember>> = Result.success(emptyList())
        override fun observeMembers(groupId: String): Flow<List<GroupMember>> = emptyFlow()
        override suspend fun createGroup(title: String, description: String, invitedEmails: List<String>) =
            Result.failure<GroupSummary>(UnsupportedOperationException())
        override suspend fun inviteMember(groupId: String, email: String) = Result.success(Unit)
        override suspend fun removeMember(groupId: String, userId: String) = Result.success(Unit)
        override suspend fun cancelInvite(groupId: String, email: String) = Result.success(Unit)
    }
}
