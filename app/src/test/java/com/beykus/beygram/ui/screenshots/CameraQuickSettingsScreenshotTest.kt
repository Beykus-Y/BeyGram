package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.screens.chat.CameraCaptureController
import com.beykus.beygram.ui.screens.chat.CameraPhotoFlash
import com.beykus.beygram.ui.screens.chat.CameraPhotoMode
import com.beykus.beygram.ui.screens.chat.CameraQuickSettingsPanel
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production quick-settings panel across every supported style, both brightnesses, and a narrow phone viewport. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h640dp-xhdpi", application = Application::class)
class CameraQuickSettingsScreenshotTest(
    private val style: DesignStyle,
    private val dark: Boolean,
    private val modeName: String
) {
    private val mode get() = CameraCaptureMode.valueOf(modeName)
    @get:Rule val compose = createComposeRule()

    @Test
    fun panelUsesTheActiveStyleAndKeepsControlsReadable() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val backdrop = rememberGlassBackdrop()
                val selectedDuration = remember { mutableIntStateOf(60) }
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                  Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(0xFF101010), Color(0xFFE8E8E8), Color(0xFF26364A)))
                        ).glassBackdropSource(backdrop)
                    ) {}
                    Box(
                        Modifier.fillMaxSize().padding(12.dp),
                        contentAlignment = androidx.compose.ui.Alignment.BottomCenter
                    ) {
                    CameraQuickSettingsPanel(
                        mode = mode,
                        photoModes = listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail, CameraPhotoMode.Hdr, CameraPhotoMode.Night),
                        photoMode = CameraPhotoMode.Detail,
                        timerSeconds = 3,
                        photoFlashModes = listOf(CameraPhotoFlash.Off, CameraPhotoFlash.Auto, CameraPhotoFlash.On),
                        photoFlash = CameraPhotoFlash.Auto,
                        compactVideo = false,
                        boundVideoProfile = CameraCaptureController.VideoProfile.FullHd,
                        videoLimitSeconds = selectedDuration.intValue,
                        estimatedVideoSeconds = 45,
                        availableCameras = emptyList(),
                        selectedCamera = null,
                        onSelectPhotoMode = {},
                        onNextTimer = {},
                        onCyclePhotoFlash = {},
                        onSelectCompactVideo = {},
                        onSetVideoLimit = { selectedDuration.intValue = it },
                        onSelectCamera = {}
                    )
                    }
                  }
                }
            }
        }
        compose.onNodeWithText("Camera settings").assertExists()
        if (mode == CameraCaptureMode.Photo) {
            compose.onNodeWithContentDescription("Detail").assertIsSelected()
            compose.onNodeWithContentDescription("Night").assertExists()
            compose.onNodeWithContentDescription("Retouch").assertDoesNotExist()
        } else {
            compose.onNodeWithContentDescription("Duration: 10:00").performClick()
            compose.onNodeWithContentDescription("Duration: 10:00").assertIsSelected()
            compose.onNodeWithText("Estimated at selected quality: up to 0:45").assertExists()
        }
        compose.waitForIdle()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage(goldenPath())
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/${goldenPath().substringAfter("src/test/screenshots/")}")
        }
    }

    private fun goldenPath() = "src/test/screenshots/camera_quick_settings_${style.name}_${if (mode == CameraCaptureMode.Photo) "photo" else "video"}_${if (dark) "dark" else "light"}.png"

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}_{2}")
        fun cases(): List<Array<Any>> = DesignStyle.entries.flatMap { style ->
            listOf(false, true).flatMap { dark ->
                CameraCaptureMode.entries.map { mode -> arrayOf<Any>(style, dark, mode.name) }
            }
        }
    }
}
