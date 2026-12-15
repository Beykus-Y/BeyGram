package com.beykus.beygram.data.media.camera

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Waits for a continuous gap in preview. Call from the camera session's main scope. */
internal class CameraPreviewWatchdog(private val scope: CoroutineScope) {
    private var timeout: Job? = null

    fun arm(onTimeout: () -> Unit) {
        if (timeout?.isActive == true) return
        timeout = scope.launch {
            delay(3_000)
            timeout = null
            onTimeout()
        }
    }

    fun cancel() {
        timeout?.cancel()
        timeout = null
    }
}
