package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic answers only: the similar-tracks endpoint is cross-checked against yamusic-rs and OpenAPI, not yet live. */
class YandexSimilarTracksTest {

    private class ScriptedHttp(private val body: String) : YandexHttp() {
        var lastUrl: String? = null
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            lastUrl = url
            return YandexResponse(200, body, null)
        }
    }

    @Test
    fun readsSimilarTracksAndRequestsTheTrackPath() {
        val http = ScriptedHttp(
            """{"result":{"track":{"id":1,"title":"Seed"},"similarTracks":[
                {"id":2,"title":"S1"},
                {"id":3,"title":"S2"},
                {"title":"no id"}
            ]}}""",
        )
        val tracks = (YandexApi(http).similarTracks("tok", "1", limit = 10) as ProviderResult.Success).value
        assertEquals(listOf("2", "3"), tracks.map { it.trackId })
        assertTrue(http.lastUrl!!.contains("/tracks/1/similar"))
    }

    @Test
    fun emptyWhenNoneAndLimitApplies() {
        val http = ScriptedHttp("""{"result":{}}""")
        assertEquals(emptyList<String>(), (YandexApi(http).similarTracks("tok", "1", 10) as ProviderResult.Success).value.map { it.trackId })
        val http2 = ScriptedHttp("""{"result":{"similarTracks":[{"id":2,"title":"a"},{"id":3,"title":"b"}]}}""")
        assertEquals(listOf("2"), (YandexApi(http2).similarTracks("tok", "1", 1) as ProviderResult.Success).value.map { it.trackId })
    }

    @Test
    fun non2xxIsAFailure() {
        val http = object : YandexHttp() {
            override fun get(url: String, token: String?, paced: Boolean) = YandexResponse(404, "{}", null)
        }
        assertTrue(YandexApi(http).similarTracks("tok", "1", 10) is ProviderResult.Failure)
    }
}