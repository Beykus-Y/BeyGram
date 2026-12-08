package com.beykus.beygram.ui.screens.music

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class WaveBackdropDrawPhaseTest {
    @get:Rule val compose = createComposeRule()

    @Test fun phaseChangesReachTheProductionCanvasWithoutACompositionRead() {
        val phase = mutableFloatStateOf(0f)
        val drawnPhases = mutableListOf<Float>()
        var inDraw = false
        var compositionCount = 0
        lateinit var host: View
        compose.setContent {
            val view = LocalView.current
            SideEffect {
                host = view
                compositionCount++
            }
            WaveBackdropRibbons(
                color = Color.Blue,
                secondary = Color.Cyan,
                modifier = Modifier.size(120.dp).drawWithContent {
                    inDraw = true
                    try {
                        drawContent()
                    } finally {
                        inDraw = false
                    }
                },
            ) {
                assertTrue("The animation phase should be read inside the Canvas", inDraw)
                phase.floatValue.also(drawnPhases::add)
            }
        }

        // Robolectric can settle Compose layout without drawing the host view at all.
        // Draw actual AndroidComposeView frames (no direct calls into the phase provider/render helper).
        val before = compose.runOnIdle { host.renderFrame() }
        try {
            val initialCompositions = compose.runOnIdle {
                assertTrue("The initial frame read phase zero", 0f in drawnPhases)
                drawnPhases.clear()
                phase.floatValue = 1.5f
                compositionCount
            }
            compose.mainClock.advanceTimeByFrame()
            val after = compose.runOnIdle { host.renderFrame() }
            try {
                compose.runOnIdle {
                    assertTrue("The new phase is read by the actual Canvas", 1.5f in drawnPhases)
                    assertEquals(initialCompositions, compositionCount)
                    assertFalse("The new phase moves the rendered ribbons", before.sameAs(after))
                }
            } finally {
                after.recycle()
            }
        } finally {
            before.recycle()
        }
    }

    private fun View.renderFrame(): Bitmap {
        check(width > 0 && height > 0) { "The Compose host has not been laid out" }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }
}
