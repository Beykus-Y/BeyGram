package com.beykus.beygram.data.speech

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedSpeechPcmTapTest {
    @Test
    fun offersAreNonBlockingAndNeverExceedConfiguredCapacity() = runBlocking {
        val tap = BoundedSpeechPcmTap(capacity = 1)
        val first = SpeechPcm(floatArrayOf(0.1f))
        val overflow = SpeechPcm(floatArrayOf(0.2f))

        assertTrue(tap.offer(first))
        // trySend returns immediately instead of suspending the microphone producer behind a slow recognizer.
        assertFalse(tap.offer(overflow))
        tap.close()

        assertEquals(0.1f, withTimeout(250) { tap.flow.first() }.samples.single(), 0f)
    }

    @Test
    fun closedAsrTapDoesNotAcceptFurtherAudio() {
        val tap = BoundedSpeechPcmTap(capacity = 1)
        tap.close()
        assertFalse(tap.offer(SpeechPcm(floatArrayOf(0f))))
    }
}
