package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictationCaptureTimingTest {
    @Test
    fun keepsOnlyFirstPcmFirstPartialAndStopThenReportsOnce() {
        var now = 100L
        val attempt = DictationCaptureTiming { now * 1_000_000L }
        now = 230L
        attempt.firstPcm()
        now = 250L
        attempt.firstPcm()
        now = 600L
        attempt.firstPartial()
        now = 750L
        attempt.firstPartial()
        now = 800L
        attempt.finishRequested()
        now = 850L
        attempt.finishRequested()
        now = 930L

        assertEquals(DictationTimingSample(130L, 370L, 130L), attempt.draftCommitted())
        now = 1_000L
        assertNull(attempt.draftCommitted())
    }

    @Test
    fun firstCapturedPcmDoesNotClaimSpokenWordsWhenNoLivePartialAppeared() {
        var now = 0L
        val attempt = DictationCaptureTiming { now * 1_000_000L }
        now = 140L
        attempt.firstPcm()
        now = 600L
        assertNull(attempt.draftCommitted()) // No explicit stop-to-draft request yet.
        attempt.finishRequested()
        now = 660L
        attempt.firstPartial() // A result after stop is not a live partial.
        now = 701L
        assertEquals(DictationTimingSample(140L, null, 101L), attempt.draftCommitted())
    }

    @Test
    fun skipsInvalidOrIncompleteCapture() {
        var now = 0L
        val attempt = DictationCaptureTiming { now * 1_000_000L }
        now = 10L
        attempt.finishRequested()
        assertNull(attempt.draftCommitted())
        now = 20L
        attempt.firstPcm() // Request was stopped before the first block reached the tap.
        assertNull(attempt.draftCommitted())
    }
}
