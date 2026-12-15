package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.CountDownLatch

/**
 * JVM-only admission policy for the experimental GPU video-note path.
 *
 * A take owns camera admission until its CameraX/GL/codec/muxer cleanup is proven complete. The
 * capture session proves that with a monotonic `CountDownLatch` that counts down only after the
 * owned close returns successfully, or when it never acquired resources. This fence retains that
 * latch — a plain JDK
 * object — instead of the session, its lifecycle owner or a lambda capturing them:
 *
 *  - cancelling or discarding a result never changes the latch and therefore never opens admission;
 *  - a release that completes before `stop()` returns is observed as already released;
 *  - a release that completes after a timeout is observed by the next admission attempt;
 *  - a released latch is dropped as soon as admission observes it, so a finished take is not kept
 *    in memory until the next GPU take;
 *  - a take whose cleanup never completes keeps admission closed, but every check stays
 *    non-blocking so callers fail fast instead of waiting forever.
 *
 * A timeout never opens admission: only the latch reaching zero does.
 *
 * While the latch is open the holder keeps the process-wide camera lease. A cleanup failure with
 * unknown ownership stays fail-closed until process recovery; admission is never opened by time.
 */
internal class GpuTakeAdmissionFence {
    private val lock = Any()
    private var tracked: CountDownLatch? = null

    /**
     * Registers [release] as the latch that proves the new take's cleanup. Returns false
     * when an earlier take has not released yet, so an unreleased take can never be overwritten by
     * a newer one. Only the latch is stored; the fence never keeps the capture session alive.
     */
    fun track(release: CountDownLatch): Boolean = synchronized(lock) {
        val previous = tracked
        if (previous != null && previous.count != 0L) return false
        tracked = release
        true
    }

    /** True while the latest tracked take has not proven physical resource release. */
    fun hasUnreleasedCleanup(): Boolean = synchronized(lock) {
        val release = tracked ?: return false
        if (release.count != 0L) return true
        // The take is done, so stop retaining even its latch. The latch is monotonic, so dropping
        // it here can never reopen admission for a later, still-unreleased take.
        tracked = null
        false
    }
}

/**
 * Process-wide fence for the experimental GPU backend. Only the opted-in GPU path tracks takes;
 * the legacy CameraX Recorder→Media3 path never consults or mutates it.
 */
internal val gpuTakeAdmissionFence = GpuTakeAdmissionFence()
