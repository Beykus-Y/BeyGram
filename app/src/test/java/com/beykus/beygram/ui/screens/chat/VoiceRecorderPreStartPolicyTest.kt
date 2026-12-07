package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.media.MediaRecorder
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.playback.CoexistenceAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaRecorder
import org.robolectric.shadows.ShadowStatFs

@Implements(MediaRecorder::class)
class PreStartPolicyMediaRecorderShadow : ShadowMediaRecorder() {
    @Implementation
    override fun prepare() {
        trace?.add("prepare")
        super.prepare()
    }

    @Implementation
    override fun start() {
        trace?.add("start")
        super.start()
    }

    companion object {
        internal var trace: MutableList<String>? = null
    }
}

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class, shadows = [PreStartPolicyMediaRecorderShadow::class])
class VoiceRecorderPreStartPolicyTest {
    @Test
    fun raisesTheRecordingPolicyBeforeOpeningCaptureAndClearsItOnCancel() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ShadowStatFs.registerStats(app.filesDir, 32768, 32768, 32768)
        val trace = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val scope = CoroutineScope(Job() + Dispatchers.Main)
        val recorder = AudioNoteRecorder(
            context = app,
            scope = scope,
            onFinished = { _, _ -> error("Cancel must not publish the take") },
            onError = errors::add,
            onCoexistence = { action ->
                trace += action?.name ?: "clear"
            },
        )

        PreStartPolicyMediaRecorderShadow.trace = trace
        try {
            recorder.press()
            assertTrue("Recording did not start: ${errors.joinToString()}", recorder.active)
            recorder.release(cancel = true)
            assertEquals(listOf(CoexistenceAction.RecordVoice.name, "prepare", "start", "clear"), trace)
            assertTrue(errors.isEmpty())
        } finally {
            recorder.dispose()
            scope.cancel()
            PreStartPolicyMediaRecorderShadow.trace = null
        }
    }
}
