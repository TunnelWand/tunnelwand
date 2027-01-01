package com.tunnelwand.feature.audio

import androidx.lifecycle.SavedStateHandle
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.domain.usecase.ResolvePlaybackSourceUseCase
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AudioViewModelTest {

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private inline fun <reified T> fake(crossinline answer: (String) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            answer(method.name)
        } as T

    private fun viewModel(streamUrl: String?) = AudioViewModel(
        ResolvePlaybackSourceUseCase(
            downloadsRepository = fake<DownloadsRepository> { null },
            videoRepository = fake<VideoRepository> { streamUrl ?: error("no active server") },
            sessionTokens = object : SessionTokens {
                override val token = MutableStateFlow<String?>(null)
                override val sessionExpired = MutableSharedFlow<Unit>()
                override fun getToken(): String? = null
            },
        ),
        SavedStateHandle(mapOf("path" to "/music/song.mp3")),
    )

    @Test
    fun `a track with no source shows an error`() {
        assertNotNull(viewModel(streamUrl = null).uiState.value.errorMessage)
    }

    @Test
    fun `a playback error is shown until playback recovers`() {
        val vm = viewModel(streamUrl = "https://desktop/song.mp3")
        assertNull(vm.uiState.value.errorMessage)

        vm.onPlaybackError()
        assertNotNull(vm.uiState.value.errorMessage)
        assertEquals(false, vm.uiState.value.isPlaying)

        vm.onPlaybackReady()
        assertNull(vm.uiState.value.errorMessage)
    }
}
