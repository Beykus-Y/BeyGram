package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.screens.chat.CameraExposure
import com.beykus.beygram.ui.screens.chat.CameraFocusControls
import com.beykus.beygram.ui.screens.chat.CameraFocusIndicator
import com.beykus.beygram.ui.screens.chat.CameraFocusStatus
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Synthetic focus/EV viewfinder states across styles, brightness, and live-scene contrast. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraFocusScreenshotTest(
    private val style: DesignStyle,
    private val dark: Boolean,
    private val sceneName: String
) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun focusRailStaysReadableAndAdjustableAcrossScenes() {
        val exposure = mutableIntStateOf(2)
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier.fillMaxSize()
                                .background(sceneBrush(sceneName))
                                .glassBackdropSource(backdrop)
                        )
                        val point = when (sceneName) {
                            "light" -> Offset(70f, 180f)
                            "dark" -> Offset(630f, 650f)
                            else -> Offset(700f, 1450f)
                        }
                        CameraFocusControls(
                            CameraFocusIndicator(point, 1L, CameraFocusStatus.Focused),
                            CameraExposure(-3..3, exposure.intValue)
                        ) { exposure.intValue = it }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Focus locked").assertExists()
        compose.onNodeWithContentDescription("Exposure").assertExists()
        compose.onNodeWithContentDescription("Reset exposure").assertExists()
        compose.runOnIdle {
            val focusBounds = compose.onNodeWithContentDescription("Focus locked").fetchSemanticsNode().boundsInRoot
            val exposureBounds = compose.onNodeWithContentDescription("Exposure").fetchSemanticsNode().boundsInRoot
            assertTrue(
                "The EV rail must not cover the focus frame",
                exposureBounds.left >= focusBounds.right || exposureBounds.right <= focusBounds.left ||
                    exposureBounds.top >= focusBounds.bottom || exposureBounds.bottom <= focusBounds.top
            )
        }
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage(goldenPath())
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/${goldenPath().substringAfter("src/test/screenshots/")}")
        }
        compose.onNodeWithContentDescription("Exposure").performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
            assertEquals(true, setProgress(3f))
        }
        compose.runOnIdle { assertEquals(3, exposure.intValue) }
        compose.onNodeWithContentDescription("Reset exposure").performClick()
        compose.runOnIdle { assertEquals(0, exposure.intValue) }
    }

    @Test
    fun fixedExposureDoesNotRenderAdjustment() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                CameraFocusControls(CameraFocusIndicator(Offset(40f, 40f), 1L, CameraFocusStatus.Metered), null) {}
            }
        }
        compose.onNodeWithContentDescription("Exposure metered").assertExists()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }

    private fun goldenPath() = "src/test/screenshots/camera_focus_exposure_${style.name}_${if (dark) "dark" else "light"}_$sceneName.png"

    private fun sceneBrush(scene: String) = when (scene) {
        "light" -> Brush.verticalGradient(listOf(Color.White, Color(0xFFF2E8D8)))
        "dark" -> Brush.verticalGradient(listOf(Color(0xFF07080A), Color(0xFF222833)))
        else -> Brush.linearGradient(listOf(Color(0xFFEF4F89), Color(0xFF182A67), Color(0xFFE6C746), Color(0xFF10291F)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}_{2}")
        fun cases(): List<Array<Any>> = DesignStyle.entries.flatMap { style ->
            listOf(false, true).flatMap { dark ->
                listOf("light", "dark", "busy").map { scene -> arrayOf<Any>(style, dark, scene) }
            }
        }
    }
}
