package dk.expensesharing.app.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dk.expensesharing.app.data.local.AppDatabase
import dk.expensesharing.app.data.local.BalanceEntity
import dk.expensesharing.app.data.local.GroupEntity
import dk.expensesharing.app.data.local.GroupMemberEntity
import dk.expensesharing.app.data.local.SyncMetadataEntity
import dk.expensesharing.app.data.local.SyncState
import dk.expensesharing.app.data.local.SyncStatus
import dk.expensesharing.app.data.model.BalanceDirection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** "Pay" and "Received" on the Balances screen, including while offline. */
@RunWith(AndroidJUnit4::class)
class RoomBalanceRepositoryTest {
    private lateinit var database: AppDatabase
    private lateinit var repository: RoomBalanceRepository

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        repository = RoomBalanceRepository(database, currentUserId = { ME })

        database.groupDao().insert(GroupEntity(GROUP_ID, "Flat 14", memberCount = 2, balanceText = ""))
        database.groupDao().insertMember(GroupMemberEntity(GROUP_ID, ME, "Lucas Barlach", isAdmin = true))
        database.groupDao().insertMember(GroupMemberEntity(GROUP_ID, METTE, "Mette Hansen", isAdmin = false))
        database.syncMetadataDao().upsert(
            SyncMetadataEntity("group", GROUP_ID, remoteId = GROUP_ID, state = SyncState.SYNCED)
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun payingSettlesTheBalanceRightAway() = runBlocking {
        database.balanceDao().insertAll(listOf(balance(amountCents = 150_00, owedToMe = false)))
        val entry = repository.observeBalances().first().groups.single().entries.single()
        assertEquals(BalanceDirection.YouOwe, entry.direction)

        repository.recordPayment(entry).getOrThrow()

        // The payment is queued for upload...
        val payment = database.expenseDao().getPending().single()
        assertEquals(ME, payment.paidBy)
        assertEquals(METTE, payment.splitBetween)
        assertEquals(150_00L, payment.amountInCents)
        assertEquals(SyncStatus.PENDING, payment.syncStatus)
        // ...and the balance is settled without waiting for the server.
        assertTrue(repository.observeBalances().first().groups.isEmpty())
    }

    @Test
    fun receivedPaymentIsPaidByTheOtherPerson() = runBlocking {
        database.balanceDao().insertAll(listOf(balance(amountCents = 40_50, owedToMe = true)))
        val entry = repository.observeBalances().first().groups.single().entries.single()

        repository.recordPayment(entry).getOrThrow()

        val payment = database.expenseDao().getPending().single()
        assertEquals(METTE, payment.paidBy)
        assertEquals(ME, payment.splitBetween)
        assertEquals("0 DKK", repository.observeBalances().first().totalText)
    }

    private fun balance(amountCents: Long, owedToMe: Boolean) =
        BalanceEntity(GROUP_ID, METTE, "Flat 14", "Mette Hansen", amountCents, owedToMe)

    private companion object {
        const val ME = "user-me"
        const val METTE = "user-mette"
        const val GROUP_ID = "group-remote-1"
    }
}
