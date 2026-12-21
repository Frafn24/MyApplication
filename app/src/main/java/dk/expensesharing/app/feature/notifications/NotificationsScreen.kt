package dk.expensesharing.app.feature.notifications

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.data.model.AppNotification
import dk.expensesharing.app.ui.components.Avatar
import dk.expensesharing.app.ui.components.StatusMessage

private val CardBackground
    @Composable get() = MaterialTheme.colorScheme.surface
private val TextPrimary
    @Composable get() = MaterialTheme.colorScheme.onBackground
private val TextSecondary
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun NotificationsScreen(
    notifications: List<AppNotification>,
    onNotificationClick: (AppNotification) -> Unit,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier,
    // The signed-in user's name, for the initials in the profile picture.
    myName: String = "",
    message: String? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Notifications",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Avatar(name = myName, onClick = onProfileClick)
        }

        Spacer(Modifier.height(24.dp))

        message?.let { StatusMessage(it) }

        if (notifications.isEmpty()) {
            StatusMessage("No notifications yet. You'll see new expenses, members and reminders here.")
        }

        notifications.forEach { notification ->
            NotificationCard(
                notification = notification,
                onClick = { onNotificationClick(notification) }
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NotificationCard(notification: AppNotification, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(CardBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = if (notification.isUnread) "● ${notification.title}" else notification.title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = notification.message,
            fontSize = 14.sp,
            color = TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = notification.timeLabel,
            fontSize = 12.sp,
            color = TextSecondary
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun NotificationsScreenPreview() {
    NotificationsScreen(
        notifications = listOf(
            AppNotification("1", "New Expense", "Alex added Dinner - 600 DKK", "10 min ago", isUnread = true),
            AppNotification("2", "Payment Reminder", "You owe John 100 DKK", "Yesterday"),
            AppNotification("3", "Group Updated", "Sarah Joined Summer Trip", "2 days ago")
        ),
        onNotificationClick = {},
        onProfileClick = {},
        myName = "Lucas Barlach"
    )
}
