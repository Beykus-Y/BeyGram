package com.beykus.beygram.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoNoteBoundaryPolicyTest {
    @Test
    fun selectsEarliestIndependentSyncPointAfterRequestAndBeforeHardDeadline() {
        val boundary = selectConfirmedVideoNoteBoundaryUs(
            requestAtUs = 20_000L,
            hardDeadlineUs = 30_000L,
            evidence = listOf(
                sample(19_000L, sync = true, independentConfirmedAtUs = 19_100L), // before request
                sample(21_000L, sync = true, independentConfirmedAtUs = null), // codec flag alone
                sample(22_000L, sync = false, independentConfirmedAtUs = 22_100L), // proof alone
                sample(24_000L, sync = true, independentConfirmedAtUs = 25_000L),
                sample(23_000L, sync = true, independentConfirmedAtUs = 23_500L),
                sample(29_999L, sync = true, independentConfirmedAtUs = 30_000L) // confirmation misses deadline
            )
        )

        assertEquals(23_000L, boundary)
    }

    @Test
    fun syncFlagDoesNotImplyIndependentDecodability() {
        assertNull(
            selectConfirmedVideoNoteBoundaryUs(
                requestAtUs = 10_000L,
                hardDeadlineUs = 20_000L,
                evidence = listOf(sample(12_000L, sync = true, independentConfirmedAtUs = null))
            )
        )
    }

    @Test
    fun independentDecodeConfirmationWithoutSyncFlagIsNotBoundaryEvidence() {
        assertNull(
            selectConfirmedVideoNoteBoundaryUs(
                requestAtUs = 10_000L,
                hardDeadlineUs = 20_000L,
                evidence = listOf(sample(12_000L, sync = false, independentConfirmedAtUs = 12_500L))
            )
        )
    }

    @Test
    fun ignoredOrLateRequestHasNoSafeBoundary() {
        val noAcknowledgedSyncPoint = listOf(
            sample(9_000L, sync = true, independentConfirmedAtUs = 9_100L),
            sample(20_000L, sync = false, independentConfirmedAtUs = 20_100L)
        )

        assertNull(selectConfirmedVideoNoteBoundaryUs(10_000L, 20_000L, noAcknowledgedSyncPoint))
        assertNull(
            selectConfirmedVideoNoteBoundaryUs(
                requestAtUs = 20_000L,
                hardDeadlineUs = 20_000L,
                evidence = listOf(sample(20_000L, sync = true, independentConfirmedAtUs = 20_000L))
            )
        )
        assertNull(
            selectConfirmedVideoNoteBoundaryUs(
                requestAtUs = 20_001L,
                hardDeadlineUs = 20_000L,
                evidence = listOf(sample(20_001L, sync = true, independentConfirmedAtUs = 20_001L))
            )
        )
    }

    @Test
    fun samplesAtOrAfterHardDeadlineAreNeverSelected() {
        assertNull(
            selectConfirmedVideoNoteBoundaryUs(
                requestAtUs = 10_000L,
                hardDeadlineUs = 20_000L,
                evidence = listOf(
                    sample(20_000L, sync = true, independentConfirmedAtUs = 20_000L),
                    sample(21_000L, sync = true, independentConfirmedAtUs = 21_000L)
                )
            )
        )
    }

    private fun sample(timeUs: Long, sync: Boolean, independentConfirmedAtUs: Long?) =
        VideoNoteBoundaryEvidence(timeUs, codecSyncFlag = sync, independentDecodeConfirmedAtUs = independentConfirmedAtUs)
}
