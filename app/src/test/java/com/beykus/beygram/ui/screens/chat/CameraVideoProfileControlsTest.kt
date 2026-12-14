package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.beykus.beygram.R
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.ui.screens.chat.CameraCaptureController.VideoProfile
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraVideoProfileControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun qualityControlsAreDisabledUntilTheActiveCameraCanApplyThem() {
        val previewReady = mutableStateOf(false)
        val compact = mutableStateOf(false)
        val manual = mutableStateOf<VideoProfile?>(null)
        val actions = mutableListOf<String>()
        val resources = RuntimeEnvironment.getApplication().resources
        val auto = resources.getString(R.string.camera_video_auto)
        val compactLabel = resources.getString(R.string.camera_video_compact)

        compose.setContent {
            BeyGramTheme(darkTheme = true) {
                CameraQuickSettingsPanel(
                    mode = CameraCaptureMode.Video,
                    photoModes = emptyList(),
                    photoMode = CameraPhotoMode.Standard,
                    timerSeconds = 0,
                    photoFlashModes = emptyList(),
                    photoFlash = CameraPhotoFlash.Off,
                    compactVideo = compact.value,
                    boundVideoProfile = manual.value,
                    videoLimitSeconds = 60,
                    estimatedVideoSeconds = null,
                    onSelectPhotoMode = {},
                    onNextTimer = {},
                    onCyclePhotoFlash = {},
                    onSelectCompactVideo = { value ->
                        actions += if (value) "Compact" else "Auto"
                        compact.value = value
                        manual.value = null
                    },
                    onSetVideoLimit = {},
                    manualVideoProfile = manual.value,
                    manualVideoProfiles = listOf(VideoProfile.Hd),
                    onSelectManualVideoProfile = { value ->
                        actions += "Manual"
                        compact.value = false
                        manual.value = value
                    },
                    videoProfilesEnabled = previewReady.value,
                )
            }
        }

        listOf(auto, compactLabel, "720p").forEach { label ->
            compose.onNodeWithContentDescription(label).assertIsNotEnabled().performTouchInput { click() }
        }
        compose.runOnIdle {
            assertEquals(emptyList<String>(), actions)
            previewReady.value = true
        }

        compose.onNodeWithContentDescription(compactLabel).assertIsEnabled().performClick().assertIsSelected()
        compose.onNodeWithContentDescription(auto).assertIsEnabled().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("720p").assertIsEnabled().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(listOf("Compact", "Auto", "Manual"), actions) }
    }
}
