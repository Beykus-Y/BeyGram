package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.speech.SpeechError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalSpeechAttemptsTest {
    @Test
    fun immediateRetryIsNotBlockedOrOverwrittenByTheCancelledAttempt() = runTest {
        val attempts = LocalSpeechAttempts(backgroundScope)
        val oldCleanup = CompletableDeferred<Unit>()
        val retryCompletion = CompletableDeferred<Unit>()
        attempts.start(1L) { publish ->
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) {
                    oldCleanup.await()
                    publish(LocalSpeechState.Failed(SpeechError.Recognition))
                }
            }
        }
        runCurrent()

        attempts.cancel(1L)
        assertEquals(emptyMap<Long, LocalSpeechState>(), attempts.states.value)
        attempts.start(1L) { publish ->
            publish(LocalSpeechState.Pending(0.5f))
            retryCompletion.await()
            publish(LocalSpeechState.NeedsModel(4))
        }
        runCurrent()
        assertEquals(LocalSpeechState.Pending(0.5f), attempts.states.value[1L])

        oldCleanup.complete(Unit)
        runCurrent()
        assertEquals(LocalSpeechState.Pending(0.5f), attempts.states.value[1L])
        retryCompletion.complete(Unit)
        runCurrent()
        assertEquals(LocalSpeechState.NeedsModel(4), attempts.states.value[1L])
    }

    @Test
    fun closingTheChatRejectsLatePublicationsAndNewWorkInThatVisit() = runTest {
        val attempts = LocalSpeechAttempts(backgroundScope)
        var restarted = false
        var callback: ((LocalSpeechState?) -> Unit)? = null
        attempts.start(1L) { publish -> callback = publish; awaitCancellation() }
        runCurrent()
        attempts.close()
        checkNotNull(callback).invoke(LocalSpeechState.NeedsModel(4))
        attempts.start(1L) { restarted = true }
        runCurrent()

        assertFalse(restarted)
        assertEquals(emptyMap<Long, LocalSpeechState>(), attempts.states.value)
    }
}
