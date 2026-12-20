package dk.expensesharing.app.data.repository

/**
 * Card payments through Stripe (Balances -> Pay). Needs a connection: unlike the
 * rest of the app, a payment can't be queued offline.
 *
 * The server works out the amount from the balance and records the payment as a
 * settling expense once Stripe confirms it (supabase/functions).
 */
interface PaymentRepository {
    /** Starts paying what the signed-in user owes [toUserId] in [groupId] (server ids). */
    suspend fun createPayment(groupId: String, toUserId: String): Result<PaymentStart>

    /** After the card form reports success: checks with Stripe and settles the balance. */
    suspend fun confirmPayment(paymentIntentId: String): Result<PaymentConfirmation>
}

sealed interface PaymentStart {
    /** Show the card form for this payment. */
    data class RequiresPayment(
        val paymentIntentId: String,
        val clientSecret: String,
        val publishableKey: String,
        val amountInCents: Long,
        val receiverName: String
    ) : PaymentStart

    /** An earlier card payment that was not recorded yet has settled the balance. */
    data object AlreadyPaid : PaymentStart
}

enum class PaymentConfirmation {
    /** The settling expense is saved; the balance is paid. */
    Recorded,

    /** Stripe is still processing; it is recorded the next time the user taps Pay. */
    Processing
}
