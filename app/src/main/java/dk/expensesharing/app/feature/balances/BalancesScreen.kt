package dk.expensesharing.app.feature.balances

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.data.model.BalanceDirection
import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.data.model.GroupBalances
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

/**
 * [onPay]: "Pay" (you owe them) opens the Pay screen, where you pay by card.
 * [onRecordReceived]: "Received" (they paid you) settles the balance after a
 * confirmation.
 */
@Composable
fun BalancesScreen(
    totalBalanceText: String,
    groups: List<GroupBalances>,
    onRemind: (BalanceEntry) -> Unit,
    onPay: (BalanceEntry) -> Unit,
    onRecordReceived: (BalanceEntry) -> Unit,
    onEntryClick: (BalanceEntry) -> Unit,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier,
    // The signed-in user's name, for the initials in the profile picture.
    myName: String = "",
    isLoading: Boolean = false,
    message: String? = null
) {
    var receivedToConfirm by remember { mutableStateOf<BalanceEntry?>(null) }

    receivedToConfirm?.let { entry ->
        AlertDialog(
            onDismissRequest = { receivedToConfirm = null },
            title = { Text("Mark as received?") },
            text = {
                Text("Records that ${entry.personName} paid you ${entry.amountText}. Your balance is settled.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        receivedToConfirm = null
                        onRecordReceived(entry)
                    }
                ) {
                    Text("Received")
                }
            },
            dismissButton = {
                TextButton(onClick = { receivedToConfirm = null }) { Text("Cancel") }
            }
        )
    }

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
                text = "Balances",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Avatar(name = myName, onClick = onProfileClick)
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = "Your balance",
            fontSize = 14.sp,
            color = TextPrimary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = totalBalanceText,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(Modifier.height(36.dp))

        message?.let { StatusMessage(it) }

        if (groups.isEmpty()) {
            StatusMessage("You are settled up with everyone.")
        }

        groups.forEach { group ->
            Text(
                text = group.groupName,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(Modifier.height(12.dp))
            group.entries.forEach { entry ->
                BalanceCard(
                    entry = entry,
                    enabled = !isLoading,
                    onRemind = { onRemind(entry) },
                    onPay = { onPay(entry) },
                    onRecordReceived = { receivedToConfirm = entry },
                    onClick = { onEntryClick(entry) }
                )
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(4.dp))
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun BalanceCard(
    entry: BalanceEntry,
    enabled: Boolean,
    onRemind: () -> Unit,
    onPay: () -> Unit,
    onRecordReceived: () -> Unit,
    onClick: () -> Unit
) {
    val title = when (entry.direction) {
        BalanceDirection.OwedToYou -> "${entry.personName} owes you"
        BalanceDirection.YouOwe -> "You owe ${entry.personName}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(CardBackground)
            .clickable(onClickLabel = "View expenses", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name = entry.personName, size = 32.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.amountText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = when (entry.direction) {
                    BalanceDirection.OwedToYou -> MaterialTheme.colorScheme.primary
                    BalanceDirection.YouOwe -> MaterialTheme.colorScheme.error
                }
            )
            if (entry.isPending) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (entry.isFailed) {
                        "Reminder not sent yet. Will retry."
                    } else {
                        "Reminder queued"
                    },
                    fontSize = 12.sp,
                    color = if (entry.isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        when (entry.direction) {
            // Stacked so the name keeps its room on small phones.
            BalanceDirection.OwedToYou -> Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onRemind, enabled = enabled) { Text("Remind", color = TextPrimary) }
                TextButton(onClick = onRecordReceived, enabled = enabled) { Text("Received", color = TextPrimary) }
            }
            BalanceDirection.YouOwe -> Button(
                onClick = onPay,
                enabled = enabled,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ButtonBackground, contentColor = MaterialTheme.colorScheme.onPrimary)
            ) {
                Text("Pay", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun BalancesScreenPreview() {
    BalancesScreen(
        totalBalanceText = "+ 150 DKK",
        groups = listOf(
            GroupBalances(
                "Summer Trip",
                listOf(
                    BalanceEntry("1/a", "Mette Hansen", "100 DKK", BalanceDirection.OwedToYou, 10000),
                    BalanceEntry("1/b", "Sarah Jensen", "150 DKK", BalanceDirection.OwedToYou, 15000)
                )
            ),
            GroupBalances(
                "Roommates",
                listOf(BalanceEntry("2/c", "John Smith", "100 DKK", BalanceDirection.YouOwe, 10000))
            )
        ),
        onRemind = {},
        onPay = {},
        onRecordReceived = {},
        onEntryClick = {},
        onProfileClick = {},
        myName = "Lucas Barlach"
    )
}
