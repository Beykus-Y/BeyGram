package com.beykus.beygram.data.media.camera.note.gpu

import android.view.Surface
import java.util.concurrent.Future

/** Optional UI output for the already-bound GPU camera renderer. Never owns the AVC encoder target. */
internal interface GpuVideoNotePreviewOutput {
    /** Enqueue before start(); the future completes after EGL attaches on the renderer worker. */
    fun attachPreviewSurface(surface: Surface, width: Int, height: Int, generation: Long): Future<Boolean>?

    /** Surface destruction during recording cancels the session; before recording it detaches only UI output. */
    fun releasePreviewSurface(generation: Long): Future<Boolean>?
}
