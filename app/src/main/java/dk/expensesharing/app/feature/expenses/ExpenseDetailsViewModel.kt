package dk.expensesharing.app.feature.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.ExpenseRepository
import dk.expensesharing.app.navigation.Routes
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExpenseDetailsUiState(
    val expense: ExpenseDetails? = null,
    val loadError: String? = null,
    val isDeleting: Boolean = false,
    val message: String? = null,
    // True once deleted; the screen then closes.
    val deleted: Boolean = false
)

class ExpenseDetailsViewModel(savedStateHandle: SavedStateHandle, private val expenseRepository: ExpenseRepository) :
    ViewModel() {
    private val expenseId: String = checkNotNull(savedStateHandle[Routes.EXPENSE_ID])

    private val _uiState = MutableStateFlow(ExpenseDetailsUiState())
    val uiState: StateFlow<ExpenseDetailsUiState> = _uiState.asStateFlow()
    private val request = MutableStateFlow(RequestState())

    init {
        viewModelScope.launch {
            request.collect { r -> _uiState.update { it.copy(isDeleting = r.isLoading, message = r.message) } }
        }
    }

    /** Called whenever the screen is shown, so changes made on Edit Expense appear. */
    fun load() {
        viewModelScope.launch {
            expenseRepository.getExpenseDetails(expenseId).fold(
                onSuccess = { expense -> _uiState.update { it.copy(expense = expense, loadError = null) } },
                onFailure = { error -> _uiState.update { it.copy(loadError = error.toUserMessage()) } }
            )
        }
    }

    fun delete() {
        val id = _uiState.value.expense?.id ?: return
        launchRequest(request) {
            expenseRepository.deleteExpense(id).getOrThrow()
            _uiState.update { it.copy(deleted = true) }
            null
        }
    }
}
