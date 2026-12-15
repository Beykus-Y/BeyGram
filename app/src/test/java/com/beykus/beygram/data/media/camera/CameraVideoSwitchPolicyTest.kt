package com.beykus.beygram.data.media.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraVideoSwitchPolicyTest {
    @Test fun cameraControlIsUnavailableUntilIdleAndTargetIsAvailable() {
        assertTrue(cameraSwitchControlEnabled(true, false, false, false, false))
        assertFalse(cameraSwitchControlEnabled(false, false, false, false, false))
        assertFalse(cameraSwitchControlEnabled(true, true, false, false, false))
        assertFalse(cameraSwitchControlEnabled(true, false, true, false, false))
        assertFalse(cameraSwitchControlEnabled(true, false, false, true, false))
        assertFalse(cameraSwitchControlEnabled(true, false, false, false, true))
    }

    @Test fun requiresStartedPersistentRecordingAndConfirmedTargetSession() {
        assertTrue(cameraVideoSwitchMayStart(true, true, CameraSessionSupport.Supported, false))
        assertFalse(cameraVideoSwitchMayStart(false, true, CameraSessionSupport.Supported, false))
        assertFalse(cameraVideoSwitchMayStart(true, false, CameraSessionSupport.Supported, false))
        assertFalse(cameraVideoSwitchMayStart(true, true, CameraSessionSupport.Unknown, false))
        assertFalse(cameraVideoSwitchMayStart(true, true, CameraSessionSupport.Unsupported, false))
        assertFalse(cameraVideoSwitchMayStart(true, true, CameraSessionSupport.Supported, true))
    }

    @Test fun failedTargetBindKeepsCurrentCameraWhenItWasNotUnbound() {
        assertEquals(
            CameraVideoSwitchRecovery.KeepCurrent,
            cameraVideoSwitchRecovery(previousWasUnbound = false, previousCameraRestored = false)
        )
    }

    @Test fun failedTargetBindRestoresPreviousCameraWhenPossible() {
        assertEquals(
            CameraVideoSwitchRecovery.RestorePrevious,
            cameraVideoSwitchRecovery(previousWasUnbound = true, previousCameraRestored = true)
        )
    }

    @Test fun failedRollbackFinalizesRecordingInsteadOfLeavingItWaiting() {
        assertEquals(
            CameraVideoSwitchRecovery.SaveRecording,
            cameraVideoSwitchRecovery(previousWasUnbound = true, previousCameraRestored = false)
        )
    }
}
