package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.database.dao.BookmarkDao
import com.tunnelwand.core.database.entity.BookmarkEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookmarksRepositoryAdapterTest {

    @Test
    fun `addBookmark inserts a mapped row and dedupes the same moment`() = runTest {
        val dao = FakeBookmarkDao()
        val repo = BookmarksRepositoryAdapter(dao)

        repo.addBookmark(videoPath = "/library/a.mp4", timestamp = 12_000, label = "Intro")
        repo.addBookmark(videoPath = "/library/a.mp4", timestamp = 12_000, label = "Intro again")

        val all = repo.observeAllBookmarks().first()
        assertEquals(1, all.size) // same (video, timestamp) → replaced, not duplicated
        assertEquals(12_000L, all.first().timestamp)
        assertEquals("/library/a.mp4", all.first().videoPath)
    }

    @Test
    fun `blank label falls back to a default`() = runTest {
        val dao = FakeBookmarkDao()
        val repo = BookmarksRepositoryAdapter(dao)

        repo.addBookmark(videoPath = "/library/a.mp4", timestamp = 1_000, label = "")

        assertEquals("Bookmark", repo.observeAllBookmarks().first().first().label)
    }

    @Test
    fun `deleteBookmark removes by id`() = runTest {
        val dao = FakeBookmarkDao()
        val repo = BookmarksRepositoryAdapter(dao)
        repo.addBookmark(videoPath = "/library/a.mp4", timestamp = 5_000, label = "x")

        val id = repo.observeAllBookmarks().first().first().id
        repo.deleteBookmark(id)

        assertTrue(repo.observeAllBookmarks().first().isEmpty())
    }
}

private class FakeBookmarkDao : BookmarkDao {
    private val rows = MutableStateFlow<List<BookmarkEntity>>(emptyList())

    override fun getAllBookmarks(): Flow<List<BookmarkEntity>> = rows

    override fun getBookmarksForVideo(videoPath: String): Flow<List<BookmarkEntity>> =
        rows.map { list -> list.filter { it.videoPath == videoPath } }

    override suspend fun getBookmarkById(id: String): BookmarkEntity? =
        rows.value.firstOrNull { it.id == id }

    override suspend fun insert(bookmark: BookmarkEntity) {
        rows.update { list -> list.filterNot { it.id == bookmark.id } + bookmark }
    }

    override suspend fun delete(bookmark: BookmarkEntity) {
        rows.update { list -> list.filterNot { it.id == bookmark.id } }
    }

    override suspend fun deleteById(id: String) {
        rows.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun deleteAllForVideo(videoPath: String) {
        rows.update { list -> list.filterNot { it.videoPath == videoPath } }
    }
}
