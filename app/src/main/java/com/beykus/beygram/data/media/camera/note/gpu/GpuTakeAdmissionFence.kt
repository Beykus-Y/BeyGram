package com.beykus.beygram.data.media.camera.note.gpu

/**
 * JVM-only admission policy for the experimental GPU video-note path.
 *
 * A take owns camera admission until its CameraX/GL/codec cleanup is proven complete. When a
 * timeout leaves cleanup unconfirmed, admission stays closed instead of being released together
 * with the UI take. The deferred cleanup then opens admission exactly once, through
 * [confirmCleanup]. This is deliberately independent of Android so the timeout/release ordering
 * can be tested without a camera or a wall-clock wait.
 */
internal class GpuTakeAdmissionFence {
    internal class Take internal constructor(val id: Long)

    private val lock = Any()
    private var active: Take? = null
    private var pendingCleanup: Take? = null
    private var nextId = 1L

    /** Returns an admission token, or null while another take or an unconfirmed cleanup owns it. */
    fun tryAcquire(): Take? = synchronized(lock) {
        if (active != null || pendingCleanup != null) return null
        Take(nextId++).also { active = it }
    }

    /**
     * Ends [take]. A confirmed cleanup reopens admission immediately. An unconfirmed cleanup keeps
     * admission closed and records the one take that may later confirm it. Duplicate or stale
     * releases are ignored, so one take cannot release admission twice.
     */
    fun release(take: Take, cleanupConfirmed: Boolean): Boolean = synchronized(lock) {
        if (active !== take) return false
        active = null
        if (cleanupConfirmed) {
            true
        } else {
            pendingCleanup = take
            false
        }
    }

    /** The deferred cleanup has finished; reopen admission exactly once for its owning take. */
    fun confirmCleanup(take: Take): Boolean = synchronized(lock) {
        if (pendingCleanup !== take) return false
        pendingCleanup = null
        true
    }

    /** True while a timeout left cleanup unconfirmed and a competing take must be refused. */
    fun isBlocked(): Boolean = synchronized(lock) { pendingCleanup != null }
}
