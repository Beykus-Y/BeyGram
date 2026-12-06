package com.beykus.beygram.data.tdlib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDeliveryTraceRecorderTest {
    private class RecordingSink : ChatDeliveryTraceRecorder.Sink {
        val events = mutableListOf<String>()
        override fun begin(name: String, cookie: Int) { events += "begin:$name:$cookie" }
        override fun end(name: String, cookie: Int) { events += "end:$name:$cookie" }
        override fun counter(name: String, value: Long) { events += "counter:$name:$value" }
        override fun instant(name: String) { events += "instant:$name" }
    }

    @Test fun recordsUpdateToStateAndRowCompositionAsSeparatePhasesWithoutIdentifiers() {
        val sink = RecordingSink()
        val trace = ChatDeliveryTraceRecorder(sink)
        trace.updateReceived("account-private", 71L, 900L, "incoming")

        assertEquals(2, sink.events.count { it.startsWith("begin:") })
        assertTrue(sink.events.none { "account-private" in it || "71" in it || "900" in it })
        trace.statePublished("account-private", 71L, 900L, applied = true)
        assertEquals(1, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-history:") })
        assertEquals(0, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-row-compose:") })

        trace.rowComposed("account-private", 71L, 900L)
        assertEquals(1, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-row-compose:") })
        trace.rowComposed("account-private", 71L, 900L)
        assertEquals(1, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-row-compose:") })
    }

    @Test fun skippedHistoryWindowClosesBothPhasesAndSeparateAccountsDoNotCollide() {
        val sink = RecordingSink()
        val trace = ChatDeliveryTraceRecorder(sink, maxPending = 2)
        trace.updateReceived("account-one", 5L, 8L, "incoming")
        trace.updateReceived("account-two", 5L, 8L, "incoming")
        trace.statePublished("account-one", 5L, 8L, applied = false)
        trace.rowComposed("account-one", 5L, 8L)
        trace.statePublished("account-two", 5L, 8L, applied = true)
        trace.rowComposed("account-two", 5L, 8L)

        assertEquals(2, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-history:") })
        assertEquals(2, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-row-compose:") })
    }

    @Test fun rowCompositionRacingAheadOfStateCallbackStillClosesTheRowSpan() {
        val sink = RecordingSink()
        val trace = ChatDeliveryTraceRecorder(sink)
        trace.updateReceived("account", 4L, 12L, "incoming")

        // Compose may observe the StateFlow emission on another dispatcher before the repository
        // records the return value from put(). Keep the first composition as evidence until then.
        trace.rowComposed("account", 4L, 12L)
        assertEquals(0, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-row-compose:") })
        trace.statePublished("account", 4L, 12L, applied = true)

        assertEquals(1, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-history:") })
        assertEquals(1, sink.events.count { it.startsWith("end:Chat P0 incoming TDLib-to-row-compose:") })
        assertFalse(trace.hasPending)
    }

    @Test fun capacityEvictionClosesOldSpansBeforeKeepingTheNewestUpdate() {
        val sink = RecordingSink()
        val trace = ChatDeliveryTraceRecorder(sink, maxPending = 1)
        trace.updateReceived("account", 1L, 10L, "incoming")
        trace.updateReceived("account", 1L, 11L, "incoming")

        assertEquals(2, sink.events.count { it.startsWith("end:") })
        assertTrue(sink.events.filter { it.startsWith("end:") }.all { it.endsWith(":1") || it.endsWith(":2") })
        assertFalse(sink.events.any { "Chat P0 incoming" !in it })
    }
}
