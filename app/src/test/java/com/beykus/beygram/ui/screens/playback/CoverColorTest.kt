package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.graphics.Color
import com.beykus.beygram.ui.theme.MinAccentContrast
import com.beykus.beygram.ui.theme.MinTextContrast
import com.beykus.beygram.ui.theme.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverColorTest {
    private val accent = Color(0xFF3B5BDB)

    @Test fun solidColourIsItsOwnDominantColour() {
        assertEquals(0xFFFF0000.toInt(), dominantCoverColor(IntArray(1024) { 0xFFFF0000.toInt() }))
    }

    @Test fun vividSubjectBeatsGreyBackground() {
        val pixels = IntArray(1024) { i -> if (i < 900) 0xFF808080.toInt() else 0xFF0040FF.toInt() }
        val picked = dominantCoverColor(pixels)!!
        assertTrue("expected a blue tint", (picked and 0xFF) > ((picked shr 16) and 0xFF))
    }

    @Test fun pixelsWithoutColourGiveNoColour() {
        assertNull(dominantCoverColor(IntArray(64) { 0xFF101010.toInt() }))
        assertNull(dominantCoverColor(IntArray(64) { 0xFFF8F8F8.toInt() }))
        assertNull(dominantCoverColor(IntArray(64) { 0x00FF0000 }))
        assertNull(dominantCoverColor(IntArray(0)))
    }

    @Test fun dominantColourIsOpaque() {
        val picked = dominantCoverColor(IntArray(256) { 0x80336699.toInt() })!!
        assertEquals(0xFF, picked ushr 24)
        assertEquals(0xFF336699.toInt(), picked)
    }

    @Test fun readableInkAlwaysReachesTextContrast() {
        for (level in 0..255 step 5) {
            val background = Color(level, level, level)
            assertTrue("ink on level $level", contrastRatio(readableInk(background), background) >= MinTextContrast)
        }
    }

    @Test fun sourceEqualToBaseLeavesTheSurfaceAlone() {
        val base = Color(0xFFF4F1EA)
        val result = coverSurface(base, base, Color(0xFF1A1A1A), Color(0xFF666666), accent, FULL_COVER_TINT)
        assertEquals(base, result.surface)
    }

    @Test fun ambientColorReturnsSurfaceWhenSourceMissingOrIdentical() {
        val surface = Color(0xFF1A1E24)
        assertEquals(surface, coverAmbientColor(surface, null))
        assertEquals(surface, coverAmbientColor(surface, surface))
        val tinted = coverAmbientColor(surface, Color(0xFF3B5BDB))
        assertTrue(tinted != surface)
    }

    @Test fun kineticBackdropFallsBackToThemeWithoutACoverPalette() {
        val surface = Color(0xFF1A1E24)
        val text = Color(0xFFF2F4F8)
        assertNull(kineticBackdropColor(surface, null, text, accent))
        assertNull(kineticBackdropColor(surface, surface, text, accent))
    }

    @Test fun kineticBackdropIsASoftMixAndKeepsSceneContrast() {
        val themes = listOf(
            Triple(Color.White, Color(0xFF1A1A1A), Color(0xFF3B5BDB)),
            Triple(Color(0xFF111418), Color(0xFFE8ECF0), Color(0xFF6EA8FF))
        )
        val covers = listOf(
            Color(0xFF3B5BDB),
            Color(0xFFF2C94C),
            Color(0xFF9B1B30),
            Color(0xFF1F7A5C),
        )
        for ((surface, text, themeAccent) in themes) {
            for (cover in covers) {
                val ambient = coverAmbientColor(surface, cover)
                val wash = kineticBackdropColor(surface, ambient, text, themeAccent)!!
                assertTrue("wash should stay between surface and cover", wash != surface)
                assertTrue(
                    "text on the wash",
                    contrastRatio(text, wash) >= minOf(MinTextContrast, contrastRatio(text, surface)) - 0.01f
                )
                assertTrue(
                    "accent on the wash",
                    contrastRatio(themeAccent, wash) >= minOf(MinAccentContrast, contrastRatio(themeAccent, surface)) - 0.01f
                )
            }
        }
    }

    @Test fun themeTextStaysWhenItStillReads() {
        val text = Color(0xFF1A1A1A)
        val result = coverSurface(Color.White, Color(0xFFFFF3C4), text, Color(0xFF555555), accent, MINI_COVER_TINT)
        assertEquals(text, result.text)
    }

    @Test fun darkCoverOnDarkThemeSwitchesTextWhenNeeded() {
        val base = Color(0xFF111418)
        val result = coverSurface(base, Color(0xFFFFFF80), Color(0xFFE8ECF0), Color(0xFF9AA3AE), accent, FULL_COVER_TINT)
        assertTrue(contrastRatio(result.text, result.surface) >= MinTextContrast)
        assertTrue(contrastRatio(result.muted, result.surface) >= MinTextContrast)
    }

    @Test fun tintNeverDropsTextOrAccentBelowTheThemeFloor() {
        val themes = listOf(
            Triple(Color.White, Color(0xFF1A1A1A), Color(0xFF6B6B6B)),
            Triple(Color(0xFF111418), Color(0xFFE8ECF0), Color(0xFF9AA3AE))
        )
        val covers = buildList<Color> {
            for (r in 0..255 step 51) for (g in 0..255 step 51) for (b in 0..255 step 51) add(Color(r, g, b))
        }
        for ((base, text, muted) in themes) {
            for (cover in covers) {
                val result = coverSurface(base, cover, text, muted, accent, FULL_COVER_TINT)
                assertTrue(
                    "text on ${result.surface}",
                    contrastRatio(result.text, result.surface) >= minOf(MinTextContrast, contrastRatio(text, base))
                )
                assertTrue(
                    "muted on ${result.surface}",
                    contrastRatio(result.muted, result.surface) >= minOf(MinTextContrast, contrastRatio(muted, base))
                )
                assertTrue(
                    "accent on ${result.surface}",
                    contrastRatio(accent, result.surface) >= minOf(MinAccentContrast, contrastRatio(accent, base))
                )
            }
        }
    }
}
