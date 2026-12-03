package com.beykus.beygram.data.speech

import androidx.annotation.Keep
import java.nio.ByteBuffer

@Keep
internal object NativeSpeech {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("bgspeech_jni")
            version() == 7
        } catch (_: LinkageError) {
            false
        }
    }

    private external fun version(): Int
    external fun openModel(asr: ByteBuffer, vad: ByteBuffer): Long
    external fun closeModel(model: Long)
    external fun openStream(model: Long, language: String): Long
    external fun pushStream(stream: Long, pcm: FloatArray, count: Int): ByteArray?
    external fun finishStream(stream: Long): ByteArray?
    external fun closeStream(stream: Long)
    external fun openFile(model: Long, language: String, pcm: FloatArray, count: Int): Long
    external fun nextFile(file: Long): ByteArray?
    external fun fileProgress(file: Long): Float
    external fun closeFile(file: Long)
}
