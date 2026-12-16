package com.beykus.beygram.data.media.camera.note.gpu

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

private const val MIN_RECOVERED_VIDEO_SPAN_US = 1_000_000L
private const val MAX_RECOVERED_TRACK_OFFSET_US = 100_000L
private const val MAX_TRACK_SAMPLES = 12_000

internal data class GpuRecoverySampleSpan(val firstUs: Long, val lastUs: Long)

/** A long audio tail must not make a short frozen picture appear to meet the note minimum. */
internal fun gpuRecoverySpansAreUsable(video: GpuRecoverySampleSpan?, audio: GpuRecoverySampleSpan?): Boolean {
    if (video == null || audio == null || video.firstUs < 0 || audio.firstUs < 0 ||
        video.lastUs < video.firstUs || audio.lastUs <= audio.firstUs
    ) return false
    return video.lastUs - video.firstUs >= MIN_RECOVERED_VIDEO_SPAN_US &&
        kotlin.math.abs(audio.firstUs - video.firstUs) <= MAX_RECOVERED_TRACK_OFFSET_US &&
        kotlin.math.abs(audio.lastUs - video.lastUs) <= MAX_RECOVERED_TRACK_OFFSET_US
}

/** Inspect actual output samples, not submitted frame times or container duration. */
internal fun verifyGpuInterruptedTrackSpans(file: File) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        val videoTracks = (0 until extractor.trackCount).filter {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_VIDEO_AVC
        }
        val audioTracks = (0 until extractor.trackCount).filter {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
        }
        val videoTrack = videoTracks.single()
        val audioTrack = audioTracks.single()
        extractor.selectTrack(videoTrack)
        extractor.selectTrack(audioTrack)
        var video: GpuRecoverySampleSpan? = null
        var audio: GpuRecoverySampleSpan? = null
        var samples = 0
        while (true) {
            val track = extractor.sampleTrackIndex
            if (track < 0) break
            val ptsUs = extractor.sampleTime
            check(ptsUs >= 0 && ++samples <= MAX_TRACK_SAMPLES) { "Invalid or excessive GPU recovery samples" }
            if (extractor.sampleSize > 0) {
                when (track) {
                    videoTrack -> video = appendRecoveredSample(video, ptsUs)
                    audioTrack -> audio = appendRecoveredSample(audio, ptsUs)
                    else -> error("Unexpected GPU recovery track")
                }
            }
            if (!extractor.advance()) break
        }
        check(gpuRecoverySpansAreUsable(video, audio)) { "Interrupted GPU note has too little video or mismatched A/V samples" }
    } finally {
        extractor.release()
    }
}

private fun appendRecoveredSample(current: GpuRecoverySampleSpan?, ptsUs: Long): GpuRecoverySampleSpan {
    if (current == null) return GpuRecoverySampleSpan(ptsUs, ptsUs)
    check(ptsUs >= current.lastUs) { "GPU recovery sample timestamps regressed" }
    return current.copy(lastUs = ptsUs)
}
