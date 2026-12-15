package dk.expensesharing.app.feature.expenses

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmountInputTest {
    @Test
    fun `at most two decimals can be typed`() {
        listOf("", "12", "12.", "12,5", "12.50", ".5").forEach {
            assertTrue("Expected '$it' to be allowed", AmountInput.isAllowedWhileTyping(it))
        }
        listOf("12.345", "1.2.3", "12a", "-5", "1 000").forEach {
            assertFalse("Expected '$it' to be rejected", AmountInput.isAllowedWhileTyping(it))
        }
    }

    @Test
    fun `comma and dot both work`() {
        assertEquals(BigDecimal("12.5"), AmountInput.parse("12,5"))
        assertEquals(BigDecimal("12.50"), AmountInput.parse("12.50"))
    }

    @Test
    fun `zero and empty are not amounts`() {
        assertNull(AmountInput.parse(""))
        assertNull(AmountInput.parse("0"))
        assertNull(AmountInput.parse("0,00"))
        assertNull(AmountInput.parse("12.345"))
    }

    @Test
    fun `amounts convert to øre exactly`() {
        assertEquals(115L, AmountInput.toCents(BigDecimal("1.15")))
        assertEquals(60000L, AmountInput.toCents(BigDecimal("600")))
    }
}
