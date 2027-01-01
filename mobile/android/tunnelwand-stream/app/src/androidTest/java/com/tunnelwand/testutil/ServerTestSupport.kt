package com.tunnelwand.testutil

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.entity.ServerEntity
import com.tunnelwand.testsupport.ServerDaoEntryPoint
import com.tunnelwand.testsupport.SettingsRepositoryEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * There is no Hilt test runner / test-only DI wired up in this module
 * (`app/build.gradle.kts` uses plain `androidx.test.runner.AndroidJUnitRunner`, no
 * `hilt-android-testing`, no `@HiltAndroidTest`/`@BindValue` fakes anywhere in
 * `app/src/androidTest`). So instrumented tests that need the app's real singleton
 * [ServerDao] (e.g. to pre-seed a "paired" server so navigation can reach screens that
 * are gated behind a successful pairing) reach it through
 * [com.tunnelwand.testsupport.ServerDaoEntryPoint] (declared in `main`, not
 * `androidTest` — see its kdoc for why that placement is required) against the
 * already-running production `SingletonComponent`, rather than swapping in a fake
 * repository.
 */

/** Small helpers shared by instrumented tests that touch the real on-device Room DB. */
object TestHilt {

    fun serverDao(): ServerDao {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return EntryPointAccessors.fromApplication(context, ServerDaoEntryPoint::class.java).serverDao()
    }

    fun settingsRepository(): SettingsRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return EntryPointAccessors.fromApplication(context, SettingsRepositoryEntryPoint::class.java)
            .settingsRepository()
    }

    /**
     * Deletes every row in the `servers` table. Tests call this in `@Before`/`@After` so
     * that a server saved/paired by one test (or a leftover from a previous instrumented
     * run on a persistent emulator) can't change another test's cold-start destination
     * (see [StartupViewModel][com.tunnelwand.navigation.StartupViewModel]: an
     * `is_active = 1 AND is_paired = 1` row makes the app skip Onboarding entirely).
     */
    fun deleteAllServers(dao: ServerDao = serverDao()) = runBlocking {
        dao.getAllServers().first().forEach { dao.deleteServerById(it.id) }
    }
}

/**
 * Seeds the real on-device Room database with a single "paired + active" server that
 * points at an in-process loopback HTTP server always answering `GET /health` with
 * `200 OK`. This makes [StartupViewModel][com.tunnelwand.navigation.StartupViewModel]
 * resolve to `StartupDestination.Home` on cold launch (i.e. `FileBrowserRoute`, the
 * "Library" bottom-nav tab) without a real desktop server anywhere on the network —
 * needed to reach screens that only have a UI entry point behind the bottom nav
 * (Home/Library/Watch/Settings and everything reachable from them).
 *
 * Use as an outer, ordered rule alongside `createAndroidComposeRule<MainActivity>()`
 * via `RuleChain.outerRule(FakePairedServerRule()).around(composeRule)`, since the
 * seeding (and the health server) must be in place *before* `MainActivity` — and so
 * `StartupViewModel` — is created.
 */
class FakePairedServerRule : TestRule {

    private val serverId: String = "androidtest-fake-server-${System.nanoTime()}"

    private var socket: ServerSocket? = null

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val port = startLoopbackHealthServer()
            seed(port)
            try {
                base.evaluate()
            } finally {
                cleanUp()
            }
        }
    }

    private fun startLoopbackHealthServer(): Int {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        socket = server
        thread(isDaemon = true, name = "androidtest-fake-health-server") {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (e: IOException) {
                    break
                }
                thread(isDaemon = true, name = "androidtest-fake-health-conn") {
                    client.use { c ->
                        try {
                            val input = c.getInputStream().bufferedReader()
                            // Drain the request line + headers up to the blank line;
                            // we don't care about the request, only that we answer 200.
                            while (true) {
                                val line = input.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val body = "OK"
                            val response = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/plain\r\n" +
                                "Content-Length: ${body.length}\r\n" +
                                "Connection: close\r\n\r\n$body"
                            c.getOutputStream().write(response.toByteArray())
                            c.getOutputStream().flush()
                        } catch (e: IOException) {
                            // Client disconnected early — nothing else to clean up.
                        }
                    }
                }
            }
        }
        return server.localPort
    }

    private fun seed(port: Int) = runBlocking {
        val dao = TestHilt.serverDao()
        dao.deactivateAllServers()
        dao.insertServer(
            ServerEntity(
                id = serverId,
                name = "AndroidTest Loopback Server",
                host = "127.0.0.1",
                port = port,
                isPaired = true,
                isActive = true,
                lastConnected = System.currentTimeMillis(),
                authToken = "androidtest-fake-token",
            ),
        )
    }

    private fun cleanUp() {
        try {
            runBlocking { TestHilt.serverDao().deleteServerById(serverId) }
        } finally {
            socket?.close()
        }
    }
}

/**
 * Marks onboarding complete (via [SettingsRepository], see [SettingsRepositoryEntryPoint])
 * with no active/paired server, *before* `MainActivity` is created. This makes
 * [StartupViewModel][com.tunnelwand.navigation.StartupViewModel] resolve to
 * `StartupDestination.Connection` (`ConnectHubRoute`) on cold launch — reaching the
 * Connect Hub's empty/error states with zero real network I/O and no saved servers,
 * without going through the onboarding graph at all. Restores the previous value in
 * `finally` so the flag doesn't leak into later tests sharing the same app process.
 *
 * Use as an outer, ordered rule alongside `createAndroidComposeRule<MainActivity>()`,
 * same as [FakePairedServerRule]: `RuleChain.outerRule(OnboardingCompletedRule())
 * .around(composeRule)`.
 */
class OnboardingCompletedRule : TestRule {

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            TestHilt.deleteAllServers()
            runBlocking { TestHilt.settingsRepository().setOnboardingCompleted(true) }
            try {
                base.evaluate()
            } finally {
                runBlocking { TestHilt.settingsRepository().setOnboardingCompleted(false) }
                TestHilt.deleteAllServers()
            }
        }
    }
}
