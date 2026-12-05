package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.camera.core.CameraInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.CameraCaptureController
import com.beykus.beygram.ui.screens.chat.CameraPhotoFlash
import com.beykus.beygram.ui.screens.chat.CameraQuickSettingsPanel
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import java.lang.reflect.Proxy
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** CameraX camera IDs stay neutral choices; they are not presented as measured physical lenses. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS", application = Application::class)
class CameraChoiceSemanticsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cameraChoicesUseNeutralNamesAndExposeTheSelectedOption() {
        val cameras = listOf(
            CameraCaptureController.CameraChoice(cameraInfo(), 1),
            CameraCaptureController.CameraChoice(cameraInfo(), 2),
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = false,
                tokens = LightTokens,
                design = designFor(DesignStyle.Default, GlassQuality.Balanced),
            ) {
                CameraQuickSettingsPanel(
                    mode = CameraCaptureMode.Photo,
                    photoModes = emptyList(),
                    photoMode = com.beykus.beygram.ui.screens.chat.CameraPhotoMode.Standard,
                    timerSeconds = 0,
                    photoFlashModes = listOf(CameraPhotoFlash.Off),
                    photoFlash = CameraPhotoFlash.Off,
                    compactVideo = false,
                    boundVideoProfile = null,
                    videoLimitSeconds = 60,
                    estimatedVideoSeconds = null,
                    availableCameras = cameras,
                    selectedCamera = cameras.first(),
                    onSelectPhotoMode = {},
                    onNextTimer = {},
                    onCyclePhotoFlash = {},
                    onSelectCompactVideo = {},
                    onSetVideoLimit = {},
                    onSelectCamera = {},
                )
            }
        }

        compose.onNodeWithText("Available cameras").assertIsDisplayed()
        compose.onNodeWithContentDescription("Camera 1").assertIsSelected()
        compose.onNodeWithContentDescription("Camera 2").assertIsDisplayed()
        compose.onAllNodesWithText("Lens").assertCountEquals(0)
    }

    private fun cameraInfo(): CameraInfo = Proxy.newProxyInstance(
        CameraInfo::class.java.classLoader,
        arrayOf(CameraInfo::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "SyntheticCameraInfo"
            else -> null
        }
    } as CameraInfo
}
