package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class KineticCinemaTest {
    @Test fun cinemaNeverDisplacesStandardOrAccessibleModes() {
        val standard = KineticMotionOptions(style = LyricsMotionStyle.Smooth, followCamera = true)
        val enabled = standard.copy(cinemaCamera = true)
        assertFalse(standard.cinemaEnabled())
        assertTrue(enabled.cinemaEnabled())
        assertFalse(enabled.copy(style = LyricsMotionStyle.Calm).cinemaEnabled())
        assertFalse(enabled.copy(reducedMotion = true).cinemaEnabled())
        assertFalse(enabled.copy(powerSaver = true).cinemaEnabled())
        assertFalse(enabled.copy(followCamera = false).cinemaEnabled())
    }

    @Test fun actualPhraseClockReplaysTheSameShotAndDropsTheOutgoingLineEarly() {
        val viewport = IntSize(580, 1100)
        fun sample(at: Long, duration: Long = 2_000, side: Float = 1f) =
            kineticCinemaPose(at, 1000, duration, viewport, KineticCinemaMove.Orbit, side)
        val start = sample(1000)
        assertTrue(abs(start.yaw) >= 30f)
        assertTrue(abs(start.offset.x) > 50f)
        val early = sample(1090)
        assertEquals(early, sample(1090))
        assertTrue(early.outgoing in .1f..0.9f)
        assertEquals(0f, sample(1230).outgoing, 0f)
        val settled = sample(1550)
        assertEquals(sample(30_000), settled)
        assertEquals(Offset.Zero, settled.offset)
        assertEquals(0f, settled.yaw, 0f)
        assertEquals(1f, settled.scale, 0f)
        assertEquals(-start.yaw, sample(1000, side = -1f).yaw, 0f)
        assertEquals(settled, sample(1150, duration = 300))
        assertEquals(KineticCinemaMove.Lift, kineticCinemaMove(sectionChanged = true, even = false))
    }

    @Test fun fitContainsAHeavyPhraseAcrossBothMovesAndMirroredTurns() {
        val viewport = IntSize(540, 992)
        val extent = Offset(260f, 180f)
        for (move in KineticCinemaMove.entries) for (side in listOf(-1f, 1f)) for (at in 1000L..1700L step 10) {
            val pose = kineticCinemaPose(at, 1000, 1300, viewport, move, side)
            val fitted = kineticCinemaFit(pose, viewport, extent, wholeLine = false)
            assertTrue(abs(fitted.offset.x) + extent.x * fitted.scale <= viewport.width * .465f)
            assertTrue(abs(fitted.offset.y) + extent.y * fitted.scale <= viewport.height * .465f)
            val line = kineticCinemaFit(pose, viewport, extent, wholeLine = true)
            assertEquals(Offset.Zero, line.offset)
            assertEquals(0f, line.yaw, 0f)
            assertEquals(1f, line.scale, 0f)
        }
    }
}
