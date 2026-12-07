package com.beykus.beygram.data.tdlib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingTextTimingBufferTest {
    private val a = IncomingTextTimingKey("one", 10L, 20L)
    private val b = IncomingTextTimingKey("two", 10L, 20L)

    @Test fun reportsThreeIntervalsOnceOnlyForTheMatchingPublishedMessage() {
        val buffer = IncomingTextTimingBuffer()
        buffer.begin(a, 100L)
        buffer.handler(a, 110L)
        assertNull(buffer.layout(a, 113L))
        buffer.publish(a, 120L)
        assertNull(buffer.layout(b, 125L))
        assertEquals(IncomingTextTimingBuffer.Durations(10L, 10L, 15L), buffer.layout(a, 135L))
        assertNull(buffer.layout(a, 140L))
    }

    @Test fun evictsOldAndExpiredSamplesWithoutReportingThem() {
        val buffer = IncomingTextTimingBuffer(capacity = 1, ttlNs = 20L)
        buffer.begin(a, 100L)
        buffer.handler(a, 101L)
        buffer.publish(a, 102L)
        buffer.begin(b, 105L)
        buffer.handler(b, 106L)
        buffer.publish(b, 107L)
        assertNull(buffer.layout(a, 108L))
        assertNull(buffer.layout(b, 125L))
    }
}
