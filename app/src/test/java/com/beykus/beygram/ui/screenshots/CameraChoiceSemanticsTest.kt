package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.camera.core.CameraInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.CameraCaptureController
import com.beykus.beygram.ui.screens.chat.CameraZoomControls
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
@Config(sdk = [34], qualifiers = "en-rUS-w280dp-h420dp-xhdpi", application = Application::class)
class CameraChoiceSemanticsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cameraChoicesUseNeutralNamesAndExposeTheSelectedOption() {
        val cameras = listOf(
            CameraCaptureController.CameraChoice(cameraInfo(), 1),
            CameraCaptureController.CameraChoice(cameraInfo(), 2),
        )
        val active = mutableStateOf(cameras.first())
        val choices = mutableStateOf(cameras)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                BeyGramTheme(
                    darkTheme = false,
                    tokens = LightTokens,
                    design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced),
                ) {
                    CameraZoomControls(
                        ratios = listOf(1f, 2f, 3f),
                        current = 1f,
                        availableCameras = choices.value,
                        selectedCamera = active.value,
                        onSelectCamera = { active.value = it },
                        onZoomBy = {},
                        onSelect = { error("Selecting a camera must not change the ratio") },
                    )
                }
            }
        }

        val anchor = compose.onNodeWithContentDescription("Zoom controls").assertIsDisplayed()
        compose.onNodeWithText("Available cameras").assertDoesNotExist()
        anchor.performClick()
        compose.onNodeWithText("Available cameras").assertIsDisplayed()
        compose.onNodeWithContentDescription("Camera 1").assertIsSelected()
        compose.onNodeWithContentDescription("Camera 2").assertIsDisplayed().performClick()
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1.0×, Camera 2"))
        anchor.performClick()
        compose.onNodeWithContentDescription("Camera 2").assertIsSelected()
        compose.onAllNodesWithText("Lens").assertCountEquals(0)
        compose.runOnIdle { choices.value = listOf(active.value) }
        compose.onNodeWithText("Available cameras").assertDoesNotExist()
        compose.onNodeWithText("Zoom presets").assertExists()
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
