package com.beykus.beygram.ui.screens.playback

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The seek bar has two independent reactions: the drawn fill follows every interpolated tick, while the accessible
 * value and the time labels move in whole seconds. A pending seek freezes both at the target so the thumb does not
 * snap back to the old position. These are fraction rules only; no frame-rate claim follows from them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlayerSeekFractionTest {
    private val durationMs = 120_000L

    @Test
    fun drawFractionMovesWithEveryInterpolatedTick() {
        val first = seekBarFraction(30_000L, durationMs)
        val nextFrame = seekBarFraction(30_016L, durationMs)
        val laterFrame = seekBarFraction(30_032L, durationMs)

        assertEquals(0.25f, first, 0f)
        assertTrue("a later frame must move the fill", nextFrame > first)
        assertTrue("the following frame must keep moving the fill", laterFrame > nextFrame)
    }

    @Test
    fun accessibleFractionOnlyChangesWhenTheWholeSecondDoes() {
        // PlayerSeekBar feeds the semantics the interpolated position rounded down to the shown second.
        val atSecondStart = seekBarFraction(1_016L / 1_000L * 1_000L, durationMs)
        val laterInTheSameSecond = seekBarFraction(1_999L / 1_000L * 1_000L, durationMs)
        val nextSecond = seekBarFraction(2_000L / 1_000L * 1_000L, durationMs)

        assertEquals(atSecondStart, laterInTheSameSecond, 0f)
        assertTrue("the accessible value must advance with the next second", nextSecond > laterInTheSameSecond)
    }

    @Test
    fun pendingSeekFreezesTheFractionAtTheTarget() {
        val target = 0.8f

        assertEquals(target, seekBarFraction(10_000L, durationMs, target), 0f)
        assertEquals(target, seekBarFraction(90_000L, durationMs, target), 0f)
        assertEquals(1f, seekBarFraction(10_000L, durationMs, 1.4f), 0f)
    }

    @Test
    fun unknownDurationAndTrackEdgesStayClamped() {
        assertEquals(0f, seekBarFraction(10_000L, 0L), 0f)
        assertEquals(0f, seekBarFraction(-5_000L, durationMs), 0f)
        assertEquals(1f, seekBarFraction(999_000L, durationMs), 0f)
    }

    @Test
    fun accessiblePositionKeepsAFractionalEnd() {
        assertEquals(1_500L, accessibleSeekPositionMs(1_500L, 1_500L))
        assertEquals(800L, accessibleSeekPositionMs(800L, 800L))
        assertEquals(1_000L, accessibleSeekPositionMs(1_499L, 1_500L))
        assertEquals(1_500L, accessibleSeekPositionMs(2_000L, 1_500L))
    }
}
