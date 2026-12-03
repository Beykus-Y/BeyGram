package com.beykus.beygram.data.media.camera.note

import com.beykus.beygram.data.media.camera.note.gpu.GpuMicrophone
import com.beykus.beygram.data.media.GpuVideoNoteFormat

/** Synthetic audio/mux tests exercise the same production AudioRecord clock reader. */
internal const val POC_SAMPLE_RATE = GpuVideoNoteFormat.AUDIO_SAMPLE_RATE
internal typealias PocMicrophone = GpuMicrophone
