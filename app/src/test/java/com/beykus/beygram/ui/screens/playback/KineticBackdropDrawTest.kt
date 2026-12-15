package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.beykus.beygram.ui.theme.BeyGramTokens
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The cover wash is a scene-level layer, not a rect inside the lyric padding: its first row has one colour across the
 * full width, so neither the top nor the side edges show an inset. The same check runs for light and dark themes, and a
 * track switch never paints the previous record's palette at an edge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KineticBackdropDrawTest {
    private val cover = Color(0xFF3B5BDB)
    private val nextCover = Color(0xFF9B1B30)

    @Test
    fun theWashReachesBothSideEdgesInTheLightTheme() {
        assertWashEdges(LightTokens, "light")
    }

    @Test
    fun theWashReachesBothSideEdgesInTheDarkTheme() {
        assertWashEdges(DarkTokens, "dark")
    }

    @Test
    fun aTrackSwitchKeepsThePreviousPaletteOutOfTheEdges() {
        val tokens = LightTokens
        val previousWash = washFor(tokens, cover)
        val ownWash = washFor(tokens, nextCover)
        assertNotNull(previousWash)
        assertNotNull(ownWash)
        assertTrue("the two tracks must resolve different washes", previousWash != ownWash)

        // The new track asks for the previous record's ambient: the scene must stay on the theme surface.
        val staleAmbient = kineticSceneAmbient("track-b", "track-a", coverAmbientColor(tokens.surface, cover))
        val staleWash = kineticBackdropColor(tokens.surface, staleAmbient, tokens.text, tokens.accent)
        assertNull(staleWash)
        val stale = render(tokens.surface, kineticBackdropBrush(tokens.surface, staleWash))
        assertColorClose(tokens.surface, stale[0, 0], "stale top edge")
        assertColorClose(tokens.surface, stale[stale.width - 1, 0], "stale side edge")

        // Its own resolved palette fills the full scene width.
        val ownAmbient = kineticSceneAmbient("track-b", "track-b", coverAmbientColor(tokens.surface, nextCover))
        val ownResolved = kineticBackdropColor(tokens.surface, ownAmbient, tokens.text, tokens.accent)
        assertNotNull(ownResolved)
        val own = render(tokens.surface, kineticBackdropBrush(tokens.surface, ownResolved))
        assertColorClose(ownResolved!!, own[0, 0], "new track top edge")
        assertColorClose(ownResolved, own[own.width - 1, 0], "new track side edge")
    }

    private fun assertWashEdges(tokens: BeyGramTokens, label: String) {
        val wash = washFor(tokens, cover)
        assertNotNull("$label wash", wash)
        val pixels = render(tokens.surface, kineticBackdropBrush(tokens.surface, wash))

        for (x in 0 until pixels.width) {
            assertColorClose(wash!!, pixels[x, 0], "$label top edge at x=$x")
        }
        assertColorClose(tokens.surface, pixels[0, pixels.height - 1], "$label bottom edge")
    }

    private fun washFor(tokens: BeyGramTokens, source: Color): Color? =
        kineticBackdropColor(
            tokens.surface,
            coverAmbientColor(tokens.surface, source),
            tokens.text,
            tokens.accent,
        )

    private fun render(surface: Color, brush: Brush?): androidx.compose.ui.graphics.PixelMap {
        val width = 9
        val height = 120
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(image),
            size = Size(width.toFloat(), height.toFloat()),
        ) {
            drawRect(color = surface)
            drawKineticSceneBackdrop(brush, alpha = 1f)
        }
        return image.toPixelMap()
    }

    private fun assertColorClose(expected: Color, actual: Color, label: String) {
        val tolerance = 2f / 255f
        assertEquals("$label red", expected.red, actual.red, tolerance)
        assertEquals("$label green", expected.green, actual.green, tolerance)
        assertEquals("$label blue", expected.blue, actual.blue, tolerance)
    }
}
