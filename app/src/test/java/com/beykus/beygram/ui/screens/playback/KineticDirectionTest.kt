package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticDirectionTest {
    @Test fun existingPreferencesKeepTheStudioChoreography() {
        assertEquals(KineticDirection.Studio, kineticDirectionFromPreference(null))
        assertEquals(KineticDirection.Studio, kineticDirectionFromPreference("future"))
        for (direction in KineticDirection.entries) {
            assertEquals(direction, kineticDirectionFromPreference(direction.name))
        }
        for (seed in -16..20) {
            val verse = KineticSection.Verse
            assertEquals(kineticSceneStyle(seed, verse), kineticArtStyle(KineticDirection.Studio, seed, verse))
            assertEquals(
                kineticComposition(seed, 4, verse, true),
                kineticArtComposition(KineticDirection.Studio, seed, 4, verse, true),
            )
            assertEquals(KineticTypeface.Serif, kineticArtStyle(KineticDirection.Ink, seed, verse).main.typeface)
            assertEquals(KineticTypeface.Display, kineticArtStyle(KineticDirection.Pulse, seed, verse).main.typeface)
        }
    }

    @Test fun inkReconstructsTheSamePositionAcrossSeeksWithoutASecondClock() {
        val cue = KineticCue("Синий", 1000L, 1400L)
        val samples = listOf(1200L, 1200L, 1300L, 1100L, 1400L, 1200L, 0L)
        assertEquals(
            listOf(.5f, .5f, .75f, .25f, 0f, .5f, 0f),
            samples.map { kineticInkProgress(cue, it) },
        )
        assertEquals(0f, kineticInkProgress(cue.copy(endMs = 1000L), 1000L), 0f)
        assertEquals(0f, kineticInkProgress(cue.copy(endMs = null), 1200L), 0f)
    }

    @Test fun estimatedCuesNeverDriveDirectedCameraOrRotateStaticWords() {
        assertTrue(KineticDirection.Studio.canFollowWords(false))
        for (direction in listOf(KineticDirection.Ink, KineticDirection.Pulse)) {
            assertFalse(direction.canFollowWords(false))
            assertTrue(direction.canFollowWords(true))
            for (seed in -4..4) {
                val composition = kineticArtComposition(direction, seed, 4, KineticSection.Verse, false)
                for (i in 0..3) assertEquals(0f, kineticBaseRotation(composition, i, seed), 0f)
            }
        }
    }

    @Test fun directedCameraKeepsBothEndsOfThePhraseInsideTheViewport() {
        val viewport = IntSize(624, 1000)
        val center = Offset(312f, 500f)
        for (scale in listOf(0.88f, 1f)) {
            val slot = KineticWorldPlacement(750f, -360f, 4f, -20f, 2f, scale)
            val measured = Offset(253f, 98f)
            val frame = KineticPhraseFrame(center, measured * scale)
            val zoom = frame.zoom(1.32f)
            assertTrue(zoom in 1.01f..1.32f)
            for (sign in listOf(-1f, 1f)) {
                val focus = frame.focus(center + measured * sign, zoom)
                assertTrue((focus.x - center.x) * sign > 0f)
                for (reveal in listOf(0f, .5f, 1f)) {
                    val pose = kineticWorldCameraPose(slot, null, focus, viewport, 1f, false, zoom, 1f, reveal)
                    val layer = kineticSceneLayer(slot, pose)
                    assertTrue(abs(layer.translationX) + measured.x * layer.scale < center.x - 8f)
                    assertTrue(abs(layer.translationY) + measured.y * layer.scale < center.y - 8f)
                }
            }
        }
        val full = KineticPhraseFrame(center, center)
        assertEquals(1f, full.zoom(1.3f), 0f)
        assertEquals(center, full.focus(Offset.Zero, 1f))
    }

    @Test fun previewCannotBridgeAnInstrumentalOrLongPause() {
        val first = KineticPhrase(0, 0, "Свет", emptyList(), 500, 1400, false, 0, 1)
        val next = first.copy(index = 1, lineIndex = 1, startMs = 1550, endMs = 1900)
        assertTrue(kineticPreviewAllowed(first, next))
        assertFalse(kineticPreviewAllowed(first, next.copy(lineIndex = 2)))
        assertFalse(kineticPreviewAllowed(first, next.copy(startMs = 2800)))
        assertFalse(kineticPreviewAllowed(first, next.copy(text = " ")))
    }
}
