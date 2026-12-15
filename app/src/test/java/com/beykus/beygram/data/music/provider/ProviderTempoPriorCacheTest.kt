package com.beykus.beygram.data.music.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderTempoPriorCacheTest {
    private fun track(
        id: String,
        bpm: Double? = null,
        origin: ProviderAudioOrigin = ProviderAudioOrigin.CATALOG,
        loudness: Double? = null,
    ) = ProviderTrack(
        trackId = id,
        title = id,
        artists = emptyList(),
        albumTitle = null,
        durationMs = 180_000,
        coverUrl = null,
        isAvailable = true,
        audioMetadata = if (bpm == null && loudness == null) {
            null
        } else {
            ProviderAudioMetadata(bpm = bpm, integratedLufs = loudness, origin = origin)
        },
    )

    @Test
    fun catalogRefreshWithoutTempoKeepsPriorForTheOriginalTrackKey() {
        val cache = ProviderTempoPriorCache(maxEntries = 8)
        cache.remember(track("42", bpm = 128.0, origin = ProviderAudioOrigin.ROTOR))

        // The newest track model still replaces the details cache; only the tempo prior survives separately.
        cache.remember(track("42", loudness = -9.5, origin = ProviderAudioOrigin.CATALOG))

        assertEquals(128.0, cache.byKey("ym:42")!!, 0.0)
        assertNull(cache.byKey("ym:other"))
    }

    @Test
    fun providerTrackRegistryKeepsThePriorWhenAProviderRefreshReplacesTrackDetails() {
        val trackId = "tempo-cache-regression-${System.nanoTime()}"
        ProviderTracks.remember(listOf(track(trackId, bpm = 128.0, origin = ProviderAudioOrigin.ROTOR)))
        ProviderTracks.remember(listOf(track(trackId, loudness = -9.5, origin = ProviderAudioOrigin.CATALOG)))

        assertEquals(128.0, ProviderTracks.tempoPriorByKey("ym:$trackId")!!, 0.0)
        assertEquals(-9.5, ProviderTracks.byKey("ym:$trackId")?.audioMetadata?.integratedLufs!!, 0.0)
    }

    @Test
    fun onlyRotorTempoIsAcceptedAndAnewRotorValueRefreshesThePrior() {
        val cache = ProviderTempoPriorCache(maxEntries = 8)
        cache.remember(track("catalog", bpm = 120.0, origin = ProviderAudioOrigin.CATALOG))
        assertNull(cache.byKey("ym:catalog"))

        cache.remember(track("42", bpm = 128.0, origin = ProviderAudioOrigin.ROTOR))
        cache.remember(track("42", bpm = 132.0, origin = ProviderAudioOrigin.ROTOR))
        assertEquals(132.0, cache.byKey("ym:42")!!, 0.0)
    }

    @Test
    fun priorCacheEvictsOldestKeysAtItsBound() {
        val cache = ProviderTempoPriorCache(maxEntries = 2)
        cache.remember(track("1", bpm = 100.0, origin = ProviderAudioOrigin.ROTOR))
        cache.remember(track("2", bpm = 110.0, origin = ProviderAudioOrigin.ROTOR))
        cache.remember(track("1", bpm = 101.0, origin = ProviderAudioOrigin.ROTOR))
        cache.remember(track("3", bpm = 120.0, origin = ProviderAudioOrigin.ROTOR))

        assertNull(cache.byKey("ym:2"))
        assertEquals(101.0, cache.byKey("ym:1")!!, 0.0)
        assertEquals(120.0, cache.byKey("ym:3")!!, 0.0)
    }
}
