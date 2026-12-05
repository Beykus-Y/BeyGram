package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.media.ComposerRecordingMode

/** Dictation is an opt-in replacement source for voice notes, never an extra microphone beside MediaRecorder. */
internal enum class VoiceNoteCaptureRoute { MediaRecorder, SharedPcmDictation }

internal fun voiceNoteCaptureRoute(
    mode: ComposerRecordingMode,
    dictationEnabled: Boolean,
    microphonePermissionGranted: Boolean,
): VoiceNoteCaptureRoute = if (
    mode == ComposerRecordingMode.Voice && dictationEnabled && microphonePermissionGranted
) VoiceNoteCaptureRoute.SharedPcmDictation else VoiceNoteCaptureRoute.MediaRecorder
