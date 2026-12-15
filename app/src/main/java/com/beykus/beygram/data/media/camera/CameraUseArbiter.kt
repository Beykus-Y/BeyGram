package com.beykus.beygram.data.media.camera

import androidx.annotation.MainThread

/** Process-wide admission for camera entry points, confined to the main thread. */
internal class CameraUseArbiter {
    private var current: Lease? = null
    private val whenIdle = ArrayDeque<() -> Unit>()

    @MainThread
    fun tryAcquire(): Lease? {
        current?.retryRelease()
        if (current != null) return null
        return Lease().also { current = it }
    }

    /** Legacy disposal may call process-wide unbind even after its own take ended. */
    @MainThread
    fun runWhenIdle(block: () -> Unit) {
        if (current == null) block() else whenIdle.addLast(block)
    }

    internal inner class Lease {
        private var cleanup: (() -> Unit)? = null

        @MainThread
        fun release() {
            if (current !== this) return
            current = null
            cleanup = null
            while (current == null && whenIdle.isNotEmpty()) whenIdle.removeFirst().invoke()
        }

        /** Hold admission on failed unbind. A later acquisition gets one retry. */
        @MainThread
        fun retainUntilClean(block: () -> Unit) {
            if (current === this) cleanup = block
        }

        internal fun retryRelease() {
            val clean = cleanup ?: return
            if (runCatching(clean).isSuccess) release()
        }
    }
}

internal val cameraUseArbiter = CameraUseArbiter()
