package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechWordTimelineTest {
    private val item = PlaybackItem("voice-in-this-message", MediaKind.Voice, "/offline.ogg", "", 4)
    private val playback = PlaybackState(item = item, started = true, playing = true, intentPlaying = true, durationMs = 4_000)
    private val timeline = SpeechWordTimeline(listOf(
        SpeechWord("Hello", 200, 520, false),
        SpeechWord("there", 580, 930, false),
        SpeechWord(".", 930, 930, true),
        SpeechWord("Again", 1_950, 2_500, false),
    ))

    @Test
    fun interpolatesShortWordPositionsAtNormalAndDoubleSpeed() {
        val anchor = 190L
        assertEquals(290L, speechPositionAt(anchor, elapsedMs = 100, speed = 1f))
        assertEquals(390L, speechPositionAt(anchor, elapsedMs = 100, speed = 2f))
        assertEquals(anchor, speechPositionAt(anchor, elapsedMs = -10, speed = 2f))
    }

    @Test
    fun usesMediaPositionForPausingAndSeekingInBothDirectionsAtEverySpeed() {
        for (speed in listOf(0.5f, 1f, 1.5f, 2f)) {
            val first = playback.copy(positionMs = 210, speed = speed, playing = true)
            val seekForward = first.copy(positionMs = 2_100)
            assertEquals(0, timeline.activeWord(item.key, first))
            assertEquals(3, timeline.activeWord(item.key, seekForward))
            assertEquals(-1, timeline.activeWord(item.key, seekForward.copy(playing = false, intentPlaying = false)))
            assertEquals(1, timeline.activeWord(item.key, seekForward.copy(positionMs = 600)))
        }
    }

    @Test
    fun bridgesShortGapsThenClearsStaleWordAndClearsOnMessageChangeOrReplayStart() {
        assertEquals(0, timeline.activeWord(item.key, playback.copy(positionMs = 550)))
        assertEquals(1, timeline.activeWord(item.key, playback.copy(positionMs = 1_200)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 1_231)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 1_500)))
        assertEquals(1, timeline.activeWord(item.key, playback.copy(positionMs = 1_000)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 600, ended = true)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 600, item = item.copy(key = "different"))))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 0, started = false)))
        assertEquals(0, timeline.activeWord(item.key, playback.copy(positionMs = 300)))
    }

    @Test
    fun keepsLastWordForThreeHundredMillisecondsAndClearsOnBufferingOrTrackChange() {
        assertEquals(3, timeline.activeWord(item.key, playback.copy(positionMs = 2_500)))
        assertEquals(3, timeline.activeWord(item.key, playback.copy(positionMs = 2_799)))
        assertEquals(3, timeline.activeWord(item.key, playback.copy(positionMs = 2_800)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 2_801)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 2_300, isBuffering = true)))
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 2_300, item = item.copy(key = "other"))))
    }

    @Test
    fun keepsSpokenBoundaryWhileLongPauseClearsActiveWord() {
        assertEquals(-1, timeline.activeWord(item.key, playback.copy(positionMs = 1_500)))
        assertEquals(1, timeline.spokenWord(item.key, playback.copy(positionMs = 1_500)))
        assertEquals(-1, timeline.spokenWord(item.key, playback.copy(positionMs = 100)))
        assertEquals(0, timeline.spokenWord(item.key, playback.copy(positionMs = 300)))
        assertEquals(3, timeline.spokenWord(item.key, playback.copy(positionMs = 2_100)))
    }

    @Test
    fun spokenBoundaryFollowsSeekInBothDirectionsAtEverySpeed() {
        for (speed in listOf(0.5f, 1f, 1.5f, 2f)) {
            val first = playback.copy(positionMs = 210, speed = speed)
            assertEquals(0, timeline.spokenWord(item.key, first))
            val seekForward = first.copy(positionMs = 2_100)
            assertEquals(3, timeline.spokenWord(item.key, seekForward))
            assertEquals(1, timeline.spokenWord(item.key, seekForward.copy(positionMs = 600)))
            assertEquals(1, timeline.spokenWord(item.key, seekForward.copy(positionMs = 1_000)))
            assertEquals(-1, timeline.spokenWord(item.key, seekForward.copy(playing = false, intentPlaying = false)))
        }
    }

    @Test
    fun noValidTimingsHasNoBoundaryAndNoActiveWord() {
        val untimed = SpeechWordTimeline(listOf(
            SpeechWord("No", -1, -1, false),
            SpeechWord("usable", 0, 0, false),
            SpeechWord("timings.", 5, 3, false),
        ))
        assertEquals(false, untimed.hasTimings)
        assertEquals(-1, untimed.activeWord(item.key, playback.copy(positionMs = 2_100)))
        assertEquals(-1, untimed.spokenWord(item.key, playback.copy(positionMs = 2_100)))
    }

    @Test
    fun followsMostRecentlyStartedWordWhenIntervalsOverlap() {
        val overlapping = SpeechWordTimeline(listOf(
            SpeechWord("long", 200, 1_000, false),
            SpeechWord("short", 400, 500, false),
            SpeechWord("invalid", 550, 540, false),
        ))
        assertEquals(1, overlapping.activeWord(item.key, playback.copy(positionMs = 450)))
        assertEquals(1, overlapping.activeWord(item.key, playback.copy(positionMs = 550)))
        assertEquals(1, overlapping.activeWord(item.key, playback.copy(positionMs = 800)))
        assertEquals(-1, overlapping.activeWord(item.key, playback.copy(positionMs = 801)))
    }
}
