package dk.expensesharing.app.feature.expenses

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The receipt is optional and preview only. The Photo Picker itself is a system screen,
 * so these tests start from a receipt that is already chosen.
 */
@RunWith(AndroidJUnit4::class)
class ReceiptAttachmentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val members = listOf(ExpenseMember("1", "You"), ExpenseMember("2", "Alex"))

    // An image that does not exist: the preview shows its "could not be shown" state.
    private val receipt = Uri.parse("content://dk.expensesharing.app.test/receipt.jpg")

    @Test
    fun withoutReceiptShowsAttachButtonAndNotice() {
        composeRule.setContent {
            AddExpenseScreen(members = members, onBack = {}, onAddExpense = {})
        }

        composeRule.onNodeWithText("Attach receipt (optional)").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText(RECEIPT_NOTICE).performScrollTo()
    }

    @Test
    fun saveButtonIsFixedAtTheBottomAndVisibleWithoutScrolling() {
        composeRule.setContent {
            AddExpenseScreen(members = members, onBack = {}, onAddExpense = {})
        }

        // Not inside the scrolling form, so it is shown without scrolling to the end.
        composeRule.onNode(hasText("Add Expense") and hasClickAction()).assertIsDisplayed()
        // The end of the form can still be scrolled into view above it.
        composeRule.onNodeWithText(RECEIPT_NOTICE).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun expenseCanBeAddedWithoutReceipt() {
        var saved: ExpenseDraft? = null
        composeRule.setContent {
            AddExpenseScreen(members = members, onBack = {}, onAddExpense = { saved = it })
        }

        composeRule.onNodeWithText("e.g. Dinner").performTextInput("Dinner")
        composeRule.onNodeWithText("600").performTextInput("300")
        // The title bar also says "Add Expense"; the button is the one with a click action.
        composeRule.onNode(hasText("Add Expense") and hasClickAction()).performClick()

        assertNotNull(saved)
        assertEquals(BigDecimal("300"), saved!!.amount)
    }

    @Test
    fun receiptCanBeRemovedAndTheExpenseStillSaved() {
        var saved: ExpenseDraft? = null
        composeRule.setContent {
            var uri by remember { mutableStateOf<Uri?>(receipt) }
            AddExpenseScreen(
                members = members,
                onBack = {},
                onAddExpense = { saved = it },
                initial = ExpenseDraft("Taxi", BigDecimal("120"), "1", listOf("1", "2")),
                buttonText = "Save Changes",
                receiptUri = uri,
                onReceiptSelected = { uri = it },
                onRemoveReceipt = { uri = null }
            )
        }

        composeRule.onNodeWithText("Receipt attached").performScrollTo()
        composeRule.onNodeWithContentDescription("Replace receipt").assertIsEnabled()
        composeRule.onNodeWithContentDescription("Remove receipt").performScrollTo().performClick()

        composeRule.onNodeWithText("Attach receipt (optional)").performScrollTo()
        composeRule.onNodeWithText("Save Changes").performClick()
        assertEquals("Taxi", saved?.title)
    }
}
