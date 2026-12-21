package dk.expensesharing.app.feature.expenses

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.model.Expense
import dk.expensesharing.app.data.remote.toUserMessage
import dk.expensesharing.app.data.repository.ExpenseRepository
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.navigation.Routes
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExpenseFormUiState(
    val isEdit: Boolean = false,
    // Null while loading.
    val members: List<ExpenseMember>? = null,
    // The current values when editing.
    val initial: ExpenseDraft? = null,
    val loadError: String? = null,
    val isSaving: Boolean = false,
    val message: String? = null,
    // True once saved; the screen then closes.
    val saved: Boolean = false,
    // Optional receipt image, preview only. Kept while the form is open, but never saved or synchronised.
    val receiptUri: Uri? = null
)

/**
 * Add Expense (route with a group id) and Edit Expense (route with an expense id).
 * Both save on the phone first; the expense is uploaded when online.
 */
class AddExpenseViewModel(
    savedStateHandle: SavedStateHandle,
    private val groupRepository: GroupRepository,
    private val expenseRepository: ExpenseRepository,
    private val syncCoordinator: SyncCoordinator,
    private val currentUserId: () -> String?
) : ViewModel() {
    private val expenseId: String? = savedStateHandle[Routes.EXPENSE_ID]
    private var groupId: String? = savedStateHandle[Routes.GROUP_ID]

    private val _uiState = MutableStateFlow(ExpenseFormUiState(isEdit = expenseId != null))
    val uiState: StateFlow<ExpenseFormUiState> = _uiState.asStateFlow()
    private val request = MutableStateFlow(RequestState())

    init {
        viewModelScope.launch {
            if (expenseId != null) loadForEdit(expenseId) else loadForAdd(checkNotNull(groupId))
        }
        viewModelScope.launch {
            request.collect { r -> _uiState.update { it.copy(isSaving = r.isLoading, message = r.message) } }
        }
    }

    private suspend fun loadForEdit(expenseId: String) {
        expenseRepository.getExpenseEdit(expenseId).fold(
            onSuccess = { edit ->
                groupId = edit.groupId
                _uiState.update { it.copy(members = edit.members, initial = edit.draft) }
            },
            onFailure = { error -> _uiState.update { it.copy(loadError = error.toUserMessage()) } }
        )
    }

    private suspend fun loadForAdd(groupId: String) {
        showMembers(groupId)
        // Best effort: pick up members who joined since the last sync.
        if (syncCoordinator.syncGroup(groupId).isSuccess) showMembers(groupId)
    }

    private suspend fun showMembers(groupId: String) {
        val me = currentUserId()
        groupRepository.getMembers(groupId).fold(
            onSuccess = { members ->
                // The signed-in user first, so they are the default payer.
                val list = members
                    .sortedByDescending { it.id == me }
                    .map { ExpenseMember(it.id, if (it.id == me) "You" else it.name) }
                _uiState.update { it.copy(members = list) }
            },
            onFailure = { error -> _uiState.update { it.copy(loadError = error.toUserMessage()) } }
        )
    }

    fun selectReceipt(uri: Uri) = _uiState.update { it.copy(receiptUri = uri) }

    fun removeReceipt() = _uiState.update { it.copy(receiptUri = null) }

    fun save(draft: ExpenseDraft) = launchRequest(request) {
        val expense = Expense(
            id = expenseId ?: "expense-${System.currentTimeMillis()}",
            groupId = checkNotNull(groupId),
            title = draft.title.trim(),
            amountInCents = AmountInput.toCents(draft.amount),
            paidBy = draft.paidBy,
            splitBetween = draft.splitBetween
        )
        if (expenseId != null) {
            expenseRepository.updateExpense(expense).getOrThrow()
        } else {
            expenseRepository.addExpense(expense).getOrThrow()
        }
        _uiState.update { it.copy(saved = true) }
        null
    }
}
