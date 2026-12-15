package com.beykus.beygram.ui.screens.playback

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

    @Test fun previewCannotBridgeAnInstrumentalOrLongPause() {
        val first = KineticPhrase(0, 0, "Свет", emptyList(), 500, 1400, false, 0, 1)
        val next = first.copy(index = 1, lineIndex = 1, startMs = 1550, endMs = 1900)
        assertTrue(kineticPreviewAllowed(first, next))
        assertFalse(kineticPreviewAllowed(first, next.copy(lineIndex = 2)))
        assertFalse(kineticPreviewAllowed(first, next.copy(startMs = 2800)))
        assertFalse(kineticPreviewAllowed(first, next.copy(text = " ")))
    }
}
