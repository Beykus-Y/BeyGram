package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.data.media.cameraZoomRange
import com.beykus.beygram.data.media.cameraZoomShortcuts
import com.beykus.beygram.ui.screens.chat.CameraZoomControls
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The viewfinder exposes only a capability-backed scale, never camera IDs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w280dp-h420dp-xhdpi", application = Application::class)
class CameraChoiceSemanticsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun globalScaleUsesTheReportedMinimumAndNeverShowsCameraIds() {
        val ratio = mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                BeyGramTheme(
                    darkTheme = false,
                    tokens = LightTokens,
                    design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced),
                ) {
                    CameraZoomControls(
                        ratios = cameraZoomShortcuts(0.6f, 6f, listOf(requireNotNull(cameraZoomRange(3f, 1f, 2f)))),
                        current = ratio.floatValue,
                        range = 0.6f..6f,
                        onSetZoom = { ratio.floatValue = it },
                        onZoomBy = {},
                        onSelect = { ratio.floatValue = it },
                    )
                }
            }
        }

        val anchor = compose.onNodeWithContentDescription("Zoom controls").assertIsDisplayed()
        anchor.performClick()
        compose.onNodeWithContentDescription("1.0×").assertIsSelected()
        compose.onNodeWithContentDescription("3.0×").assertIsDisplayed()
        compose.onNodeWithContentDescription("2.0×").assertDoesNotExist()
        compose.onNodeWithContentDescription("0.5×").assertDoesNotExist()
        compose.onNodeWithContentDescription("Camera 2").assertDoesNotExist()
        compose.onNodeWithText("Available cameras").assertDoesNotExist()
        compose.onNodeWithContentDescription("0.6×").performClick()
        anchor.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0.6×"))
    }
}
