package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h600dp-xhdpi", application = Application::class)
class CameraPreviewLayersTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun exposureBecomesVisibleWithoutEnteringItsOwnGlassSource() {
        val focused = mutableStateOf(false)
        var frameRecorded = false
        var overlayDrawn = false
        var overlayRecorded = false
        compose.setContent {
            BeyGramTheme(design = designFor(DesignStyle.LiquidGlass, GlassQuality.High)) {
                val backdrop = rememberGlassBackdrop()
                val density = LocalDensity.current
                val point = with(density) { Offset(156.dp.toPx(), 240.dp.toPx()) }
                val chromeTop = with(density) { 400.dp.toPx() }
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    CameraPreviewLayers(backdrop, Modifier.fillMaxSize(), cameraFrame = {
                        Box(Modifier.fillMaxSize().drawBehind {
                            frameRecorded = frameRecorded || backdrop.recording
                            drawRect(Color.Gray)
                        })
                    }) {
                        if (focused.value) {
                            Box(Modifier.fillMaxSize().drawBehind {
                                overlayDrawn = true
                                overlayRecorded = overlayRecorded || backdrop.recording
                            }) {
                                CameraFocusControls(
                                    CameraFocusIndicator(point, 1L, CameraFocusStatus.Focused),
                                    CameraExposure(-3..3, 0),
                                    {},
                                    chromeTop
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.runOnIdle { focused.value = true }
        compose.onNodeWithContentDescription("Exposure").assertExists()
        compose.onRoot().captureToImage()
        compose.runOnIdle {
            assertTrue("The camera frame is still recorded", frameRecorded)
            assertTrue("The exposure overlay was drawn", overlayDrawn)
            assertFalse("The overlay must not be recorded into the layer it samples", overlayRecorded)
        }
    }
}
