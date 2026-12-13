package com.beykus.beygram.media.bgbeat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BgBeatCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun cacheFile(root: File, name: String, size: Int, modifiedAt: Long): File =
        File(root, name).apply {
            writeBytes(ByteArray(size))
            check(setLastModified(modifiedAt)) { "Cannot set mtime for $name" }
        }

    @Test
    fun enforceCacheQuotaIsNoOpWhenBytesAreWithinBudget() {
        val cacheDir = tempFolder.newFolder("bgbeat-cache")
        val oldest = cacheFile(cacheDir, "oldest.bgm", 1024, 1_000_000L)
        val middle = cacheFile(cacheDir, "middle.bgm", 1024, 2_000_000L)
        val newest = cacheFile(cacheDir, "newest.bgm", 1024, 3_000_000L)

        BgBeatSettingsStore.enforceCacheQuota(cacheDir, maxBytes = 3072L)

        assertEquals(3072L, BgBeatSettingsStore.getCacheSizeBytes(cacheDir))
        assertTrue(oldest.exists())
        assertTrue(middle.exists())
        assertTrue(newest.exists())
    }

    @Test
    fun enforceCacheQuotaEvictsOldestFilesFirst() {
        val cacheDir = tempFolder.newFolder("bgbeat-cache")
        val oldest = cacheFile(cacheDir, "oldest.bgm", 1024, 1_000_000L)
        val middle = cacheFile(cacheDir, "middle.bgm", 1024, 2_000_000L)
        val newest = cacheFile(cacheDir, "newest.bgm", 1024, 3_000_000L)

        BgBeatSettingsStore.enforceCacheQuota(cacheDir, maxBytes = 2500L)

        assertFalse("oldest should be deleted", oldest.exists())
        assertTrue("middle should exist", middle.exists())
        assertTrue("newest should exist", newest.exists())
        assertEquals(2048L, BgBeatSettingsStore.getCacheSizeBytes(cacheDir))
    }
}
