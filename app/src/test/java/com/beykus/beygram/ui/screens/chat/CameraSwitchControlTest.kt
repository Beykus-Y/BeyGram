package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.theme.BeyGramTheme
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
class CameraSwitchControlTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun recordingExplainsThatTheSwitchWaitsUntilRecordingStops() {
        var switchRequests = 0
        compose.setContent {
            BeyGramTheme(darkTheme = true) {
                Column(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.size(360.dp, 120.dp).background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CameraSwitchControl(enabled = false, recording = true) { switchRequests++ }
                            CameraSwitchRecordingHint(recording = true)
                        }
                    }
                }
            }
        }

        compose.onNodeWithContentDescription("Stop recording to switch cameras").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Stop recording to switch cameras").assertExists()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_switch_recording_fallback.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/CameraSwitchRecordingFallback.png")
        }
        assertEquals(0, switchRequests)
    }

    @Test
    fun idleCameraSwitchRemainsAvailable() {
        var switchRequests = 0
        compose.setContent {
            BeyGramTheme(darkTheme = false) {
                CameraSwitchControl(enabled = true, recording = false) { switchRequests++ }
            }
        }

        compose.onNodeWithContentDescription("Switch camera").assertIsEnabled().performClick()
        assertEquals(1, switchRequests)
    }
}
