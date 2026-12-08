package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LyricsDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun document(text: String) = LyricsDocument(
        syncMode = LyricsSyncMode.Plain,
        lines = listOf(RichLyricLine(startMs = 0L, text = text)),
        plainText = text,
        attribution = LyricsAttribution(LyricsSourceId.LrcLib, "LRCLIB"),
    )

    private fun cacheKey(track: String) =
        "account-1|$track|v${LyricsDocument.CURRENT_FORMAT_VERSION}"

    private fun entryFiles(directory: File): List<File> =
        directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }

    private fun fill(
        directory: File,
        entries: List<Pair<String, Pair<String, Long>>>,
    ): List<File> {
        val cache = LyricsDiskCache(directory, maxTotalBytes = Long.MAX_VALUE)
        for ((track, value) in entries) {
            val (text, nowMs) = value
            cache.put(cacheKey(track), document(text), ttlMs = 60_000L, nowMs = nowMs)
        }
        val files = entryFiles(directory)
        assertEquals(
            entries.map { it.second.second }.sorted(),
            files.map { it.lastModified() }.sorted(),
        )
        return files
    }

    @Test
    fun belowBudgetPutListsOnceWithoutSortingOrTouchingExistingEntries() {
        val directory = tempFolder.newFolder("lyrics-below-budget")
        val existing = fill(
            directory,
            listOf(
                "first" to ("A".repeat(200) to 1_000L),
                "second" to ("B".repeat(200) to 2_000L),
            ),
        )
        val before = existing.associate { file ->
            file.name to (file.readBytes().toList() to file.lastModified())
        }

        val trackingDirectory = TrackingDirectory(directory)
        val cache = LyricsDiskCache(trackingDirectory, maxTotalBytes = 1_000_000L)
        val newKey = cacheKey("third")
        cache.put(newKey, document("C".repeat(200)), ttlMs = 60_000L, nowMs = 3_000L)

        assertEquals("one budget pass per write", 1, trackingDirectory.listFilesCalls)
        assertEquals("no mtime sort keys below the budget", 0, trackingDirectory.lastModifiedReads)
        assertEquals(
            before,
            existing.associate { file ->
                file.name to (file.readBytes().toList() to file.lastModified())
            },
        )
        assertTrue(entryFiles(directory).sumOf { it.length() } <= 1_000_000L)
        assertNotNull(cache.get(newKey, 3_000L))
        assertNull("the stored TTL is unchanged", cache.get(newKey, 3_000L + 60_000L))
    }

    @Test
    fun aboveBudgetPutKeepsByteBudgetAndEvictsOldestFirst() {
        val directory = tempFolder.newFolder("lyrics-above-budget")
        val entries = fill(
            directory,
            listOf(
                "first" to ("A".repeat(100) to 1_000L),
                "second" to ("B".repeat(1_000) to 2_000L),
                "third" to ("C".repeat(1_000) to 3_000L),
                "fourth" to ("D".repeat(1_000) to 4_000L),
            ),
        ).sortedBy { it.lastModified() }
        assertEquals(4, entries.size)
        val (oldest, secondOldest, third, newest) = entries
        val budget = entries.sumOf { it.length() } - oldest.length() - secondOldest.length()

        val trackingDirectory = TrackingDirectory(directory)
        val cache = LyricsDiskCache(trackingDirectory, maxTotalBytes = budget)
        val newestKey = cacheKey("fourth")
        cache.put(newestKey, document("D".repeat(1_000)), ttlMs = 60_000L, nowMs = 4_000L)

        assertEquals("the trim reuses one directory listing", 1, trackingDirectory.listFilesCalls)
        assertTrue("eviction needs the mtime order", trackingDirectory.lastModifiedReads > 0)
        assertEquals(listOf(oldest.name, secondOldest.name), trackingDirectory.deletedNames)
        assertFalse(oldest.exists())
        assertFalse(secondOldest.exists())
        assertTrue(third.isFile)
        assertTrue(newest.isFile)
        assertEquals(budget, entryFiles(directory).sumOf { it.length() })
        assertNotNull(cache.get(newestKey, 4_000L))
    }

    @Test
    fun failedDeleteRemainsCountedAndEvictionContinuesWithNextOldest() {
        val directory = tempFolder.newFolder("lyrics-failed-delete")
        val entries = fill(
            directory,
            listOf(
                "first" to ("A".repeat(100) to 1_000L),
                "second" to ("B".repeat(1_000) to 2_000L),
                "third" to ("C".repeat(1_000) to 3_000L),
                "fourth" to ("D".repeat(1_000) to 4_000L),
            ),
        ).sortedBy { it.lastModified() }
        val (oldest, secondOldest, third, newest) = entries
        val budget = entries.sumOf { it.length() } - oldest.length()

        val trackingDirectory = TrackingDirectory(directory, undeletable = setOf(oldest.name))
        val cache = LyricsDiskCache(trackingDirectory, maxTotalBytes = budget)
        cache.put(cacheKey("fourth"), document("D".repeat(1_000)), ttlMs = 60_000L, nowMs = 4_000L)

        assertEquals(
            "the failed oldest delete must not be subtracted from the budget",
            listOf(oldest.name, secondOldest.name),
            trackingDirectory.deleteAttempts,
        )
        assertTrue("the undeletable file remains", oldest.isFile)
        assertFalse(secondOldest.exists())
        assertTrue(third.isFile)
        assertTrue(newest.isFile)
        assertTrue(entryFiles(directory).sumOf { it.length() } <= budget)
        assertNull(cache.get(cacheKey("second"), 4_000L))
    }

    /**
     * Wraps the real cache directory only for observation. Production still writes to the same paths;
     * the wrappers let the fixture count listings, mtime sort keys and delete attempts without seams.
     */
    private class TrackingDirectory(
        delegate: File,
        private val undeletable: Set<String> = emptySet(),
    ) : File(delegate.path) {
        var listFilesCalls = 0
            private set
        var lastModifiedReads = 0
            private set
        val deleteAttempts = mutableListOf<String>()
        val deletedNames = mutableListOf<String>()

        override fun listFiles(): Array<File>? {
            listFilesCalls += 1
            return super.listFiles()?.map { TrackingFile(it, this) }?.toTypedArray()
        }

        fun recordLastModifiedRead() {
            lastModifiedReads += 1
        }

        fun recordDeleteAttempt(name: String) {
            deleteAttempts += name
        }

        fun recordDeleted(name: String) {
            deletedNames += name
        }

        fun canDelete(name: String): Boolean = name !in undeletable
    }

    private class TrackingFile(
        private val delegate: File,
        private val directory: TrackingDirectory,
    ) : File(delegate.path) {
        override fun isFile(): Boolean = delegate.isFile

        override fun length(): Long = delegate.length()

        override fun lastModified(): Long {
            directory.recordLastModifiedRead()
            return delegate.lastModified()
        }

        override fun delete(): Boolean {
            directory.recordDeleteAttempt(name)
            if (!directory.canDelete(name)) return false
            val deleted = delegate.delete()
            if (deleted) directory.recordDeleted(name)
            return deleted
        }
    }
}
