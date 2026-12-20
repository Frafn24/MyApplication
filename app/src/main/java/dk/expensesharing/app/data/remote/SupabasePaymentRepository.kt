package dk.expensesharing.app.data.remote

import dk.expensesharing.app.data.repository.PaymentConfirmation
import dk.expensesharing.app.data.repository.PaymentRepository
import dk.expensesharing.app.data.repository.PaymentStart
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Calls the Edge Functions create-payment and confirm-payment. */
class SupabasePaymentRepository(private val client: () -> SupabaseClient = { SupabaseProvider.client }) :
    PaymentRepository {

    override suspend fun createPayment(groupId: String, toUserId: String): Result<PaymentStart> =
        runCatchingCancellable {
            val response = invoke<CreatePaymentResponse>(
                "create-payment",
                buildJsonObject {
                    put("group_id", groupId)
                    put("to_user_id", toUserId)
                }
            )
            when (response.status) {
                "already_paid" -> PaymentStart.AlreadyPaid
                "requires_payment" -> PaymentStart.RequiresPayment(
                    paymentIntentId = checkNotNull(response.paymentIntentId),
                    clientSecret = checkNotNull(response.clientSecret),
                    publishableKey = checkNotNull(response.publishableKey),
                    amountInCents = checkNotNull(response.amountInCents),
                    receiverName = response.receiverName.orEmpty()
                )
                else -> error("Unexpected answer from the payment service.")
            }
        }

    override suspend fun confirmPayment(paymentIntentId: String): Result<PaymentConfirmation> = runCatchingCancellable {
        val response = invoke<ConfirmPaymentResponse>(
            "confirm-payment",
            buildJsonObject { put("payment_intent_id", paymentIntentId) }
        )
        when (response.status) {
            "recorded" -> PaymentConfirmation.Recorded
            "processing" -> PaymentConfirmation.Processing
            else -> error("Unexpected answer from the payment service.")
        }
    }

    private suspend inline fun <reified T> invoke(function: String, body: JsonObject): T {
        val text = try {
            client().functions.invoke(
                function = function,
                body = body,
                headers = Headers.build { append(HttpHeaders.ContentType, ContentType.Application.Json.toString()) }
            ).bodyAsText()
        } catch (e: RestException) {
            // The functions answer {"error": "..."} with a message meant for the user.
            throw IllegalStateException(e.serverMessage() ?: PAYMENT_FAILED, e)
        }
        return json.decodeFromString(text)
    }

    private fun RestException.serverMessage(): String? = runCatching {
        json.parseToJsonElement(error).let { it as JsonObject }["error"]?.jsonPrimitive?.content
    }.getOrNull()

    @Serializable
    private data class CreatePaymentResponse(
        val status: String,
        @SerialName("payment_intent_id") val paymentIntentId: String? = null,
        @SerialName("client_secret") val clientSecret: String? = null,
        @SerialName("publishable_key") val publishableKey: String? = null,
        @SerialName("amount_in_cents") val amountInCents: Long? = null,
        @SerialName("receiver_name") val receiverName: String? = null
    )

    @Serializable
    private data class ConfirmPaymentResponse(val status: String)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val PAYMENT_FAILED = "The payment service failed. Please try again."
    }
}
