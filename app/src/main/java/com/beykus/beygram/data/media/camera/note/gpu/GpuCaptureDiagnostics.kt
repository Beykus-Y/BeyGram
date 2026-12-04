package com.beykus.beygram.data.media.camera.note.gpu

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
