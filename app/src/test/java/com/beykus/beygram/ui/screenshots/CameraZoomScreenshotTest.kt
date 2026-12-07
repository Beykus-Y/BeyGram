package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraZoomControls
import com.github.takahirom.roborazzi.captureRoboImage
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
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraZoomScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun presetsAreOnlyInTheMenuAndOnlyOfferedByTheBoundCamera() {
        val ratio = mutableFloatStateOf(1f)
        compose.setContent {
            Box(Modifier.size(360.dp, 80.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraZoomControls(
                    ratios = listOf(1f, 2f, 3f),
                    current = ratio.floatValue,
                    range = 1f..3f,
                    onSetZoom = { ratio.floatValue = it },
                    onZoomBy = {},
                    onSelect = { ratio.floatValue = it },
                )
            }
        }
        val anchor = compose.onNodeWithContentDescription("Zoom controls").assertHasClickAction()
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1.0×"))
        compose.onNodeWithContentDescription("2.0×").assertDoesNotExist()
        anchor.performClick()
        compose.onNodeWithText("Zoom presets").assertExists()
        compose.onNodeWithContentDescription("1.0×").assertIsSelected()
        compose.onNodeWithContentDescription("0.5×").assertDoesNotExist()
        compose.onNodeWithContentDescription("2.0×").performClick()
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2.0×"))
        compose.onNodeWithContentDescription("3.0×").assertDoesNotExist()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_zoom_choices.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_zoom_choices.png")
        }
    }

    @Test
    fun roundedReadoutDoesNotSelectAStationaryPreset() {
        val ratio = mutableFloatStateOf(1.96f)
        compose.setContent {
            Box(Modifier.size(280.dp, 80.dp), contentAlignment = Alignment.Center) {
                CameraZoomControls(
                    ratios = listOf(1f, 2f, 3f),
                    current = ratio.floatValue,
                    range = 1f..3f,
                    onSetZoom = { ratio.floatValue = it },
                    onZoomBy = {},
                    onSelect = { ratio.floatValue = it },
                )
            }
        }
        val anchor = compose.onNodeWithContentDescription("Zoom controls")
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2.0×"))
        anchor.performClick()
        val preset = compose.onNodeWithContentDescription("2.0×")
        preset.assertIsNotSelected()
        compose.runOnIdle { ratio.floatValue = 2f }
        preset.assertIsSelected()
    }

    @Test
    fun continuousZoomDoesNotMoveOrResizeTheReadoutAndStillAcceptsDrag() {
        val ratio = mutableFloatStateOf(1f)
        var zoomBy = 1f
        compose.setContent {
            Box(Modifier.size(280.dp, 80.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraZoomControls(
                    ratios = listOf(1f, 2f, 3f),
                    current = ratio.floatValue,
                    range = 1f..3f,
                    onSetZoom = { ratio.floatValue = it },
                    onZoomBy = { zoomBy *= it },
                    onSelect = { ratio.floatValue = it },
                )
            }
        }
        val anchor = compose.onNodeWithContentDescription("Zoom controls")
        val initialBounds = anchor.fetchSemanticsNode().boundsInRoot
        anchor.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertTrue("The zoom button still accepts upward zoom drags", zoomBy > 1f)
            ratio.floatValue = 1.4f
        }
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1.4×"))
        assertEquals(initialBounds, anchor.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("1.0×").assertDoesNotExist()
        compose.runOnIdle { ratio.floatValue = 2f }
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2.0×"))
        assertEquals(initialBounds, anchor.fetchSemanticsNode().boundsInRoot)
    }
}
