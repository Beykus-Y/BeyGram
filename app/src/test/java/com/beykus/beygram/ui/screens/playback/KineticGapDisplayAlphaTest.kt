package com.beykus.beygram.ui.screens.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticGapDisplayAlphaTest {
    @Test
    fun staticModesKeepTheHeldPhraseOpaqueUntilTheNormalClearance() {
        val end = 1_000L
        val nextStart = 10_000L
        val animated = KineticMotionOptions(style = LyricsMotionStyle.Dynamic)
        val sample = (end + 1 until nextStart).first { at ->
            kineticGapAlpha(at, end, nextStart) in 0.2f..0.8f
        }
        val cleared = (sample + 1 until nextStart).first { at ->
            kineticGapAlpha(at, end, nextStart) <= 0.01f
        }
        val staticModes = listOf(
            animated.copy(reducedMotion = true),
            animated.copy(style = LyricsMotionStyle.Calm),
            animated.copy(powerSaver = true),
        )

        assertTrue(kineticGapDisplayAlpha(sample, end, nextStart, animated) in 0.2f..0.8f)
        assertTrue(kineticGapDisplayAlpha(cleared - 1, end, nextStart, animated) > 0f)
        assertEquals(0f, kineticGapDisplayAlpha(cleared, end, nextStart, animated), 0f)
        for (motion in staticModes) {
            assertEquals(1f, kineticGapDisplayAlpha(sample, end, nextStart, motion), 0f)
            assertEquals(1f, kineticGapDisplayAlpha(cleared - 1, end, nextStart, motion), 0f)
            assertEquals(0f, kineticGapDisplayAlpha(cleared, end, nextStart, motion), 0f)
        }
    }
}
