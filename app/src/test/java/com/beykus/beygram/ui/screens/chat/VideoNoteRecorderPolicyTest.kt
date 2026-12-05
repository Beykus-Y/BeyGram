package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import com.beykus.beygram.data.media.VideoNoteSourceQuality
import com.beykus.beygram.ui.screens.chat.VideoTakeOutcome.Discarded
import com.beykus.beygram.ui.screens.chat.VideoTakeOutcome.SaveFailed
import com.beykus.beygram.ui.screens.chat.VideoTakeOutcome.Send
import com.beykus.beygram.ui.screens.chat.VideoTakeOutcome.TooShort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoNoteRecorderPolicyTest {
    @Test fun disposingDuringGpuFinalizationLeavesCleanupToFinalizer() {
        assertTrue(shouldStartGpuDisposeCleanup(finalizationStarted = false))
        assertFalse(shouldStartGpuDisposeCleanup(finalizationStarted = true))
    }

    @Test fun gpuTerminalFinalizerOutlivesRecorderScopeCancellation() = runBlocking {
        val owner = Job()
        val scope = CoroutineScope(owner + Dispatchers.Unconfined)
        val releaseGate = CompletableDeferred<Unit>()
        var cleanupCompleted = false

        val finalizer = scope.launchGpuVideoNoteTerminalFinalizer {
            releaseGate.await()
            cleanupCompleted = true
        }
        owner.cancel()
        releaseGate.complete(Unit)
        finalizer.join()

        assertTrue(cleanupCompleted)
    }

    @Test fun lateGpuCompletionCannotDeliverAfterDisposeOrTakeReplacement() {
        assertTrue(shouldDeliverGpuVideoNoteResult(
            cancelRequested = false, discarded = false, stillCurrent = true, hasResult = true
        ))
        assertFalse(shouldDeliverGpuVideoNoteResult(
            cancelRequested = false, discarded = true, stillCurrent = true, hasResult = true
        ))
        assertFalse(shouldDeliverGpuVideoNoteResult(
            cancelRequested = false, discarded = false, stillCurrent = false, hasResult = true
        ))
        assertFalse(shouldDeliverGpuVideoNoteResult(
            cancelRequested = true, discarded = false, stillCurrent = true, hasResult = true
        ))
        assertFalse(shouldDeliverGpuVideoNoteResult(
            cancelRequested = false, discarded = false, stillCurrent = true, hasResult = false
        ))
    }

    @Test fun hdAt30PrefersFourThreeToReduceSquareCrop() {
        assertTrue(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.HD, 30..30))
        assertTrue(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.HD, 15..30))
    }

    @Test fun hdAt60MustRetainKnownCameraXFrameRateCombination() {
        assertFalse(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.HD, 30..60))
        assertFalse(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.HD, 55..60))
        assertFalse(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.HD, 24..50))
    }

    @Test fun sdAndUnknownFpsKeepOriginalCameraXAspect() {
        assertFalse(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.SD, 30..30))
        assertFalse(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.SD, 30..60))
        assertFalse(videoNotePreferFourThreeCapture(VideoNoteSourceQuality.HD, null))
    }

    @Test fun aspectFallbackOnlyOnExpectedUnsupportedConfigurationFailure() {
        assertTrue(videoNoteShouldRetryDefaultAspect(true, IllegalArgumentException("unsupported 4:3")))
        assertFalse(videoNoteShouldRetryDefaultAspect(false, IllegalArgumentException("default failed")))
        assertFalse(videoNoteShouldRetryDefaultAspect(true, SecurityException("camera denied")))
        assertFalse(videoNoteShouldRetryDefaultAspect(true, IllegalStateException("camera busy")))
    }

    @Test fun missingZoomStateStillSendsNative1xRequest() {
        assertEquals(1f, videoNoteZoomTarget(1f, null, null), 0f)
        assertEquals(2f, videoNoteZoomTarget(2f, null, null), 0f)
        assertEquals(1f, videoNoteZoomTarget(Float.NaN, null, null), 0f)
    }

    @Test fun knownCameraBoundsClampZoomWithoutSneakingInExtraZoom() {
        assertEquals(1f, videoNoteZoomTarget(1f, 0.5f, 8f), 0f)
        assertEquals(0.5f, videoNoteZoomTarget(0.3f, 0.5f, 8f), 0f)
        assertEquals(8f, videoNoteZoomTarget(12f, 0.5f, 8f), 0f)
    }

    @Test fun switchRequiresPersistentRecordingAndBothCameras() {
        assertTrue(videoSwitchCameraAvailable(persistentSupported = true, hasFrontCamera = true, hasBackCamera = true))
        assertFalse(videoSwitchCameraAvailable(persistentSupported = false, hasFrontCamera = true, hasBackCamera = true))
        assertFalse(videoSwitchCameraAvailable(persistentSupported = true, hasFrontCamera = false, hasBackCamera = true))
        assertFalse(videoSwitchCameraAvailable(persistentSupported = true, hasFrontCamera = true, hasBackCamera = false))
    }

    @Test fun frontWithoutHardwareTorchUsesScreenLight() {
        assertEquals(VideoNoteLightMode.Screen, videoNoteLightMode(front = true, hasFlashUnit = false))
    }
    @Test fun hardwareTorchWinsForEitherLens() {
        assertEquals(VideoNoteLightMode.Torch, videoNoteLightMode(front = true, hasFlashUnit = true))
        assertEquals(VideoNoteLightMode.Torch, videoNoteLightMode(front = false, hasFlashUnit = true))
    }
    @Test fun backWithoutHardwareFlashDoesNotPretendToIlluminate() {
        assertEquals(VideoNoteLightMode.Unavailable, videoNoteLightMode(front = false, hasFlashUnit = false))
    }
    @Test fun healthyRecordingSends() {
        assertEquals(Send, videoTakeOutcome(error = 0, discard = false, durationSeconds = 5, stopRequested = true))
    }

    @Test fun cancelledHealthyRecordingIsDiscarded() {
        assertEquals(Discarded, videoTakeOutcome(error = 0, discard = true, durationSeconds = 12, stopRequested = true))
    }

    @Test fun shortHealthyRecordingIsTooShort() {
        assertEquals(TooShort, videoTakeOutcome(error = 0, discard = false, durationSeconds = 0, stopRequested = true))
    }

    @Test fun erroredFinalizeNeverSendsEvenIfUserCancelled() {
        assertEquals(SaveFailed, videoTakeOutcome(error = 1, discard = false, durationSeconds = 30, stopRequested = true))
        assertEquals(SaveFailed, videoTakeOutcome(error = 4, discard = true, durationSeconds = 0, stopRequested = true))
    }

    @Test fun unplannedFinalizeWithoutStopNeverSends() {
        assertEquals(SaveFailed, videoTakeOutcome(error = 0, discard = false, durationSeconds = 30, stopRequested = false))
        assertEquals(SaveFailed, videoTakeOutcome(error = 0, discard = true, durationSeconds = 30, stopRequested = false))
        assertEquals(SaveFailed, videoTakeOutcome(error = 0, discard = false, durationSeconds = 0, stopRequested = false))
    }

    @Test fun recordingOverlayBackdropIsTransparentUnlessScreenLightIsActive() {
        assertEquals(Color.Transparent, videoNoteOverlayBackdropColor(screenLight = false))
        assertEquals(Color.White, videoNoteOverlayBackdropColor(screenLight = true))
    }

    @Test fun circleOutlineBoundsCenterSquareOvalInsideView() {
        assertEquals(VideoNoteCircleBounds(0, 0, 480, 480), videoNoteCircleOutlineBounds(480, 480))
        assertEquals(VideoNoteCircleBounds(80, 0, 560, 480), videoNoteCircleOutlineBounds(640, 480))
        assertEquals(VideoNoteCircleBounds(0, 80, 480, 560), videoNoteCircleOutlineBounds(480, 640))
        assertEquals(null, videoNoteCircleOutlineBounds(0, 480))
        assertEquals(null, videoNoteCircleOutlineBounds(480, 0))
        assertEquals(null, videoNoteCircleOutlineBounds(-10, 480))
    }
}
