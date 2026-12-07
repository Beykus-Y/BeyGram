package com.beykus.beygram.ui.screens.music

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class WaveBackdropDrawTest {
    @get:Rule val compose = createComposeRule()

    @Test fun drawingStillMovesAcrossFramesWithMotionEnabled() {
        val sample = show(reduced = false)
        val first = sample.get()
        assertTrue("The first draw must report a phase", first.isFinite())
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        val later = sample.get()
        assertTrue("Draw phase must stay finite", later.isFinite())
        assertNotEquals("The actual draw phase must move when motion is enabled", first, later)
    }

    @Test fun reducedMotionKeepsTheOriginalStillFrame() {
        val sample = show(reduced = true)
        assertEquals(0f, sample.get(), 0f)
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        assertEquals(0f, sample.get(), 0f)
    }

    private fun show(reduced: Boolean): AtomicReference<Float> {
        val sample = AtomicReference(Float.NaN)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(LocalSystemReducedMotion provides reduced) {
                    WaveBackdrop(
                        color = Color.Magenta,
                        secondary = Color.Cyan,
                        modifier = Modifier.size(160.dp, 80.dp),
                        // Sample the value the path uses; no PixelCopy/capture is needed under Robolectric.
                        onPhaseDrawn = { sample.set(it) },
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        return sample
    }
}
