package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.entity.ServerEntity
import com.tunnelwand.core.model.CropRect
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.CertificatePinStore
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.api.ClipsApi
import com.tunnelwand.core.network.dto.ClipDto
import com.tunnelwand.core.network.dto.CreateClipRequest
import com.tunnelwand.core.network.dto.DeleteClipResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClipsRepositoryAdapterTest {

    private fun repo(api: ClipsApi, activeServer: ServerEntity? = sampleServer()): ClipsRepositoryAdapter {
        return ClipsRepositoryAdapter(
            api = api,
            baseUrlProvider = BaseUrlProvider(CertificatePinStore()),
            serverDao = FakeServerDao(activeServer),
            tokenManager = TokenManager(),
        )
    }

    private fun sampleDto() = ClipDto(
        id = 11,
        videoId = 5,
        videoName = "inception.mp4",
        title = "intro",
        startSecs = 0.0,
        endSecs = 5.0,
        durationSecs = 5.0,
        outputPath = "/tmp/clip.mp4",
        status = "processing",
        createdAt = "2026-05-17T00:00:00Z",
    )

    @Test
    fun `listClips maps Dto fields`() = runTest {
        val api = object : ClipsApi {
            override suspend fun listClips(): List<ClipDto> = listOf(sampleDto())
            override suspend fun createClip(request: CreateClipRequest): ClipDto = sampleDto()
            override suspend fun deleteClip(id: Long): DeleteClipResponse = DeleteClipResponse(true)
        }
        val repo = repo(api)
        val result = repo.listClips()
        assertTrue(result is Result.Success)
        val clip = (result as Result.Success).data.first()
        assertEquals(11L, clip.id)
        assertEquals("inception.mp4", clip.videoName)
        assertEquals(5.0, clip.durationSecs, 0.001)
        assertEquals("processing", clip.status)
    }

    @Test
    fun `createClip forwards arguments and omits crop when null`() = runTest {
        var captured: CreateClipRequest? = null
        val api = object : ClipsApi {
            override suspend fun listClips(): List<ClipDto> = emptyList()
            override suspend fun createClip(request: CreateClipRequest): ClipDto {
                captured = request
                return sampleDto()
            }
            override suspend fun deleteClip(id: Long) = DeleteClipResponse(true)
        }
        val repo = repo(api)
        repo.createClip(videoId = 5, title = "intro", startSecs = 0.0, endSecs = 5.0, crop = null)
        assertNotNull(captured)
        assertEquals(5L, captured!!.videoId)
        assertEquals("intro", captured!!.title)
        assertNull(captured!!.crop)
    }

    @Test
    fun `createClip maps CropRect to CropRectDto`() = runTest {
        var captured: CreateClipRequest? = null
        val api = object : ClipsApi {
            override suspend fun listClips(): List<ClipDto> = emptyList()
            override suspend fun createClip(request: CreateClipRequest): ClipDto {
                captured = request
                return sampleDto()
            }
            override suspend fun deleteClip(id: Long) = DeleteClipResponse(true)
        }
        val repo = repo(api)
        repo.createClip(
            videoId = 5,
            title = "wide",
            startSecs = 0.0,
            endSecs = 5.0,
            crop = CropRect(10, 20, 640, 360),
        )
        val crop = captured!!.crop
        assertNotNull(crop)
        assertEquals(10, crop!!.x)
        assertEquals(20, crop.y)
        assertEquals(640, crop.width)
        assertEquals(360, crop.height)
    }

    @Test
    fun `deleteClip returns deleted flag`() = runTest {
        val api = object : ClipsApi {
            override suspend fun listClips(): List<ClipDto> = emptyList()
            override suspend fun createClip(request: CreateClipRequest): ClipDto = sampleDto()
            override suspend fun deleteClip(id: Long) = DeleteClipResponse(true)
        }
        val repo = repo(api)
        val result = repo.deleteClip(11)
        assertTrue(result is Result.Success)
        assertEquals(true, (result as Result.Success).data)
    }

    @Test
    fun `getClipStreamUrl uses active desktop server`() = runTest {
        val api = object : ClipsApi {
            override suspend fun listClips(): List<ClipDto> = emptyList()
            override suspend fun createClip(request: CreateClipRequest): ClipDto = sampleDto()
            override suspend fun deleteClip(id: Long): DeleteClipResponse = DeleteClipResponse(true)
        }
        val result = repo(api).getClipStreamUrl(11)
        assertTrue(result is Result.Success)
        // https, not http: the desktop serves TLS and the client pins its
        // certificate, so a plaintext stream URL would simply not connect.
        assertEquals("https://192.168.1.8:8080/api/v1/clips/11/stream", (result as Result.Success).data)
    }
}

private fun sampleServer() = ServerEntity(
    id = "server",
    name = "Desktop",
    host = "192.168.1.8",
    port = 8080,
    isPaired = true,
    isActive = true,
    authToken = "token",
)

private class FakeServerDao(private val activeServer: ServerEntity?) : ServerDao {
    override fun getAllServers(): Flow<List<ServerEntity>> = flowOf(activeServer?.let(::listOf) ?: emptyList())
    override suspend fun getServerById(id: String): ServerEntity? = activeServer?.takeIf { it.id == id }
    override fun observeServerById(id: String): Flow<ServerEntity?> = flowOf(activeServer?.takeIf { it.id == id })
    override suspend fun getActiveServer(): ServerEntity? = activeServer
    override fun observeActiveServer(): Flow<ServerEntity?> = flowOf(activeServer)
    override suspend fun countServers(): Int = if (activeServer == null) 0 else 1
    override suspend fun countPairedServers(): Int = if (activeServer?.isPaired == true) 1 else 0
    override suspend fun insertServer(server: ServerEntity) = Unit
    override suspend fun updateServer(server: ServerEntity) = Unit
    override suspend fun deleteServer(server: ServerEntity) = Unit
    override suspend fun deleteServerById(id: String) = Unit
    override suspend fun deactivateAllServers() = Unit
    override suspend fun setActiveServer(id: String, timestamp: Long) = Unit
    override suspend fun updateTokens(id: String, authToken: String, refreshToken: String?) = Unit
    override suspend fun clearAuthAndDeactivate(id: String) = Unit
}
