package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cover wash of BG Kinetic never claims another record's palette and adds no motion in Calm/reduced modes. */
class KineticBackdropTest {
    private val cover = Color(0xFF3B5BDB)

    @Test
    fun aResolvedPaletteAppliesOnlyToItsOwnTrack() {
        assertEquals(cover, kineticSceneAmbient("track-b", "track-b", cover))
        assertNull(kineticSceneAmbient("track-b", "track-a", cover))
        assertNull(kineticSceneAmbient("track-b", null, cover))
        assertNull(kineticSceneAmbient("track-b", "track-b", null))
    }

    @Test
    fun aTrackWithoutArtworkKeepsTheThemeSurface() {
        val surface = Color(0xFF111418)
        assertNull(kineticSceneAmbient("track", "track", null))
        assertNull(kineticBackdropColor(surface, null, Color.White, Color(0xFF6EA8FF)))
    }

    @Test
    fun calmReducedMotionAndPowerSaverSnapTheWash() {
        assertFalse(kineticBackdropAnimated(KineticMotionOptions(style = LyricsMotionStyle.Calm)))
        assertFalse(kineticBackdropAnimated(KineticMotionOptions(style = LyricsMotionStyle.Smooth, reducedMotion = true)))
        assertFalse(kineticBackdropAnimated(KineticMotionOptions(style = LyricsMotionStyle.Dynamic, powerSaver = true)))
        assertTrue(kineticBackdropAnimated(KineticMotionOptions(style = LyricsMotionStyle.Smooth)))
    }

    @Test
    fun coverPlaneUsesOnlyTheClearedPartOfARealLongLyricsGap() {
        assertTrue(kineticSceneCoverRevealVisible(2_000, 1_000, 6_000, outgoingCleared = true))
        assertFalse(kineticSceneCoverRevealVisible(1_849, 1_000, 6_000, outgoingCleared = true))
        assertFalse(kineticSceneCoverRevealVisible(2_000, 1_000, 3_000, outgoingCleared = true))
        assertFalse(kineticSceneCoverRevealVisible(2_000, 1_000, 6_000, outgoingCleared = false))
        assertFalse(kineticSceneCoverRevealVisible(5_520, 1_000, 6_000, outgoingCleared = true))
        assertFalse(kineticSceneCoverRevealVisible(2_000, 1_000, null, outgoingCleared = true))
    }

    @Test
    fun visualSceneCoverIsOptInByDefault() {
        assertFalse(LyricsStyleConfig().visualSceneCoverEnabled)
    }
}
