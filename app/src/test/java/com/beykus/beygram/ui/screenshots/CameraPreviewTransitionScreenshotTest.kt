package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraPreviewCurtain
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
class CameraPreviewTransitionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun retryAppearsOnlyAfterFailure() {
        val failed = mutableStateOf(true)
        compose.setContent {
            Box(Modifier.size(360.dp, 280.dp).background(Color.DarkGray)) {
                CameraPreviewCurtain(ready = false, failed = failed.value) { failed.value = false }
            }
        }
        compose.onNodeWithText("Retry camera").assertExists()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_preview_retry.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_preview_retry.png")
        }
        compose.onNodeWithText("Retry camera").performClick().assertDoesNotExist()
    }
}
