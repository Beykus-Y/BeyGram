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

    @Test fun actualPhraseClockRestoresTheSameProjectedShot() {
        val viewport = IntSize(580, 1100)
        fun sample(at: Long, duration: Long = 2_000, side: Float = 1f) =
            kineticCinemaPose(at, 1000, duration, viewport, KineticCinemaMove.Orbit, side)
        val start = sample(1000)
        assertTrue(abs(start.yaw) >= 30f)
        assertTrue(abs(start.offset.x) > 50f)
        val early = sample(1090)
        assertEquals(early, sample(1090))
        assertTrue(early.yaw < start.yaw)
        assertTrue(early.yaw > 0f)
        val settled = sample(1550)
        assertEquals(sample(30_000), settled)
        assertEquals(Offset.Zero, settled.offset)
        assertEquals(0f, settled.yaw, 0f)
        assertEquals(1f, settled.scale, 0f)
        assertEquals(-start.yaw, sample(1000, side = -1f).yaw, 0f)
        assertEquals(settled, sample(1150, duration = 300))
        assertEquals(KineticCinemaMove.Lift, kineticCinemaMove(sectionChanged = true, even = false))
    }

    @Test fun bothExitsClearTheActualStageAndNeverIntersectTheIncomingPhrase() {
        val viewport = IntSize(576, 1128)
        val outgoing = Offset(225f, 60f)
        val incoming = Offset(208f, 115f)
        for (move in KineticCinemaMove.entries) for (side in listOf(-1f, 1f)) {
            val exit = requireNotNull(kineticCinemaExitPlan(viewport, outgoing, incoming, .97f, move, side, 1800))
            var prior = Float.MAX_VALUE
            var lastVisible = 0f
            var samplesVisible = 0
            for (at in 0L..exit.duration) {
                val pose = exit.sample(at)
                val bottom = exit.bottom(pose)
                assertTrue("The lowest projected point should travel monotonically up", bottom <= prior)
                prior = bottom
                if (bottom <= 0f) continue
                lastVisible = bottom
                samplesVisible++
                val request = kineticCinemaFit(
                    kineticCinemaPose(at, 0L, 1800, viewport, move, side), viewport, incoming, false,
                )
                val current = exit.incoming(request, incoming, bottom)
                val radius = kineticCinemaProjectedY(
                    incoming, current.scale, current.roll, current.yaw, current.pitch, exit.cameraDistance,
                )
                assertTrue(viewport.height / 2f + current.offset.y - radius >= bottom + 24f)
                assertTrue(viewport.height / 2f + current.offset.y + radius < viewport.height - 16f)
            }
            assertTrue(samplesVisible > 350)
            assertTrue(lastVisible in 0f..3f)
            assertTrue(exit.bottom(exit.sample(exit.duration)) < -5f)
            assertEquals(Offset.Zero, exit.sample(0L).offset)
            assertTrue(exit.sample(300L).offset.x * side < 0f)
        }
        assertNull(kineticCinemaExitPlan(viewport, Offset(240f, 350f), incoming, 1f, KineticCinemaMove.Lift, 1f, 1400))
        assertNull(kineticCinemaExitPlan(viewport, outgoing, incoming, 1f, KineticCinemaMove.Orbit, 1f, 430))
    }

    @Test fun seekingCannotArmAnAdjacentDeparture() {
        assertTrue(kineticCinemaContinuous(2600, 2650))
        assertFalse(kineticCinemaContinuous(2650, 2650))
        assertFalse(kineticCinemaContinuous(2630, 2600))
        assertFalse(kineticCinemaContinuous(1710, 2710))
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
