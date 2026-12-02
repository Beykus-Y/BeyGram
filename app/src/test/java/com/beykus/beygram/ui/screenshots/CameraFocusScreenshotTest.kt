package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraExposure
import com.beykus.beygram.ui.screens.chat.CameraFocusControls
import com.beykus.beygram.ui.screens.chat.CameraFocusIndicator
import com.beykus.beygram.ui.screens.chat.CameraFocusStatus
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraFocusScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun focusShowsExposureAndResetForSupportedCamera() {
        val exposure = mutableIntStateOf(2)
        compose.setContent {
            Box(Modifier.size(360.dp, 280.dp).background(Color(0xFF353B42))) {
                CameraFocusControls(
                    CameraFocusIndicator(Offset(310f, 230f), 1L, CameraFocusStatus.Focused),
                    CameraExposure(-3..3, exposure.intValue)
                ) { exposure.intValue = it }
            }
        }
        compose.onNodeWithContentDescription("Focus locked").assertExists()
        compose.onNodeWithContentDescription("Exposure").assertExists()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_focus_exposure.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_focus_exposure.png")
        }
        compose.onNodeWithContentDescription("Reset exposure").performClick()
        compose.runOnIdle { assertEquals(0, exposure.intValue) }
    }

    @Test
    fun fixedExposureDoesNotRenderAdjustment() {
        compose.setContent {
            CameraFocusControls(CameraFocusIndicator(Offset(40f, 40f), 1L, CameraFocusStatus.Metered), null) {}
        }
        compose.onNodeWithContentDescription("Exposure metered").assertExists()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }
}
