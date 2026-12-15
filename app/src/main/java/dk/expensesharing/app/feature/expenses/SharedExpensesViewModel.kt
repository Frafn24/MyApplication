package dk.expensesharing.app.feature.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.repository.ExpenseRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.navigation.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SharedExpensesUiState(val shared: SharedExpenses? = null, val error: String? = null)

/** Balances -> one person: every expense between the signed-in user and [Routes.USER_ID] in a group. */
class SharedExpensesViewModel(
    savedStateHandle: SavedStateHandle,
    expenseRepository: ExpenseRepository,
    syncCoordinator: SyncCoordinator
) : ViewModel() {
    // The server's group id, as stored with the balance.
    private val groupId: String = checkNotNull(savedStateHandle[Routes.GROUP_ID])
    private val userId: String = checkNotNull(savedStateHandle[Routes.USER_ID])
    private val syncing = MutableStateFlow(true)

    val uiState: StateFlow<SharedExpensesUiState> = combine(
        expenseRepository.observeSharedExpenses(groupId, userId),
        syncing
    ) { shared, isSyncing ->
        when {
            shared != null -> SharedExpensesUiState(shared = shared)
            isSyncing -> SharedExpensesUiState()
            else -> SharedExpensesUiState(error = "This group is not available offline yet.")
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SharedExpensesUiState())

    init {
        viewModelScope.launch {
            syncCoordinator.syncGroupByRemoteId(groupId)
            syncing.value = false
        }
    }
}
