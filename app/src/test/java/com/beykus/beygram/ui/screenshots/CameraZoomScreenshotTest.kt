package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraZoomChips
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
class CameraZoomScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsOnlyTheProvidedRatiosAndSelectsAnAvailableRatio() {
        val ratio = mutableFloatStateOf(1f)
        compose.setContent {
            Box(Modifier.size(360.dp, 80.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraZoomChips(listOf(1f, 2f, 3f), ratio.floatValue) { ratio.floatValue = it }
            }
        }
        compose.onNodeWithContentDescription("1.0×").assertIsSelected()
        compose.onNodeWithContentDescription("0.5×").assertDoesNotExist()
        compose.onNodeWithContentDescription("2.0×").performClick().assertIsSelected()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_zoom_choices.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_zoom_choices.png")
        }
    }
}
