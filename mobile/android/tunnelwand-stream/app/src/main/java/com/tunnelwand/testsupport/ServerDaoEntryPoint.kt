package com.tunnelwand.testsupport

import com.tunnelwand.core.database.dao.ServerDao
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Test-support-only Hilt entry point. `app/src/androidTest` has no custom
 * `HiltTestRunner`/`HiltTestApplication` (plain `androidx.test.runner.AndroidJUnitRunner`,
 * see `app/build.gradle.kts`), so instrumented tests can't `@BindValue`/fake a repository.
 * A handful of instrumented tests instead need to reach the real, already-running app's
 * singleton [ServerDao] directly — e.g. to pre-seed a "paired" server before `MainActivity`
 * (and `StartupViewModel`) is created, so navigation can reach bottom-nav-gated screens
 * without a real desktop server on the network.
 *
 * `@EntryPoint` interfaces are only woven into the generated Dagger `SingletonComponent`
 * for the build variant they're compiled against — an `@EntryPoint` declared inside
 * `androidTest` is *not* visible to the real app's `SingletonComponent` (verified: using
 * `EntryPointAccessors.fromApplication()` against an entry point declared in `androidTest`
 * throws `ClassCastException`, since the actual running `DaggerTunnelWandApp_...
 * SingletonCImpl` never implements it). This interface lives in `main` for that reason —
 * it has no effect on the app's runtime behavior; it's only ever used via
 * `EntryPointAccessors` from `app/src/androidTest`.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ServerDaoEntryPoint {
    fun serverDao(): ServerDao
}
