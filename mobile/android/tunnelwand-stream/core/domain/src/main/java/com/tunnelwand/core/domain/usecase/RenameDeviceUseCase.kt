package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DeviceRegistrationRepository
import com.tunnelwand.core.domain.port.SettingsRepository
import javax.inject.Inject

/**
 * Renames this device. Persists locally AND tells the desktop, because the
 * name is baked into the auth token at pair time — a local-only rename would
 * leave every other device still seeing the old name.
 */
class RenameDeviceUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val registration: DeviceRegistrationRepository,
) {

    /** A blank [name] restores the default locally and tells the desktop nothing. */
    suspend operator fun invoke(name: String) {
        val trimmed = name.trim()
        settingsRepository.setDeviceName(trimmed.takeIf { it.isNotBlank() })
        if (trimmed.isBlank()) return

        // Everything user-visible (session participants, chat senders) reads the
        // name from the access token, not the database. Without a new token
        // other devices keep seeing the old name until this one expires.
        if (registration.renameThisDevice(trimmed) is Result.Success) {
            registration.refreshAccessToken()
        }
    }
}
