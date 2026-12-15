package dk.expensesharing.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.remote.runCatchingCancellable
import dk.expensesharing.app.data.remote.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Loading state and the latest message (success or error) of a button's action. */
data class RequestState(val isLoading: Boolean = false, val message: String? = null)

/**
 * Runs one action at a time for a screen. [block] returns an optional message to
 * show on success; a failure shows the error in words the user understands.
 */
fun ViewModel.launchRequest(state: MutableStateFlow<RequestState>, block: suspend () -> String?) {
    if (state.value.isLoading) return
    state.value = RequestState(isLoading = true)
    viewModelScope.launch {
        val result = runCatchingCancellable { block() }
        state.value = RequestState(
            isLoading = false,
            message = result.fold(onSuccess = { it }, onFailure = { it.toUserMessage() })
        )
    }
}
