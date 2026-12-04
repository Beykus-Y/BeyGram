package com.beykus.beygram.data.media.camera.note.gpu

import com.beykus.beygram.data.media.VideoNoteStatus
import java.util.Locale

/** Capture-only timing exposed by the GPU writer after the muxer has finalized successfully. */
internal interface GpuCaptureTimingSource {
    val captureTiming: GpuCaptureTiming?
}

/** Stable, privacy-safe report entry: contains measured counts and A/V timing, never media data. */
internal fun GpuCaptureTiming.toDiagnosticEntry(): String {
    fun millis(nanoseconds: Long) = String.format(Locale.US, "%.3f", nanoseconds / 1_000_000.0)
    return "gpu_capture_timing video_frames=$videoFrames discarded_frames=$discardedFrames " +
        "audio_start_offset_ms=${millis(audioStartOffsetNs)} " +
        "audio_clock_drift_ms=${millis(audioClockDriftNs)} " +
        "audio_end_offset_ms=${millis(audioEndOffsetNs)}"
}

/** Per-take report lifecycle. A report opens only after GPU start succeeds and closes once. */
internal class GpuCaptureDiagnosticLifecycle(private val enabled: Boolean) {
    private var started = false
    private var terminal = false

    @Synchronized
    fun beginRecording(): Boolean {
        if (!enabled || started || terminal) return false
        started = true
        return true
    }

    @Synchronized
    fun finish(cancelled: Boolean, failed: Boolean): String? {
        if (!enabled || !started || terminal || (!cancelled && !failed)) return null
        terminal = true
        return if (cancelled) VideoNoteStatus.CANCELLED else VideoNoteStatus.RECORDING_FAILED
    }
}
