package com.tunnelwand.testsupport

import com.tunnelwand.core.domain.port.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Test-support-only Hilt entry point, same rationale as [ServerDaoEntryPoint]: no
 * custom Hilt test runner exists in `app/src/androidTest`, so instrumented tests
 * reach the real, already-running app's singleton [SettingsRepository] through this
 * interface rather than a `@BindValue` fake. Used to pre-set `hasCompletedOnboarding`
 * before `MainActivity` (and `StartupViewModel`) is created, so cold launch can reach
 * `ConnectHubRoute` (`StartupDestination.Connection`) with no active/paired server —
 * the same destination reachable in the app itself only once onboarding has been
 * completed once for real and the active server later goes away.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SettingsRepositoryEntryPoint {
    fun settingsRepository(): SettingsRepository
}
