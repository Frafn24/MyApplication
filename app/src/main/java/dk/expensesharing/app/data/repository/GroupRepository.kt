package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.feature.groups.GroupDetails
import kotlinx.coroutines.flow.Flow

interface GroupRepository {
    suspend fun getGroups(): Result<List<GroupSummary>>
    fun observeDetails(groupId: String): Flow<GroupDetails?>
    suspend fun getMembers(groupId: String): Result<List<GroupMember>>
    fun observeMembers(groupId: String): Flow<List<GroupMember>>
    suspend fun createGroup(
        title: String,
        description: String,
        invitedEmails: List<String> = emptyList()
    ): Result<GroupSummary>
    suspend fun inviteMember(groupId: String, email: String): Result<Unit>
    suspend fun removeMember(groupId: String, userId: String): Result<Unit>
    suspend fun cancelInvite(groupId: String, email: String): Result<Unit>
}
