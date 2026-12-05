package com.beykus.beygram.data.music.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCoverGenerationFenceTest {
    @Test
    fun requestWaitingForDownloadSlotCannotPublishAfterClear() {
        val fence = ProviderCoverGenerationFence()
        val requestGeneration = fence.snapshot()
        var published = false

        // Models clear running while the request is queued behind the bounded-download semaphore.
        fence.invalidate { }

        assertFalse(fence.publishIfCurrent(requestGeneration) { published = true; true })
        assertFalse(published)
    }

    @Test
    fun currentRequestCanPublishAndClearRunsAfterItsPublication() {
        val fence = ProviderCoverGenerationFence()
        val requestGeneration = fence.snapshot()
        var published = false
        var cleared = false

        assertTrue(fence.publishIfCurrent(requestGeneration) { published = true; true })
        fence.invalidate { cleared = true }

        assertTrue(published)
        assertTrue(cleared)
    }
}
