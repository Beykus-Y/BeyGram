package com.beykus.beygram.data.media.camera.note.gpu

import com.beykus.beygram.data.media.VideoNoteStatus
import java.util.Locale

/** BOOTTIME origin while recording, plus measured diagnostics after the muxer finalizes. */
internal interface GpuCaptureTimingSource {
    val captureOriginNs: Long?
    val captureFailedBeforeOrigin: Boolean
    val captureTerminated: Boolean get() = false
    val captureTiming: GpuCaptureTiming?
}

/** Stable, privacy-safe report entry: contains measured counts and A/V timing, never media data. */
internal fun GpuCaptureTiming.toDiagnosticEntry(): String {
    fun millis(nanoseconds: Long) = String.format(Locale.US, "%.3f", nanoseconds / 1_000_000.0)
    return "gpu_capture_timing video_frames=$videoFrames discarded_frames=$discardedFrames " +
        "audio_start_offset_ms=${millis(audioStartOffsetNs)} " +
        "audio_clock_drift_ms=${millis(audioClockDriftNs)} " +
        "audio_end_offset_ms=${millis(audioEndOffsetNs)}" +
        if (cameraInterrupted) " end=camera_interrupted" else ""
}

/** Per-take report lifecycle. State transitions and their report writes are serialized together. */
internal class GpuCaptureDiagnosticLifecycle(private val enabled: Boolean) {
    private var started = false
    private var terminal = false

    @Synchronized
    fun beginRecording(openReport: () -> Unit): Boolean {
        if (!enabled || started || terminal) return false
        started = true
        // Keep report creation within the same critical section as state transition so a
        // concurrent terminal callback cannot append before the RECORDING row is persisted.
        openReport()
        return true
    }

    @Synchronized
    fun finish(cancelled: Boolean, failed: Boolean, closeReport: (String) -> Unit): String? {
        if (!enabled || terminal || (!cancelled && !failed)) return null
        terminal = true
        if (!started) return null
        val status = if (cancelled) VideoNoteStatus.CANCELLED else VideoNoteStatus.RECORDING_FAILED
        // Cancellation before begin is remembered above, preventing a late start from opening
        // a report that could never be closed by the already-delivered lifecycle callback.
        closeReport(status)
        return status
    }
}
