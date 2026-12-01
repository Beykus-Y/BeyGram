package com.beykus.beygram.ui.screens.chat

import android.os.Handler
import android.os.Looper
import com.beykus.beygram.data.media.camera.CameraUseArbiter
import com.beykus.beygram.data.media.camera.cameraUseArbiter

/** External arbitration for the existing recorder, including its asynchronous Finalize. */
internal object VideoNoteCameraEntry {
    private val main = Handler(Looper.getMainLooper())
    private var currentRecorder: VideoNoteRecorder? = null
    private var lease: CameraUseArbiter.Lease? = null

    fun press(recorder: VideoNoteRecorder): Boolean {
        if (currentRecorder === recorder) return true
        val acquired = cameraUseArbiter.tryAcquire() ?: return false
        currentRecorder = recorder
        lease = acquired
        try {
            recorder.press()
        } finally {
            releaseIfIdle(recorder)
        }
        return true
    }

    fun afterFocusReleased(recorder: VideoNoteRecorder) {
        // The existing callback may run before CameraX finalization or unbind in the same stack.
        main.post { releaseIfIdle(recorder) }
    }

    fun dispose(recorder: VideoNoteRecorder) {
        if (currentRecorder === recorder) {
            recorder.dispose()
            releaseIfIdle(recorder)
        } else {
            cameraUseArbiter.runWhenIdle { recorder.dispose() }
        }
    }

    private fun releaseIfIdle(recorder: VideoNoteRecorder) {
        if (currentRecorder !== recorder || recorder.cameraInUse) return
        val acquired = lease
        currentRecorder = null
        lease = null
        acquired?.release()
    }
}
