package com.beykus.beygram.media.bgmedia

import org.junit.Assert.*
import org.junit.Test

class BgVoxStreamTest {
    @Test
    fun defaultBypassPreservesExactSamplesAndDoesNotAdvanceTheOutputClock() {
        for (rate in listOf(16_000, 48_000)) {
            BgVoxStream.open(rate).use { session ->
                assertEquals(BgVoxStream.Mode.Bypass, session.activeMode)
                assertEquals(0, session.latencyMs)
                val input = ShortArray(session.frameSamples) { i -> (i * 137 - 32_768).toShort() }
                input[input.lastIndex] = Short.MAX_VALUE
                val output = ShortArray(input.size + 1) { 43 }
                session.process(input, output)
                assertArrayEquals(input, output.copyOf(input.size))
                assertEquals(43, output.last().toInt())
                assertFalse(session.learnNoise(input))
                session.reset()
                val original = input.copyOf()
                session.process(input, input)
                assertArrayEquals(original, input)
            }
        }
    }

    @Test
    fun rejectsInvalidFramesAndCannotUseSessionAfterClose() {
        val session = BgVoxStream.open(16_000)
        val frame = ShortArray(session.frameSamples)
        assertThrows(IllegalArgumentException::class.java) {
            session.process(frame, ShortArray(frame.size - 1))
        }
        assertThrows(IllegalArgumentException::class.java) { BgVoxStream.open(8_000) }
        session.close()
        session.close()
        assertThrows(IllegalStateException::class.java) { session.process(frame, frame) }
        assertThrows(IllegalStateException::class.java) { session.reset() }
        assertThrows(IllegalStateException::class.java) { session.learnNoise(frame) }
    }
}
