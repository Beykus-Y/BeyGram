package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Q2V wire format fixtures from Lumen Lab V4 (`RESEARCH.md`, P2): the exact seeds of «Ночной Токио» and the example
 * from #1531, UTF-8, emoji, long varints and malformed input. Synthetic Rotor answers only.
 */
class YandexQ2vTest {

    @Test
    fun knownPromptMatchesTheSeedFromTheIssue() {
        assertEquals(
            "q2v:CiHQkNC90LDQu9C+0LPQvtCy0YvQuSDRiNCw0L3RgdC+0L0=",
            YandexQ2v.seed("Аналоговый шансон"),
        )
    }

    @Test
    fun knownPromptMatchesTheSeedFromTheQ2vExperiment() {
        assertEquals(
            "q2v:ChfQndC+0YfQvdC+0Lkg0KLQvtC60LjQvg==",
            YandexQ2v.seed("Ночной Токио"),
        )
    }

    @Test
    fun utf8AndEmojiRoundTrip() {
        for (prompt in listOf("Ночной Токио", "lo-fi для работы", "night drive 🌙🚗", "東京の夜")) {
            val seed = YandexQ2v.seed(prompt)!!
            assertTrue(seed.startsWith("q2v:"))
            assertEquals(prompt, YandexQ2v.decode(seed))
        }
    }

    @Test
    fun longPromptUsesMultiByteVarint() {
        val prompt = "a".repeat(200)
        val seed = YandexQ2v.seed(prompt)!!
        val raw = java.util.Base64.getDecoder().decode(seed.removePrefix("q2v:"))
        // tag 0x0A, varint 200 = 0xC8 0x01, then the UTF-8 bytes.
        assertEquals(0x0A, raw[0].toInt() and 0xFF)
        assertEquals(0xC8, raw[1].toInt() and 0xFF)
        assertEquals(0x01, raw[2].toInt() and 0xFF)
        assertEquals(3 + 200, raw.size)
        assertEquals(prompt, YandexQ2v.decode(seed))
    }

    @Test
    fun surroundingWhitespaceIsNotPartOfTheText() {
        assertEquals(YandexQ2v.seed("дождь"), YandexQ2v.seed("  дождь \n"))
    }

    @Test
    fun blankPromptIsNotASeed() {
        assertNull(YandexQ2v.seed(""))
        assertNull(YandexQ2v.seed("   "))
        assertNull(YandexQ2v.seed("\n\t"))
    }

    @Test
    fun malformedSeedsDecodeToNull() {
        assertNull(YandexQ2v.decode("q2v:not base64!"))
        assertNull(YandexQ2v.decode("genre:jazz"))
        assertNull(YandexQ2v.decode("q2v:"))
        // Tag 0x08 (field 1, varint) instead of 0x0A.
        assertNull(YandexQ2v.decode("q2v:" + java.util.Base64.getEncoder().encodeToString(byteArrayOf(0x08, 0x01))))
        // Declared length 5, but only two bytes follow.
        assertNull(YandexQ2v.decode("q2v:" + java.util.Base64.getEncoder().encodeToString(byteArrayOf(0x0A, 0x05, 0x61, 0x62))))
    }

    @Test
    fun acceptedSeedsParseFromASingleObjectAndAnArray() {
        val single = JSONObject(
            """{"result":{"acceptedSeeds":{"tag":"abc","type":"q2v","value":"abc"}}}""",
        )
        assertEquals(listOf(YandexWaveSeedRef("q2v", "abc", "abc")), parseWaveSeeds(single))

        val several = JSONObject(
            """{"result":{"acceptedSeeds":[
                {"tag":"jazz","type":"genre","value":"jazz"},
                {"tag":"abc","type":"q2v","value":"abc"},
                {"type":"q2v"},
                {"tag":"x","type":"q2v","value":null}
            ]}}""",
        )
        assertEquals(
            listOf(YandexWaveSeedRef("genre", "jazz", "jazz"), YandexWaveSeedRef("q2v", "abc", "abc")),
            parseWaveSeeds(several),
        )
        assertTrue(parseWaveSeeds(JSONObject("""{"result":{}}""")).isEmpty())
    }

    @Test
    fun descriptionSeedAndWaveDescribeTheAnswer() {
        val root = JSONObject(
            """{"result":{
                "descriptionSeed":{"tag":"jazz","type":"genre","value":"jazz"},
                "wave":{"name":"Джаз · Ночной Токио","description":"Моя волна","type":"Q2V","stationId":"q2v:abc"}
            }}""",
        )
        assertEquals(YandexWaveSeedRef("genre", "jazz", "jazz"), parseWaveDescriptionSeed(root))
        assertEquals(
            YandexWaveInfo("Джаз · Ночной Токио", "Моя волна", "Q2V", "q2v:abc"),
            parseWaveInfo(root),
        )
        assertNull(parseWaveDescriptionSeed(JSONObject("""{"result":{}}""")))
        assertNull(parseWaveInfo(JSONObject("""{"result":{"wave":"broken"}}""")))
    }

    @Test
    fun acceptanceLooksAtTheQ2vTypeAndValue() {
        val seeds = listOf(YandexWaveSeedRef("genre", "jazz"), YandexWaveSeedRef("Q2V", "abc"))
        assertTrue(seeds.acceptsQ2v("abc"))
        assertFalse(seeds.acceptsQ2v("abd"))
        assertFalse(listOf(YandexWaveSeedRef("genre", "abc")).acceptsQ2v("abc"))
    }

    @Test
    fun parsedBatchCarriesTheWaveFields() {
        val api = YandexApi(YandexHttp())
        val batch = api.parseWaveBatch(
            JSONObject(
                """{"result":{"radioSessionId":"s","acceptedSeeds":{"tag":"abc","type":"q2v","value":"abc"},
                    "sequence":[],"wave":{"name":"Ночной Токио","description":"Моя волна","type":"Q2V"}}}""",
            ),
            sessionId = null,
        )!!
        assertEquals(listOf(YandexWaveSeedRef("q2v", "abc", "abc")), batch.acceptedSeeds)
        assertEquals("Ночной Токио", batch.wave?.name)
        assertEquals("Q2V", batch.wave?.type)
    }

    @Test
    fun aWaveConfirmsOnlyItsOwnSeed() {
        val batch = YandexWaveBatch(
            sessionId = "s",
            batchId = null,
            tracks = emptyList(),
            unknownSession = false,
            terminated = false,
            acceptedSeeds = listOf(YandexWaveSeedRef("genre", "jazz")),
            wave = YandexWaveInfo(name = "Джаз", description = null, type = "Q2V", stationId = "q2v:abc"),
        )
        assertTrue(batch.confirmsSeed("q2v:abc"))
        assertFalse(batch.confirmsSeed("q2v:def"))
        // A wave without a station id falls back to the accepted seeds only.
        assertFalse(batch.copy(wave = null).confirmsSeed("q2v:abc"))
        assertTrue(batch.copy(wave = null, acceptedSeeds = listOf(YandexWaveSeedRef("q2v", "abc"))).confirmsSeed("q2v:abc"))
        // The description seed confirms the prompt when the accepted list does not describe it.
        assertTrue(
            batch.copy(
                wave = null,
                acceptedSeeds = emptyList(),
                descriptionSeed = YandexWaveSeedRef("q2v", "abc"),
            ).confirmsSeed("q2v:abc"),
        )
    }
}