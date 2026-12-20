package dk.expensesharing.app.data

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import dk.expensesharing.app.data.local.AppDatabase
import dk.expensesharing.app.data.local.LocalUserData
import dk.expensesharing.app.data.network.NetworkMonitor
import dk.expensesharing.app.data.remote.SupabasePaymentRepository
import dk.expensesharing.app.data.repository.AuthRepository
import dk.expensesharing.app.data.repository.BalanceRepository
import dk.expensesharing.app.data.repository.ExpenseRepository
import dk.expensesharing.app.data.repository.GroupRepository
import dk.expensesharing.app.data.repository.NotificationRepository
import dk.expensesharing.app.data.repository.PaymentRepository
import dk.expensesharing.app.data.repository.ProfileRepository
import dk.expensesharing.app.data.repository.RoomBalanceRepository
import dk.expensesharing.app.data.repository.RoomExpenseRepository
import dk.expensesharing.app.data.repository.RoomGroupRepository
import dk.expensesharing.app.data.repository.RoomNotificationRepository
import dk.expensesharing.app.data.repository.RoomProfileRepository
import dk.expensesharing.app.data.repository.SupabaseAuthRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.data.sync.WorkManagerSyncScheduler

/** Creates the app's repositories once and hands them to the ViewModels. */
class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val database = AppDatabase.getInstance(appContext)
    private val syncScheduler = WorkManagerSyncScheduler(appContext)
    private val localUserData = LocalUserData(database, appContext)

    val authRepository: AuthRepository = SupabaseAuthRepository(
        onSignedIn = { userId ->
            // Remember whose data the cache holds, so the next app start keeps it.
            localUserData.ensureOwner(userId)
            syncScheduler.enqueuePeriodicSync()
        }
    )
    private val currentUserId: () -> String? = { authRepository.currentUserIdOrNull() }

    val groupRepository: GroupRepository = RoomGroupRepository(database, currentUserId, syncScheduler)
    val expenseRepository: ExpenseRepository = RoomExpenseRepository(database, currentUserId, syncScheduler)
    val balanceRepository: BalanceRepository = RoomBalanceRepository(database, currentUserId, syncScheduler)
    val notificationRepository: NotificationRepository = RoomNotificationRepository(database, syncScheduler)
    val profileRepository: ProfileRepository = RoomProfileRepository(database, currentUserId, syncScheduler)
    val paymentRepository: PaymentRepository = SupabasePaymentRepository()
    val syncCoordinator = SyncCoordinator(database, currentUserId)
    val networkMonitor = NetworkMonitor(appContext)

    /** Splash screen: true if a saved session exists. Also makes sure the cache belongs to that user. */
    suspend fun checkSignedIn(): Boolean {
        val signedIn = authRepository.isSignedIn()
        if (signedIn) {
            localUserData.ensureOwner(authRepository.currentUserIdOrNull())
            // Keeps the cache fresh in the background, so badges and system
            // notifications appear without opening each screen.
            syncScheduler.enqueuePeriodicSync()
        }
        return signedIn
    }

    suspend fun hasUnsyncedChanges(): Boolean = localUserData.hasUnsyncedChanges()

    /** Stops background sync, signs out and removes everything cached for the user. */
    suspend fun signOut() {
        syncScheduler.cancelAll()
        authRepository.signOut()
        localUserData.clear()
        NotificationManagerCompat.from(appContext).cancelAll()
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer = instance ?: synchronized(this) {
            instance ?: AppContainer(context).also { instance = it }
        }
    }
}
