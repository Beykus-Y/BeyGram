package com.beykus.beygram.data.media

import com.beykus.beygram.data.media.camera.CameraSessionSupport
import com.beykus.beygram.data.media.camera.selectCameraSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import java.util.concurrent.CancellationException
import org.junit.Test

class CameraCapturePolicyTest {
    @Test
    fun rearEntryPrefersOnlyAMainLogicalCameraAndFallsBackIfItCannotBind() {
        val choices = cameraRearBaseSelectors("default", "primary", false, sequenceOf(
            RearCameraBaseCandidate("wide", "wide physical", false, 0.6f),
            RearCameraBaseCandidate("unknown", "unknown capability", null, 1f),
            RearCameraBaseCandidate("noRatio", "unknown basis", true, null),
            RearCameraBaseCandidate("teleLogical", "logical with different basis", true, 2f),
            RearCameraBaseCandidate("logical", "main logical", true, 1f),
            RearCameraBaseCandidate("logical", "duplicate logical", true, 1f),
        ))
        assertEquals(listOf("main logical", "default"), choices)

        fun openRear(supported: (String) -> CameraSessionSupport, bind: (String) -> String?) =
            selectCameraSession(choices.asSequence(), supported, allowUnknown = { false }) { candidate, _ -> bind(candidate) }

        assertEquals("main logical", openRear({ CameraSessionSupport.Supported }, { it }))
        assertEquals("default", openRear(
            { if (it == "main logical") CameraSessionSupport.Unsupported else CameraSessionSupport.Supported },
            { it },
        ))
        assertEquals("default", openRear({ CameraSessionSupport.Supported }, { it.takeUnless { it == "main logical" } }))
    }

    @Test
    fun theAlreadyLogicalDefaultDoesNotEnumerateOthers() {
        val notNeeded = sequence<RearCameraBaseCandidate<String>> { error("must not enumerate") }
        assertEquals(listOf("default logical"), cameraRearBaseSelectors("default logical", "primary", true, notNeeded))
    }

    @Test
    fun retryAfterPreferredLogicalPreviewStallStartsAtDefaultRear() {
        val notNeeded = sequence<RearCameraBaseCandidate<String>> { error("must not retry stalled logical previews") }
        val choices = cameraRearBaseSelectors("default rear", "primary", false, notNeeded, logicalPreviewRejected = true)
        val bound = selectCameraSession(choices.asSequence(), { CameraSessionSupport.Supported }, { false }) { candidate, _ -> candidate }
        assertEquals("default rear", bound)
    }

    @Test
    fun savedPhotoPresetDoesNotLimitIdleVideoZoom() {
        assertFalse(cameraZoomRebindAllowed(CameraCaptureMode.Photo, front = false, ready = true,
            captureBusy = false, standardPhotoMode = false))
        assertTrue(cameraZoomRebindAllowed(CameraCaptureMode.Video, front = false, ready = true,
            captureBusy = false, standardPhotoMode = false))
    }

    @Test
    fun cameraZoomCannotRebindDuringATakeOrAnUnreadyOrFrontSession() {
        for (mode in CameraCaptureMode.entries) {
            assertFalse(cameraZoomRebindAllowed(mode, front = false, ready = true,
                captureBusy = true, standardPhotoMode = true))
            assertFalse(cameraZoomRebindAllowed(mode, front = false, ready = false,
                captureBusy = false, standardPhotoMode = true))
            assertFalse(cameraZoomRebindAllowed(mode, front = true, ready = true,
                captureBusy = false, standardPhotoMode = true))
        }
    }

    @Test
    fun zoomShortcutsFollowTheCapabilitiesOfTheBoundCamera() {
        assertEquals(listOf(0.5f, 1f), cameraZoomShortcuts(0.5f, 8f))
        assertEquals(listOf(0.6f, 1f), cameraZoomShortcuts(0.6f, 2.8f))
        assertEquals(listOf(1f), cameraZoomShortcuts(1f, 100f))
        assertEquals(emptyList<Float>(), cameraZoomShortcuts(1f, 1f))
    }

    @Test
    fun roundedShortcutKeepsTheAdmittedNativeLensTargetAndMainAnchor() {
        val base = requireNotNull(cameraZoomRange(1f, 1f, 5f))
        val nearPrimary = requireNotNull(cameraZoomRange(1.04f, 1f, 1.5f))
        val tele = requireNotNull(cameraZoomRange(2.04f, 1f, 2f))
        val alternates = listOf(nearPrimary, tele)
        assertTrue(alternates.all { cameraZoomCanJoin(base, it) })

        val presets = cameraZoomShortcuts(1f, 5f, alternates)
        assertEquals(listOf(1f, 2.04f), presets)
        assertEquals(-1, cameraZoomAlternateIndex(base, alternates, presets[0]))
        assertEquals(-1, cameraZoomAlternateIndex(base, alternates, 2f))
        assertEquals(1, cameraZoomAlternateIndex(base, alternates, presets[1]))
    }

    @Test
    fun shortcutsDoNotPullInAnUnavailableNativePoint() {
        val tele = requireNotNull(cameraZoomRange(2.04f, 1f, 2f))
        val croppedTele = requireNotNull(cameraZoomRange(2.04f, 1.1f, 2f))
        assertEquals(listOf(1f), cameraZoomShortcuts(1f, 5f))
        assertEquals(listOf(1f), cameraZoomShortcuts(1f, 2.02f, listOf(tele)))
        assertEquals(listOf(1f), cameraZoomShortcuts(1f, 5f, listOf(croppedTele)))
        val wide = requireNotNull(cameraZoomRange(0.6f, 1f, 2f))
        val nativeTele = requireNotNull(cameraZoomRange(3f, 1f, 2f))
        assertEquals(listOf(0.6f, 1f, 3f), cameraZoomShortcuts(0.6f, 6f, listOf(wide, nativeTele)))
    }

    @Test
    fun separateRearCamerasMapToOneScaleAndResumeDefaultAtOne() {
        val base = requireNotNull(cameraZoomRange(1f, 1f, 5f))
        val wide = requireNotNull(cameraZoomRange(0.62f, 1f, 4f))
        val tele = requireNotNull(cameraZoomRange(2.4f, 1f, 4f))
        assertTrue(cameraZoomCanJoin(base, wide))
        assertTrue(cameraZoomCanJoin(base, tele))
        assertEquals(1f, wide.toLocal(0.62f), 0.001f)
        assertEquals(1f, tele.toLocal(2.4f), 0.001f)
        val candidates = listOf(wide, tele)
        assertEquals(0, cameraZoomAlternateIndex(base, candidates, 0.8f))
        assertEquals(-1, cameraZoomAlternateIndex(base, candidates, 1f))
        assertEquals(-1, cameraZoomAlternateIndex(base, candidates, 2f))
        assertEquals(1, cameraZoomAlternateIndex(base, candidates, 2.4f))
    }

    @Test
    fun missingMetadataAndGapsDoNotInventLensChoices() {
        val base = requireNotNull(cameraZoomRange(1f, 1f, 5f))
        assertFalse(cameraZoomCanJoin(base, requireNotNull(cameraZoomRange(1f, 1f, 8f))))
        assertFalse(cameraZoomCanJoin(base, requireNotNull(cameraZoomRange(0.5f, 1f, 1.5f))))
        assertEquals(null, cameraZoomRange(Float.NaN, 1f, 4f))
        assertEquals(-1, cameraZoomAlternateIndex(base, emptyList(), 3f))
    }

    @Test
    fun timerCyclesThroughOffThreeAndTenSeconds() {
        assertEquals(3, cameraNextTimerSeconds(0))
        assertEquals(10, cameraNextTimerSeconds(3))
        assertEquals(0, cameraNextTimerSeconds(10))
        assertEquals(3, cameraNextTimerSeconds(42))
    }

    @Test
    fun videoLimitIsClampedToASafeMaximum() {
        assertEquals(15, cameraVideoLimitSeconds(15))
        assertEquals(1, cameraVideoLimitSeconds(0))
        assertEquals(CAMERA_VIDEO_HARD_LIMIT_SECONDS, cameraVideoLimitSeconds(Int.MAX_VALUE))
    }

    @Test
    fun flashFollowsTheCameraCapability() {
        assertTrue(cameraFlashAvailable(true))
        assertFalse(cameraFlashAvailable(false))
    }

    @Test
    fun photoToVideoRebindRestoresTheUsersExposureInsideTheSameCameraRange() {
        // CameraX clears EV when the last binding is removed; the controller re-applies this value.
        assertEquals(4, cameraExposureIndexForBinding(true, -12..12, preferredIndex = 4))
        assertEquals(0, cameraExposureIndexForBinding(true, -12..12, preferredIndex = null))
        assertEquals(-1, cameraExposureIndexForBinding(true, -6..-1, preferredIndex = null))
    }

    @Test
    fun restoredExposureIsClampedToTheBoundCameraAndHiddenWhenUnsupported() {
        assertEquals(2, cameraExposureIndexForBinding(true, -2..2, preferredIndex = 7))
        assertEquals(-2, cameraExposureIndexForBinding(true, -2..2, preferredIndex = -7))
        assertEquals(null, cameraExposureIndexForBinding(false, -3..3, preferredIndex = 2))
        assertEquals(null, cameraExposureIndexForBinding(true, 2..2, preferredIndex = 2))
    }

    @Test
    fun invalidatedOptionalCameraOperationDegradesWithoutMaskingCancellationOrProgrammingFailure() {
        val failures = mutableListOf<RuntimeException>()
        assertEquals(2, cameraFocusOperationOrNull(failures::add) { 2 })
        val disconnected = IllegalStateException("camera closed before applying EV")
        val invalidRequest = IllegalArgumentException("exposure range moved")
        val revoked = SecurityException("permission revoked at metering time")
        val unsupported = UnsupportedOperationException("device refused optional metering")
        for (error in listOf(disconnected, invalidRequest, revoked, unsupported)) {
            assertNull(cameraFocusOperationOrNull<Int>(failures::add) { throw error })
        }
        assertEquals(listOf(disconnected, invalidRequest, revoked, unsupported), failures)
        assertThrows(CancellationException::class.java) {
            cameraFocusOperationOrNull<Int>(failures::add) { throw CancellationException() }
        }
        assertThrows(NullPointerException::class.java) {
            cameraFocusOperationOrNull<Int>(failures::add) { throw NullPointerException() }
        }
    }

    @Test
    fun exposureAccessibilityRejectsNonFiniteInputAndStaysInsidePhysicalBounds() {
        assertNull(cameraExposureProgressIndex(Float.NaN, -3..3))
        assertNull(cameraExposureProgressIndex(Float.POSITIVE_INFINITY, -3..3))
        assertNull(cameraExposureProgressIndex(0f, 2..2))
        assertEquals(3, cameraExposureProgressIndex(32f, -3..3))
        assertEquals(-3, cameraExposureProgressIndex(-32f, -3..3))
        assertEquals(5, cameraExposureProgressSteps(-3..3))
        assertEquals(Int.MAX_VALUE, cameraExposureProgressSteps(Int.MIN_VALUE..Int.MAX_VALUE))
    }

    @Test
    fun modeResetAndTemporaryNarrowerRangeDoNotReplaceTheSelectedExposure() {
        val preference = CameraExposurePreference()
        preference.select("back", 7)

        val resetReading = cameraExposureIndexForBinding(true, -2..2, preferredIndex = 0)
        assertEquals(0, resetReading)
        assertEquals(2, preference.restoreIndex("back", -2..2))
        assertEquals(null, preference.restoreIndex("back", 0..0))

        // Switching back to a mode that supports the original setting recovers it.
        assertEquals(7, preference.restoreIndex("back", -12..12))
        assertEquals(null, preference.restoreIndex("front", -12..12))
        preference.select("front", -2)
        preference.select("back", 0)
        assertEquals(0, preference.restoreIndex("back", -12..12))
        assertEquals(-2, preference.restoreIndex("front", -12..12))
    }

    @Test
    fun zoomStaysInsideTheCameraRange() {
        assertEquals(2f, cameraZoomTarget(1f, 2f, 1f, 4f), 0.001f)
        assertEquals(4f, cameraZoomTarget(3f, 2f, 1f, 4f), 0.001f)
        assertEquals(1f, cameraZoomTarget(1f, 0.1f, 1f, 4f), 0.001f)
        // Some devices report no zoom state at bind time; the request still has to be valid.
        assertEquals(1f, cameraZoomTarget(1f, 0.5f, null, null), 0.001f)
        assertEquals(0.5f, cameraZoomTarget(1f, 0.2f, 0.5f, 4f), 0.001f)
        assertEquals(1f, cameraZoomTarget(1f, Float.NaN, 0.5f, 4f), 0.001f)
    }

    @Test
    fun remainingTimeAndProgressNeverGoNegativeOrAboveOne() {
        assertEquals(60, cameraRemainingSeconds(60, 0))
        assertEquals(1, cameraRemainingSeconds(60, 59_500))
        assertEquals(0, cameraRemainingSeconds(60, 90_000))
        assertEquals(0f, cameraRecordingProgress(60, -5), 0.001f)
        assertEquals(0.5f, cameraRecordingProgress(60, 30_000), 0.001f)
        assertEquals(1f, cameraRecordingProgress(60, 90_000), 0.001f)
        assertEquals(0f, cameraRecordingProgress(0, 5_000), 0.001f)
    }

    @Test
    fun captureNamesUseTheExpectedContainer() {
        assertEquals("camera-abc.jpg", cameraCaptureFileName(CameraCaptureMode.Photo, "abc"))
        assertEquals("camera-abc.mp4", cameraCaptureFileName(CameraCaptureMode.Video, "abc"))
    }

    @Test
    fun rotationDegreesMapAndroidDisplayRotation() {
        assertEquals(0, cameraRotationDegrees(0))
        assertEquals(90, cameraRotationDegrees(1))
        assertEquals(180, cameraRotationDegrees(2))
        assertEquals(270, cameraRotationDegrees(3))
    }

    @Test
    fun takeOutcomePrefersErrorsAndRequiresExplicitStop() {
        assertEquals(CameraTakeOutcome.Send, cameraTakeOutcome(0, false, 5_000, true))
        assertEquals(CameraTakeOutcome.Discarded, cameraTakeOutcome(0, true, 5_000, true))
        assertEquals(CameraTakeOutcome.TooShort, cameraTakeOutcome(0, false, 400, true))
        assertEquals(CameraTakeOutcome.Failed, cameraTakeOutcome(1, false, 5_000, true))
        assertEquals(CameraTakeOutcome.Failed, cameraTakeOutcome(0, false, 5_000, false))
    }
}
