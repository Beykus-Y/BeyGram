package com.beykus.beygram.data.media.camera.note.gpu

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Range
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.LifecycleOwner
import com.beykus.beygram.data.media.GpuVideoNoteFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One CameraX Preview owns the OES producer. Surface release is awaited before the texture is closed. */
internal class GpuCameraPreviewSource(
    context: Context,
    private val owner: LifecycleOwner,
    private val input: GpuCameraTexture,
    facing: Int,
    rotation: Int,
    private val deadlineElapsedRealtimeMs: Long? = null,
    private val onSurfaceLost: (() -> Unit)? = null
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val provider = ProcessCameraProvider.getInstance(appContext).get(operationTimeoutMs(), TimeUnit.MILLISECONDS)
    private val executor = appContext.mainExecutor
    private val frontFacing = facing == CameraSelector.LENS_FACING_FRONT
    private val selector = CameraSelector.Builder().requireLensFacing(facing).build()
    private val preview = Preview.Builder().setTargetRotation(rotation)
        .setTargetFrameRate(Range(GpuVideoNoteFormat.FPS, GpuVideoNoteFormat.FPS))
        .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY).build()
    private val returned = CountDownLatch(1)
    private val provided = AtomicBoolean()
    private val producerLoss = GpuProducerLossFence()
    val geometry = AtomicReference<GpuCameraGeometry>()
    fun observedProducerLoss(): Exception? = producerLoss.observedLoss()
    fun beginIntentionalClose(): Exception? = producerLoss.beginIntentionalClose()

    fun open() = onMain {
        val cameraInfo = provider.getCameraInfo(selector)
        val source = Camera2CameraInfo.from(cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
        check(source == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME) {
            "Camera timestamp source is not comparable to BOOTTIME (source=$source)"
        }
        preview.setSurfaceProvider(executor) { request ->
            if (!provided.compareAndSet(false, true)) {
                fail(IllegalStateException("CameraX replaced the GPU input surface"))
                request.willNotProvideSurface()
            } else {
                val size = request.resolution
                input.texture.setDefaultBufferSize(size.width, size.height)
                request.setTransformationInfoListener(executor) { info ->
                    try {
                        geometry.set(GpuCameraGeometry(
                            size, info.cropRect, info.rotationDegrees, info.isMirroring,
                            cameraInfo.sensorRotationDegrees,
                            frontFacing,
                            info.hasCameraTransform()
                        ))
                    } catch (problem: Exception) {
                        fail(problem)
                    }
                }
                request.provideSurface(input.surface, executor) { result ->
                    // Even a successful return ends CameraX's use of this Surface. Publish the
                    // event before other callback work, fenced against intentional closure.
                    try {
                        fail(IllegalStateException("CameraX returned the GPU surface (${result.resultCode})"))
                    } finally {
                        try {
                            request.clearTransformationInfoListener()
                        } finally {
                            returned.countDown()
                        }
                    }
                }
            }
        }
        provider.bindToLifecycle(owner, selector, preview)
        Unit
    }

    override fun close() {
        beginIntentionalClose()
        onMain(timeoutMs = TimeUnit.SECONDS.toMillis(10)) {
            preview.setSurfaceProvider(null)
            provider.unbind(preview)
        }
        check(!provided.get() || returned.await(5, TimeUnit.SECONDS)) { "CameraX did not release the GPU input surface" }
    }

    private fun <T> onMain(timeoutMs: Long = operationTimeoutMs(), operation: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return operation()
        val lock = java.util.concurrent.FutureTask<T> { operation() }
        Handler(Looper.getMainLooper()).post(lock)
        return lock.get(timeoutMs, TimeUnit.MILLISECONDS)
    }

    private fun fail(problem: Exception) {
        if (producerLoss.observeLoss(problem)) onSurfaceLost?.invoke()
    }

    private fun operationTimeoutMs(): Long = deadlineElapsedRealtimeMs?.let {
        (it - SystemClock.elapsedRealtime()).coerceIn(1L, TimeUnit.SECONDS.toMillis(10))
    } ?: TimeUnit.SECONDS.toMillis(10)
}
