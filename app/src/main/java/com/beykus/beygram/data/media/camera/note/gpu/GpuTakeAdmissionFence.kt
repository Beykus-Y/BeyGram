package com.beykus.beygram.data.media.camera.note.gpu

/**
 * JVM-only admission policy for the experimental GPU video-note path.
 *
 * A take owns camera admission until its CameraX/GL/codec/muxer cleanup is proven complete. The
 * capture session already exposes that proof as a monotonic release latch, so this fence tracks
 * the most recent take and reads the latch instead of listening for cancellation events:
 *
 *  - cancelling or discarding a result never changes the latch and therefore never opens admission;
 *  - a release that completes before `stop()` returns is observed as already released;
 *  - a release that completes after a timeout is observed by the next admission attempt;
 *  - a take whose cleanup never completes keeps admission closed, but every check stays
 *    non-blocking so callers fail fast instead of waiting forever.
 *
 * While the latch is open the holder must keep the process-wide camera lease. The next
 * acquisition then retries and proceeds only after the physical release.
 */
internal class GpuTakeAdmissionFence {
    /** Non-blocking view of one take's physical cleanup. Implemented by the capture session. */
    internal fun interface CleanupRelease {
        fun isReleased(): Boolean
    }

    private val lock = Any()
    private var tracked: CleanupRelease? = null

    /**
     * Registers [cleanup] as the take that owns admission. Returns false when an earlier take has
     * not released yet, so an unreleased take can never be overwritten by a newer one.
     */
    fun track(cleanup: CleanupRelease): Boolean = synchronized(lock) {
        val previous = tracked
        if (previous != null && !previous.isReleased()) return false
        tracked = cleanup
        true
    }

    /** True while the latest tracked take has not proven physical resource release. */
    fun hasUnreleasedCleanup(): Boolean = synchronized(lock) {
        val cleanup = tracked ?: return false
        !cleanup.isReleased()
    }
}

/**
 * Process-wide fence for the experimental GPU backend. Only the opted-in GPU path tracks takes;
 * the legacy CameraX Recorder→Media3 path never consults or mutates it.
 */
internal val gpuTakeAdmissionFence = GpuTakeAdmissionFence()
