package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexPlaysQueueTest {

    private fun event(track: String, startedAt: Long) = YandexPlayEvent(track, null, startedAt, 30.0)

    @Test
    fun sameTrackAndStartIsQueuedOnce() {
        val queue = YandexPlaysQueue()
        assertTrue(queue.offer(event("1", 100L)))
        assertFalse(queue.offer(event("1", 100L)))
        assertTrue(queue.offer(event("1", 200L)))
        assertEquals(2, queue.size())
    }

    @Test
    fun overflowDropsTheOldestAndFreesItsKey() {
        val queue = YandexPlaysQueue(capacity = 2)
        queue.offer(event("1", 1L))
        queue.offer(event("2", 2L))
        queue.offer(event("3", 3L))
        assertEquals(2, queue.size())
        // The dropped event is no longer tracked, so it can be queued again.
        assertTrue(queue.offer(event("1", 1L)))
        assertEquals(listOf("3", "1"), queue.take(10).map { it.trackId })
    }

    @Test
    fun takeReturnsOldestFirstAndFreesKeys() {
        val queue = YandexPlaysQueue()
        queue.offer(event("1", 1L))
        queue.offer(event("2", 2L))
        queue.offer(event("3", 3L))
        assertEquals(listOf("1", "2"), queue.take(2).map { it.trackId })
        assertEquals(1, queue.size())
        assertTrue(queue.offer(event("1", 1L)))
        assertEquals(emptyList<YandexPlayEvent>(), YandexPlaysQueue().take(5))
    }
}
