package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAudioMetadata
import com.beykus.beygram.data.music.provider.ProviderAudioOrigin
import com.beykus.beygram.data.music.provider.ProviderFadeWindow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures follow the real Rotor track objects measured in Lumen Lab V4 (RESEARCH.md, BG Mix Hybrid). */
class YandexAudioMetadataTest {

    private val api = YandexApi(YandexHttp())

    private val fullTrack = JSONObject(
        """{"id":"1","title":"One",
            "r128":{"i":-4.08,"tp":0.48,"importantSecs":136},
            "fade":{"inStart":0.0,"inStop":4.1,"outStart":134.8,"outStop":136.0},
            "mixFade":{"inStart":43.134,"inStop":49.328,"outStart":117.491,"outStop":123.685}}""",
    )

    @Test
    fun catalogTrackKeepsLoudnessPeakAndFade() {
        val track = api.parseTrack(fullTrack)!!
        val metadata = track.audioMetadata!!
        assertEquals(ProviderAudioOrigin.CATALOG, metadata.origin)
        assertEquals(-4.08, metadata.integratedLufs!!, 0.0001)
        assertEquals(0.48, metadata.truePeakDb!!, 0.0001)
        assertEquals(ProviderFadeWindow(0.0, 4.1, 134.8, 136.0), metadata.fade)
        assertEquals(ProviderFadeWindow(43.134, 49.328, 117.491, 123.685), metadata.mixFade)
        // BPM is a Rotor parameter; a catalog track object must not gain one.
        assertNull(metadata.bpm)
        assertNull(metadata.energy)
    }

    @Test
    fun emptyOrBrokenValuesAreDroppedInsteadOfInvented() {
        val track = api.parseTrack(
            JSONObject(
                """{"id":"2","title":"Two","r128":{"i":null,"tp":"broken"},
                    "fade":{"inStart":-1,"inStop":4.1,"outStart":null}}""",
            ),
        )!!
        val metadata = track.audioMetadata!!
        assertNull(metadata.integratedLufs)
        assertNull(metadata.truePeakDb)
        assertEquals(ProviderFadeWindow(inStop = 4.1), metadata.fade)
        assertNull(metadata.mixFade)

        val empty = api.parseTrack(JSONObject("""{"id":"3","title":"Three"}"""))!!
        assertNull(empty.audioMetadata)
    }

    @Test
    fun implausibleValuesDoNotBecomeParameters() {
        val metadata = parseAudioMetadata(
            JSONObject(
                """{"id":"4",
                    "r128":{"i":-120,"tp":40},
                    "fade":{"inStart":-5,"inStop":999999}}""",
            ),
            ProviderAudioOrigin.CATALOG,
        )
        assertNull(metadata)

        val rotor = mergeRotorParameters(
            null,
            JSONObject("""{"bpm":900,"energy":1.5,"mixFade":{"inStart":1,"inStop":2}}"""),
        )!!
        assertNull(rotor.bpm)
        assertNull(rotor.energy)
        assertEquals(ProviderFadeWindow(1.0, 2.0, null, null), rotor.mixFade)
        assertEquals(ProviderAudioOrigin.ROTOR, rotor.origin)
    }

    @Test
    fun numericStringsAreAccepted() {
        val metadata = parseAudioMetadata(
            JSONObject("""{"r128":{"i":"-8.5","tp":"0.2"}}"""),
            ProviderAudioOrigin.CATALOG,
        )!!
        assertEquals(-8.5, metadata.integratedLufs!!, 0.0001)
        assertEquals(0.2, metadata.truePeakDb!!, 0.0001)
    }

    @Test
    fun rotorParametersAddTempoEnergyAndMixFade() {
        val track = api.parseTrack(fullTrack, ProviderAudioOrigin.ROTOR)!!
        val merged = mergeRotorParameters(
            track.audioMetadata,
            JSONObject("""{"bpm":155,"energy":0.9978402,"mixFade":{"inStart":40.0,"inStop":48.0,"outStart":118.0,"outStop":124.0}}"""),
        )!!
        assertEquals(ProviderAudioOrigin.ROTOR, merged.origin)
        assertEquals(155.0, merged.bpm!!, 0.0001)
        assertEquals(0.9978402, merged.energy!!, 0.0001)
        // The entry's mixFade wins over the track object's copy.
        assertEquals(ProviderFadeWindow(40.0, 48.0, 118.0, 124.0), merged.mixFade)
        // Catalog loudness survives.
        assertEquals(-4.08, merged.integratedLufs!!, 0.0001)
    }

    @Test
    fun rotorEntryWithoutValuesKeepsTheCatalogValuesAndTheRotorOrigin() {
        val track = api.parseTrack(fullTrack, ProviderAudioOrigin.ROTOR)!!
        val merged = mergeRotorParameters(track.audioMetadata, JSONObject("""{"hue":9.0}"""))!!
        assertEquals(track.audioMetadata, merged)
        // The answer is a Rotor one even when this entry adds no tempo or energy.
        assertEquals(ProviderAudioOrigin.ROTOR, merged.origin)
        assertNull(merged.bpm)
    }

    @Test
    fun waveBatchReadsBpmEnergyAndMixFadeFromTrackParameters() {
        val batch = api.parseWaveBatch(
            JSONObject(
                """{"result":{"radioSessionId":"s","sequence":[
                    {"type":"track","track":{"id":"10","title":"Ten",
                        "r128":{"i":-10.5,"tp":-1.0},
                        "fade":{"inStart":0.0,"inStop":2.0,"outStart":200.0,"outStop":202.0}},
                     "trackParameters":{"bpm":128,"energy":0.42,"mixFade":{"inStart":10.0,"inStop":16.0,"outStart":180.0,"outStop":186.0}}}
                ]}}""",
            ),
            sessionId = null,
        )!!
        val metadata = batch.tracks.single().audioMetadata!!
        assertEquals(128.0, metadata.bpm!!, 0.0001)
        assertEquals(0.42, metadata.energy!!, 0.0001)
        assertEquals(ProviderAudioOrigin.ROTOR, metadata.origin)
        assertEquals(ProviderFadeWindow(10.0, 16.0, 180.0, 186.0), metadata.mixFade)
        assertEquals(-10.5, metadata.integratedLufs!!, 0.0001)
    }

    @Test
    fun tempoPriorIsOnlyForPlausibleBpm() {
        assertEquals(128.0, ProviderAudioMetadata(bpm = 128.0).tempoPrior)
        assertNull(ProviderAudioMetadata(bpm = 10.0).tempoPrior)
        assertNull(ProviderAudioMetadata(bpm = 500.0).tempoPrior)
        assertNull(ProviderAudioMetadata(bpm = Double.NaN).tempoPrior)
        assertTrue(ProviderAudioMetadata(bpm = 128.0).isEmpty.not())
    }
}