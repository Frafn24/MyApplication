package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.model.Expense
import dk.expensesharing.app.feature.expenses.ExpenseDetails
import dk.expensesharing.app.feature.expenses.ExpenseEdit
import dk.expensesharing.app.feature.expenses.SharedExpenses
import kotlinx.coroutines.flow.Flow

interface ExpenseRepository {
    suspend fun addExpense(expense: Expense): Result<Expense>
    suspend fun updateExpense(expense: Expense): Result<Expense>
    suspend fun deleteExpense(expenseId: String): Result<Unit>

    /** [expenseId] may be the local id or the server's (e.g. from a notification). */
    suspend fun getExpenseDetails(expenseId: String): Result<ExpenseDetails>
    suspend fun getExpenseEdit(expenseId: String): Result<ExpenseEdit>
    fun observeSharedExpenses(groupId: String, userId: String): Flow<SharedExpenses?>
}
