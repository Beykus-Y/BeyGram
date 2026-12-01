package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexDebugListenTest {

    @Test
    fun bodyLosesTheTokenAndIsCapped() {
        assertEquals("error [redacted] x", redactPlaysBody("error tok123 x", "tok123"))
        val long = "a".repeat(PLAYS_REPORT_BODY_LIMIT + 50)
        val capped = redactPlaysBody(long, "")
        assertEquals(PLAYS_REPORT_BODY_LIMIT + 1, capped.length)
        assertTrue(capped.endsWith("…"))
    }

    @Test
    fun finishOnlyWhenPlayedToTheEnd() {
        val finished = yandexDebugListenEvent("42", 200.0, 200.0, "mobile-x", nowMs = 1_000_000L)
        assertEquals("finish", finished.changeReason)
        val partial = yandexDebugListenEvent("42", 45.0, 200.0, "mobile-x", nowMs = 1_000_000L)
        assertNull(partial.changeReason)
        assertEquals(45.0, partial.playedSeconds, 0.0)
        assertEquals("mobile-x", partial.from)
    }

    @Test
    fun eachListenIsClaimedOnce() {
        assertTrue(YandexDebugListenGate.claim("occ-a"))
        assertFalse(YandexDebugListenGate.claim("occ-a"))
        assertTrue(YandexDebugListenGate.claim("occ-b"))
    }
}
