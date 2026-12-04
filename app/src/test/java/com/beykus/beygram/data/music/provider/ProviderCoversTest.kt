package com.beykus.beygram.data.music.provider

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProviderCoversTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun trimKeepsRecentContentAndStaysWithinByteBudget() {
        val directory = temporaryFolder.root
        val old = cacheFile(directory, "1".repeat(40), "old")
        val middle = cacheFile(directory, "2".repeat(40), "middle")
        val newest = cacheFile(directory, "3".repeat(40), "newest")
        assertTrue(old.setLastModified(1_000L))
        assertTrue(middle.setLastModified(2_000L))
        assertTrue(newest.setLastModified(3_000L))

        ProviderCovers.trim(directory, maxBytes = 12L)

        assertFalse(old.exists())
        assertTrue(middle.exists())
        assertTrue(newest.exists())
        assertEquals(12L, directory.listFiles()?.filter { it.isFile }?.sumOf { it.length() })
    }

    private fun cacheFile(directory: File, urlKey: String, value: String): File {
        val bytes = value.toByteArray()
        return File(directory, ProviderCovers.contentFileName(urlKey, bytes)).apply { writeBytes(bytes) }
    }
}
