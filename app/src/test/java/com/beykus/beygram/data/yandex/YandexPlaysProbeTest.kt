package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class YandexPlaysProbeTest {

    @Test
    fun probeEventIsALabelledFinishedThirtySecondListen() {
        val event = yandexPlaysProbeEvent("12345", 1_764_590_096_000L, Random(3))
        assertEquals(YANDEX_PLAYS_PROBE_FROM, event.from)
        assertEquals("finish", event.changeReason)
        assertEquals(1_764_590_066_000L, event.startedAtMs)
        assertEquals(30.0, event.playedSeconds, 0.0)
        assertEquals(1_764_590_096_000L, event.reportedAtMs)
        assertNotNull(event.playId)
        assertTrue(event.addTracksToPlayerTime!!.matches(Regex("""\d{16}-1764590096""")))
    }

    @Test
    fun probeIsAllowedOnlyInTheDevChannel() {
        assertFalse(yandexPlaysProbeAllowed("ph.telegra.Telegraph"))
    }
}
