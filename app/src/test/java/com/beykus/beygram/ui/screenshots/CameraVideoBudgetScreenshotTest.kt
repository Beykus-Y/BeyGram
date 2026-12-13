package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraCaptureController
import com.beykus.beygram.ui.screens.chat.CameraVideoProfileChips
import com.beykus.beygram.ui.screens.chat.CameraVideoStorageEstimate
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraVideoBudgetScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun warnsWhenTheSelectionWillRunOutOfSpaceBeforeTheRequestedTime() {
        compose.setContent {
            Box(Modifier.size(360.dp, 72.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraVideoStorageEstimate(estimatedSeconds = 1620, requestedSeconds = 3600)
            }
        }
        compose.onNodeWithText("Estimated at selected quality", substring = true).assertExists()
        if (System.getProperty("roborazzi.test.compare") == "true") {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/CameraVideoStorageEstimate.png")
        }
    }

    @Test
    fun showsTheAutomaticFallbackAndLetsTheUserSelectCompact() {
        val compact = mutableStateOf(false)
        compose.setContent {
            Box(Modifier.size(360.dp, 72.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraVideoProfileChips(
                    compact.value,
                    CameraCaptureController.VideoProfile.Compact,
                    onSelectCompact = { compact.value = it },
                )
            }
        }
        compose.onNodeWithContentDescription("Auto · compact").assertIsSelected()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_video_profiles.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/CameraVideoProfiles.png")
        }
        compose.onNodeWithContentDescription("Compact").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Auto").performClick()
        compose.onNodeWithContentDescription("Auto · compact").assertIsSelected()
    }

    @Test
    fun remainsHiddenWhenTheRequestedTimeFits() {
        compose.setContent { CameraVideoStorageEstimate(estimatedSeconds = 60, requestedSeconds = 60) }
        compose.onNodeWithText("Estimated at selected quality", substring = true).assertDoesNotExist()
    }
}
