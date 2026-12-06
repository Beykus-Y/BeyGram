package com.beykus.beygram.ui.screens.chat

import android.os.Handler
import android.os.Looper
import com.beykus.beygram.data.media.camera.CameraUseArbiter
import com.beykus.beygram.data.media.camera.cameraUseArbiter
import com.beykus.beygram.data.media.camera.note.gpu.gpuTakeAdmissionFence

/** External arbitration for the existing recorder, including its asynchronous Finalize. */
internal object VideoNoteCameraEntry {
    private val main = Handler(Looper.getMainLooper())
    private var currentRecorder: VideoNoteRecorder? = null
    private var lease: CameraUseArbiter.Lease? = null

    fun press(recorder: VideoNoteRecorder): Boolean {
        // A timed-out GPU finalize may have dropped the take while its worker still owns CameraX.
        // Refuse before starting either backend instead of binding a camera over those resources.
        if (gpuTakeAdmissionFence.hasUnreleasedCleanup()) return false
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
        if (acquired == null) return
        if (gpuTakeAdmissionFence.hasUnreleasedCleanup()) {
            // Keep process-wide admission instead of handing the camera to a new take. The next
            // acquisition retries this check; it proceeds only after the real release latch opens.
            acquired.retainUntilClean {
                check(!gpuTakeAdmissionFence.hasUnreleasedCleanup()) {
                    "GPU video-note resources are still releasing"
                }
            }
        } else {
            acquired.release()
        }
    }
}
