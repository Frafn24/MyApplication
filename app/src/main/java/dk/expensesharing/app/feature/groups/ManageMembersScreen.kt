package dk.expensesharing.app.feature.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.data.model.GroupMember
import dk.expensesharing.app.feature.auth.AuthValidation
import dk.expensesharing.app.ui.components.Avatar
import dk.expensesharing.app.ui.components.StatusMessage

/**
 * [canManage]: the signed-in user is an admin, so they can add members and
 * remove members who are not admins. [onAddMember] gets an email address.
 */
@Composable
fun ManageMembersScreen(
    members: List<GroupMember>,
    onBack: () -> Unit,
    onProfileClick: () -> Unit,
    onAddMember: (email: String) -> Unit,
    onRemoveMember: (GroupMember) -> Unit,
    modifier: Modifier = Modifier,
    canManage: Boolean = members.any { it.isMe && it.isAdmin },
    isLoading: Boolean = false,
    message: String? = null,
    onCancelInvite: (GroupMember) -> Unit,
    // The signed-in user's name, for the initials in the profile picture.
    myName: String = ""
) {
    var newMember by rememberSaveable { mutableStateOf("") }
    var memberToRemove by remember { mutableStateOf<GroupMember?>(null) }

    memberToRemove?.let { member ->
        AlertDialog(
            onDismissRequest = { memberToRemove = null },
            title = { Text("Remove ${member.name}?") },
            text = { Text("${member.name} will no longer see this group. Their expenses stay in the group.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        memberToRemove = null
                        onRemoveMember(member)
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { memberToRemove = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.semantics { contentDescription = "Go back" }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text("Manage Members", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }

            Avatar(name = myName, onClick = onProfileClick)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 48.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            items(members, key = { it.id }) { member ->
                MemberRow(
                    member = member,
                    canRemove = canManage && !member.isAdmin && !member.isPending && !isLoading,
                    canCancel = canManage && member.isFailed && !isLoading,
                    onRemove = { memberToRemove = member },
                    onCancel = { onCancelInvite(member) }
                )
            }
        }

        message?.let { StatusMessage(it) }

        if (canManage) {
            OutlinedTextField(
                value = newMember,
                onValueChange = { newMember = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Email address") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            Spacer(Modifier.size(8.dp))
            Button(
                onClick = {
                    onAddMember(newMember.trim())
                    newMember = ""
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = AuthValidation.isValidEmail(newMember) && !isLoading
            ) {
                Text("+ Add Member")
            }
        }
    }
}

@Composable
private fun MemberRow(
    member: GroupMember,
    canRemove: Boolean,
    canCancel: Boolean,
    onRemove: () -> Unit,
    onCancel: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().alpha(if (member.isPending) 0.7f else 1f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name = if (member.isPending) "" else member.name, size = 32.dp)
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(if (member.isMe) "${member.name} (you)" else member.name)
            if (member.isPending) {
                Text(
                    text = if (member.isFailed) {
                        "Could not be added. Check the email address; they need an account in the app."
                    } else {
                        "Waiting to be added"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (member.isFailed) Color(0xFFB3261E) else Color(0xFF6B7280)
                )
            }
        }

        when {
            member.isAdmin -> Text("Admin")

            member.isPending && !member.isFailed -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )

            member.isFailed && canCancel -> IconButton(
                onClick = onCancel,
                modifier = Modifier.semantics {
                    contentDescription = "Cancel invite ${member.name}"
                }
            ) {
                Icon(Icons.Default.Close, contentDescription = null)
            }

            canRemove -> IconButton(onClick = onRemove) {
                Icon(Icons.Default.PersonRemove, contentDescription = "Remove ${member.name}")
            }
        }
    }
}
