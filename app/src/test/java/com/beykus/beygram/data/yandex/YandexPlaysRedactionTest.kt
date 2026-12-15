package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexPlaysRedactionTest {

    @Test
    fun bodyLosesTheTokenAndIsCapped() {
        assertEquals("error [redacted] x", redactPlaysBody("error tok123 x", "tok123"))
        val long = "a".repeat(PLAYS_REPORT_BODY_LIMIT + 50)
        val capped = redactPlaysBody(long, "")
        assertEquals(PLAYS_REPORT_BODY_LIMIT + 1, capped.length)
        assertTrue(capped.endsWith("…"))
    }
}
