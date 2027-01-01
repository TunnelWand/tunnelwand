package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.NotificationEntry

interface NotificationsRepository {

    suspend fun listNotifications(): Result<List<NotificationEntry>>

    suspend fun markAllRead(): Result<Boolean>

    suspend fun clearAll(): Result<Boolean>
}
