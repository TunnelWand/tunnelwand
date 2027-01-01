package com.tunnelwand.core.data.download

import com.tunnelwand.core.database.entity.DownloadEntity
import com.tunnelwand.core.model.LocalDownload
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadEntityMappingTest {

    @Test
    fun `toLocalDownload maps every field`() {
        val entity = DownloadEntity(
            id = "/library/movie.mp4",
            videoPath = "/library/movie.mp4",
            fileName = "movie.mp4",
            progress = 0.5f,
            status = LocalDownload.STATUS_DOWNLOADING,
            totalSize = 1024,
            downloadedSize = 512,
            localPath = "/data/downloads/movie.mp4",
        )

        val model = entity.toLocalDownload()

        assertEquals("/library/movie.mp4", model.id)
        assertEquals("/library/movie.mp4", model.videoPath)
        assertEquals("movie.mp4", model.fileName)
        assertEquals(0.5f, model.progress, 0.0001f)
        assertEquals(LocalDownload.STATUS_DOWNLOADING, model.status)
        assertEquals(1024L, model.totalBytes)
        assertEquals(512L, model.downloadedBytes)
        assertEquals("/data/downloads/movie.mp4", model.localPath)
    }
}
