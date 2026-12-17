package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.data.media.camera.CameraUseArbiter
import com.beykus.beygram.data.media.camera.CameraVideoShutterState
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionPreset
import com.beykus.beygram.ui.motion.MotionSettings
import com.beykus.beygram.ui.screens.chat.CameraModeSwitch
import com.beykus.beygram.ui.screens.chat.CameraShutterFace
import com.beykus.beygram.ui.screens.chat.rememberCameraModeReveal
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.screens.chat.CameraPreviewCurtain
import com.beykus.beygram.ui.screens.chat.CameraPreviewRecovery
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class CameraPreviewTransitionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun retryAppearsOnlyAfterFailure() {
        val failed = mutableStateOf(true)
        compose.setContent {
            Box(Modifier.size(360.dp, 280.dp).background(Color.DarkGray)) {
                CameraPreviewCurtain(ready = false, failed = failed.value) { failed.value = false }
            }
        }
        compose.onNodeWithText("Retry camera").assertExists()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_preview_retry.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_preview_retry.png")
        }
        compose.onNodeWithText("Retry camera").performClick().assertDoesNotExist()
    }

    @Test
    fun previewCueTracksColdStartStreamingRebindAndRetryWithoutATimer() {
        val ready = mutableStateOf(false)
        val failed = mutableStateOf(false)
        var retries = 0
        val preparing = compose.onNodeWithText(label(R.string.camera_preview_preparing))
        val retry = compose.onNodeWithText(label(R.string.camera_preview_retry))
        compose.setContent {
            CompositionLocalProvider(LocalSystemReducedMotion provides true) {
                Box(Modifier.size(360.dp, 280.dp).background(Color.White)) {
                    CameraPreviewCurtain(ready.value, failed.value) {
                        retries++
                        failed.value = false
                    }
                }
            }
        }
        preparing.assertIsDisplayed()
        retry.assertDoesNotExist()
        compose.runOnIdle { ready.value = true }
        preparing.assertDoesNotExist()

        compose.runOnIdle { ready.value = false }
        preparing.assertIsDisplayed()
        compose.runOnIdle { failed.value = true }
        preparing.assertDoesNotExist()
        retry.assertIsDisplayed().performClick()
        retry.assertDoesNotExist()
        preparing.assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, retries)
            ready.value = true
        }
        preparing.assertDoesNotExist()
        retry.assertDoesNotExist()
    }

    @Test
    fun modeAndShutterRespondToTouchesWhileTheArtworkIsBetweenModes() {
        val mode = mutableStateOf(CameraCaptureMode.Photo)
        val ready = mutableStateOf(true)
        // Hold the draw-only state mid-transition without freezing Compose/Android input clocks.
        val reveal = mutableStateOf(0.35f)
        var shutterCalls = 0
        compose.setContent {
            BeyGramTheme {
                Column {
                    CameraModeSwitch(mode.value, { next ->
                        mode.value = next
                        ready.value = false
                    }, reveal)
                    CameraShutterFace(
                        video = mode.value == CameraCaptureMode.Video,
                        videoShutter = CameraVideoShutterState.Start,
                        description = "Test shutter",
                        enabled = ready.value,
                        onShutter = { shutterCalls++ },
                        videoReveal = reveal,
                    )
                }
            }
        }
        val photo = compose.onNodeWithContentDescription(label(R.string.camera_mode_photo_description))
        val video = compose.onNodeWithContentDescription(label(R.string.camera_mode_video_description))
        val shutter = compose.onNodeWithContentDescription("Test shutter")
        photo.assertIsSelected()
        shutter.assertIsEnabled()
        val bounds = shutter.fetchSemanticsNode().boundsInRoot

        video.performTouchInput { click() }
        video.assertIsSelected()
        shutter.assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(CameraCaptureMode.Video, mode.value)
            assertEquals(0, shutterCalls)
            ready.value = true
        }
        shutter.assertIsEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, shutterCalls) }
        assertEquals(bounds, shutter.fetchSemanticsNode().boundsInRoot)

        photo.performTouchInput { click() }
        photo.assertIsSelected()
        shutter.assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(CameraCaptureMode.Photo, mode.value)
            assertEquals(1, shutterCalls)
            assertEquals(0.35f, reveal.value, 0f)
        }
        assertEquals(bounds, shutter.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun motionOffAndSystemReducedMotionPublishOnlyTheImmediateArtworkTarget() {
        val mode = mutableStateOf(CameraCaptureMode.Photo)
        val settings = mutableStateOf(MotionSettings(preset = MotionPreset.Off))
        val reduced = mutableStateOf(false)
        val published = mutableListOf<Float>()
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalMotionSettings provides settings.value,
                    LocalSystemReducedMotion provides reduced.value,
                ) {
                    val progress = rememberCameraModeReveal(mode.value).value
                    // Read progress in composition so intermediate animation states, if emitted, are observed.
                    SideEffect { published.add(progress) }
                }
            }
        }
        compose.runOnIdle {
            published.clear()
            mode.value = CameraCaptureMode.Video
        }
        compose.runOnIdle {
            assertTrue(published.isNotEmpty() && published.all { it == 1f })
            settings.value = MotionSettings()
            reduced.value = true
        }
        compose.runOnIdle {
            published.clear()
            mode.value = CameraCaptureMode.Photo
        }
        compose.runOnIdle {
            assertTrue(published.isNotEmpty() && published.all { it == 0f })
        }
    }

    private fun label(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun heldCameraShowsRetryAndOnlyManualRetryAcquiresAfterRelease() {
        val arbiter = CameraUseArbiter()
        val recovery = CameraPreviewRecovery()
        var existingOwner: CameraUseArbiter.Lease? = null
        var requestedLease: CameraUseArbiter.Lease? = null
        var bindStarts = 0
        fun openPreview() {
            requestedLease = recovery.acquire(arbiter)
            if (requestedLease != null) bindStarts++
        }

        compose.setContent {
            Box(Modifier.size(360.dp, 280.dp).background(Color.DarkGray)) {
                CameraPreviewCurtain(ready = false, failed = recovery.failed) {
                    recovery.retry(::openPreview)
                }
            }
        }
        compose.runOnIdle {
            existingOwner = requireNotNull(arbiter.tryAcquire())
            openPreview()
        }
        val retry = compose.onNodeWithText("Retry camera").assertExists()
        retry.performClick().assertExists()
        compose.runOnIdle {
            assertEquals(0, bindStarts)
            assertNull(requestedLease)
            existingOwner!!.release()
        }
        retry.assertExists()
        compose.runOnIdle { assertEquals(0, bindStarts) }
        retry.performClick().assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, bindStarts)
            requireNotNull(requestedLease).release()
        }
    }
}
