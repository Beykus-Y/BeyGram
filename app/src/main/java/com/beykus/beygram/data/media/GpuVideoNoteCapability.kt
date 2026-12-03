package com.beykus.beygram.data.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

/** The initial GPU experiment advertises only the encoder tuple actually queried here. */
object GpuVideoNoteFormat {
    const val SIDE = 480
    const val FPS = 30
    const val VIDEO_BITRATE = 1_400_000
    const val AUDIO_SAMPLE_RATE = 48_000
    const val AUDIO_CHANNELS = 1
    const val AUDIO_BITRATE = 96_000

    fun videoFormat() = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, SIDE, SIDE).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
        setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
    }

    fun audioFormat() = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, AUDIO_SAMPLE_RATE, AUDIO_CHANNELS).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
    }
}

data class GpuVideoNoteEncoderEvidence(
    val videoEncoderName: String?,
    val videoTupleSupported: Boolean,
    val audioEncoderName: String?,
    val audioTupleSupported: Boolean
)

/** Encoder support is one preflight input; it must not be mistaken for end-to-end camera readiness. */
data class GpuVideoNoteEncoderCapability(val tupleSupported: Boolean, val reason: String? = null) {
    init { require(tupleSupported || !reason.isNullOrBlank()) }
}

/** Pure policy kept separate from MediaCodec queries so tuple/fallback reasons are unit-testable. */
object GpuVideoNoteCapabilityPolicy {
    fun encoderCapability(evidence: GpuVideoNoteEncoderEvidence): GpuVideoNoteEncoderCapability = when {
        !evidence.videoTupleSupported -> GpuVideoNoteEncoderCapability(false,
            "No AVC surface encoder supports ${GpuVideoNoteFormat.SIDE}x${GpuVideoNoteFormat.SIDE}@${GpuVideoNoteFormat.FPS}")
        !evidence.audioTupleSupported -> GpuVideoNoteEncoderCapability(false,
            "No AAC-LC encoder supports ${GpuVideoNoteFormat.AUDIO_SAMPLE_RATE} Hz mono at ${GpuVideoNoteFormat.AUDIO_BITRATE} bps")
        else -> GpuVideoNoteEncoderCapability(true)
    }
}

/** Codec-only survey: does not open CameraX, a microphone, EGL, or a codec instance. */
object GpuVideoNoteCodecSurvey {
    fun inspect(): GpuVideoNoteEncoderEvidence = runCatching {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val videoFormat = GpuVideoNoteFormat.videoFormat()
        val audioFormat = GpuVideoNoteFormat.audioFormat()
        val videoName = codecs.findEncoderForFormat(videoFormat)
        val audioName = codecs.findEncoderForFormat(audioFormat)
        GpuVideoNoteEncoderEvidence(
            videoEncoderName = videoName,
            videoTupleSupported = videoName?.let { name ->
                val info = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { it.name == name }
                val capabilities = info?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                capabilities?.let { cap ->
                    cap.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                        cap.videoCapabilities?.areSizeAndRateSupported(
                            GpuVideoNoteFormat.SIDE, GpuVideoNoteFormat.SIDE, GpuVideoNoteFormat.FPS.toDouble()
                        ) == true
                } == true
            } == true,
            audioEncoderName = audioName,
            audioTupleSupported = audioName?.let { name ->
                val info = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { it.name == name }
                val capabilities = info?.getCapabilitiesForType(MediaFormat.MIMETYPE_AUDIO_AAC)
                capabilities?.audioCapabilities?.let { audio ->
                    audio.isSampleRateSupported(GpuVideoNoteFormat.AUDIO_SAMPLE_RATE) &&
                        audio.bitrateRange.contains(GpuVideoNoteFormat.AUDIO_BITRATE)
                } == true
            } == true
        )
    }.getOrElse {
        GpuVideoNoteEncoderEvidence(null, false, null, false)
    }

    fun encoderCapability(): GpuVideoNoteEncoderCapability = GpuVideoNoteCapabilityPolicy.encoderCapability(inspect())
}
