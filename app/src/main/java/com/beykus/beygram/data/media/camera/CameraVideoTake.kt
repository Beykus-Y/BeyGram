package com.beykus.beygram.data.media.camera

import java.io.File

/** A paused or stopping capture continues to own the recorder until its matching Finalize. */
internal class CameraVideoTake(val file: File, val hasAudio: Boolean) {
    var stopping = false
        private set
    var discarded = false
        private set
    var started = false
        private set

    fun markStarted(): Boolean {
        if (stopping || started) return false
        started = true
        return true
    }

    fun requestStop(discard: Boolean): Boolean {
        discarded = discarded || discard
        if (stopping) return false
        stopping = true
        return true
    }
}


/** Holds the lease across Pause/Resume and ignores terminal events belonging to an older take. */
internal class CameraVideoTakeSlot {
    var active: CameraVideoTake? = null
        private set

    fun start(take: CameraVideoTake): Boolean {
        if (active != null) return false
        active = take
        return true
    }

    fun finish(take: CameraVideoTake): Boolean {
        if (active !== take) return false
        active = null
        return true
    }
}
