package com.example

import com.example.model.MediaFileInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaFileInfoTest {

    @Test
    fun formatBytes_usesReadableUnits() {
        assertEquals("Unknown", MediaFileInfo.formatBytes(-1L))
        assertEquals("512 B", MediaFileInfo.formatBytes(512L))
        assertEquals("1.0 KB", MediaFileInfo.formatBytes(1024L))
        assertEquals("1.5 MB", MediaFileInfo.formatBytes(1_572_864L))
        assertEquals("2.0 GB", MediaFileInfo.formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun qualityLabel_usesShorterSide_soPortraitVideoIsStillCorrect() {
        assertEquals("1080p", MediaFileInfo(width = 1920, height = 1080).qualityLabel)
        assertEquals("1080p", MediaFileInfo(width = 1080, height = 1920).qualityLabel)
        assertEquals("4K", MediaFileInfo(width = 3840, height = 2160).qualityLabel)
        assertEquals("720p", MediaFileInfo(width = 1280, height = 720).qualityLabel)
        assertNull(MediaFileInfo(width = 0, height = 0).qualityLabel)
    }

    @Test
    fun formatDuration_handlesHours() {
        assertEquals("3:05", MediaFileInfo.formatDuration(185_000L))
        assertEquals("1:02:03", MediaFileInfo.formatDuration(3_723_000L))
    }

    @Test
    fun detailRows_omitsUnknownPixelsAndDuration() {
        val labels = MediaFileInfo(sizeBytes = 100L).detailRows().map { it.first }
        assertEquals(listOf("Size"), labels)
    }
}
