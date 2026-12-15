package com.beykus.beygram.data.media.camera

/** Ordinary video camera switching remains unavailable during a take; one recording stays intact. */
internal fun cameraSwitchControlEnabled(
    targetCameraAvailable: Boolean,
    recording: Boolean,
    startingRecording: Boolean,
    countdownActive: Boolean,
    photoCaptureBusy: Boolean
): Boolean = targetCameraAvailable && !recording && !startingRecording && !countdownActive && !photoCaptureBusy

/** A live switch is allowed only after the recording has started and CameraX confirms the target. */
internal fun cameraVideoSwitchMayStart(
    recordingStarted: Boolean,
    persistentRecording: Boolean,
    targetSessionSupport: CameraSessionSupport,
    switchInProgress: Boolean
): Boolean = recordingStarted && persistentRecording &&
    targetSessionSupport == CameraSessionSupport.Supported && !switchInProgress

/** Keep a recording on its current camera when target binding failed before unbinding it. */
internal enum class CameraVideoSwitchRecovery {
    KeepCurrent,
    RestorePrevious,
    SaveRecording
}

internal fun cameraVideoSwitchRecovery(
    previousWasUnbound: Boolean,
    previousCameraRestored: Boolean
): CameraVideoSwitchRecovery = when {
    !previousWasUnbound -> CameraVideoSwitchRecovery.KeepCurrent
    previousCameraRestored -> CameraVideoSwitchRecovery.RestorePrevious
    else -> CameraVideoSwitchRecovery.SaveRecording
}
