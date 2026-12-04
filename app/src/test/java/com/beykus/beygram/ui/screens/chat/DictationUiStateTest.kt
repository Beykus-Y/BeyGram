package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationUiStateTest {
    @Test
    fun idleHasNoControls() {
        val state = DictationUiState()
        assertFalse(state.isActive)
        assertFalse(state.canFinish)
        assertFalse(state.canPause)
        assertFalse(state.canResume)
        assertFalse(state.canSendVoice)
        assertFalse(state.canInsertPartial)
        assertFalse(state.hasLiveText)
    }

    @Test
    fun listeningOffersPauseFinishAndVoice() {
        val state = DictationUiState(phase = DictationPhase.Listening)
        assertTrue(state.isActive)
        assertTrue(state.canPause)
        assertFalse(state.canResume)
        assertTrue(state.canFinish)
        assertTrue(state.canSendVoice)
        assertFalse(state.canInsertPartial)
    }

    @Test
    fun pausedOffersResumeFinishAndVoice() {
        val state = DictationUiState(phase = DictationPhase.Paused)
        assertFalse(state.canPause)
        assertTrue(state.canResume)
        assertTrue(state.canFinish)
        assertTrue(state.canSendVoice)
    }

    @Test
    fun finalizingCannotFinishOrSendVoiceAgain() {
        val state = DictationUiState(phase = DictationPhase.Finalizing, sendingVoice = true)
        assertTrue(state.isActive)
        assertFalse(state.canFinish)
        assertFalse(state.canSendVoice)
        assertFalse(state.canInsertPartial)
    }

    @Test
    fun failureKeepsRecognizedTextAndVoiceAvailable() {
        val state = DictationUiState(
            phase = DictationPhase.Failed,
            stableText = "hello",
            hasVoice = true,
            failure = 1,
        )
        assertTrue(state.canInsertPartial)
        assertTrue(state.canSendVoice)
        assertFalse(state.canFinish)
    }

    @Test
    fun liveTextIncludesTheProvisionalTail() {
        assertTrue(DictationUiState(stableText = "hello").hasLiveText)
        assertTrue(DictationUiState(draftText = "wor").hasLiveText)
        assertFalse(DictationUiState(stableText = " ", draftText = "").hasLiveText)
    }
}
