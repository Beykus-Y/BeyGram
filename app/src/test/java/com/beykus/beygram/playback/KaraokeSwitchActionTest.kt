package com.beykus.beygram.playback

import com.beykus.beygram.domain.model.MediaKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class KaraokeSwitchActionTest {
    private val karaoke = File("/cache/music-yandex-karaoke/a.mp3")
    private val stored = mapOf("ym:A" to karaoke)

    @Test
    fun storedCopyIsActiveOnlyWhileTheCurrentRowPlaysIt() {
        val playingKaraoke = PlaybackState(item = track("ym:A", karaoke.absolutePath), positionMs = 42_000L)
        assertSame(karaoke, playingKaraokeFile(playingKaraoke, "ym:A", stored))

        val newQueue = PlaybackState(item = track("ym:A", ""), positionMs = 42_000L)
        assertNull(playingKaraokeFile(newQueue, "ym:A", stored))
    }

    @Test
    fun returningToTheSameTrackInANewQueueStartsTheInstrumentalInsteadOfRebuildingTheOriginalAtAStalePosition() {
        val newQueue = PlaybackState(item = track("ym:A", ""), positionMs = 42_000L)
        assertEquals(
            KaraokeSwitch.Enable,
            karaokeSwitchAction(newQueue, "ym:A", instrumental = true, files = stored, loading = false),
        )
    }

    @Test
    fun repeatedVocalsTapAfterSwitchOffDoesNotStartTheDownloadAgain() {
        val original = PlaybackState(item = track("ym:A", ""), positionMs = 42_000L)
        assertEquals(
            KaraokeSwitch.None,
            karaokeSwitchAction(original, "ym:A", instrumental = false, files = emptyMap(), loading = false),
        )
    }

    @Test
    fun switchOffUsesTheActiveSourceAndIgnoresTheModeAlreadyPlaying() {
        val playing = PlaybackState(item = track("ym:A", karaoke.absolutePath), positionMs = 42_000L)
        assertEquals(
            KaraokeSwitch.None,
            karaokeSwitchAction(playing, "ym:A", instrumental = true, files = stored, loading = false),
        )
        assertEquals(
            KaraokeSwitch.Disable,
            karaokeSwitchAction(playing, "ym:A", instrumental = false, files = stored, loading = false),
        )
    }

    @Test
    fun anotherTapWhileTheRequestIsInFlightChangesNothing() {
        val original = PlaybackState(item = track("ym:A", ""), positionMs = 42_000L)
        assertEquals(
            KaraokeSwitch.None,
            karaokeSwitchAction(original, "ym:A", instrumental = true, files = emptyMap(), loading = true),
        )
    }

    @Test
    fun staleControlForThePreviousTrackCannotChangeTheCurrentRow() {
        val playingB = PlaybackState(item = track("ym:B", ""), positionMs = 7_000L)
        assertEquals(
            KaraokeSwitch.None,
            karaokeSwitchAction(playingB, "ym:A", instrumental = true, files = stored, loading = false),
        )
        assertEquals(
            KaraokeSwitch.None,
            karaokeSwitchAction(playingB, "ym:A", instrumental = false, files = stored, loading = false),
        )
    }

    @Test
    fun pendingGainFromThePreviousRowIsNotAttachedToTheNextOne() {
        val playingB = PlaybackState(item = track("ym:B", karaoke.absolutePath), positionMs = 7_000L)
        assertNull(playingKaraokeFile(playingB, "ym:A", stored))
    }

    private fun track(key: String, path: String) = PlaybackItem(
        key = key,
        kind = MediaKind.Audio,
        path = path,
        title = key,
        durationSeconds = 120,
    )
}
