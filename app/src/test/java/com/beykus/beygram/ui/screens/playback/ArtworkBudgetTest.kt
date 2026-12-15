package com.beykus.beygram.ui.screens.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The measured problem behind #1385 PR 4: a decoded cover weighs up to [MAX_DECODED_COVER_BYTES] (4 MiB), and the peek
 * caches used to be 4 MiB / 8 MiB. The swipe needs three covers (current, next, previous) at once.
 */
class ArtworkBudgetTest {
    private val mib = 1024L * 1024L
    private val cover = MAX_DECODED_COVER_BYTES

    private fun lru(maxBytes: Long, minEntries: Int = ARTWORK_PEEK_MIN_ENTRIES) =
        WeightedLru<Long>(maxBytes, minEntries) { it }

    @Test
    fun theLargestCoverIsFourMebibytes() {
        assertEquals(4 * mib, cover)
    }

    @Test
    fun theOldTrackBudgetKeptOnlyOneLargeCover() {
        // The old behaviour (plain LRU, 4 MiB, no floor): warming the previous track evicts the warmed next track.
        val old = lru(4 * mib, minEntries = 0)
        old.put("current", cover)
        old.put("next", cover)
        old.put("previous", cover)
        assertEquals(1, old.size)
        assertNull(old.get("next"))
    }

    @Test
    fun currentAndBothNeighboursSurviveTheNewBudget() {
        val cache = lru(artworkPeekBudget(256 * mib))
        cache.put("current", cover)
        cache.put("next", cover)
        cache.put("previous", cover)
        assertNotNull(cache.get("current"))
        assertNotNull(cache.get("next"))
        assertNotNull(cache.get("previous"))
    }

    @Test
    fun theFloorHoldsThreeCoversEvenWhenTheyAreHeavierThanTheBudget() {
        val cache = lru(6 * mib)
        cache.put("a", 5 * mib)
        cache.put("b", 5 * mib)
        assertEquals(2, cache.size)
        cache.put("c", 1 * mib)
        assertEquals(3, cache.size)
        cache.put("d", 1 * mib)
        // Over budget with more than three entries: the eldest goes.
        assertNull(cache.get("a"))
        assertTrue(cache.bytes <= 2 * 6 * mib)
    }

    @Test
    fun memoryIsNeverMoreThanTwiceTheBudget() {
        val cache = lru(8 * mib)
        repeat(10) { cache.put("cover-$it", 7 * mib) }
        assertTrue(cache.bytes <= 16 * mib)
        assertNotNull(cache.get("cover-9"))
    }

    @Test
    fun replacingAnEntryDoesNotCountItTwice() {
        val cache = lru(12 * mib)
        cache.put("a", 4 * mib)
        cache.put("a", 2 * mib)
        assertEquals(2 * mib, cache.bytes)
        assertEquals(1, cache.size)
    }

    @Test
    fun aRecentlyReadEntryIsKept() {
        val cache = lru(12 * mib)
        cache.put("a", cover)
        cache.put("b", cover)
        cache.put("c", cover)
        cache.get("a")
        cache.put("d", cover)
        assertNotNull(cache.get("a"))
        assertNull(cache.get("b"))
    }

    @Test
    fun theBudgetFollowsTheHeapWithinBounds() {
        assertEquals(3 * cover, artworkPeekBudget(128 * mib))
        assertEquals(12 * mib, artworkPeekBudget(256 * mib))
        assertEquals(16 * mib, artworkPeekBudget(512 * mib))
        assertEquals(32 * mib, artworkPeekBudget(4096 * mib))
    }
}
