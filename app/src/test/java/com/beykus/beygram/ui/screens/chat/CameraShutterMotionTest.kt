package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.media.camera.CameraVideoShutterState
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionPreset
import com.beykus.beygram.ui.motion.MotionSettings
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraShutterMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun redFaceMorphsButStopIsImmediatelyActionableAndTheTargetNeverMoves() {
        val fixture = mount()
        val bounds = shutterBounds("Start recording")
        val start = frame(bounds)
        assertDiameter(44, bounds, start)
        assertFalse(start.cornerIsRed)

        transition(fixture)
        val stopBounds = shutterBounds("Stop recording")
        assertEquals(bounds, stopBounds)
        val stop = compose.onNodeWithContentDescription("Stop recording")
        stop.assertIsEnabled().assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        compose.runOnIdle { assertEquals(1, fixture.clicks) }

        // Motion is currently frozen at or near the first frame; advance only partway.
        compose.mainClock.advanceTimeBy(48)
        assertEquals(bounds, shutterBounds("Stop recording"))
        val middle = frame(bounds)
        compose.mainClock.advanceTimeBy(600)
        assertEquals(bounds, shutterBounds("Stop recording"))
        val end = frame(bounds)
        assertDiameter(26, bounds, end)
        assertTrue(end.cornerIsRed)
        assertTrue("Expected a visible intermediate shutter size", middle.redWidth in (end.redWidth + 2)..(start.redWidth - 2))
    }

    @Test
    fun motionOffShowsTheStopShapeOnTheFirstFrame() = assertImmediateStop(motionOff = true, reduced = false)

    @Test
    fun systemReducedMotionShowsTheStopShapeOnTheFirstFrame() = assertImmediateStop(motionOff = false, reduced = true)

    private fun assertImmediateStop(motionOff: Boolean, reduced: Boolean) {
        val fixture = mount(motionOff, reduced)
        val bounds = shutterBounds("Start recording")
        assertDiameter(44, bounds, frame(bounds))
        transition(fixture)
        assertEquals(bounds, shutterBounds("Stop recording"))
        val firstStopFrame = frame(bounds)
        assertDiameter(26, bounds, firstStopFrame)
        assertTrue(firstStopFrame.cornerIsRed)
        compose.mainClock.advanceTimeBy(48)
        assertEquals(firstStopFrame, frame(bounds))
    }

    private fun transition(fixture: Fixture) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { Snapshot.withMutableSnapshot { fixture.stopping.value = true } }
        compose.waitForIdle()
        // The first clock tick can schedule recomposition before the updated semantics are
        // observable. Sample the first frame that actually shows Stop, not the old Start frame.
        repeat(2) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            if (compose.onAllNodesWithContentDescription("Stop recording").fetchSemanticsNodes().size == 1) return
        }
        error("Stop was not available after the resumed composition frames")
    }

    private fun shutterBounds(description: String): Rect = compose.onNodeWithContentDescription(description)
        .assertWidthIsEqualTo(76.dp).assertHeightIsEqualTo(76.dp)
        .fetchSemanticsNode().boundsInRoot

    private class Fixture {
        val stopping = mutableStateOf(false)
        var clicks = 0
    }

    private lateinit var hostView: View

    private fun mount(motionOff: Boolean = false, reduced: Boolean = false): Fixture =
        Fixture().also { fixture ->
            val settings = MotionSettings().withPreset(if (motionOff) MotionPreset.Off else MotionPreset.Balanced)
            compose.setContent {
                hostView = LocalView.current
                BeyGramTheme(darkTheme = true) {
                    CompositionLocalProvider(
                        LocalMotionSettings provides settings,
                        LocalSystemReducedMotion provides reduced
                    ) {
                        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                            val stopping = fixture.stopping.value
                            CameraShutterFace(
                                video = true,
                                videoShutter = if (stopping) CameraVideoShutterState.Stop else CameraVideoShutterState.Start,
                                description = if (stopping) "Stop recording" else "Start recording",
                                enabled = true,
                                onShutter = { fixture.clicks++ }
                            )
                        }
                    }
                }
            }
        }

    private data class FacePixels(val redWidth: Int, val cornerIsRed: Boolean)

    // Read the real rendered component, not a second implementation of its animated state.
    private fun frame(bounds: Rect): FacePixels = compose.runOnIdle {
        val bitmap = Bitmap.createBitmap(hostView.width, hostView.height, Bitmap.Config.ARGB_8888)
        try {
            hostView.draw(Canvas(bitmap))
            val centerX = bounds.center.x.roundToInt()
            val centerY = bounds.center.y.roundToInt()
            fun isShutterRed(x: Int, y: Int) = bitmap.getPixel(x, y) == 0xFFE53935.toInt()
            val redWidth = (bounds.left.roundToInt() until bounds.right.roundToInt()).count {
                isShutterRed(it, centerY)
            }
            // At 40% of the diameter on both axes, a circle has no fill, the stop square does.
            val diagonal = (redWidth * 0.4f).roundToInt()
            FacePixels(redWidth, redWidth > 0 && isShutterRed(centerX + diagonal, centerY + diagonal))
        } finally {
            bitmap.recycle()
        }
    }

    private fun assertDiameter(expectedDp: Int, bounds: Rect, pixels: FacePixels) {
        val expected = (bounds.width * expectedDp / 76f).roundToInt()
        assertTrue("Expected about $expected red pixels, got ${pixels.redWidth}", pixels.redWidth in (expected - 2)..(expected + 2))
    }
}
