package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.media.ComposerRecordingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceNoteCaptureRouteTest {
    @Test
    fun optedInVoiceNoteUsesOneSharedPcmSourceOnlyAfterPermission() {
        assertEquals(
            VoiceNoteCaptureRoute.SharedPcmDictation,
            voiceNoteCaptureRoute(ComposerRecordingMode.Voice, dictationEnabled = true, microphonePermissionGranted = true),
        )
        assertEquals(
            VoiceNoteCaptureRoute.MediaRecorder,
            voiceNoteCaptureRoute(ComposerRecordingMode.Voice, dictationEnabled = true, microphonePermissionGranted = false),
        )
    }

    @Test
    fun defaultVoiceAndEveryVideoNoteKeepTheirExistingRecorder() {
        assertEquals(
            VoiceNoteCaptureRoute.MediaRecorder,
            voiceNoteCaptureRoute(ComposerRecordingMode.Voice, dictationEnabled = false, microphonePermissionGranted = true),
        )
        assertEquals(
            VoiceNoteCaptureRoute.MediaRecorder,
            voiceNoteCaptureRoute(ComposerRecordingMode.Video, dictationEnabled = true, microphonePermissionGranted = true),
        )
    }
}
