package com.beykus.beygram.ui.screens.profile

import com.beykus.beygram.domain.model.ProfileAudio
import com.beykus.beygram.playback.PlaybackState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProfileMusicTest {
    private fun track(title: String = "", performer: String = "", fileName: String = "file.mp3") = ProfileAudio(
        fileId = 7,
        title = title,
        performer = performer,
        fileName = fileName,
        durationSeconds = 120,
        mimeType = "audio/mpeg",
        sizeBytes = 10L
    )

    @Test
    fun displayTitleJoinsPerformerAndTitle() {
        assertEquals("Artist — Song", track(title = "Song", performer = "Artist").displayTitle)
    }

    @Test
    fun displayTitleFallsBackToFileNameWithoutTags() {
        assertEquals("file.mp3", track().displayTitle)
    }

    @Test
    fun displayTitleKeepsFileNameWhenOnlyPerformerIsKnown() {
        assertEquals("Artist — file.mp3", track(performer = "Artist").displayTitle)
        assertEquals("file.mp3", track().trackTitle)
    }

    @Test
    fun profileObservesOwnTrackAndPlayPauseButIgnoresPositionAndOtherTracks() = runTest {
        val first = track(title = "first").playbackItem("a", 1L, "")
        val second = track(title = "second").copy(fileId = 8).playbackItem("a", 1L, "")
        val foreignAccount = track().playbackItem("b", 1L, "")
        val foreignOwner = track().playbackItem("a", 2L, "")
        val firstPlaying = PlaybackState(item = first, playing = true, positionMs = 400L)
        val firstPaused = firstPlaying.copy(playing = false, positionMs = 2_000L)
        val updates = flowOf(
            PlaybackState(item = foreignOwner, playing = true),
            PlaybackState(item = foreignOwner, playing = true, positionMs = 260L),
            PlaybackState(item = foreignAccount, playing = false, positionMs = 360L),
            firstPlaying,
            firstPlaying.copy(positionMs = 1_000L),
            firstPaused,
            firstPaused.copy(positionMs = 2_100L),
            PlaybackState(item = second, playing = false),
            PlaybackState(item = foreignAccount, playing = true),
        )

        assertEquals(
            listOf(
                ProfileMusicPlayback(null, false),
                ProfileMusicPlayback(first.key, true),
                ProfileMusicPlayback(first.key, false),
                ProfileMusicPlayback(second.key, false),
                ProfileMusicPlayback(null, false),
            ),
            profileMusicPlaybackView(updates, setOf(first.key, second.key)).toList(),
        )
    }

    @Test
    fun playbackKeyIsScopedByAccountAndOwner() {
        assertEquals("profile|a|1|7", profileAudioPlaybackKey("a", 1L, 7))
        assertNotEquals(profileAudioPlaybackKey("a", 1L, 7), profileAudioPlaybackKey("b", 1L, 7))
        assertNotEquals(profileAudioPlaybackKey("a", 1L, 7), profileAudioPlaybackKey("a", 2L, 7))
    }
}
