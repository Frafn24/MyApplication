package dk.expensesharing.app.feature.payment

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stripe.android.PaymentConfiguration
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult
import com.stripe.android.paymentsheet.PaymentSheetResultCallback

/** The Pay screen together with Stripe's card form, which needs the Activity. */
@Composable
fun PayRoute(vm: PayViewModel, isOnline: Boolean, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentVm by rememberUpdatedState(vm)

    // Called unconditionally: it registers with the Activity for the form's result.
    val paymentSheet = remember {
        PaymentSheet.Builder(
            PaymentSheetResultCallback { result ->
                when (result) {
                    is PaymentSheetResult.Completed -> currentVm.onCardPaymentCompleted()
                    is PaymentSheetResult.Canceled -> currentVm.onCardPaymentCanceled()
                    is PaymentSheetResult.Failed -> currentVm.onCardPaymentFailed(result.error.localizedMessage)
                }
            }
        )
    }.build()

    LaunchedEffect(state.cardForm) {
        val form = state.cardForm ?: return@LaunchedEffect
        // The key comes from the server, so switching Stripe accounts needs no app update.
        PaymentConfiguration.init(context, form.publishableKey)
        paymentSheet.presentWithPaymentIntent(
            form.clientSecret,
            PaymentSheet.Configuration.Builder(merchantDisplayName = "Expense Sharing").build()
        )
        vm.onCardFormShown()
    }

    PayScreen(
        state = state,
        onBack = onBack,
        onPayByCard = { vm.payByCard(isOnline) },
        onRetryConfirm = vm::retryConfirm,
        onPaidElsewhere = vm::recordPaidElsewhere
    )
}
