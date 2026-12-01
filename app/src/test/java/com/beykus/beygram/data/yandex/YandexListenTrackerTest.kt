package com.beykus.beygram.data.yandex

import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class YandexListenTrackerTest {

    private fun item(occurrence: String) = PlaybackItem(
        key = "ym:42:1", kind = MediaKind.Audio, path = "", title = "t", durationSeconds = 200,
        occurrenceId = occurrence,
    )

    private fun tracker(queue: YandexPlaysQueue) = YandexListenTracker(queue, clock = { 1_000_000L }, random = Random(1))

    @Test
    fun aFinishedListenIsReportedOnceWithFinish() {
        val queue = YandexPlaysQueue()
        val t = tracker(queue)
        t.onState(item("a"), "42", playing = true, positionMs = 0, durationMs = 200_000)
        for (p in 1..200) t.onState(item("a"), "42", playing = true, positionMs = p * 1_000L, durationMs = 200_000)
        assertTrue(t.end())
        val event = queue.take(10).single()
        assertEquals("42", event.trackId)
        assertEquals("finish", event.changeReason)
        assertEquals(200.0, event.playedSeconds, 0.001)
        assertFalse(t.end())
    }

    @Test
    fun aSeekIsNotCountedAndAShortListenIsNotReported() {
        val queue = YandexPlaysQueue()
        val t = tracker(queue)
        t.onState(item("a"), "42", playing = true, positionMs = 0, durationMs = 200_000)
        t.onState(item("a"), "42", playing = true, positionMs = 120_000, durationMs = 200_000)
        t.onState(item("a"), "42", playing = true, positionMs = 125_000, durationMs = 200_000)
        assertFalse(t.end())
        assertEquals(0, queue.size())
    }

    @Test
    fun pausedTimeIsNotCountedAndTheNextOccurrenceEndsTheFirst() {
        val queue = YandexPlaysQueue()
        val t = tracker(queue)
        t.onState(item("a"), "42", playing = true, positionMs = 0, durationMs = 200_000)
        for (p in 1..60) t.onState(item("a"), "42", playing = true, positionMs = p * 1_000L, durationMs = 200_000)
        t.onState(item("a"), "42", playing = false, positionMs = 90_000, durationMs = 200_000)
        assertTrue(t.onState(item("b"), "43", playing = true, positionMs = 0, durationMs = 100_000))
        val event = queue.take(10).single()
        assertEquals("42", event.trackId)
        assertNull(event.changeReason)
        assertEquals(60.0, event.playedSeconds, 0.001)
        assertEquals(90.0, event.endPositionSeconds, 0.001)
    }
}
