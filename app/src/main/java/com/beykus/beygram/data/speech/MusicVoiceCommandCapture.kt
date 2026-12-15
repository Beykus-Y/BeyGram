package com.beykus.beygram.data.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeoutOrNull

internal enum class MusicVoiceCaptureFailure { Interrupted, NoSpeech }
internal class MusicVoiceCaptureException(val reason: MusicVoiceCaptureFailure) : Exception()

private const val RATE = SpeechService.sampleRate
private const val BLOCK_FRAMES = RATE / 50
private const val MAX_FRAMES = RATE * 8
private const val MIN_FRAMES = RATE / 6
private const val MAX_QUEUED_BLOCKS = 64
private const val MIN_SIGNAL = 160 // Reject a silenced recorder; not a confidence score or VAD.

@SuppressLint("MissingPermission") // The foreground host rechecks RECORD_AUDIO at admission.
internal suspend fun recognizeMusicVoiceCommand(
    context: Context,
    service: SpeechService,
    language: SpeechLanguage,
    isFinished: () -> Boolean,
    isEligible: suspend () -> Boolean,
    onListening: suspend () -> Unit,
): SpeechTranscript {
    fun interrupted(): Nothing = throw MusicVoiceCaptureException(MusicVoiceCaptureFailure.Interrupted)
    val manager = context.getSystemService(AudioManager::class.java) ?: interrupted()
    val pcm = channelFlow {
        // Collection begins only after the installed TinyASR model and its stream open.
        // Confirm that the pause lease actually removed music before opening the microphone.
        val quiet = withTimeoutOrNull(650L) {
            var quietSamples = 0
            while (quietSamples < 3) {
                if (isFinished() || !isEligible() || manager.mode != AudioManager.MODE_NORMAL) return@withTimeoutOrNull false
                if (manager.isMusicActive) quietSamples = 0 else quietSamples++
                if (quietSamples < 3) delay(30)
            }
            true
        }
        if (quiet != true) interrupted()

        val channels = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(RATE, channels, encoding)
        if (minimum <= 0) interrupted()
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            RATE, channels, encoding, maxOf(minimum, BLOCK_FRAMES * 8),
        )
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED || !isEligible()) interrupted()
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) interrupted()
            onListening()
            val block = ShortArray(BLOCK_FRAMES)
            var captured = 0
            var peak = 0
            var route: Int? = null
            while (!isFinished() && captured < MAX_FRAMES) {
                ensureActive()
                if (!isEligible() || manager.mode != AudioManager.MODE_NORMAL || manager.isMusicActive) interrupted()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    recorder.activeRecordingConfiguration?.isClientSilenced == true
                ) interrupted()
                val count = recorder.read(
                    block, 0, minOf(block.size, MAX_FRAMES - captured), AudioRecord.READ_NON_BLOCKING,
                )
                if (count < 0) interrupted()
                if (count > 0) {
                    // Verify the actual routed microphone. A missing/moving route is not confidence.
                    val device = recorder.routedDevice?.id ?: interrupted()
                    if (route != null && route != device) interrupted()
                    route = device
                    for (i in 0 until count) peak = maxOf(peak, abs(block[i].toInt()))
                    val samples = FloatArray(count) { i -> block[i] * (1f / 32_768f) }
                    if (trySend(SpeechPcm(samples)).isFailure) interrupted()
                    captured += count
                } else {
                    delay(10)
                }
            }
            if (captured < MIN_FRAMES || peak < MIN_SIGNAL) {
                throw MusicVoiceCaptureException(MusicVoiceCaptureFailure.NoSpeech)
            }
        } finally {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) runCatching { recorder.stop() }
            recorder.release()
        }
    }.buffer(MAX_QUEUED_BLOCKS)
    return service.stream(language, pcm) { /* Only the final transcript may execute a command. */ }
}
