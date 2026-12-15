package dk.expensesharing.app.feature.expenses

import java.math.BigDecimal

/** Rules for the amount field: kroner with at most two decimals (øre). */
object AmountInput {
    /** Largest amount the database accepts: numeric(12, 2). */
    private val MAX = BigDecimal("9999999999.99")

    /** True if [text] may be typed: digits and at most one separator with two decimals after it. */
    fun isAllowedWhileTyping(text: String): Boolean = Regex("""\d{0,10}([.,]\d{0,2})?""").matches(text)

    /** The amount in [text] ("12,5" or "12.50"), or null if it is not a valid amount above zero. */
    fun parse(text: String): BigDecimal? {
        if (!isAllowedWhileTyping(text)) return null
        val amount = text.replace(',', '.').toBigDecimalOrNull() ?: return null
        return amount.takeIf { it > BigDecimal.ZERO && it <= MAX }
    }

    /** [amount] in øre. Fails for more than two decimals instead of silently rounding. */
    fun toCents(amount: BigDecimal): Long = amount.movePointRight(2).longValueExact()
}
