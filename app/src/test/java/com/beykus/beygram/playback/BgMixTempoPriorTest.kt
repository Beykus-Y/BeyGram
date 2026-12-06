package com.beykus.beygram.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BgMixTempoPriorTest {
    @Test
    fun localModeDoesNotReadProviderMetadata() {
        assertNull(resolveBgMixTempoPrior("yandex:1", providerTempoEnabled = false) {
            error("Local analysis must not read the provider prior")
        })
    }

    @Test
    fun hybridModeUsesCachedHintAndKeepsLocalFallbackForMissingHint() {
        val lookup: (String) -> Double? = { key -> if (key == "yandex:1") 123.0 else null }
        assertEquals(123.0, resolveBgMixTempoPrior("yandex:1", true, lookup)!!, 0.0)
        assertNull(resolveBgMixTempoPrior("yandex:2", true, lookup))
        assertNull(resolveBgMixTempoPrior("telegram:1", true, lookup))
    }
}
