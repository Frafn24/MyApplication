package dk.expensesharing.app.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dk.expensesharing.app.data.model.AppNotification
import dk.expensesharing.app.data.repository.NotificationRepository
import dk.expensesharing.app.data.sync.SyncCoordinator
import dk.expensesharing.app.ui.RequestState
import dk.expensesharing.app.ui.launchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What to open after a notification is tapped. Ids are local, ready for navigation. */
sealed interface NotificationTarget {
    data class Expense(val expenseId: String) : NotificationTarget
    data class Group(val groupId: String) : NotificationTarget
}

data class NotificationsUiState(
    val notifications: List<AppNotification>? = null,
    val isLoading: Boolean = false,
    val message: String? = null
)

class NotificationsViewModel(
    private val notificationRepository: NotificationRepository,
    private val syncCoordinator: SyncCoordinator
) : ViewModel() {
    private val request = MutableStateFlow(RequestState())

    private val _target = MutableStateFlow<NotificationTarget?>(null)
    val target: StateFlow<NotificationTarget?> = _target.asStateFlow()

    val uiState: StateFlow<NotificationsUiState> = combine(
        notificationRepository.observeNotifications(),
        request
    ) { notifications, request ->
        NotificationsUiState(notifications, request.isLoading, request.message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotificationsUiState())

    init {
        viewModelScope.launch { syncCoordinator.syncNotifications() }
    }

    /**
     * Marks [notification] read and pulls its group first (best effort), so the
     * expense or group it is about is on the phone when its screen opens.
     */
    fun open(notification: AppNotification) = launchRequest(request) {
        if (notification.isUnread) {
            notificationRepository.markNotificationRead(notification.id).getOrThrow()
        }
        val groupId = notification.groupId
        if (groupId != null) {
            // A group the user was just added to is not in the cache yet.
            if (syncCoordinator.syncGroupByRemoteId(groupId).isFailure) syncCoordinator.syncGroups()
        }
        _target.value = when {
            notification.expenseId != null -> NotificationTarget.Expense(notification.expenseId)
            groupId != null -> NotificationTarget.Group(syncCoordinator.localGroupId(groupId))
            else -> null
        }
        null
    }

    fun onTargetOpened() {
        _target.value = null
    }
}
