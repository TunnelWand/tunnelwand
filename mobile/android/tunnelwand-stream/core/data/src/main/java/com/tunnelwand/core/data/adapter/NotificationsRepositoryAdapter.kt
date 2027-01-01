package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.NotificationsRepository
import com.tunnelwand.core.model.NotificationEntry
import com.tunnelwand.core.network.api.NotificationsApi
import com.tunnelwand.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationsRepositoryAdapter @Inject constructor(
    private val api: NotificationsApi,
) : NotificationsRepository {

    override suspend fun listNotifications(): Result<List<NotificationEntry>> {
        return safeApiCall {
            api.listNotifications().map { dto ->
                NotificationEntry(
                    id = dto.id,
                    iconType = dto.iconType,
                    title = dto.title,
                    body = dto.body,
                    read = dto.read,
                    createdAt = dto.createdAt,
                )
            }
        }
    }

    override suspend fun markAllRead(): Result<Boolean> {
        return safeApiCall { api.markAllRead().markedRead ?: true }
    }

    override suspend fun clearAll(): Result<Boolean> {
        return safeApiCall { api.clearAll().cleared ?: true }
    }
}
