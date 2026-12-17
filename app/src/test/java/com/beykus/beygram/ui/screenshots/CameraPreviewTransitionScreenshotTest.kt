package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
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
    fun modeSelectionAndShutterReadinessStayImmediateDuringSharedMotion() {
        val mode = mutableStateOf(CameraCaptureMode.Photo)
        val ready = mutableStateOf(true)
        val settings = mutableStateOf(MotionSettings())
        val reduced = mutableStateOf(false)
        var shutterCalls = 0
        lateinit var visualReveal: State<Float>
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalMotionSettings provides settings.value,
                    LocalSystemReducedMotion provides reduced.value,
                ) {
                    val reveal = rememberCameraModeReveal(mode.value)
                    SideEffect { visualReveal = reveal }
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
        }
        val photo = compose.onNodeWithContentDescription(label(R.string.camera_mode_photo_description))
        val video = compose.onNodeWithContentDescription(label(R.string.camera_mode_video_description))
        val shutter = compose.onNodeWithContentDescription("Test shutter")
        photo.assertIsSelected()
        shutter.assertIsEnabled()
        val bounds = shutter.fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false

        // Invoke the accessibility action while the frame clock is stopped; touch dispatch has
        // its own timing and can still be pending when the manual animation frames are advanced.
        video.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        compose.runOnUiThread { assertEquals(CameraCaptureMode.Video, mode.value) }
        compose.mainClock.advanceTimeBy(64L)
        video.assertIsSelected()
        shutter.assertIsNotEnabled()
        assertEquals(bounds, shutter.fetchSemanticsNode().boundsInRoot)
        compose.runOnUiThread {
            assertTrue(visualReveal.value > 0f && visualReveal.value < 1f)
        }

        // Motion Off takes effect even for an in-flight transition; readiness remains independent.
        compose.runOnUiThread { settings.value = settings.value.withPreset(MotionPreset.Off) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread { assertEquals(1f, visualReveal.value, 0f) }
        shutter.assertIsNotEnabled().performTouchInput { click() }
        compose.runOnUiThread { assertEquals(0, shutterCalls) }

        // With the system preference, the reverse switch is instant even when app motion is on.
        compose.runOnUiThread {
            settings.value = MotionSettings()
            reduced.value = true
        }
        compose.mainClock.advanceTimeByFrame()
        photo.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        compose.runOnUiThread { assertEquals(CameraCaptureMode.Photo, mode.value) }
        compose.mainClock.advanceTimeByFrame()
        photo.assertIsSelected()
        compose.runOnUiThread {
            assertEquals(0f, visualReveal.value, 0f)
            ready.value = true
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.autoAdvance = true
        shutter.assertIsEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, shutterCalls) }
        assertEquals(bounds, shutter.fetchSemanticsNode().boundsInRoot)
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
