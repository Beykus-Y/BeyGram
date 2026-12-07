package com.beykus.beygram.ui.screens.music

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class WaveBackdropDrawTest {
    @get:Rule val compose = createComposeRule()

    @Test fun drawingStillMovesAcrossFramesWithMotionEnabled() {
        show(reduced = false)
        val first = capture()
        compose.mainClock.advanceTimeBy(1_500)
        val later = capture()
        assertFalse("The wave should move after the canvas starts reading the animated phase", first.contentEquals(later))
    }

    @Test fun reducedMotionKeepsTheOriginalStillFrame() {
        show(reduced = true)
        val first = capture()
        compose.mainClock.advanceTimeBy(1_500)
        assertArrayEquals(first, capture())
    }

    private fun show(reduced: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalSystemReducedMotion provides reduced) {
                BeyGramTheme {
                    WaveBackdrop(
                        color = Color.Magenta,
                        secondary = Color.Cyan,
                        modifier = Modifier.size(160.dp, 80.dp).background(Color.Black).testTag("wave"),
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
    }

    private fun capture(): IntArray {
        val image = compose.onNodeWithTag("wave").captureToImage()
        val pixels = image.toPixelMap()
        return IntArray(image.width * image.height) { index ->
            pixels[index % image.width, index / image.width].toArgb()
        }
    }
}
