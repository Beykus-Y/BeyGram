package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KineticTransitionTest {
    private val viewport = IntSize(400, 600)

    @Test
    fun progressAndDurationAreBoundedAndAdaptToThePhrase() {
        assertEquals(0f, kineticTransitionProgress(1_000, 1_000, 300), 0.0001f)
        assertEquals(0.5f, kineticTransitionProgress(1_150, 1_000, 300), 0.0001f)
        assertEquals(1f, kineticTransitionProgress(5_000, 1_000, 300), 0.0001f)
        assertEquals(180L, kineticTransitionDurationMs(100))
        assertEquals(380L, kineticTransitionDurationMs(10_000))
        assertTrue(kineticTransitionDurationMs(900) in 180L..380L)
    }

    @Test
    fun everyTransitionStartsAndEndsInTheExpectedPose() {
        for (transition in KineticTransition.entries) {
            val outgoingStart = outgoingTransform(transition, 0f, viewport)
            val outgoingEnd = outgoingTransform(transition, 1f, viewport)
            val incomingStart = incomingTransform(transition, 0f, viewport)
            val incomingEnd = incomingTransform(transition, 1f, viewport)
            assertEquals(0f, outgoingStart.offset.x, 0.001f)
            assertEquals(0f, outgoingStart.offset.y, 0.001f)
            assertEquals(1f, outgoingStart.scale, 0.0001f)
            assertEquals(0f, outgoingStart.rotation, 0.0001f)
            assertEquals(0f, incomingEnd.offset.x, 0.001f)
            assertEquals(0f, incomingEnd.offset.y, 0.001f)
            assertEquals(1f, incomingEnd.scale, 0.0001f)
            assertEquals(0f, incomingEnd.rotation, 0.0001f)
            assertTrue(abs(outgoingEnd.offset.x) <= viewport.width * 0.5f)
            assertTrue(abs(outgoingEnd.offset.y) <= viewport.height * 0.5f)
            assertTrue(abs(incomingStart.offset.x) <= viewport.width * 0.5f)
            assertTrue(abs(incomingStart.offset.y) <= viewport.height * 0.5f)
            assertTrue(outgoingEnd.scale in 0.7f..1f)
            assertTrue(incomingStart.scale in 0.7f..1f)
            assertTrue(abs(outgoingEnd.rotation) <= 10f)
            assertTrue(abs(incomingStart.rotation) <= 10f)
        }
    }

    @Test
    fun incomingAlphaStaysVisibleAndReachesOne() {
        assertEquals(1f, incomingAlpha(0f, hasOutgoing = false), 0.0001f)
        assertTrue(incomingAlpha(0f, hasOutgoing = true) >= 0.35f)
        assertEquals(1f, incomingAlpha(1f, hasOutgoing = true), 0.0001f)
    }

    @Test
    fun shortInterLineGapsHoldAndLongPausesFadeOutCompletely() {
        // The next phrase starts after 600 ms: the old scene stays fully visible until the montage.
        assertEquals(1f, kineticGapAlpha(3_200, 3_000, 3_600), 0.0001f)
        assertEquals(1f, kineticGapAlpha(3_550, 3_000, 3_600), 0.0001f)
        // A real pause fades after a short hold and disappears before the next line.
        assertEquals(1f, kineticGapAlpha(3_300, 3_000, null), 0.0001f)
        assertEquals(0.5f, kineticGapAlpha(3_650, 3_000, 7_000), 0.0001f)
        assertEquals(0f, kineticGapAlpha(3_850, 3_000, 7_000), 0.0001f)
        // A moderate pause holds the phrase and fades it just before the next line.
        assertEquals(1f, kineticGapAlpha(3_500, 3_000, 4_000), 0.0001f)
        assertEquals(0.5f, kineticGapAlpha(3_800, 3_000, 4_000), 0.0001f)
        assertEquals(0f, kineticGapAlpha(4_000, 3_000, 4_000), 0.0001f)
        assertEquals(1f, kineticGapAlpha(2_900, 3_000, 3_600), 0.0001f)
    }

    @Test
    fun onlyAShortGapKeepsTheOutgoingSceneForTheNextLine() {
        assertEquals(false, kineticGapSuppressesTransition(0))
        assertEquals(false, kineticGapSuppressesTransition(KINETIC_GAP_HOLD_MS))
        assertEquals(true, kineticGapSuppressesTransition(KINETIC_GAP_HOLD_MS + 1))
    }

    @Test
    fun wideLinesPreferAVerticalMontageOverASideCollision() {
        assertEquals(
            KineticTransition.SlideLeft,
            kineticEffectiveTransition(KineticTransition.SlideLeft, contentWidth = 120f, viewportWidth = 400),
        )
        assertEquals(
            KineticTransition.Lift,
            kineticEffectiveTransition(KineticTransition.SlideLeft, contentWidth = 360f, viewportWidth = 400),
        )
        assertEquals(
            KineticTransition.Lift,
            kineticEffectiveTransition(KineticTransition.Tilt, contentWidth = 360f, viewportWidth = 400),
        )
        assertEquals(
            KineticTransition.Crossfade,
            kineticEffectiveTransition(KineticTransition.Crossfade, contentWidth = 360f, viewportWidth = 400),
        )
    }
}