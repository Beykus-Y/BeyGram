package com.beykus.beygram.data.media.camera.note.gpu

/** The producer callback and the worker's deliberate teardown share one terminal boundary. */
internal class GpuProducerLossFence {
    private var closing = false
    private var firstLoss: Exception? = null

    @Synchronized
    fun observeLoss(failure: Exception): Boolean {
        if (closing || firstLoss != null) return false
        firstLoss = failure
        return true
    }

    @Synchronized
    fun observedLoss(): Exception? = firstLoss

    /** Seals capture only after EOS succeeded, but still recognizes the first prior loss. */
    @Synchronized
    fun beginIntentionalClose(): Exception? {
        closing = true
        return firstLoss
    }
}
