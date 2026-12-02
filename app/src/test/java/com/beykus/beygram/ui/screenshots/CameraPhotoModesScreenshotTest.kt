package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.chat.CameraPhotoMode
import com.beykus.beygram.ui.screens.chat.CameraPhotoModeChips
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
class CameraPhotoModesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyOffersThePhotoModesProvidedByTheSession() {
        val selected = mutableStateOf(CameraPhotoMode.Standard)
        compose.setContent {
            Box(Modifier.size(360.dp, 80.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                CameraPhotoModeChips(listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail, CameraPhotoMode.Night), selected.value) {
                    selected.value = it
                }
            }
        }
        compose.onNodeWithContentDescription("Retouch").assertDoesNotExist()
        compose.onNodeWithContentDescription("Night").performClick().assertIsSelected()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_photo_modes.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_photo_modes.png")
        }
    }
}
