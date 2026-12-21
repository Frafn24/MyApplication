package dk.expensesharing.app.feature.payment

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.data.model.BalanceDirection
import dk.expensesharing.app.data.model.BalanceEntry
import dk.expensesharing.app.ui.components.Avatar
import dk.expensesharing.app.ui.components.StatusMessage
import dk.expensesharing.app.ui.theme.ExpenseSharingTheme

private val ButtonBackground
    @Composable get() = MaterialTheme.colorScheme.primary
private val TextPrimary
    @Composable get() = MaterialTheme.colorScheme.onBackground
private val TextSecondary
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val NoteBackground
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
private val SuccessGreen
    @Composable get() = MaterialTheme.colorScheme.primary

/**
 * Balances -> Pay. Shows what the user owes, then opens Stripe's card form
 * ([onPayByCard]); the form itself is opened by the caller, see PayRoute.
 */
@Composable
fun PayScreen(
    state: PayUiState,
    onBack: () -> Unit,
    onPayByCard: () -> Unit,
    onRetryConfirm: () -> Unit,
    onPaidElsewhere: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmElsewhere by rememberSaveable { mutableStateOf(false) }
    val entry = state.entry

    if (confirmElsewhere && entry != null) {
        AlertDialog(
            onDismissRequest = { confirmElsewhere = false },
            title = { Text("Paid another way?") },
            text = {
                Text(
                    "Records that you paid ${entry.personName} ${entry.amountText}, e.g. with MobilePay " +
                        "or cash. Nothing is charged to your card."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmElsewhere = false
                        onPaidElsewhere()
                    }
                ) { Text("I paid") }
            },
            dismissButton = { TextButton(onClick = { confirmElsewhere = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "Pay",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                state.notFound -> {
                    Spacer(Modifier.height(48.dp))
                    StatusMessage("You don't owe this person anything in this group.")
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = onBack) { Text("Back to Balances") }
                }
                entry == null -> {
                    Spacer(Modifier.height(48.dp))
                    CircularProgressIndicator()
                }
                state.step is PayStep.Paid -> PaidContent(entry, state.step, state.message, onBack)
                state.step == PayStep.Processing -> ProcessingContent(entry, onBack)
                else -> PayContent(
                    entry = entry,
                    groupName = state.groupName,
                    step = state.step,
                    message = state.message,
                    onPayByCard = onPayByCard,
                    onRetryConfirm = onRetryConfirm,
                    onPaidElsewhere = { confirmElsewhere = true }
                )
            }
        }
    }
}

@Composable
private fun PayContent(
    entry: BalanceEntry,
    groupName: String,
    step: PayStep,
    message: String?,
    onPayByCard: () -> Unit,
    onRetryConfirm: () -> Unit,
    onPaidElsewhere: () -> Unit
) {
    val busy = step == PayStep.Working || step == PayStep.CardForm

    Spacer(Modifier.height(24.dp))
    Avatar(name = entry.personName, size = 64.dp)
    Spacer(Modifier.height(12.dp))
    Text("You owe ${entry.personName}", fontSize = 16.sp, color = TextSecondary)
    Spacer(Modifier.height(6.dp))
    Text(entry.amountText, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    if (groupName.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text(groupName, fontSize = 14.sp, color = TextSecondary)
    }

    Spacer(Modifier.height(28.dp))
    HorizontalDivider()
    Spacer(Modifier.height(20.dp))

    if (step == PayStep.ConfirmFailed) {
        Note(
            "Your card payment went through, but the app could not save it yet. " +
                "Don't pay again: try saving it once you have a connection."
        )
        Spacer(Modifier.height(16.dp))
        message?.let { StatusMessage(it) }
        PayButton(text = "Save payment", busy = false, onClick = onRetryConfirm)
        return
    }

    TestModeNote()
    Spacer(Modifier.height(20.dp))

    message?.let {
        StatusMessage(it)
        Spacer(Modifier.height(4.dp))
    }

    PayButton(text = "Pay ${entry.amountText} by card", busy = busy, onClick = onPayByCard)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onPaidElsewhere, enabled = !busy) {
        Text("I paid another way (MobilePay, cash)", color = TextPrimary)
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun PayButton(text: String, busy: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ButtonBackground, contentColor = MaterialTheme.colorScheme.onPrimary)
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
        } else {
            Icon(Icons.Filled.CreditCard, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(text, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TestModeNote() {
    Note(
        "Test mode: no real money is charged. Use card 4242 4242 4242 4242, " +
            "any future expiry date and any CVC."
    )
}

@Composable
private fun Note(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(NoteBackground)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 13.sp, color = TextPrimary)
    }
}

@Composable
private fun PaidContent(entry: BalanceEntry, paid: PayStep.Paid, message: String?, onDone: () -> Unit) {
    Spacer(Modifier.height(48.dp))
    Icon(
        Icons.Filled.CheckCircle,
        contentDescription = null,
        tint = SuccessGreen,
        modifier = Modifier.size(72.dp)
    )
    Spacer(Modifier.height(16.dp))
    Text("Paid", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    Spacer(Modifier.height(8.dp))
    Text(
        text = message ?: if (paid.byCard) {
            "You paid ${entry.personName} ${paid.amountText} by card. Your balance is settled."
        } else {
            "Recorded that you paid ${entry.personName} ${paid.amountText}. Your balance is settled."
        },
        fontSize = 15.sp,
        color = TextSecondary,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(32.dp))
    PayButtonPlain("Done", onDone)
}

@Composable
private fun ProcessingContent(entry: BalanceEntry, onDone: () -> Unit) {
    Spacer(Modifier.height(48.dp))
    Icon(Icons.Filled.Schedule, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(72.dp))
    Spacer(Modifier.height(16.dp))
    Text("Payment processing", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    Spacer(Modifier.height(8.dp))
    Text(
        "Your payment to ${entry.personName} is still being processed. It settles the balance " +
            "once it is through; tap Pay again later to check.",
        fontSize = 15.sp,
        color = TextSecondary,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(32.dp))
    PayButtonPlain("Done", onDone)
}

@Composable
private fun PayButtonPlain(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ButtonBackground, contentColor = MaterialTheme.colorScheme.onPrimary)
    ) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

private val previewEntry = BalanceEntry("g/u", "John Smith", "100 DKK", BalanceDirection.YouOwe, 10000)

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun PayScreenPreview() {
    ExpenseSharingTheme {
        PayScreen(
            state = PayUiState(entry = previewEntry, groupName = "Roommates"),
            onBack = {},
            onPayByCard = {},
            onRetryConfirm = {},
            onPaidElsewhere = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun PayScreenPaidPreview() {
    ExpenseSharingTheme {
        PayScreen(
            state = PayUiState(entry = previewEntry, step = PayStep.Paid("100 DKK", byCard = true)),
            onBack = {},
            onPayByCard = {},
            onRetryConfirm = {},
            onPaidElsewhere = {}
        )
    }
}
