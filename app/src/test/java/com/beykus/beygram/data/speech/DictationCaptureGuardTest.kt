package com.beykus.beygram.data.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationCaptureGuardTest {
    @Test
    fun competingMicrophonePreventsAudioRecordCreation() {
        var creations = 0
        val denied = runCatching {
            withDictationCaptureAllowed(mayStart = { false }) {
                creations++
                Any()
            }
        }

        assertEquals(DictationCaptureRejected::class, denied.exceptionOrNull()!!::class)
        assertEquals(0, creations)
    }

    @Test
    fun eligibleExplicitStartRunsTheRecorderActionOnce() {
        var starts = 0
        withDictationCaptureAllowed(mayStart = { true }) { starts++ }
        assertEquals(1, starts)
    }
}
