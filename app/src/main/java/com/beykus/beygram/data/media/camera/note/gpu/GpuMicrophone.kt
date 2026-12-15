package com.beykus.beygram.data.media.camera.note.gpu

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import com.beykus.beygram.data.media.GpuVideoNoteFormat

internal class GpuMicrophone : AutoCloseable {
    private val timestamp = AudioTimestamp()
    private var anchorPosition: Long? = null
    private var anchorNs = 0L
    var clockDriftNs = 0L
        private set

    @SuppressLint("MissingPermission") // Caller must preflight RECORD_AUDIO before constructing this source.
    private val recorder = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
        .setAudioFormat(AudioFormat.Builder().setSampleRate(GpuVideoNoteFormat.AUDIO_SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
        .setBufferSizeInBytes(maxOf(GpuVideoNoteFormat.AUDIO_SAMPLE_RATE / 5,
            AudioRecord.getMinBufferSize(GpuVideoNoteFormat.AUDIO_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
        .build()

    init {
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            error("AudioRecord could not initialize the requested microphone format")
        }
    }

    fun start() {
        check(recorder.state == AudioRecord.STATE_INITIALIZED)
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
    }

    fun updateClock(): Boolean {
        if (recorder.getTimestamp(timestamp, AudioTimestamp.TIMEBASE_BOOTTIME) == AudioRecord.SUCCESS &&
            timestamp.nanoTime > 0) {
            val anchor = anchorPosition
            if (anchor == null) {
                anchorNs = timestamp.nanoTime
                anchorPosition = timestamp.framePosition
            } else {
                clockDriftNs = timestamp.nanoTime - timeNs(timestamp.framePosition)
            }
        }
        return anchorPosition != null
    }

    fun timeNs(framePosition: Long): Long =
        anchorNs + (framePosition - checkNotNull(anchorPosition)) * 1_000_000_000L / GpuVideoNoteFormat.AUDIO_SAMPLE_RATE

    fun read(samples: ShortArray, offset: Int, size: Int): Int {
        val count = recorder.read(samples, offset, size, AudioRecord.READ_NON_BLOCKING)
        check(count >= 0) { "AudioRecord read failed: $count" }
        return count
    }

    override fun close() {
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        } finally {
            recorder.release()
        }
    }
}
