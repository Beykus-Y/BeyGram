package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.beykus.beygram.media.bgbeat.BgBeatAnalysis
import com.beykus.beygram.media.bgbeat.BgBeatBeat
import com.beykus.beygram.media.bgbeat.BgBeatStatus
import com.beykus.beygram.media.bgbeat.BgBeatPhraseLoudness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KineticMotionTest {
    @Test
    fun introductionsResolveIdenticallyAfterSeeking() {
        assertEquals(0f, kineticEntrance(900, 1_000, 200), 0.0001f)
        assertEquals(0f, kineticEntrance(1_000, 1_000, 200), 0.0001f)
        val firstPass = kineticEntrance(1_060, 1_000, 200)
        assertTrue(firstPass > 0f && firstPass < 1f)
        assertEquals(1f, kineticEntrance(2_000, 1_000, 200), 0.0001f)
        assertEquals(firstPass, kineticEntrance(1_060, 1_000, 200), 0.0001f)
    }

    @Test
    fun onlyMeasuredReliableBeatEvidenceCanAffectMotion() {
        val beats = listOf(
            BgBeatBeat(1.0, .8f, .9f, 0, 0, true, false),
            BgBeatBeat(2.0, 1f, .9f, 1, 0, false, true),
            BgBeatBeat(3.0, 1f, .4f, 2, 0, false, false),
        )
        val analysis = BgBeatAnalysis(
            status = BgBeatStatus.OK,
            analyzed = true,
            bpm = 130.0,
            bpmConfidence = .8f,
            beatPhaseConfidence = .9f,
            beats = beats,
        )
        val confirmed = KineticBeatSignal(analysis)
        assertTrue(confirmed.fast)
        assertEquals(0f, confirmed.pulseAt(999), 0.0001f)
        assertEquals(.8f, confirmed.pulseAt(1_000), 0.0001f)
        assertEquals(0f, confirmed.pulseAt(1_180), 0.0001f)
        assertEquals(0f, confirmed.pulseAt(2_000), 0.0001f)
        assertEquals(0f, confirmed.pulseAt(3_000), 0.0001f)
        val synthetic = KineticBeatSignal(analysis.copy(analyzed = false))
        assertFalse(synthetic.fast)
        assertEquals(0f, synthetic.pulseAt(1_000), 0.0001f)
    }

    @Test
    fun onlyExistingPhraseEnergyShapesIntensityBetweenSamples() {
        val analysis = BgBeatAnalysis(
            status = BgBeatStatus.OK,
            analyzed = true,
            phraseLoudness = listOf(
                BgBeatPhraseLoudness(1.0, 0.2f),
                BgBeatPhraseLoudness(2.0, 0.8f),
                BgBeatPhraseLoudness(3.0, -1f),
            ),
        )
        val signal = KineticBeatSignal(analysis)
        assertEquals(0f, signal.energyAt(999), 0.0001f)
        assertEquals(0.5f, signal.energyAt(1_500), 0.0001f)
        assertEquals(0f, signal.energyAt(10_000), 0.0001f)
        assertEquals(0f, KineticBeatSignal(analysis.copy(analyzed = false)).energyAt(1_500), 0.0001f)
    }

    @Test
    fun reducedMotionAndPowerSaverUseTheLowerSamplingTarget() {
        assertEquals(60, KineticMotionOptions().frameRate)
        assertEquals(30, KineticMotionOptions(targetFps = 30).frameRate)
        assertEquals(30, KineticMotionOptions(reducedMotion = true).frameRate)
        assertEquals(30, KineticMotionOptions(powerSaver = true).frameRate)
    }

    @Test
    fun accentOutlineAndEndOfCueTransitionsAreContinuous() {
        assertEquals(0f, kineticAccentMix(1_000, 1_000), 0.0001f)
        assertEquals(1f, kineticAccentMix(1_090, 1_000), 0.0001f)
        assertTrue(kineticAccentMix(1_045, 1_000) in 0.4f..0.6f)
        assertEquals(0f, kineticOutlineFillMix(2_000, 2_000), 0.0001f)
        assertEquals(1f, kineticOutlineFillMix(2_110, 2_000), 0.0001f)
        assertEquals(1f, kineticAfterEndMultiplier(3_000, 3_000), 0.0001f)
        assertEquals(0.72f, kineticAfterEndMultiplier(3_260, 3_000), 0.0001f)
        assertTrue(kineticAfterEndMultiplier(3_500, 3_000) in 0.71f..0.73f)
    }

    @Test
    fun cameraPushesInPastOneThenRevealsTheWholeComposition() {
        val wholeStart = kineticCameraZoom(0f, 0f, wholeLine = true, pulse = 0f, maxZoom = 1.12f)
        val segmentedStart = kineticCameraZoom(0f, 0f, wholeLine = false, pulse = 0f, maxZoom = 1.12f)
        assertTrue(wholeStart >= 0.85f)
        assertTrue(segmentedStart >= 0.81f)
        val pushedIn = kineticCameraZoom(1f, 0.30f, wholeLine = false, pulse = 0f, maxZoom = 1.12f)
        assertTrue(pushedIn > 1.05f)
        assertEquals(1f, kineticCameraZoom(1f, 0.95f, wholeLine = false, pulse = 0f, maxZoom = 1.12f), 0.0001f)
        assertEquals(1f, kineticCameraZoom(1f, 1f, wholeLine = true, pulse = 1f, maxZoom = 1.12f), 0.0001f)
        assertTrue(
            kineticCameraZoom(0.5f, 0.20f, wholeLine = false, pulse = 0f, maxZoom = 1.12f) > segmentedStart,
        )
    }

    @Test
    fun safeZoomNeverCropsAMeasuredPhrase() {
        val viewport = IntSize(400, 600)
        assertEquals(1.15f, kineticSafeZoom(100f, 300f, 200f, 400f, viewport), 0.0001f)
        assertEquals(1f, kineticSafeZoom(0f, 400f, 0f, 600f, viewport), 0.0001f)
        val edgeBound = kineticSafeZoom(20f, 380f, 200f, 400f, viewport)
        assertTrue(edgeBound in 1f..1.15f)
        assertTrue(edgeBound < 1.15f)
        assertEquals(1f, kineticSafeZoom(0f, 0f, 0f, 0f, IntSize(0, 0)), 0.0001f)
    }

    @Test
    fun cameraBanksTowardTheFocusButNeverPastTheSpareArea() {
        val right = kineticCameraRotation(
            focusX = 390f,
            sceneCenterX = 200f,
            viewportWidth = 400,
            viewportHeight = 600,
            spareX = 60f,
            spareY = 80f,
            lineProgress = 0.5f,
            energetic = true,
        )
        val left = kineticCameraRotation(
            focusX = 10f,
            sceneCenterX = 200f,
            viewportWidth = 400,
            viewportHeight = 600,
            spareX = 60f,
            spareY = 80f,
            lineProgress = 0.5f,
            energetic = true,
        )
        assertTrue(right > 3f)
        assertTrue(left < -3f)
        assertEquals(-right, left, 0.0001f)
        assertEquals(
            0f,
            kineticCameraRotation(390f, 200f, 400, 600, spareX = 0f, spareY = 0f, lineProgress = 0.5f, energetic = true),
            0.0001f,
        )
        val gentle = kineticCameraRotation(390f, 200f, 400, 600, 60f, 80f, 0.5f, energetic = false)
        assertTrue(gentle < right)
        assertTrue(abs(right) <= 6f)
    }

    @Test
    fun focusZoomEnlargesAWordOnlyWhileItStaysInsideTheFrame() {
        val viewport = IntSize(400, 600)
        assertEquals(1.32f, kineticFocusZoom(80f, 60f, viewport), 0.0001f)
        assertEquals(1f, kineticFocusZoom(400f, 600f, viewport), 0.0001f)
        val wide = kineticFocusZoom(340f, 60f, viewport)
        assertTrue(wide in 1f..1.32f)
        assertTrue(wide < 1.32f)
        assertEquals(1f, kineticFocusZoom(0f, 0f, viewport), 0.0001f)
        assertEquals(0f, kineticRevealEased(0f), 0.0001f)
        assertEquals(1f, kineticRevealEased(0.85f), 0.0001f)
        assertEquals(1f, kineticRevealEased(1f), 0.0001f)
    }

    @Test
    fun everyCueEntersOnItsOwnSmallArc() {
        val viewport = IntSize(400, 600)
        val start = kineticCueEntryOffset(0f, 0, viewport)
        val other = kineticCueEntryOffset(0f, 1, viewport)
        assertTrue(start.x < 0f)
        assertTrue(other.x > 0f)
        assertTrue(start.y > 0f)
        assertEquals(Offset.Zero, kineticCueEntryOffset(1f, 0, viewport))
        assertTrue(abs(start.x) <= viewport.width * 0.04f)
        assertTrue(start.y <= viewport.height * 0.05f)
    }

    @Test
    fun focusTravelIsLimitedToCompactCompositions() {
        assertTrue(kineticCinematicComposition(KineticComposition.Stack))
        assertTrue(kineticCinematicComposition(KineticComposition.Tilted))
        assertTrue(kineticCinematicComposition(KineticComposition.Ransom))
        assertTrue(!kineticCinematicComposition(KineticComposition.Editorial))
        assertTrue(!kineticCinematicComposition(KineticComposition.Ribbon))
        assertTrue(!kineticCinematicComposition(KineticComposition.Hero))
        assertTrue(!kineticCinematicComposition(null))
    }

    @Test
    fun wholeLineEntranceIsVisibleAndTheDriftIsDeterministicAndBounded() {
        val start = kineticEmphasis(0f, energetic = false, wholeLine = true, index = 0)
        val end = kineticEmphasis(1f, energetic = false, wholeLine = true, index = 0)
        assertTrue(end.alpha - start.alpha >= 0.5f)
        assertTrue(end.scale - start.scale >= 0.1f)
        assertEquals(1f, end.alpha, 0.0001f)
        assertEquals(1f, end.scale, 0.0001f)
        val segmented = kineticEmphasis(0f, energetic = false, wholeLine = false, index = 1)
        assertTrue(segmented.alpha > start.alpha)
        assertTrue(segmented.scale > start.scale)

        assertNotEquals(kineticDrift(0), kineticDrift(5_000))
        assertEquals(kineticDrift(7_123), kineticDrift(7_123))
        for (atMs in listOf(0L, 1_000L, 7_123L, 60_000L, 600_000L)) {
            val drift = kineticDrift(atMs)
            assertTrue(abs(drift.x) <= 0.0121f)
            assertTrue(abs(drift.y) <= 0.0081f)
        }

        assertFalse(kineticMotionActive(KineticMotionOptions()))
        assertFalse(kineticMotionActive(KineticMotionOptions(style = LyricsMotionStyle.Calm)))
        assertTrue(kineticMotionActive(KineticMotionOptions(style = LyricsMotionStyle.Smooth)))
        assertTrue(kineticMotionActive(KineticMotionOptions(style = LyricsMotionStyle.Dynamic)))
        assertFalse(
            kineticMotionActive(
                KineticMotionOptions(style = LyricsMotionStyle.Dynamic, reducedMotion = true),
            ),
        )
    }
}

