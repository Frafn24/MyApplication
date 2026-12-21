
package dk.expensesharing.app.feature.expenses

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dk.expensesharing.app.ui.components.BottomActionBar
import dk.expensesharing.app.ui.components.StatusMessage
import dk.expensesharing.app.ui.theme.ExpenseSharingTheme
import java.math.BigDecimal
import java.math.RoundingMode

/** A group member that can pay for or share an expense. */
data class ExpenseMember(val id: String, val name: String)

/** What the user entered. [paidBy] and [splitBetween] are user ids. */
data class ExpenseDraft(val title: String, val amount: BigDecimal, val paidBy: String, val splitBetween: List<String>)

/**
 * Used both to add an expense and, with [initial], to edit one.
 * [defaultPayerId] is preselected as payer for a new expense (normally the signed-in user).
 * [receiptUri] is an optional receipt image, shown as a preview only (see [ReceiptAttachment]).
 */
@Composable
fun AddExpenseScreen(
    members: List<ExpenseMember>,
    onBack: () -> Unit,
    onAddExpense: (ExpenseDraft) -> Unit,
    modifier: Modifier = Modifier,
    initial: ExpenseDraft? = null,
    defaultPayerId: String? = null,
    screenTitle: String = "Add Expense",
    buttonText: String = "Add Expense",
    isLoading: Boolean = false,
    message: String? = null,
    // Optional, preview only: not part of the draft and never saved or synchronised.
    receiptUri: Uri? = null,
    onReceiptSelected: (Uri) -> Unit = {},
    onRemoveReceipt: () -> Unit = {}
) {
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var amountText by remember(initial) {
        mutableStateOf(initial?.amount?.stripTrailingZeros()?.toPlainString().orEmpty())
    }
    var paidBy by remember(members, initial) {
        mutableStateOf(
            initial?.paidBy
                ?: defaultPayerId?.takeIf { id -> members.any { it.id == id } }
                ?: members.firstOrNull()?.id.orEmpty()
        )
    }
    var selectedMembers by remember(members, initial) {
        mutableStateOf(initial?.splitBetween?.toSet() ?: members.map { it.id }.toSet())
    }
    var payerMenuOpen by remember { mutableStateOf(false) }

    val amount = AmountInput.parse(amountText)
    val validAmount = amount != null

    val validForm = title.isNotBlank() &&
        validAmount &&
        paidBy.isNotBlank() &&
        selectedMembers.isNotEmpty() &&
        !isLoading

    val splitAmount = if (validAmount && selectedMembers.isNotEmpty()) {
        amount!!.divide(
            BigDecimal(selectedMembers.size),
            2,
            RoundingMode.HALF_UP
        )
    } else {
        BigDecimal.ZERO
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 12.dp,
                        end = 24.dp,
                        top = 12.dp,
                        bottom = 8.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }

                Text(
                    text = screenTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        // Fixed below the form, so the form scrolls above it and nothing ends up behind it.
        bottomBar = {
            BottomActionBar {
                message?.let { StatusMessage(it) }

                Button(
                    onClick = {
                        if (validForm) {
                            onAddExpense(
                                ExpenseDraft(
                                    title = title.trim(),
                                    amount = amount!!,
                                    paidBy = paidBy,
                                    splitBetween = members.map { it.id }.filter {
                                        it in selectedMembers
                                    }
                                )
                            )
                        }
                    },
                    enabled = validForm,
                    shape = RectangleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = buttonText,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(36.dp))

            // Expense title
            Text(
                text = "Expense Title",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("e.g. Dinner") },
                singleLine = true,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            )

            // Amount
            Text(
                text = "Amount",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = amountText,
                // Kroner with at most two decimals (øre).
                onValueChange = { input ->
                    if (AmountInput.isAllowedWhileTyping(input)) amountText = input
                },
                placeholder = { Text("600") },
                suffix = { Text("DKK") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal
                ),
                singleLine = true,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            )

            // Optional receipt, high up in the form so it is visible without scrolling.
            ReceiptAttachment(
                receiptUri = receiptUri,
                onReceiptSelected = onReceiptSelected,
                onRemoveReceipt = onRemoveReceipt
            )

            // Paid by dropdown
            Text(
                text = "Paid By",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Box {
                OutlinedButton(
                    onClick = { payerMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape
                ) {
                    Text(
                        text = members.firstOrNull { it.id == paidBy }?.name ?: "Choose payer",
                        modifier = Modifier.weight(1f)
                    )

                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = "Choose payer"
                    )
                }

                DropdownMenu(
                    expanded = payerMenuOpen,
                    onDismissRequest = {
                        payerMenuOpen = false
                    }
                ) {
                    members.forEach { member ->
                        DropdownMenuItem(
                            text = { Text(member.name) },
                            onClick = {
                                paidBy = member.id
                                payerMenuOpen = false
                            }
                        )
                    }
                }
            }

            // Split between members
            Text(
                text = "Split Between",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Column {
                members.forEach { member ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = member.id in selectedMembers,
                            onCheckedChange = { checked ->
                                selectedMembers = if (checked) {
                                    selectedMembers + member.id
                                } else {
                                    selectedMembers - member.id
                                }
                            }
                        )

                        Text(member.name)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // Automatically calculated split
            Text(
                text = "Split equally between ${selectedMembers.size} people"
            )

            Text(
                text = "${splitAmount.toPlainString()} DKK per person",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

// Preview in Android Studio
@Preview(
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Composable
private fun AddExpenseScreenPreview() {
    ExpenseSharingTheme {
        AddExpenseScreen(
            members = listOf(
                ExpenseMember("1", "You"),
                ExpenseMember("2", "Alex"),
                ExpenseMember("3", "Sarah"),
                ExpenseMember("4", "John")
            ),
            onBack = {},
            onAddExpense = {}
        )
    }
}
