package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.common.Result
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RenameDeviceUseCaseTest {

    private val settings = FakeSettingsRepository()
    private val registration = FakeDeviceRegistration()
    private val rename = RenameDeviceUseCase(settings, registration)

    @Test
    fun `the trimmed name is stored, sent and baked into a new token`() = runTest {
        rename("  Living room  ")

        assertEquals("Living room", settings.storedDeviceName)
        assertEquals(listOf("Living room"), registration.renames)
        assertEquals(1, registration.refreshes)
    }

    @Test
    fun `a blank name only clears the local one`() = runTest {
        rename("   ")

        assertNull(settings.storedDeviceName)
        assertEquals(emptyList<String>(), registration.renames)
        assertEquals(0, registration.refreshes)
    }

    @Test
    fun `a rejected rename keeps the local name and the current token`() = runTest {
        registration.renameResult = Result.Error(IllegalStateException("offline"))

        rename("Phone")

        assertEquals("Phone", settings.storedDeviceName)
        assertEquals(0, registration.refreshes)
    }
}
