package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.CameraCaptureController
import com.beykus.beygram.ui.screens.chat.CameraChromeBottomLayout
import com.beykus.beygram.ui.screens.chat.CameraPhotoFlash
import com.beykus.beygram.ui.screens.chat.CameraPhotoMode
import com.beykus.beygram.ui.screens.chat.CameraQuickSettingsPanel
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Regression for the expanded camera panel on short viewports: the panel takes the remaining space and
 * scrolls, while the shutter stays inside the safe viewport instead of being pushed below it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h640dp-xhdpi", application = Application::class)
class CameraQuickSettingsLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun expandedVideoPanelKeepsShutterInsideLandscapeHeight() {
        setContent(viewportHeight = 360.dp, mode = CameraCaptureMode.Video)
        assertChromeFits()
        compose.onNodeWithText("Camera settings").assertIsDisplayed()
        compose.onNodeWithContentDescription("Duration: 10:00").assertExists()
    }

    @Test
    fun expandedPhotoPanelKeepsShutterInsideAtLargeFontScale() {
        setContent(viewportHeight = 480.dp, mode = CameraCaptureMode.Photo, fontScale = 2f)
        assertChromeFits()
        compose.onNodeWithText("Camera settings").assertIsDisplayed()
        compose.onNodeWithContentDescription("Detail").assertIsSelected().assertIsDisplayed()
    }

    @Test
    fun narrowVideoPanelAtLargeFontUsesOneScrollDirectionForQualityAndDuration() {
        setContent(
            viewportHeight = 420.dp,
            mode = CameraCaptureMode.Video,
            fontScale = 2f,
            viewportWidth = 260.dp,
            gestureInset = 24.dp,
        )
        assertChromeFits()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).assertCountEquals(0)
        compose.onNodeWithContentDescription("Compact").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Compact").assertIsSelected()
        compose.onNodeWithText("60 min").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("60 min").assertIsSelected()
        compose.onNodeWithTag("camera-shutter").assertIsDisplayed()
    }

    @Test
    fun explicitVideoQualityIsReachableAndAutoIsStillSelectable() {
        setContent(
            viewportHeight = 420.dp,
            mode = CameraCaptureMode.Video,
            fontScale = 2f,
            viewportWidth = 260.dp,
            gestureInset = 24.dp,
            availableProfiles = listOf(CameraCaptureController.VideoProfile.Uhd, CameraCaptureController.VideoProfile.Sd),
        )
        compose.onNodeWithContentDescription("720p").assertDoesNotExist()
        val uhd = compose.onNodeWithContentDescription("4K")
        uhd.performScrollTo().assertIsDisplayed().performClick()
        uhd.assertIsSelected()
        compose.onNodeWithContentDescription("Auto").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Auto · 1080p").assertIsSelected()
        compose.onNodeWithTag("camera-shutter").assertIsDisplayed()
    }

    private fun assertChromeFits() {
        val root = compose.onNodeWithTag("camera-root").fetchSemanticsNode().boundsInRoot
        val panelTitle = compose.onNodeWithText("Camera settings").fetchSemanticsNode().boundsInRoot
        val shutter = compose.onNodeWithTag("camera-shutter").fetchSemanticsNode().boundsInRoot
        assertTrue("The shutter starts below the short viewport: $shutter vs $root", shutter.top >= root.top)
        assertTrue("The shutter is clipped by the short viewport: $shutter vs $root", shutter.bottom <= root.bottom + 0.5f)
        assertTrue("The settings panel overlaps the shutter: $panelTitle vs $shutter", panelTitle.bottom <= shutter.top)
    }

    private fun setContent(
        viewportHeight: Dp,
        mode: CameraCaptureMode,
        fontScale: Float = 1f,
        viewportWidth: Dp = 360.dp,
        gestureInset: Dp = 0.dp,
        availableProfiles: List<CameraCaptureController.VideoProfile> = emptyList(),
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                BeyGramTheme(
                    darkTheme = true,
                    tokens = DarkTokens,
                    design = designFor(DesignStyle.Default, GlassQuality.Balanced)
                ) {
                    val compact = remember { mutableStateOf(false) }
                    val manual = remember { mutableStateOf<CameraCaptureController.VideoProfile?>(null) }
                    val duration = remember { mutableIntStateOf(600) }
                    Box(Modifier.size(viewportWidth, viewportHeight).background(Color.Black)) {
                        Column(Modifier.fillMaxSize().padding(bottom = gestureInset).testTag("camera-root")) {
                            Box(Modifier.fillMaxWidth().height(56.dp))
                            Spacer(Modifier.weight(1f))
                            CameraChromeBottomLayout(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                panel = {
                                    CameraQuickSettingsPanel(
                                        mode = mode,
                                        photoModes = listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail, CameraPhotoMode.Hdr),
                                        photoMode = CameraPhotoMode.Detail,
                                        timerSeconds = 3,
                                        photoFlashModes = listOf(CameraPhotoFlash.Off, CameraPhotoFlash.Auto, CameraPhotoFlash.On),
                                        photoFlash = CameraPhotoFlash.Auto,
                                        compactVideo = compact.value,
                                        boundVideoProfile = manual.value ?: CameraCaptureController.VideoProfile.FullHd,
                                        videoLimitSeconds = duration.intValue,
                                        estimatedVideoSeconds = 45,
                                        onSelectPhotoMode = {},
                                        onNextTimer = {},
                                        onCyclePhotoFlash = {},
                                        onSelectCompactVideo = { compact.value = it; manual.value = null },
                                        onSetVideoLimit = { duration.intValue = it },
                                        manualVideoProfile = manual.value,
                                        manualVideoProfiles = availableProfiles,
                                        onSelectManualVideoProfile = { manual.value = it; compact.value = false },
                                    )
                                }
                            ) {
                                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.Text("Photo")
                                    androidx.compose.material3.Text("Video")
                                }
                                androidx.compose.material3.Text("Auto · 1080p · 10 min")
                                Spacer(Modifier.height(6.dp))
                                Box(Modifier.fillMaxWidth().height(48.dp))
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    Modifier.size(76.dp).testTag("camera-shutter")
                                        .semantics { contentDescription = "Shutter" }
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
