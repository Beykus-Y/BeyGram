package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationCapturePolicyTest {
    @Test
    fun captureRequiresForegroundCurrentOwnerAndAnIdleMicrophone() {
        val ready = DictationCaptureConditions(
            foreground = true,
            enabled = true,
            ownerMatches = true,
            competingMicrophone = false,
        )
        assertTrue(mayBeginDictationCapture(ready))
        assertFalse(mayBeginDictationCapture(ready.copy(foreground = false)))
        assertFalse(mayBeginDictationCapture(ready.copy(enabled = false)))
        assertFalse(mayBeginDictationCapture(ready.copy(ownerMatches = false)))
        // Audio/video note state is surfaced as competingMicrophone by the chat entry point.
        assertFalse(mayBeginDictationCapture(ready.copy(competingMicrophone = true)))
    }

    @Test
    fun delayedPermissionResultAfterLifecycleStopCannotAuthorizeCapture() {
        val request = PendingDictationPermissionStart()
        request.begin()
        request.cancel() // ON_STOP while the system permission UI is in front.
        assertFalse(request.consumeResult())

        request.begin() // A new explicit attempt in the foreground is accepted once.
        assertTrue(request.consumeResult())
        assertFalse(request.consumeResult())
    }

    @Test
    fun lifecycleStopCancelsPreparingButPausesAnActiveCapture() {
        assertEquals(DictationLifecycleStopAction.CancelPending, dictationLifecycleStopAction(DictationPhase.Preparing))
        assertEquals(DictationLifecycleStopAction.PauseActive, dictationLifecycleStopAction(DictationPhase.Listening))
        assertEquals(DictationLifecycleStopAction.None, dictationLifecycleStopAction(DictationPhase.Paused))
        assertEquals(DictationLifecycleStopAction.None, dictationLifecycleStopAction(DictationPhase.Idle))
    }
}
