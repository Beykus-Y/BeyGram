package com.beykus.beygram.data.media.camera

import androidx.annotation.MainThread

/** Owns one binding at a time on the main thread, including cleanup after a partial bind. */
internal class CameraSessionOwner {
    var generation: Long = 0
        private set

    private var release: (() -> Unit)? = null
    val hasBinding: Boolean get() = release != null

    @MainThread
    fun <T> bind(unbind: () -> Unit, open: () -> T): T {
        close()
        // Register cleanup before opening. A failed bind can have attached some resources.
        release = unbind
        try {
            return open()
        } catch (failure: Exception) {
            try {
                close()
            } catch (cleanup: Exception) {
                if (cleanup !== failure) failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    @MainThread
    fun close() {
        generation++
        // If unbinding fails, retain ownership so a subsequent bind cannot skip cleanup.
        release?.invoke()
        release = null
    }
}
