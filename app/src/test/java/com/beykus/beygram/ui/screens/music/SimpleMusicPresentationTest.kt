package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.playback.PlaybackState
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class SimpleMusicPresentationTest {
    @Test fun stalePauseOrResumeCannotRestartPreviousTrack() {
        val tap = SimplePlayIntent()
        val before = tap.begin()
        assertNull(tap.accept(SimpleTrackAction.Playing, null))
        assertNull(tap.accept(SimpleTrackAction.Continue, null))
        assertTrue(tap.isCurrent(before))
    }

    @Test fun acceptedPauseOrResumeCancelsAnotherTracksPendingResolve() {
        for (action in listOf(SimpleTrackAction.Playing, SimpleTrackAction.Continue)) {
            val tap = SimplePlayIntent()
            val old = tap.begin()
            val pending = Job()
            tap.pending = pending
            val accepted = requireNotNull(tap.accept(action, action))
            assertEquals(SimpleTransportControl.Toggle, accepted.control)
            assertFalse(tap.isCurrent(old))
            assertTrue(tap.isCurrent(accepted.generation))
            assertTrue(pending.isCancelled)
        }
    }

    @Test fun expiredOwnerCannotCancelAnotherRecordingsPendingResolve() {
        val tap = SimplePlayIntent()
        val good = requireNotNull(tap.accept(SimpleTrackAction.Play, null))
        val resolveForGood = Job()
        tap.pending = resolveForGood
        assertNull(tap.accept(SimpleTrackAction.Play, null, liveOwner = false))
        assertTrue(tap.isCurrent(good.generation))
        assertTrue(resolveForGood.isActive)
    }

    @Test fun explicitPlayOfCurrentLoadingOrPlayingTrackIsIdempotent() {
        val tap = SimplePlayIntent()
        assertNull(tap.accept(SimpleTrackAction.Play, SimpleTrackAction.Playing))
        assertNull(tap.accept(SimpleTrackAction.Play, SimpleTrackAction.Loading))
        assertEquals(SimpleTransportControl.Resolve, tap.accept(SimpleTrackAction.Play, null)?.control)
    }

    @Test fun mutedPlayerUpdatesByExactOwnerAndNeverShowsPrivateOrForeignArtwork() {
        val origin = PlaybackOrigin(19, 12, "one")
        val item = PlaybackItem("exact", MediaKind.Audio, "/audio", "Title", 90, origin, artworkPath = "/cover")
        val record = SimpleRecording.Telegram(PlaylistTrack("1", "Title", "Artist", "", 90, origin, 0))
        val state = PlaybackState(item = item, playing = true, started = true).simpleMusicPlayback()
        assertEquals(SimpleTrackAction.Playing, state.action)
        assertEquals(SimpleLocalCover("/cover", "/audio"), state.cover(record))
        assertNull(state.copy(item = item.copy(secret = true)).cover(record))
        assertNull(state.copy(item = item.copy(accountId = "two")).cover(record))
        assertNull(state.copy(item = item.copy(origin = origin.copy(chatId = 29))).cover(record))
        assertNull(state.copy(item = item.copy(origin = origin.copy(messageId = 14))).cover(record))
        assertEquals(SimpleTrackAction.Loading, PlaybackState(item, waitingForNetwork = true).simpleMusicPlayback().action)
        assertEquals(SimpleTrackAction.Retry, PlaybackState(item, failed = true).simpleMusicPlayback().action)
    }
}
