package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import java.io.IOException
import java.net.URLEncoder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic answers only: the `/get-file-info` shape follows the confirmed Lumen Lab requests (RESEARCH.md). */
class YandexSpecialAudioTest {

    private val key = "p93jhgh689SBReK6ghtw62"

    /** Answers queued entries in order and records every URL; no network. */
    private class ScriptedHttp(vararg responses: Any) : YandexHttp() {
        val urls = mutableListOf<String>()
        private val queue = ArrayDeque(responses.toList())

        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            urls += url
            return when (val next = queue.removeFirst()) {
                is IOException -> throw next
                else -> next as YandexResponse
            }
        }
    }

    private fun response(code: Int, body: String) = YandexResponse(code, body, null)

    @Test
    fun fileInfoSignMatchesTheReferenceFormula() {
        // Python: base64(hmac_sha256(key, "17000000002215124karaokemp3aache-aacraw")) minus the last character.
        assertEquals(
            "35PyX8chyi/4qoY7rqV5yG/70edYf4mhau3pEVcjB6M",
            YandexSigning.fileInfoSign(
                trackId = "2215124",
                timeStamp = "1700000000",
                quality = "karaoke",
                codecs = SPECIAL_AUDIO_CODECS,
                transport = "raw",
                key = key,
            ),
        )
    }

    @Test
    fun karaokeRequestCarriesTheSignedQuality() {
        val http = ScriptedHttp(
            response(
                200,
                """{"result":{"downloadInfo":{"codec":"mp3","bitrateInKbps":192,"quality":"karaoke",
                    "url":"https://storage.mds.yandex.net/get-mp3/abc/1.mp3"}}}""",
            ),
        )
        val result = YandexSpecialAudioApi.fileInfo(http, "token", "2215124", "karaoke", "1700000000", key)
        val info = (result as ProviderResult.Success).value
        assertEquals("mp3", info.codec)
        assertEquals(192, info.bitrateKbps)
        assertEquals("karaoke", info.quality)
        assertTrue(http.urls.single().contains("quality=karaoke"))
        assertTrue(http.urls.single().contains("transports=raw"))
        assertTrue(
            http.urls.single().contains(
                "sign=" + URLEncoder.encode(
                    YandexSigning.fileInfoSign("2215124", "1700000000", "karaoke", SPECIAL_AUDIO_CODECS, "raw", key),
                    "UTF-8",
                ),
            ),
        )
    }

    @Test
    fun originalInsteadOfTheSpecialFileIsNotFound() {
        val root = JSONObject(
            """{"result":{"downloadInfo":{"codec":"mp3","quality":"nq",
                "url":"https://storage.mds.yandex.net/get-mp3/abc/1.mp3"}}}""",
        )
        assertEquals(
            ProviderResult.Failure(MusicProviderFailure.NotFound),
            YandexSpecialAudioApi.parseFileInfo(root, requestedQuality = "karaoke"),
        )
    }

    @Test
    fun protectedAnswersAreRejected() {
        val encrypted = JSONObject(
            """{"result":{"downloadInfo":{"codec":"mp3","quality":"karaoke","encrypted":true,
                "url":"https://storage.mds.yandex.net/get-mp3/abc/1.mp3"}}}""",
        )
        assertEquals(
            ProviderResult.Failure(MusicProviderFailure.Unavailable),
            YandexSpecialAudioApi.parseFileInfo(encrypted, "karaoke"),
        )
        val withKey = JSONObject(
            """{"result":{"downloadInfo":{"codec":"mp3","quality":"karaoke","key":"secret",
                "url":"https://storage.mds.yandex.net/get-mp3/abc/1.mp3"}}}""",
        )
        assertEquals(
            ProviderResult.Failure(MusicProviderFailure.Unavailable),
            YandexSpecialAudioApi.parseFileInfo(withKey, "karaoke"),
        )
    }

    @Test
    fun aLinkOutsideYandexHttpsIsRejected() {
        val foreign = JSONObject(
            """{"result":{"downloadInfo":{"codec":"mp3","quality":"smart_preview",
                "url":"https://evil.example/1.mp3"}}}""",
        )
        assertEquals(
            ProviderResult.Failure(MusicProviderFailure.ServiceChanged),
            YandexSpecialAudioApi.parseFileInfo(foreign, "smart_preview"),
        )
        assertTrue(YandexSpecialAudioApi.isYandexHttps("https://storage.mds.yandex.net/a.mp3"))
        assertFalse(YandexSpecialAudioApi.isYandexHttps("http://storage.mds.yandex.net/a.mp3"))
        assertFalse(YandexSpecialAudioApi.isYandexHttps("https://yandex.net.evil.example/a.mp3"))
    }

    @Test
    fun urlsArrayAndBitrateAreRead() {
        val root = JSONObject(
            """{"result":{"downloadInfo":{"codec":"mp3","bitrate":192000,"quality":"karaoke","durationMs":171890,
                "urls":["https://storage.mds.yandex.net/a.mp3"]}}}""",
        )
        val info = (YandexSpecialAudioApi.parseFileInfo(root, "karaoke") as ProviderResult.Success).value
        assertEquals(192, info.bitrateKbps)
        assertEquals(171_890L, info.durationMs)
        assertEquals("https://storage.mds.yandex.net/a.mp3", info.url)
    }

    @Test
    fun trailerReportsThePreviewLengthAnd404IsNotFound() {
        val http = ScriptedHttp(
            response(200, """{"result":{"smartPreviewParams":{"durationMs":13700,"fade":{"in":1.5}}}}"""),
        )
        val trailer = (YandexSpecialAudioApi.trailer(http, "token", "2215124") as ProviderResult.Success).value
        assertEquals(13_700L, trailer.durationMs)
        assertTrue(http.urls.single().endsWith("/tracks/2215124/trailer"))

        val missing = YandexSpecialAudioApi.trailer(ScriptedHttp(response(404, "")), "token", "2215124")
        assertEquals(ProviderResult.Failure(MusicProviderFailure.NotFound), missing)
        val empty = (YandexSpecialAudioApi.trailer(ScriptedHttp(response(200, """{"result":{}}""")), "token", "1") as ProviderResult.Success).value
        assertNull(empty.durationMs)
    }

    @Test
    fun specialResourcesAreParsedIntoTheTrackModel() {
        val api = YandexApi(YandexHttp())
        val track = api.parseTrack(
            JSONObject(
                """{"id":"1","title":"One","specialAudioResources":["karaoke","smart_preview","unknown"]}""",
            ),
        )!!
        assertEquals(setOf(ProviderSpecialAudio.KARAOKE, ProviderSpecialAudio.SMART_PREVIEW), track.specialAudio)
        val empty = api.parseTrack(JSONObject("""{"id":"2","title":"Two"}"""))!!
        assertTrue(empty.specialAudio.isEmpty())
        // An object entry names the flag in its type or name field; unknown shapes are ignored.
        val objects = api.parseTrack(
            JSONObject("""{"id":"3","title":"Three","specialAudioResources":[{"type":"karaoke"},{"name":"smart_preview"},42]}"""),
        )!!
        assertEquals(setOf(ProviderSpecialAudio.KARAOKE, ProviderSpecialAudio.SMART_PREVIEW), objects.specialAudio)
    }
}