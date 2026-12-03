package com.beykus.beygram.data.media.camera.note.gpu

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES11Ext
import android.opengl.EGLExt
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.beykus.beygram.data.media.GpuVideoNoteFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** EGL rendering is confined to the calling encoder worker. */
internal class GpuMaskedSurface(private var input: Surface?, private val side: Int) : AutoCloseable {
    private var display = EGL14.EGL_NO_DISPLAY
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE
    private val previewOutput = GpuPreviewSurfaceSlot<PreviewSurfaceRequest, PreviewEglTarget>(
        create = { request ->
            val output = EGL14.eglCreateWindowSurface(
                display, checkNotNull(config), request.surface, intArrayOf(EGL14.EGL_NONE), 0
            )
            check(output != EGL14.EGL_NO_SURFACE) { "Could not attach the masked preview surface" }
            PreviewEglTarget(output, request.width, request.height)
        },
        release = { target ->
            check(EGL14.eglDestroySurface(display, target.surface)) { "Could not release the masked preview EGL surface" }
        }
    )
    private var config: android.opengl.EGLConfig? = null
    private var encoderOutputAttached = false
    private var program = 0
    private var position = -1
    private var phase = -1
    private var cameraProgram = 0

    private val quad = ByteBuffer.allocateDirect(8 * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    fun initialize() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "EGL initialization failed" }
        val config = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE
        )
        check(EGL14.eglChooseConfig(display, attributes, 0, config, 0, 1, count, 0) && count[0] > 0) {
            "No recordable GLES2 EGL config"
        }
        val selected = checkNotNull(config[0])
        this.config = selected
        context = EGL14.eglCreateContext(
            display, selected, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        check(context != EGL14.EGL_NO_CONTEXT)
        val output = input
        surface = if (output == null) {
            EGL14.eglCreatePbufferSurface(display, selected,
                intArrayOf(EGL14.EGL_WIDTH, side, EGL14.EGL_HEIGHT, side, EGL14.EGL_NONE), 0)
        } else {
            encoderOutputAttached = true
            EGL14.eglCreateWindowSurface(display, selected, output, intArrayOf(EGL14.EGL_NONE), 0)
        }
        check(surface != EGL14.EGL_NO_SURFACE)
        check(EGL14.eglMakeCurrent(display, surface, surface, context))
        program = link(FRAGMENT)
        position = GLES20.glGetAttribLocation(program, "position")
        phase = GLES20.glGetUniformLocation(program, "phase")
        check(position >= 0 && phase >= 0)
    }

    /** Attach the already-bound camera renderer to the encoder at take start, without rebinding it. */
    fun attachEncoderSurface(output: Surface) {
        check(display != EGL14.EGL_NO_DISPLAY && surface != EGL14.EGL_NO_SURFACE)
        check(!encoderOutputAttached) { "An encoder surface is already attached" }
        val encoderSurface = EGL14.eglCreateWindowSurface(
            display, checkNotNull(config), output, intArrayOf(EGL14.EGL_NONE), 0
        )
        check(encoderSurface != EGL14.EGL_NO_SURFACE) { "Could not attach the AVC encoder surface" }
        if (!EGL14.eglMakeCurrent(display, encoderSurface, encoderSurface, context)) {
            EGL14.eglDestroySurface(display, encoderSurface)
            error("Could not make the AVC encoder surface current")
        }
        val probeSurface = surface
        if (!EGL14.eglDestroySurface(display, probeSurface)) {
            EGL14.eglMakeCurrent(display, probeSurface, probeSurface, context)
            EGL14.eglDestroySurface(display, encoderSurface)
            error("Could not release the preflight EGL surface")
        }
        surface = encoderSurface
        encoderOutputAttached = true
    }

    /** Called on the renderer worker. The caller retains ownership of the Android Surface object. */
    fun attachPreviewSurface(surface: Surface, width: Int, height: Int, generation: Long): Boolean {
        check(display != EGL14.EGL_NO_DISPLAY && this.surface != EGL14.EGL_NO_SURFACE)
        require(width > 0 && height > 0)
        return previewOutput.attach(generation, PreviewSurfaceRequest(surface, width, height))
    }

    /** Called on the renderer worker; a stale UI destroy cannot detach a newer preview generation. */
    fun releasePreviewSurface(generation: Long): Boolean = previewOutput.detach(generation)

    fun draw(frame: Int, timestampNs: Long) {
        GLES20.glViewport(0, 0, side, side)
        GLES20.glUseProgram(program)
        GLES20.glUniform1f(phase, (frame % 30) / 30f)
        render(position, timestampNs)
    }

    fun cameraInput(): GpuCameraTexture {
        check(cameraProgram == 0)
        cameraProgram = link(CAMERA_FRAGMENT)
        val texture = IntArray(1)
        GLES20.glGenTextures(1, texture, 0)
        val target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES
        GLES20.glBindTexture(target, texture[0])
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return GpuCameraTexture(texture[0])
    }

    fun drawCamera(input: GpuCameraTexture, geometry: GpuCameraGeometry, timestampNs: Long) {
        input.texture.getTransformMatrix(input.producerMatrix)
        geometry.apply(input.producerMatrix, input.outputMatrix)
        GLES20.glViewport(0, 0, side, side)
        GLES20.glUseProgram(cameraProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, input.id)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(cameraProgram, "camera"), 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(cameraProgram, "transform"), 1, false,
            input.outputMatrix, 0)
        render(GLES20.glGetAttribLocation(cameraProgram, "position"), timestampNs)
    }

    private fun render(position: Int, timestampNs: Long) {
        previewOutput.current?.let { target ->
            check(EGL14.eglMakeCurrent(display, target.surface, target.surface, context)) {
                "Could not select the masked preview EGL surface"
            }
            val side = minOf(target.width, target.height)
            GLES20.glViewport((target.width - side) / 2, (target.height - side) / 2, side, side)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            drawQuad(position)
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Masked GPU preview rendering failed" }
            check(EGL14.eglSwapBuffers(display, target.surface)) { "Preview surface rejected the masked frame" }
        }
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) {
            "Could not select the GPU encoder EGL surface"
        }
        GLES20.glViewport(0, 0, side, side)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        drawQuad(position)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Masked GPU frame rendering failed" }
        if (encoderOutputAttached) {
            check(EGLExt.eglPresentationTimeANDROID(display, surface, timestampNs)) { "Could not set video PTS" }
            check(EGL14.eglSwapBuffers(display, surface)) { "Encoder surface rejected the frame" }
        } else {
            GLES20.glFinish()
        }
    }

    private fun drawQuad(position: Int) {
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
    }

    override fun close() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        previewOutput.close()
        if (cameraProgram != 0) GLES20.glDeleteProgram(cameraProgram)
        if (program != 0) GLES20.glDeleteProgram(program)
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        EGL14.eglTerminate(display)
    }

    private data class PreviewSurfaceRequest(val surface: Surface, val width: Int, val height: Int)
    private data class PreviewEglTarget(val surface: android.opengl.EGLSurface, val width: Int, val height: Int)

    private fun link(fragmentSource: String): Int {
        val linked = GLES20.glCreateProgram()
        try {
            val vertex = compile(GLES20.GL_VERTEX_SHADER, VERTEX)
            try {
                val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
                try {
                    GLES20.glAttachShader(linked, vertex)
                    GLES20.glAttachShader(linked, fragment)
                    GLES20.glLinkProgram(linked)
                    val success = IntArray(1)
                    GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, success, 0)
                    check(success[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(linked) }
                } finally {
                    GLES20.glDeleteShader(fragment)
                }
            } finally {
                GLES20.glDeleteShader(vertex)
            }
            return linked
        } catch (failure: Exception) {
            GLES20.glDeleteProgram(linked)
            throw failure
        }
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val success = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, success, 0)
        if (success[0] == GLES20.GL_TRUE) return shader
        val reason = GLES20.glGetShaderInfoLog(shader)
        GLES20.glDeleteShader(shader)
        error(reason)
    }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142
        const val VERTEX = """
            attribute vec2 position;
            varying vec2 uv;
            void main() {
                uv = position;
                gl_Position = vec4(position, 0.0, 1.0);
            }
        """
        const val CAMERA_FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 uv;
            uniform samplerExternalOES camera;
            uniform mat4 transform;
            void main() {
                if (dot(uv, uv) >= 0.96) {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                } else {
                    vec2 st = (transform * vec4(uv * 0.5 + 0.5, 0.0, 1.0)).xy;
                    gl_FragColor = texture2D(camera, st);
                }
            }
        """
        const val FRAGMENT = """
            precision mediump float;
            varying vec2 uv;
            uniform float phase;
            void main() {
                // Inset by several pixels so chroma filtering cannot reveal the pattern outside the circle.
                if (dot(uv, uv) >= 0.96) {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                } else {
                    float stripe = step(0.5, fract((uv.x + phase) * 6.0));
                    gl_FragColor = vec4(0.85, 0.35 + 0.35 * stripe, 0.8 - 0.4 * stripe, 1.0);
                }
            }
        """
    }
}


/** Frame signals coalesce to one pending bit. No camera buffers are copied or queued by the app. */
internal class GpuCameraTexture(val id: Int) : AutoCloseable {
    val texture = SurfaceTexture(id)
    val surface = Surface(texture)
    val producerMatrix = FloatArray(16)
    val outputMatrix = FloatArray(16)
    private val pending = AtomicBoolean()
    private val callbacks = HandlerThread("gpu-poc-frame-signals").apply { start() }

    init {
        texture.setOnFrameAvailableListener({ pending.set(true) }, Handler(callbacks.looper))
    }

    fun nextTimestamp(): Long? {
        if (!pending.getAndSet(false)) return null
        texture.updateTexImage()
        return texture.timestamp
    }

    override fun close() {
        texture.setOnFrameAvailableListener(null)
        callbacks.quitSafely()
        surface.release()
        texture.release()
        GLES20.glDeleteTextures(1, intArrayOf(id), 0)
    }
}
