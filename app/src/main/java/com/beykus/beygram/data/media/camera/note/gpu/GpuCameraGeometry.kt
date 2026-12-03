package com.beykus.beygram.data.media.camera.note.gpu

import android.graphics.Rect
import android.opengl.Matrix
import android.util.Size
import com.beykus.beygram.data.media.GpuVideoNoteFormat

/** Maps output GL coordinates through the desired crop and removes the producer's built-in orientation. */
internal class GpuCameraGeometry(
    size: Size,
    crop: Rect,
    rotation: Int,
    mirror: Boolean,
    sensorRotation: Int,
    producerMirrors: Boolean,
    hasCameraTransform: Boolean
) {
    private val extra = FloatArray(16)

    init {
        require(crop.left >= 0 && crop.top >= 0 && crop.right <= size.width && crop.bottom <= size.height)
        val side = minOf(crop.width(), crop.height())
        require(side >= GpuVideoNoteFormat.SIDE) { "Camera crop would require upscaling" }
        val want = coordinates(
            (crop.exactCenterX() - side / 2f) / size.width,
            (crop.exactCenterY() - side / 2f) / size.height,
            side.toFloat() / size.width, side.toFloat() / size.height,
            rotation, mirror
        )
        val builtIn = coordinates(0f, 0f, 1f, 1f, if (hasCameraTransform) sensorRotation else 0,
            hasCameraTransform && producerMirrors)
        val inverse = FloatArray(16)
        check(Matrix.invertM(inverse, 0, builtIn, 0))
        Matrix.multiplyMM(extra, 0, inverse, 0, want, 0)
    }

    fun apply(producer: FloatArray, output: FloatArray) {
        Matrix.multiplyMM(output, 0, producer, 0, extra, 0)
    }

    private fun coordinates(
        left: Float, top: Float, width: Float, height: Float, clockwise: Int, mirror: Boolean
    ): FloatArray {
        fun sample(u: Float, v: Float): Pair<Float, Float> {
            val x = if (mirror) 1f - u else u
            val y = 1f - v
            val (sourceX, sourceY) = when (clockwise) {
                0 -> x to y
                90 -> y to 1f - x
                180 -> 1f - x to 1f - y
                270 -> 1f - y to x
                else -> error("Invalid camera rotation $clockwise")
            }
            return left + sourceX * width to top + sourceY * height
        }

        val (x0, y0) = sample(0f, 0f)
        val (x1, y1) = sample(1f, 0f)
        val (x2, y2) = sample(0f, 1f)
        return floatArrayOf(
            x1 - x0, y1 - y0, 0f, 0f,
            x2 - x0, y2 - y0, 0f, 0f,
            0f, 0f, 1f, 0f,
            x0, y0, 0f, 1f
        )
    }
}
