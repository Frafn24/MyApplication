package dk.expensesharing.app.feature.groups

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.data.model.GroupSummary
import dk.expensesharing.app.ui.components.Avatar
import dk.expensesharing.app.ui.components.StatusMessage

private val CardBackground
    @Composable get() = MaterialTheme.colorScheme.surface
private val ButtonBackground
    @Composable get() = MaterialTheme.colorScheme.primary
private val TextPrimary
    @Composable get() = MaterialTheme.colorScheme.onBackground
private val TextSecondary
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun GroupsScreen(
    groups: List<GroupSummary>,
    onGroupClick: (GroupSummary) -> Unit,
    onCreateGroup: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    // The signed-in user's name, for the initials in the profile picture.
    myName: String = "",
    onProfileClick: () -> Unit = {},
    message: String? = null
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "My Groups",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Avatar(name = myName, onClick = onProfileClick)
                }
            }

            message?.let { item { StatusMessage(it) } }

            when {
                isLoading && groups.isEmpty() -> item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                groups.isEmpty() -> item {
                    StatusMessage("You're not in any groups yet. Create one to start sharing expenses.")
                }

                else -> items(groups, key = { it.id }) { group ->
                    GroupCard(group = group, onClick = { onGroupClick(group) })
                }
            }

            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = onCreateGroup,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ButtonBackground,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            "Create New Group",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCard(group: GroupSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(CardBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (group.memberCount == 1) "1 member" else "${group.memberCount} members",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = group.balanceText,
                fontSize = 14.sp,
                color = TextPrimary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextPrimary
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun GroupsScreenPreview() {
    GroupsScreen(
        groups = listOf(
            GroupSummary("1", "Summer Trip", 4, "You are owed 250 DKK"),
            GroupSummary("2", "Roommates", 3, "You owe 100 DKK")
        ),
        onGroupClick = {},
        onCreateGroup = {},
        myName = "Lucas Barlach"
    )
}
