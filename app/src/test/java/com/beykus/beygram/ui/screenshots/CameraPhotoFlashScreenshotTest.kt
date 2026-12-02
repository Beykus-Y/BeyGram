package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraPhotoFlash
import com.beykus.beygram.ui.screens.chat.CameraPhotoFlashChip
import com.beykus.beygram.ui.screens.chat.cameraPhotoFlashModes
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
class CameraPhotoFlashScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun frontScreenLightIsAnExplicitChoice() {
        val options = cameraPhotoFlashModes(front = true, hasFlashUnit = false, hasWindowOverlay = true)
        val mode = mutableStateOf(options.first())
        compose.setContent {
            Box(Modifier.size(360.dp, 72.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraPhotoFlashChip(mode.value) { mode.value = options.last() }
            }
        }
        compose.onNodeWithContentDescription("Flash off").performClick()
        compose.onNodeWithContentDescription("Screen light").assertExists()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_screen_light.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_screen_light.png")
        }
    }

    @Test
    fun hardwareAndScreenCapabilitiesStayIndependent() {
        assertEquals(
            listOf(CameraPhotoFlash.Off, CameraPhotoFlash.Auto, CameraPhotoFlash.On),
            cameraPhotoFlashModes(front = false, hasFlashUnit = true, hasWindowOverlay = false)
        )
        assertEquals(
            listOf(CameraPhotoFlash.Off),
            cameraPhotoFlashModes(front = true, hasFlashUnit = false, hasWindowOverlay = false)
        )
    }
}
