package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.data.media.camera.CameraVideoShutterState
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.CameraAudioPermissionNotice
import com.beykus.beygram.ui.screens.chat.CameraCaptureDock
import com.beykus.beygram.ui.screens.chat.CameraModeSwitch
import com.beykus.beygram.ui.screens.chat.CameraSettingsToggle
import com.beykus.beygram.ui.screens.chat.CameraShutterFace
import com.beykus.beygram.ui.screens.chat.CameraSwitchControl
import com.beykus.beygram.ui.screens.chat.cameraPermissionNeedsSettings
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production camera controls over a synthetic colour target. No CameraX binding, permission prompt, account or media. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class CameraAudioPermissionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun videoModeAndSilentShutterStayIndependentFromMicrophonePermission() {
        val mode = mutableStateOf(CameraCaptureMode.Photo)
        val pending = mutableStateOf(false)
        val granted = mutableStateOf(false)
        val settings = mutableStateOf(false)
        val takeActive = mutableStateOf(false)
        var requests = 0
        var openedSettings = 0
        var shutterPresses = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                PermissionScene(
                    width = 260.dp, height = 460.dp, mode = mode.value, granted = granted.value,
                    pending = pending.value, needsSettings = settings.value, takeActive = takeActive.value,
                    onSelectMode = { mode.value = it }, onShutter = { shutterPresses++ },
                    onRequest = { requests++; pending.value = true }, onSettings = { openedSettings++ },
                )
            }
        }
        val action = compose.onNodeWithTag("camera_audio_permission_action")
        action.assertDoesNotExist()
        val video = compose.onNodeWithText("Видео")
        video.performClick()
        video.performClick()
        action.assertIsDisplayed()
        assertEquals(0, requests)
        compose.onNodeWithContentDescription(ShutterLabel).assertIsDisplayed().performClick()
        assertEquals(1, shutterPresses)
        assertEquals(0, requests)

        action.performClick()
        action.assertIsNotEnabled()
        assertEquals(1, requests)
        compose.runOnIdle {
            pending.value = false
            settings.value = cameraPermissionNeedsSettings(granted = false, showRationale = true)
        }
        compose.onNodeWithText("Разрешить микрофон").assertIsDisplayed()
        action.performClick()
        assertEquals(2, requests)
        compose.runOnIdle {
            pending.value = false
            settings.value = cameraPermissionNeedsSettings(granted = false, showRationale = false)
        }
        compose.onNodeWithText("Открыть настройки").assertIsDisplayed().performClick()
        assertEquals(1, openedSettings)
        assertEquals(2, requests)
        compose.runOnIdle { takeActive.value = true }
        action.assertDoesNotExist()
        compose.onNodeWithContentDescription(SilentVideoExplanation).assertExists()
        compose.runOnIdle { takeActive.value = false; granted.value = true }
        action.assertDoesNotExist()
        compose.onNodeWithContentDescription(SilentVideoExplanation).assertDoesNotExist()
    }

    @Test
    fun portraitShowsOptionalAudioAndSettingsRecoveryWithoutMovingTheShutter() {
        val needsSettings = mutableStateOf(false)
        compose.setContent {
            PermissionScene(
                width = 360.dp, height = 780.dp, mode = CameraCaptureMode.Video, granted = false,
                pending = false, needsSettings = needsSettings.value, takeActive = false,
                onSelectMode = {}, onShutter = {}, onRequest = {}, onSettings = {},
            )
        }
        val shutter = compose.onNodeWithContentDescription(ShutterLabel)
        val shutterBounds = shutter.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Разрешить микрофон").assertIsDisplayed()
        capture("offer")
        compose.runOnIdle { needsSettings.value = true }
        compose.onNodeWithText("Открыть настройки").assertIsDisplayed()
        assertEquals(shutterBounds, shutter.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        capture("settings")
    }

    private fun capture(state: String) {
        if (System.getProperty("roborazzi.test.record") != "true" &&
            System.getProperty("roborazzi.test.compare") != "true") return
        val path = "build/outputs/roborazzi/review/camera-audio-permission-ru-$state.png"
        File(path).parentFile?.mkdirs()
        compose.onNodeWithTag("camera_audio_permission_portrait").captureRoboImage(path)
    }

    @Composable
    private fun PermissionScene(
        width: Dp, height: Dp,
        mode: CameraCaptureMode, granted: Boolean, pending: Boolean,
        needsSettings: Boolean, takeActive: Boolean,
        onSelectMode: (CameraCaptureMode) -> Unit, onShutter: () -> Unit,
        onRequest: () -> Unit, onSettings: () -> Unit,
    ) {
        BeyGramTheme(darkTheme = true, tokens = DarkTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
            Box(
                Modifier.size(width, height).testTag("camera_audio_permission_portrait")
                    .background(Brush.verticalGradient(listOf(Color(0xFF586875), Color(0xFF181F28)))),
                contentAlignment = Alignment.BottomCenter,
            ) {
                CameraChromeFixture(
                    mode, granted, pending, needsSettings, takeActive, onSelectMode, onShutter, onRequest, onSettings
                )
            }
        }
    }

    @Composable
    private fun CameraChromeFixture(
        mode: CameraCaptureMode, granted: Boolean, pending: Boolean, needsSettings: Boolean, takeActive: Boolean,
        onSelectMode: (CameraCaptureMode) -> Unit, onShutter: () -> Unit,
        onRequest: () -> Unit, onSettings: () -> Unit,
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            CameraCaptureDock(
                settings = { CameraSettingsToggle(false) {} },
                shutter = { CameraShutterFace(mode == CameraCaptureMode.Video, CameraVideoShutterState.Start, ShutterLabel, true, onShutter) },
                switchCamera = { CameraSwitchControl(enabled = true, recording = false, front = false, onSwitch = {}) },
            ) {
                CameraAudioPermissionNotice(mode, granted, needsSettings, pending, takeActive, onRequest, onSettings)
                CameraModeSwitch(mode, onSelectMode)
            }
        }
    }

    private companion object {
        const val ShutterLabel = "Тестовый затвор"
        const val SilentVideoExplanation = "Без доступа к микрофону видео запишется без звука."
    }
}
