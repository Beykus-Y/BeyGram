package com.beykus.beygram.data.media.camera

/** A live switch is allowed only after the recording has started and CameraX confirms the target. */
internal fun cameraVideoSwitchMayStart(
    recordingStarted: Boolean,
    persistentRecording: Boolean,
    targetSessionSupport: CameraSessionSupport,
    switchInProgress: Boolean
): Boolean = recordingStarted && persistentRecording &&
    targetSessionSupport == CameraSessionSupport.Supported && !switchInProgress

/** Persistent camera switching is safe only when both bindings hold the identical capture object. */
internal fun <T : Any> cameraVideoSwitchUsesSameCapture(current: T, target: T): Boolean = current === target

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
