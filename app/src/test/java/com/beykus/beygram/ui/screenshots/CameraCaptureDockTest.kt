package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.CameraCaptureDock
import com.beykus.beygram.ui.screens.chat.CameraChromeBottomLayout
import com.beykus.beygram.ui.screens.chat.CameraPhotoFlash
import com.beykus.beygram.ui.screens.chat.CameraPhotoMode
import com.beykus.beygram.ui.screens.chat.CameraQuickSettingsPanel
import com.beykus.beygram.ui.screens.chat.CameraSettingsToggle
import com.beykus.beygram.ui.screens.chat.CameraSwitchControl
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h640dp-xhdpi", application = Application::class)
class CameraCaptureDockTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun openingGlassSettingsKeepsShutterAndSwitchAnchoredAtLargeFontScale() {
        val showNotice = mutableStateOf(false)
        val showSwitch = mutableStateOf(true)
        setContent(DesignStyle.LiquidGlass) { showNotice.value to showSwitch.value }
        val shutter = compose.onNodeWithTag("test-shutter")
        val dockRoot = compose.onNodeWithTag("camera-viewport").fetchSemanticsNode().boundsInRoot
        val initial = shutter.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val toggle = compose.onNodeWithContentDescription("Open camera settings")
        toggle.assertIsDisplayed()
        val left = toggle.fetchSemanticsNode().boundsInRoot
        val right = compose.onNodeWithContentDescription("Switch camera")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(left.right <= initial.left)
        assertTrue(right.left >= initial.right)
        assertEquals(dockRoot.center.x, initial.center.x, 1f)
        assertEquals(dockRoot.bottom, initial.bottom, 1f)
        compose.onNodeWithText("Camera settings").assertDoesNotExist()

        toggle.performClick()
        compose.onNodeWithText("Camera settings").assertIsDisplayed()
        assertEquals(initial, shutter.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("Close camera settings").performClick()
        compose.onNodeWithText("Camera settings").assertDoesNotExist()

        compose.runOnIdle { showNotice.value = true }
        compose.onNodeWithText("Capture failed. Try again.").assertIsDisplayed()
        assertEquals(initial, shutter.fetchSemanticsNode().boundsInRoot)

        compose.runOnIdle { showSwitch.value = false }
        compose.onNodeWithContentDescription("Switch camera").assertDoesNotExist()
        assertEquals(initial, shutter.fetchSemanticsNode().boundsInRoot)
    }

    private fun setContent(style: DesignStyle, state: () -> Pair<Boolean, Boolean>) {
        compose.setContent {
            val density = LocalDensity.current
            var expanded by remember { mutableStateOf(false) }
            val (showNotice, showSwitch) = state()
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                BeyGramTheme(
                    darkTheme = true,
                    tokens = DarkTokens,
                    design = designFor(style, GlassQuality.Balanced)
                ) {
                    Box(Modifier.size(280.dp, 320.dp).testTag("camera-viewport")) {
                        CameraChromeBottomLayout(
                            panel = {
                                if (expanded) {
                                    CameraQuickSettingsPanel(
                                        mode = CameraCaptureMode.Photo,
                                        photoModes = listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail),
                                        photoMode = CameraPhotoMode.Standard,
                                        timerSeconds = 3,
                                        photoFlashModes = listOf(CameraPhotoFlash.Off, CameraPhotoFlash.Auto),
                                        photoFlash = CameraPhotoFlash.Auto,
                                        compactVideo = false,
                                        boundVideoProfile = null,
                                        videoLimitSeconds = 60,
                                        estimatedVideoSeconds = null,
                                        availableCameras = emptyList(),
                                        selectedCamera = null,
                                        onSelectPhotoMode = {},
                                        onNextTimer = {},
                                        onCyclePhotoFlash = {},
                                        onSelectCompactVideo = {},
                                        onSetVideoLimit = {},
                                        onSelectCamera = {}
                                    )
                                }
                            }
                        ) {
                            CameraCaptureDock(
                                settings = { CameraSettingsToggle(expanded) { expanded = !expanded } },
                                shutter = { Box(Modifier.size(76.dp).testTag("test-shutter")) },
                                switchCamera = {
                                    if (showSwitch) {
                                        CameraSwitchControl(enabled = true, recording = false, front = false) {}
                                    }
                                }
                            ) {
                                if (showNotice) Text("Capture failed. Try again.")
                            }
                        }
                    }
                }
            }
        }
    }
}
