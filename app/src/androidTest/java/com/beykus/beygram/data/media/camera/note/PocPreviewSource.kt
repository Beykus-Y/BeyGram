package com.beykus.beygram.data.media.camera.note

import android.app.Instrumentation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.beykus.beygram.data.media.camera.note.gpu.GpuCameraPreviewSource

/** Instrumentation adapter around the production CameraX SurfaceRequest/ownership implementation. */
internal class PocPreviewSource(
    private val instrumentation: Instrumentation,
    private val input: PocCameraTexture,
    facing: Int,
    rotation: Int
) : AutoCloseable {
    private val owner = object : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: LifecycleRegistry get() = registry
    }
    private val source = GpuCameraPreviewSource(instrumentation.targetContext, owner, input, facing, rotation)
    val geometry = source.geometry
    fun observedProducerLoss(): Exception? = source.observedProducerLoss()

    fun open() = onMain {
        (owner.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.STARTED
        source.open()
        Unit
    }

    override fun close() {
        source.close()
        onMain { (owner.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.DESTROYED }
    }

    private fun <T> onMain(operation: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(operation) }
        return checkNotNull(result).getOrThrow()
    }
}
