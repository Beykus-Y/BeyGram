package com.beykus.beygram.data.media.camera.note

import com.beykus.beygram.data.media.camera.note.gpu.GpuCameraTexture
import com.beykus.beygram.data.media.camera.note.gpu.GpuMaskedSurface

/** Instrumentation exercises the same production OES mask and texture ownership code. */
internal typealias PocMaskedSurface = GpuMaskedSurface
internal typealias PocCameraTexture = GpuCameraTexture
