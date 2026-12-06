package com.beykus.beygram.data.music.provider

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test fun contentNameIsStableForSameBytesAndChangesForReplacementBytes() {
        val urlKey = "a".repeat(40)
        val bytes = "same cover bytes".toByteArray()
        val replacement = "new cover bytes".toByteArray()
        assertEquals(bytes.size, replacement.size)

        val name = ProviderCovers.contentFileName(urlKey, bytes)
        assertEquals(name, ProviderCovers.contentFileName(urlKey, bytes.copyOf()))
        assertNotEquals(name, ProviderCovers.contentFileName(urlKey, replacement))

        val directory = File(temporaryFolder.root, "provider-covers").apply { mkdirs() }
        val file = File(directory, name).apply { writeBytes(bytes) }
        assertEquals(name, ProviderCovers.artworkCacheIdentity(file))
        assertNull("the legacy URL-only name is not a content identity", ProviderCovers.artworkCacheIdentity(File(directory, urlKey)))
        assertNotNull(ProviderCovers.artworkCacheIdentity(File(directory, name)))
    }

    private fun cacheFile(directory: File, urlKey: String, value: String): File {
        val bytes = value.toByteArray()
        return File(directory, ProviderCovers.contentFileName(urlKey, bytes)).apply { writeBytes(bytes) }
    }
}
