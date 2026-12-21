package com.beykus.beygram.ui.screens.profile

import com.beykus.beygram.domain.model.ProfileAudio
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.ui.motion.MotionCategory
import com.beykus.beygram.ui.motion.MotionPreset
import com.beykus.beygram.ui.motion.MotionSettings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatProfileCoverMotionTest {
    private fun allowed(
        sdk: Int = 34, hardware: Boolean = true, permitted: Boolean = true,
        focused: Boolean = true, saver: Boolean = false, reduce: Boolean = false,
        motion: MotionSettings = MotionSettings(), exactTrackPlaying: Boolean = true,
    ) = profileCoverMotionAllowed(sdk, hardware, permitted, focused, saver, reduce, motion, exactTrackPlaying)

    @Test
    fun glowRequiresHardwareApi33AndAnExplicitUncoveredHost() {
        assertTrue(allowed())
        assertFalse(allowed(sdk = 32))
        assertFalse(allowed(hardware = false))
        assertFalse(allowed(permitted = false))
        assertFalse(allowed(focused = false))
        assertFalse(allowed(exactTrackPlaying = false))
    }

    @Test
    fun reusesUserMotionAndPowerPolicy() {
        assertFalse(allowed(saver = true))
        assertFalse(allowed(reduce = true))
        assertFalse(allowed(motion = MotionSettings(preset = MotionPreset.Off)))
        assertFalse(allowed(motion = MotionSettings(intensityPercent = 0)))
        assertFalse(allowed(motion = MotionSettings(disabledCategories = setOf(MotionCategory.Chats))))
        assertTrue(allowed(motion = MotionSettings(disabledCategories = setOf(MotionCategory.Media))))
    }

    @Test
    fun onlyAResolvedAccountMatchedChatWithLoadedTracksCanSubscribe() {
        assertTrue(profileCoverMayObserveAudio(true, "a", "a", 9L, listOf(7)))
        assertFalse(profileCoverMayObserveAudio(false, "a", "a", 9L, listOf(7)))
        assertFalse(profileCoverMayObserveAudio(true, "a", "b", 9L, listOf(7)))
        assertFalse(profileCoverMayObserveAudio(true, "", "", 9L, listOf(7)))
        assertFalse(profileCoverMayObserveAudio(true, "a", "a", 0L, listOf(7)))
        assertFalse(profileCoverMayObserveAudio(true, "a", "a", 9L, listOf(0, -1)))
        assertFalse(profileCoverMayObserveAudio(true, "a", "a", 9L, emptyList()))
    }

    @Test
    fun exactLoadedTrackMustActuallyPlayAndOtherAccountsOwnersOrTracksDoNotChangeTheCover() = runTest {
        val audio = ProfileAudio(
            fileId = 7, title = "Fixture", performer = "", fileName = "",
            durationSeconds = 12, mimeType = "audio/mpeg", sizeBytes = 2L,
        )
        val exact = audio.playbackItem("a", 9L, "")
        val otherTrack = audio.copy(fileId = 8).playbackItem("a", 9L, "")
        val otherOwner = audio.playbackItem("a", 10L, "")
        val otherAccount = audio.playbackItem("b", 9L, "")
        val waiting = PlaybackState(item = exact, intentPlaying = true, playing = false, isBuffering = true)
        val audible = waiting.copy(playing = true, isBuffering = false)
        val stream = flowOf(
            PlaybackState(),
            PlaybackState(item = otherOwner, playing = true),
            PlaybackState(item = otherAccount, playing = true),
            PlaybackState(item = otherTrack, playing = true),
            PlaybackState(item = exact.copy(key = "ordinary-message-key"), playing = true),
            waiting, audible, audible.copy(positionMs = 700),
            audible.copy(playing = false, intentPlaying = false),
            audible, audible.copy(playing = false, waitingForFocus = true),
        )
        assertEquals(listOf(false, true, false, true, false), profileCoverAudiblePlayback(stream, "a", 9L, listOf(7)).toList())
        assertEquals(listOf(false), profileCoverAudiblePlayback(flowOf(audible), "a", 9L, emptyList()).toList())
        assertEquals(listOf(false), profileCoverAudiblePlayback(flowOf(audible), "", 9L, listOf(7)).toList())
        assertEquals(listOf(false), profileCoverAudiblePlayback(flowOf(audible), "a", 0L, listOf(7)).toList())
    }

    @Test
    fun clockIsCappedAndNeverCatchesUpAnOldFrame() {
        assertTrue(1000f / PROFILE_COVER_FRAME_DELAY_MILLIS <= 15f)
        assertEquals(0f, advanceProfileCoverPhase(0f, -100L, 1f), 0.0001f)
        assertEquals(0.1f / 9f, advanceProfileCoverPhase(0f, 4_000_000_000L, 1f), 0.0001f)
        assertEquals(0.07f / 18f, advanceProfileCoverPhase(0f, 70_000_000L, 2f), 0.0001f)
        assertTrue(advanceProfileCoverPhase(0.998f, 70_000_000L, 1f) < 0.01f)
    }
}
