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
    @get:Rule val tempFolder = TemporaryFolder()

    @Test
    fun belowBudgetPutListsOnceWithoutSortingOrTouchingExistingEntries() {
        val directory = tempFolder.newFolder()
        val existing = seed(directory, "A".repeat(200), "B".repeat(200))
        val before = existing.associate { it.file.name to (it.file.readBytes().toList() to it.file.lastModified()) }
        val observing = TrackingDirectory(directory, existing)
        val cache = LyricsDiskCache(observing)
        val key = cacheKey(2)
        val now = FixtureStartMs + 2_000L

        cache.put(key, document("C".repeat(200)), ttlMs = TtlMs, nowMs = now)

        assertEquals("one budget pass per write", 1, observing.listFilesCalls)
        assertEquals("no mtime sort keys below the budget", 0, observing.lastModifiedReads)
        assertEquals(emptyList<String>(), observing.deleteAttempts)
        assertEquals(before, existing.associate { it.file.name to (it.file.readBytes().toList() to it.file.lastModified()) })
        assertTrue(entryBytes(directory) < LyricsDiskCache.MAX_TOTAL_BYTES)
        assertNotNull(cache.get(key, now + TtlMs - 1L))
        assertNull("expiry is from stored time, not the last read", cache.get(key, now + TtlMs))
    }

    @Test
    fun exactBudgetDoesNotSortOrEvict() {
        val directory = tempFolder.newFolder()
        val entries = seed(directory, "A".repeat(100), "B".repeat(200), "C".repeat(300))
        val budget = entries.sumOf { it.size }
        val observing = TrackingDirectory(directory, entries)

        entries.last().rewriteWith(LyricsDiskCache(observing, maxTotalBytes = budget))

        assertEquals("one budget pass at the exact limit", 1, observing.listFilesCalls)
        assertEquals("the boundary is inclusive", 0, observing.lastModifiedReads)
        assertEquals(emptyList<String>(), observing.deleteAttempts)
        assertEquals(budget, entryBytes(directory))
    }

    @Test
    fun aboveBudgetPutKeepsExactByteBudgetAndEvictsOldestFirst() {
        val directory = tempFolder.newFolder()
        val entries = seed(directory, "A".repeat(100), "B".repeat(200), "C".repeat(300), "D".repeat(400))
        val (oldest, secondOldest, third, newest) = entries
        val budget = third.size + newest.size
        val observing = TrackingDirectory(directory, entries)
        val cache = LyricsDiskCache(observing, maxTotalBytes = budget)

        newest.rewriteWith(cache)

        assertEquals("the trim reuses one directory listing", 1, observing.listFilesCalls)
        assertTrue("eviction uses the mtime order", observing.lastModifiedReads > 0)
        assertEquals(listOf(oldest.file.name, secondOldest.file.name), observing.deleteAttempts)
        assertFalse(oldest.file.exists())
        assertFalse(secondOldest.file.exists())
        assertTrue(third.file.isFile)
        assertTrue(newest.file.isFile)
        assertEquals(budget, entryBytes(directory))
        assertNotNull(cache.get(newest.key, newest.stamp))
    }

    @Test
    fun failedDeleteRemainsCountedAndEvictionContinuesWithNextOldest() {
        val directory = tempFolder.newFolder()
        val entries = seed(directory, "A".repeat(100), "B".repeat(200), "C".repeat(300), "D".repeat(400))
        val (oldest, secondOldest, third, newest) = entries
        val priorBytes = entries.sumOf { it.size }
        val budget = priorBytes - oldest.size
        val observing = TrackingDirectory(directory, entries, undeletable = setOf(oldest.file.name))
        val cache = LyricsDiskCache(observing, maxTotalBytes = budget)

        newest.rewriteWith(cache)

        assertEquals(1, observing.listFilesCalls)
        assertEquals(
            "the failed oldest delete must not be subtracted from the budget",
            listOf(oldest.file.name, secondOldest.file.name),
            observing.deleteAttempts,
        )
        assertTrue("the undeletable file remains", oldest.file.isFile)
        assertFalse(secondOldest.file.exists())
        assertTrue(third.file.isFile)
        assertTrue(newest.file.isFile)
        val retained = entryBytes(directory)
        assertEquals(priorBytes - secondOldest.size, retained)
        assertTrue(retained <= budget)
        assertNull(cache.get(secondOldest.key, newest.stamp))
    }

    private fun seed(directory: File, vararg lyrics: String): List<Seed> {
        val cache = LyricsDiskCache(directory)
        return lyrics.mapIndexed { index, text ->
            val names = entryFiles(directory).mapTo(mutableSetOf()) { it.name }
            val key = cacheKey(index)
            val stamp = FixtureStartMs + index * 1_000L
            val doc = document(text)
            cache.put(key, doc, ttlMs = TtlMs, nowMs = stamp)
            val newEntry = entryFiles(directory).single { it.name !in names }
            Seed(key, doc, stamp, newEntry, newEntry.length())
        }
    }

    private fun document(text: String) = LyricsDocument(
        syncMode = LyricsSyncMode.Plain,
        lines = listOf(RichLyricLine(startMs = 0L, text = text)),
        plainText = text,
        attribution = LyricsAttribution(LyricsSourceId.LrcLib, "LRCLIB"),
    )

    private fun cacheKey(index: Int) = "fixture-account|track-$index|v${LyricsDocument.CURRENT_FORMAT_VERSION}"
    private fun entryFiles(directory: File) = directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }
    private fun entryBytes(directory: File) = entryFiles(directory).sumOf { it.length() }

    private data class Seed(
        val key: String, val doc: LyricsDocument, val stamp: Long, val file: File, val size: Long,
    ) {
        fun rewriteWith(cache: LyricsDiskCache) = cache.put(key, doc, ttlMs = TtlMs, nowMs = stamp)
    }

    /**
     * Eviction sees the actual paths, lengths, and delete outcomes, with deterministic mtime
     * ordering. Returning entries newest-first ensures the test cannot pass because the
     * filesystem happens to return oldest-first. No sleeps, wall-clock ordering, or chmod.
     */
    private class TrackingDirectory(
        delegate: File,
        seeds: List<Seed>,
        private val undeletable: Set<String> = emptySet(),
    ) : File(delegate.path) {
        private val stampByName = seeds.associate { it.file.name to it.stamp }
        var listFilesCalls = 0
            private set
        var lastModifiedReads = 0
            private set
        val deleteAttempts = mutableListOf<String>()

        override fun listFiles(): Array<File>? {
            listFilesCalls += 1
            return super.listFiles()?.sortedByDescending { stampByName[it.name] ?: Long.MAX_VALUE }
                ?.map { TrackingFile(it, this) }?.toTypedArray()
        }

        fun recordedStamp(file: File): Long {
            lastModifiedReads += 1
            return checkNotNull(stampByName[file.name]) { "unexpected mtime read for a newly written entry" }
        }

        fun delete(file: File): Boolean {
            deleteAttempts += file.name
            return file.name !in undeletable && file.delete()
        }
    }

    private class TrackingFile(
        private val delegate: File,
        private val directory: TrackingDirectory,
    ) : File(delegate.path) {
        override fun isFile(): Boolean = delegate.isFile
        override fun length(): Long = delegate.length()
        override fun lastModified(): Long = directory.recordedStamp(delegate)
        override fun delete(): Boolean = directory.delete(delegate)
    }

    private companion object {
        const val FixtureStartMs = 1_700_000_000_000L
        const val TtlMs = 60_000L
    }
}
