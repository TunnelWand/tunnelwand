package com.tunnelwand.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferencesManagerTest {

    private class BrokenDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("unreadable") }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("disk full")
    }

    private val preferences = PreferencesManager(BrokenDataStore())

    @Test
    fun `an unreadable file reads as the defaults`() = runBlocking {
        assertEquals(false, preferences.hasCompletedOnboarding.first())
        assertEquals(1.0f, preferences.playbackSpeed.first())
    }

    @Test
    fun `a failed write does not throw`() = runBlocking {
        preferences.setPlaybackSpeed(2f)
    }
}
