package com.tunnelwand.feature.settings

import com.tunnelwand.core.domain.port.DeviceStorage
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.model.StorageUsage
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StorageViewModelTest {

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class Storage(var cacheClears: Boolean = true, var broken: Boolean = false) : DeviceStorage {
        override suspend fun usage(): StorageUsage =
            if (broken) throw IOException("unreadable") else StorageUsage(cacheBytes = 5)

        override suspend fun clearCache(): Boolean = cacheClears
    }

    private val downloads = Proxy.newProxyInstance(
        DownloadsRepository::class.java.classLoader, arrayOf(DownloadsRepository::class.java),
    ) { _, method, _ -> error(method.name) } as DownloadsRepository

    @Test
    fun `an unreadable filesystem stops the spinner`() {
        val vm = StorageViewModel(Storage(broken = true), downloads)

        assertEquals(false, vm.uiState.value.loading)
    }

    @Test
    fun `a cache that cannot be emptied says so`() {
        val vm = StorageViewModel(Storage(cacheClears = false), downloads)

        vm.clearCache()

        assertEquals(R.string.msg_cache_clear_failed, vm.uiState.value.message)
    }

    @Test
    fun `a database failure while clearing downloads is reported`() {
        val vm = StorageViewModel(Storage(), downloads)

        vm.clearDownloads()

        assertEquals(R.string.msg_downloads_clear_failed, vm.uiState.value.message)
    }
}
