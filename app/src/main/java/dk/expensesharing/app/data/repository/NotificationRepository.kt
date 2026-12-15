package dk.expensesharing.app.data.repository

import dk.expensesharing.app.data.model.AppNotification
import kotlinx.coroutines.flow.Flow

interface NotificationRepository {
    fun observeNotifications(): Flow<List<AppNotification>>
    fun observeUnreadCount(): Flow<Int>
    suspend fun markNotificationRead(id: String): Result<Unit>
}
