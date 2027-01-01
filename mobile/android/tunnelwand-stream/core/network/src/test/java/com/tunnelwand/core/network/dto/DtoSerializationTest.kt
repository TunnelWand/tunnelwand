package com.tunnelwand.core.network.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Round-trip coverage for the DTOs migrated off Gson (`@SerializedName`) onto
 * kotlinx.serialization (`@SerialName`). The desktop backend's snake_case
 * field names must decode correctly, and the two legacy `thumbnail_path`
 * response shapes (superseded by `thumbnail_url`) must still be readable via
 * `@JsonNames`, exactly as Gson's `alternate` used to provide.
 */
@OptIn(ExperimentalSerializationApi::class)
class DtoSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Test
    fun `VideoDto decodes snake_case fields and round-trips`() {
        val body = """
            {"id":"1","path":"/a/b.mp4","name":"b.mp4","duration":120,
             "resolution":"1080p","codec":"h264","size":42,
             "mime_type":"video/mp4","media_type":"video",
             "thumbnail_url":"http://x/thumb.jpg","duration_secs":120.5,
             "modified_at":"2024-01-01"}
        """.trimIndent()
        val dto = json.decodeFromString<VideoDto>(body)
        assertEquals("/a/b.mp4", dto.path)
        assertEquals("http://x/thumb.jpg", dto.thumbnailUrl)
        assertEquals(120.5, dto.durationSecs)

        val reEncoded = json.decodeFromString<VideoDto>(json.encodeToString(dto))
        assertEquals(dto, reEncoded)
    }

    // The body the desktop's `videos_list_...` router test asserts for
    // `GET /api/v1/videos`; keep the two in step.
    @Test
    fun `VideoListResponse decodes the desktop library list`() {
        val body = """
            {"videos":[{"id":"/m/movie.mp4","path":"/m/movie.mp4","name":"movie.mp4",
             "size":5,"mime_type":"video/mp4","media_type":"video","duration_secs":12.5,
             "thumbnail_path":null,"modified_at":"2026-01-02 03:04"}]}
        """.trimIndent()
        val video = json.decodeFromString<VideoListResponse>(body).videos.single()
        assertEquals("/m/movie.mp4", video.path)
        assertEquals(5L, video.size)
        assertEquals(12.5, video.durationSecs)
        assertEquals("2026-01-02 03:04", video.modifiedAt)
        assertNull(video.thumbnailUrl)
    }

    @Test
    fun `VideoDto falls back to legacy thumbnail_path via JsonNames`() {
        val body = """{"id":"1","path":"/a.mp4","name":"a.mp4","thumbnail_path":"http://x/legacy.jpg"}"""
        val dto = json.decodeFromString<VideoDto>(body)
        assertEquals("http://x/legacy.jpg", dto.thumbnailUrl)
    }

    @Test
    fun `VideoDto thumbnail_url takes precedence when both are absent gracefully null`() {
        val body = """{"id":"1","path":"/a.mp4","name":"a.mp4"}"""
        val dto = json.decodeFromString<VideoDto>(body)
        assertNull(dto.thumbnailUrl)
    }

    @Test
    fun `HistoryEntryDto falls back to legacy thumbnail_path via JsonNames`() {
        val body = """{"thumbnail_path":"http://x/legacy.jpg"}"""
        val dto = json.decodeFromString<HistoryEntryDto>(body)
        assertEquals("http://x/legacy.jpg", dto.thumbnailUrl)
    }

    @Test
    fun `FavoriteDto falls back to legacy thumbnail_path via JsonNames`() {
        val body = """{"thumbnail_path":"http://x/legacy.jpg"}"""
        val dto = json.decodeFromString<FavoriteDto>(body)
        assertEquals("http://x/legacy.jpg", dto.thumbnailUrl)
    }

    @Test
    fun `BrowseResponse falls back to legacy items key via JsonNames`() {
        val body = """{"path":"/","items":[{"name":"f","path":"/f","is_dir":false,"size":1,"modified":0,"extension":"","mime_type":""}]}"""
        val dto = json.decodeFromString<BrowseResponse>(body)
        assertEquals(1, dto.entries.size)
        assertEquals("f", dto.entries[0].name)
    }

    @Test
    fun `BrowseResponse decodes primary entries key`() {
        val body = """{"path":"/","entries":[]}"""
        val dto = json.decodeFromString<BrowseResponse>(body)
        assertEquals(0, dto.entries.size)
    }

    @Test
    fun `PairResponse decodes snake_case token fields`() {
        val body = """{"device_id":"d1","token":"t","expires_in":3600,"refresh_token":"r"}"""
        val dto = json.decodeFromString<PairResponse>(body)
        assertEquals("d1", dto.deviceId)
        assertEquals("t", dto.token)
        assertEquals(3600L, dto.expiresIn)
        assertEquals("r", dto.refreshToken)
    }

    @Test
    fun `ApiResponse decodes with a nested serializable data payload`() {
        val body = """{"status":"ok","message":"done","data":{"is_favorited":true}}"""
        val dto = json.decodeFromString<ApiResponse<FavoriteStatusResponse>>(body)
        assertEquals("ok", dto.status)
        assertEquals(true, dto.data?.isFavorited)
    }

    @Test
    fun `SyncPlaySessionDto round-trips through encode and decode`() {
        val original = SyncPlaySessionDto(
            id = "s1",
            name = "Movie night",
            inviteCode = "ABC123",
            videoId = "7",
            videoPath = "/v.mp4",
            videoName = "v.mp4",
            hostName = "host",
            participants = emptyList(),
            state = "playing",
            position = 12L,
            hostOnlyControl = true,
            maxParticipants = 4,
            isFull = false,
            createdAt = "2024-01-01",
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<SyncPlaySessionDto>(encoded)
        assertEquals(original, decoded)
    }

    // The server records a request without a platform as a desktop session.
    @Test
    fun `account requests send the platform`() {
        val login = json.encodeToString(LoginRequest(email = "a@example.com", password = "p"))
        val signup = json.encodeToString(
            SignupRequest(email = "a@example.com", username = "a", password = "p"),
        )
        val nonce = json.encodeToString(GoogleNonceRequest())
        val google = json.encodeToString(GoogleAuthRequest(idToken = "t", nonce = "n"))
        listOf(login, signup, nonce, google).forEach { body ->
            assertEquals(
                JsonPrimitive("android"),
                json.parseToJsonElement(body).jsonObject["platform"],
            )
        }
    }

    // The field names `web/backend` reads and writes for Google sign-in.
    @Test
    fun `Google sign-in matches the server's fields`() {
        val request = json.parseToJsonElement(
            json.encodeToString(GoogleAuthRequest(idToken = "t", nonce = "n")),
        ).jsonObject
        assertEquals(JsonPrimitive("t"), request["id_token"])
        assertEquals(JsonPrimitive("n"), request["nonce"])

        val body = """
            {"status":"success","message":"ok",
             "data":{"nonce":"n1","client_id":"c1","expires_in":600}}
        """.trimIndent()
        val challenge = json.decodeFromString<ApiResponse<GoogleChallengeData>>(body).data
        assertEquals(GoogleChallengeData(nonce = "n1", clientId = "c1"), challenge)
    }

    @Test
    fun `a sign-in notice decodes and is optional`() {
        val data = """{"token":"t","refresh_token":"r","notice":"replaced"}"""
        assertEquals("replaced", json.decodeFromString<AccountAuthData>(data).notice)
        assertNull(json.decodeFromString<AccountAuthData>("""{"token":"t"}""").notice)
    }

    // `POST /auth/forgot-password` answers without a `data` field.
    @Test
    fun `an answer without data decodes`() {
        val body = """{"status":"success","message":"sent","timestamp":"2026-01-01T00:00:00Z"}"""
        val response = json.decodeFromString<ApiResponse<Unit>>(body)
        assertEquals("sent", response.message)
        assertNull(response.data)
    }
}
