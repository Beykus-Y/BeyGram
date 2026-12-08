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

    @Test fun trimLeavesFreshCoversBelowBudgetUntouched() {
        val directory = temporaryFolder.root
        val first = cacheFile(directory, "1".repeat(40), "fresh-one")
        val second = cacheFile(directory, "2".repeat(40), "fresh-two")
        assertTrue(first.setLastModified(1_000L))
        assertTrue(second.setLastModified(2_000L))
        val firstBytes = first.readBytes()
        val secondBytes = second.readBytes()

        ProviderCovers.trim(directory, maxBytes = 18L)

        assertTrue(first.exists())
        assertTrue(second.exists())
        assertEquals(1_000L, first.lastModified())
        assertEquals(2_000L, second.lastModified())
        assertEquals(firstBytes.toList(), first.readBytes().toList())
        assertEquals(secondBytes.toList(), second.readBytes().toList())
        assertEquals(18L, directory.listFiles()?.filter { it.isFile }?.sumOf { it.length() })
    }

    @Test fun removeSupersededKeepsUndeletedRegularFileInBudgetSnapshot() {
        val directory = temporaryFolder.root
        val urlKey = "a".repeat(40)
        val keep = cacheFile(directory, urlKey, "keep")
        val undeleted = cacheFile(directory, urlKey, "undeleted")
        val vanished = cacheFile(directory, urlKey, "vanished")
        val deleted = cacheFile(directory, urlKey, "deleted")

        val remaining = ProviderCovers.removeSuperseded(directory, urlKey, keep) { file ->
            when (file.name) {
                undeleted.name -> false
                vanished.name -> {
                    file.delete()
                    false
                }
                else -> file.delete()
            }
        }

        assertEquals(setOf(keep.name, undeleted.name), remaining.map { it.name }.toSet())
        assertTrue(undeleted.isFile)
        assertFalse(vanished.exists())
        assertFalse(deleted.exists())
    }

    @Test fun contentNameIsStableForSameBytesAndChangesForReplacementBytes() {
        val urlKey = "a".repeat(40)
        val bytes = "old cover bytes".toByteArray()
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
