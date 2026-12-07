package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draw-side check for C1: the played fill and the thumb are positioned from the fraction passed at draw time, so an
 * interpolated tick can repaint the track without recomposing anything above the canvas. One render, no FPS claim.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSeekTrackDrawTest {
    private val canvasWidth = 360
    private val canvasHeight = 24
    private val paddingPx = 10f
    private val thumbRadiusPx = 7f

    @Test
    fun aLaterInterpolatedFractionDrawsTheFillFurtherRight() {
        val quarter = playedEndPx(0.25f)
        val half = playedEndPx(0.5f)

        assertEquals(expectedThumbEndPx(0.25f), quarter.toFloat(), 2f)
        assertEquals(expectedThumbEndPx(0.5f), half.toFloat(), 2f)
        assertTrue("a later frame must move the fill to the right", half > quarter)
    }

    @Test
    fun zeroFractionKeepsTheThumbAtTheTrackStart() {
        assertEquals(expectedThumbEndPx(0f), playedEndPx(0f).toFloat(), 2f)
    }

    private fun expectedThumbEndPx(fraction: Float): Float =
        paddingPx + (canvasWidth - paddingPx * 2f) * fraction + thumbRadiusPx

    private fun playedEndPx(fraction: Float): Int {
        val image = ImageBitmap(canvasWidth, canvasHeight)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(image),
            size = Size(canvasWidth.toFloat(), canvasHeight.toFloat())
        ) {
            drawSeekBarTrack(
                playedFraction = fraction,
                bufferedFraction = 0f,
                enabled = true,
                dividerColor = Color.Black,
                accentColor = Color.Red,
                surfaceColor = Color.Black,
                textSecondaryColor = Color.Black,
                paddingPx = paddingPx,
                trackHeightPx = 4f,
                thumbRadiusPx = thumbRadiusPx
            )
        }
        val pixels = image.toPixelMap()
        val row = canvasHeight / 2
        for (x in canvasWidth - 1 downTo 0) {
            val color = pixels[x, row]
            if (color.red > 0.75f && color.green < 0.25f && color.blue < 0.25f && color.alpha > 0.5f) return x
        }
        return -1
    }
}
