package com.beykus.beygram.ui.screens.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.beykus.beygram.data.media.camera.CameraUseArbiter

/** Admission can fail before a preview observer exists, so it must expose the same manual retry as bind failure. */
internal class CameraPreviewRecovery {
    var failed by mutableStateOf(false)

    fun acquire(arbiter: CameraUseArbiter): CameraUseArbiter.Lease? =
        arbiter.tryAcquire().also { failed = it == null }

    fun retry(reopen: () -> Unit) {
        if (failed) reopen()
    }
}
