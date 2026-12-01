package com.beykus.beygram.data.media.camera.note

import android.app.Instrumentation
import android.hardware.camera2.CameraCharacteristics
import android.util.Range
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** One Preview use case. CameraX returns the producer surface before the GL worker releases it. */
internal class PocPreviewSource(
    private val instrumentation: Instrumentation,
    private val input: PocCameraTexture,
    private val facing: Int,
    rotation: Int
) : AutoCloseable {
    private val provider = ProcessCameraProvider.getInstance(instrumentation.targetContext).get(10, TimeUnit.SECONDS)
    private val executor = instrumentation.targetContext.mainExecutor
    private val selector = CameraSelector.Builder().requireLensFacing(facing).build()
    private val preview = Preview.Builder().setTargetRotation(rotation)
        .setTargetFrameRate(Range(GpuNotePoc.FPS, GpuNotePoc.FPS))
        .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY).build()
    private lateinit var owner: LifecycleOwner
    private val returned = CountDownLatch(1)
    private var provided = false
    val geometry = AtomicReference<PocCameraGeometry>()
    val failure = AtomicReference<Exception>()

    fun open() = onMain {
        val cameraInfo = provider.getCameraInfo(selector)
        val source = Camera2CameraInfo.from(cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
        check(source == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME) {
            "Camera timestamp source is not comparable to BOOTTIME (source=$source)"
        }
        owner = object : LifecycleOwner {
            private val registry = LifecycleRegistry(this)
            override val lifecycle: LifecycleRegistry get() = registry
        }
        owner.run { (lifecycle as LifecycleRegistry).currentState = Lifecycle.State.STARTED }
        preview.setSurfaceProvider(executor) { request ->
            if (provided) {
                request.willNotProvideSurface()
                failure.compareAndSet(null, IllegalStateException("Preview replaced its surface during recording"))
            } else {
                val size = request.resolution
                input.texture.setDefaultBufferSize(size.width, size.height)
                request.setTransformationInfoListener(executor) { info ->
                    try {
                        geometry.set(PocCameraGeometry(
                            size, info.cropRect, info.rotationDegrees, info.isMirroring,
                            cameraInfo.sensorRotationDegrees,
                            facing == CameraSelector.LENS_FACING_FRONT, info.hasCameraTransform()
                        ))
                    } catch (problem: Exception) {
                        failure.compareAndSet(null, problem)
                    }
                }
                provided = true
                request.provideSurface(input.surface, executor) { result ->
                    request.clearTransformationInfoListener()
                    returned.countDown()
                    if (result.resultCode != androidx.camera.core.SurfaceRequest.Result.RESULT_SURFACE_USED_SUCCESSFULLY) {
                        failure.compareAndSet(null, IllegalStateException("Preview surface result ${result.resultCode}"))
                    }
                }
            }
        }
        provider.bindToLifecycle(owner, selector, preview)
        Unit
    }

    override fun close() {
        onMain {
            preview.setSurfaceProvider(null)
            provider.unbind(preview)
            if (::owner.isInitialized) (owner.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.DESTROYED
        }
        check(!provided || returned.await(5, TimeUnit.SECONDS)) { "CameraX did not return the producer surface" }
    }

    private fun <T> onMain(operation: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(operation) }
        return checkNotNull(result).getOrThrow()
    }
}
