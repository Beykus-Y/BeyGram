package com.beykus.beygram.data.media.camera.note

import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** EGL rendering is confined to the calling encoder worker. */
internal class PocMaskedSurface(private val input: Surface, private val side: Int) : AutoCloseable {
    private var display = EGL14.EGL_NO_DISPLAY
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var position = -1
    private var phase = -1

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
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE
        )
        check(EGL14.eglChooseConfig(display, attributes, 0, config, 0, 1, count, 0) && count[0] > 0) {
            "No recordable GLES2 EGL config"
        }
        val selected = checkNotNull(config[0])
        context = EGL14.eglCreateContext(
            display, selected, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        check(context != EGL14.EGL_NO_CONTEXT)
        surface = EGL14.eglCreateWindowSurface(display, selected, input, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE)
        check(EGL14.eglMakeCurrent(display, surface, surface, context))
        program = GLES20.glCreateProgram()
        val vertex = compile(GLES20.GL_VERTEX_SHADER, VERTEX)
        try {
            val fragment = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT)
            try {
                GLES20.glAttachShader(program, vertex)
                GLES20.glAttachShader(program, fragment)
                GLES20.glLinkProgram(program)
                val success = IntArray(1)
                GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, success, 0)
                check(success[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(program) }
            } finally {
                GLES20.glDeleteShader(fragment)
            }
        } finally {
            GLES20.glDeleteShader(vertex)
        }
        position = GLES20.glGetAttribLocation(program, "position")
        phase = GLES20.glGetUniformLocation(program, "phase")
        check(position >= 0 && phase >= 0)
    }

    fun draw(frame: Int, timestampNs: Long) {
        GLES20.glViewport(0, 0, side, side)
        GLES20.glUseProgram(program)
        GLES20.glUniform1f(phase, (frame % 30) / 30f)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Masked GPU frame rendering failed" }
        check(EGLExt.eglPresentationTimeANDROID(display, surface, timestampNs)) { "Could not set video PTS" }
        check(EGL14.eglSwapBuffers(display, surface)) { "Encoder surface rejected the frame" }
    }

    override fun close() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        if (program != 0) GLES20.glDeleteProgram(program)
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        EGL14.eglTerminate(display)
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
