package dk.expensesharing.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The cache must belong to the signed-in account, and keep its unsynced changes. */
@RunWith(AndroidJUnit4::class)
class LocalUserDataTest {
    private lateinit var database: AppDatabase
    private lateinit var localUserData: LocalUserData

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        localUserData = LocalUserData(database, context)
        localUserData.clear()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun unsyncedChangesSurviveTheNextAppStart() = runBlocking {
        // Sign-in records the owner (AppContainer does this after every login)...
        localUserData.ensureOwner(USER)
        database.expenseDao().insert(pendingExpense())

        // ...so the check on the next app start keeps the user's offline work.
        localUserData.ensureOwner(USER)

        assertNotNull(database.expenseDao().getById("expense-1"))
        assertTrue(localUserData.hasUnsyncedChanges())
    }

    @Test
    fun anotherAccountNeverSeesTheCache() = runBlocking {
        localUserData.ensureOwner(USER)
        database.expenseDao().insert(pendingExpense())

        localUserData.ensureOwner("someone-else")

        assertEquals(null, database.expenseDao().getById("expense-1"))
    }

    private fun pendingExpense() = ExpenseEntity(
        id = "expense-1",
        groupId = "group-1",
        title = "Pizza",
        amountInCents = 100_00,
        paidBy = USER,
        splitBetween = USER,
        syncStatus = SyncStatus.PENDING
    )

    private companion object {
        const val USER = "user-1"
    }
}
