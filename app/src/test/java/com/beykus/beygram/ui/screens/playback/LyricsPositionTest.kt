package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPositionTest {
    private val item = PlaybackItem("song", MediaKind.Audio, "", "Song", 100)
    private val occurrence = LyricsPlaybackOccurrence(item.key, item.accountId, 2)
    private val playing = PlaybackState(item = item, queueIndex = 2, positionMs = 5_000, playing = true)

    @Test
    fun playbackUsesLiveMedia3PositionAndBGmixUsesTheConfirmedMasterDeck() {
        assertTrue(playing.lyricsSignal(occurrence).sampleMedia3)
        val native = playing.copy(bgMixActive = true, positionMs = 5_146).lyricsSignal(occurrence)
        assertFalse(native.readMedia3)
        assertEquals(5_146L, native.confirmedPositionMs)
        assertTrue(playing.copy(positionMs = 5_151).lyricsSignal(occurrence).sampleMedia3)
    }

    @Test
    fun bufferingAndPauseStopSamplingAndASeekUsesTheNewPosition() {
        val buffering = playing.copy(isBuffering = true).lyricsSignal(occurrence)
        assertFalse(buffering.readMedia3)
        assertEquals(5_000L, buffering.confirmedPositionMs)
        val paused = playing.copy(playing = false, positionMs = 100).lyricsSignal(occurrence)
        assertTrue(paused.readMedia3)
        assertFalse(paused.sampleMedia3)
        assertEquals(100L, paused.confirmedPositionMs)
    }

    @Test
    fun staleTrackAccountOrQueueOccurrenceCannotDriveLyrics() {
        for (mismatched in listOf(
            occurrence.copy(itemKey = "previous"),
            occurrence.copy(accountId = "previous"),
            occurrence.copy(queueIndex = 1),
        )) {
            assertEquals(LyricsPlaybackSignal(-1), playing.lyricsSignal(mismatched))
        }
    }

    @Test
    fun wordHighlightKeepsTheLastStartedCueThroughShortGaps() {
        val words = listOf(
            LyricWord(1_000, 1_400, 0, 4),
            LyricWord(1_800, 2_100, 5, 8),
        )
        assertEquals(-1, activeWordIndex(words, 999))
        assertEquals(0, activeWordIndex(words, 1_000))
        assertEquals(0, activeWordIndex(words, 1_500))
        assertEquals(1, activeWordIndex(words, 1_800))
        assertEquals(1, activeWordIndex(words, 2_500))
        assertEquals(-1, activeWordIndex(emptyList(), 1_000))
    }

    @Test
    fun bgMixSnapshotsAreProjectedForwardAndSnapOnDiscontinuity() {
        val signal = playing.copy(bgMixActive = true, positionMs = 5_000).lyricsSignal(occurrence)
        assertTrue(signal.interpolateNative)
        val base = 1_000_000_000L
        val clock = LyricsSmoothClock()
        assertEquals(5_000L, clock.confirm(5_000, 1f, true, base))
        assertEquals(5_016L, clock.advance(base + 16_000_000L))
        assertEquals(5_050L, clock.confirm(5_030, 1f, true, base + 50_000_000L))
        assertEquals(5_063L, clock.advance(base + 66_000_000L))
        val bounded = clock.advance(base + 186_000_000L)
        assertTrue(bounded in 5_063L..5_150L)
        assertEquals(9_000L, clock.confirm(9_000, 1f, true, base + 200_000_000L))
    }

    @Test
    fun pauseAndBufferFreezeTheProjectedClock() {
        val clock = LyricsSmoothClock()
        val base = 2_000_000_000L
        assertEquals(7_000L, clock.confirm(7_000, 1f, true, base))
        assertEquals(7_032L, clock.advance(base + 32_000_000L))
        assertEquals(7_032L, clock.confirm(7_032, 1f, false, base + 40_000_000L))
        assertEquals(7_032L, clock.advance(base + 500_000_000L))
    }
}
