package com.beykus.beygram.ui.screens.music

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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
        compose.setContent {
            SideEffect { compositionCount++ }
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

        val initialCompositions = compose.runOnIdle {
            assertTrue(0f in drawnPhases)
            phase.floatValue = 1.5f
            compositionCount
        }
        compose.runOnIdle {
            assertTrue("Changing the signal actually redraws the ribbons", 1.5f in drawnPhases)
            assertEquals(initialCompositions, compositionCount)
        }
    }
}
