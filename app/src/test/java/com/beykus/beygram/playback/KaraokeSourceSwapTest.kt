package com.beykus.beygram.playback

import com.beykus.beygram.domain.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

class KaraokeSourceSwapTest {
    @Test
    fun nextTrackBeforeMeasurementCompletesDoesNotReceiveThePreviousTracksCopy() {
        val afterMeasurement = PlaybackState(item = track("ym:B"), positionMs = 321L, playing = true)
        val result = applyKaraokeSource("ym:A", "a-karaoke.mp3", afterMeasurement) { _, _, _ ->
            error("Must not replace B with A's instrumental")
        }
        assertEquals(KaraokeSourceSwap.Stale, result)
    }

    @Test
    fun stillOnSameTrackUsesFinalPositionAndKeepsTheUsersPause() {
        val afterMeasurement = PlaybackState(item = track("ym:A"), positionMs = 42_500L, playing = false)
        val result = applyKaraokeSource("ym:A", "a-karaoke.mp3", afterMeasurement) { path, positionMs, play ->
            assertEquals("a-karaoke.mp3", path)
            assertEquals(42_500L, positionMs)
            assertEquals(false, play)
            true
        }
        assertEquals(KaraokeSourceSwap.Applied, result)
    }

    @Test
    fun bufferingDoesNotLosePlayIntentDuringTheSwap() {
        val afterMeasurement = PlaybackState(item = track("ym:A"), positionMs = 11_000L, intentPlaying = true)
        val result = applyKaraokeSource("ym:A", "a-karaoke.mp3", afterMeasurement) { _, positionMs, play ->
            assertEquals(11_000L, positionMs)
            assertEquals(true, play)
            true
        }
        assertEquals(KaraokeSourceSwap.Applied, result)
    }

    private fun track(key: String) = PlaybackItem(
        key = key, kind = MediaKind.Audio, path = "", title = key, durationSeconds = 120,
    )
}
