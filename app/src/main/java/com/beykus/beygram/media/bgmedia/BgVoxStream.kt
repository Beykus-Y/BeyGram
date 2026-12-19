package com.beykus.beygram.media.bgmedia

/** Reusable opt-in PCM bridge. No recording, runtime settings or implicit noise training. */
internal class BgVoxStream private constructor(
    val sampleRate: Int,
    private var nativeHandle: Long,
) : AutoCloseable {
    enum class Mode { Bypass, CalibratedDenoise }

    val frameSamples: Int = sampleRate / 100
    val activeMode: Mode = if (nativeHandle == 0L) Mode.Bypass else Mode.CalibratedDenoise
    val latencyMs: Int = if (activeMode == Mode.CalibratedDenoise) 10 else 0
    private var closed = false

    /**
     * Process one 10 ms mono PCM16 frame. Input and output may be the same array.
     * With native denoise discard the first output; feed one zero frame at the end
     * to drain the 10 ms tail. In bypass there is no priming, delay or drain.
     */
    @Synchronized
    fun process(input: ShortArray, output: ShortArray) {
        check(!closed) { "BG Vox session is closed" }
        require(input.size == frameSamples && output.size >= frameSamples)
        if (nativeHandle == 0L) {
            input.copyInto(output)
        } else {
            check(BgVoxStreamNative.nativeProcess(nativeHandle, input, output)) {
                "BG Vox could not process a valid PCM frame"
            }
        }
    }

    /** Train only with known background from the current route; never assume speech is absent. */
    @Synchronized
    fun learnNoise(noise: ShortArray): Boolean {
        check(!closed) { "BG Vox session is closed" }
        require(noise.size == frameSamples)
        if (nativeHandle == 0L) return false
        check(BgVoxStreamNative.nativeLearnNoise(nativeHandle, noise)) {
            "BG Vox could not accept a valid calibration frame"
        }
        return true
    }

    /** Discards delayed PCM and calibration when the capture route or continuity changes. */
    @Synchronized
    fun reset() {
        check(!closed) { "BG Vox session is closed" }
        if (nativeHandle != 0L) BgVoxStreamNative.nativeReset(nativeHandle)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        val handle = nativeHandle
        nativeHandle = 0L
        if (handle != 0L) BgVoxStreamNative.nativeClose(handle)
    }

    companion object {
        /**
         * Bypass is the default and does not attempt to load a native library.
         * When native denoise is unavailable, inspect activeMode/latencyMs to
         * observe the fallback before starting a stream. The mode cannot change
         * during the session.
         */
        fun open(sampleRate: Int, mode: Mode = Mode.Bypass): BgVoxStream {
            require(sampleRate == 16_000 || sampleRate == 48_000)
            val handle = if (mode == Mode.CalibratedDenoise) {
                try {
                    BgMediaSdk.ensureLoaded()
                    BgVoxStreamNative.nativeOpen(sampleRate)
                } catch (_: BgMediaException.InitializationException) {
                    0L
                } catch (_: LinkageError) {
                    0L // An older BG Media native library does not expose this bridge.
                }
            } else {
                0L
            }
            return BgVoxStream(sampleRate, handle)
        }
    }
}

// JVM names are fixed by their corresponding JNI entry points.
private object BgVoxStreamNative {
    external fun nativeOpen(sampleRate: Int): Long
    external fun nativeProcess(handle: Long, input: ShortArray, output: ShortArray): Boolean
    external fun nativeLearnNoise(handle: Long, noise: ShortArray): Boolean
    external fun nativeReset(handle: Long)
    external fun nativeClose(handle: Long)
}
