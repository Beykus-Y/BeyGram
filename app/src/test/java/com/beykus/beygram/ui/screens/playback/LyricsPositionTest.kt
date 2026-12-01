package com.beykus.beygram.ui.screens.playback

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
}
