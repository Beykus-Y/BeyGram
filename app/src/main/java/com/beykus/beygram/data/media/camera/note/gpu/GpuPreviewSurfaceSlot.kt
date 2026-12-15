package com.beykus.beygram.data.media.camera.note.gpu

/**
 * Tracks one replaceable UI preview target. Generations make delayed surface callbacks harmless;
 * the encoder output is deliberately owned elsewhere and is never touched by this slot.
 */
internal class GpuPreviewSurfaceSlot<Request : Any, Target : Any>(
    private val create: (Request) -> Target,
    private val release: (Target) -> Unit
) : AutoCloseable {
    private var latestGeneration = Long.MIN_VALUE
    private var target: Target? = null
    private var closed = false

    val current: Target? get() = target

    /** Apply only strictly newer surfaces. Releasing a previous preview never changes encoder state. */
    fun attach(generation: Long, request: Request): Boolean {
        if (closed || generation <= latestGeneration) return false
        latestGeneration = generation
        clearTarget()
        target = create(request)
        return true
    }

    /** A late destroy from an old SurfaceHolder generation cannot detach the current target. */
    fun detach(generation: Long): Boolean {
        if (closed || generation != latestGeneration) return false
        clearTarget()
        return true
    }

    override fun close() {
        if (closed) return
        closed = true
        clearTarget()
    }

    private fun clearTarget() {
        val previous = target
        target = null
        if (previous != null) release(previous)
    }
}
