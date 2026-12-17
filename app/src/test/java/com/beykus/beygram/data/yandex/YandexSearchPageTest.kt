package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic answers only: the single-type search page is cross-checked against other clients and the OpenAPI spec,
 * not yet a live answer. A scripted transport returns a fixed body and records the requested address.
 */
class YandexSearchPageTest {

    private class ScriptedHttp(private val body: String) : YandexHttp() {
        var lastUrl: String? = null
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            lastUrl = url
            return YandexResponse(200, body, null)
        }
    }

    private fun api(body: String): Pair<YandexApi, ScriptedHttp> {
        val http = ScriptedHttp(body)
        return YandexApi(http) to http
    }

    @Test
    fun trackPageRequestsTypeAndPageAndReadsTotal() {
        val (api, http) = api(
            """{"result":{"tracks":{"total":57,"perPage":20,"results":[
                {"id":1,"title":"A","artists":[{"name":"X"}]},
                {"id":2,"title":"B"},
                {"title":"no id"}
            ]}}}""",
        )
        val page = (api.searchPage("tok", "99", "queen", YandexSearchType.TRACK, page = 2, limit = 10) as ProviderResult.Success).value
        assertEquals(listOf("1", "2"), page.tracks.map { it.trackId })
        assertEquals(57, page.total)
        assertEquals(20, page.perPage)
        assertTrue(http.lastUrl!!.contains("type=track"))
        assertTrue(http.lastUrl!!.contains("page=2"))
        assertTrue(http.lastUrl!!.contains("text=queen"))
    }

    @Test
    fun artistPageReadsCoversAndOgImageFallback() {
        val (api, _) = api(
            """{"result":{"artists":{"total":2,"perPage":10,"results":[
                {"id":7,"name":"A","cover":{"uri":"avatars/a/%%"}},
                {"id":8,"name":"B","ogImage":"avatars/b/og.jpg"}
            ]}}}""",
        )
        val page = (api.searchPage("tok", "1", "q", YandexSearchType.ARTIST, page = 0, limit = 10) as ProviderResult.Success).value
        assertEquals(
            listOf(
                YandexSearchArtist("7", "A", "https://avatars/a/200x200"),
                YandexSearchArtist("8", "B", "https://avatars/b/og.jpg"),
            ),
            page.artists,
        )
    }

    @Test
    fun albumAndPlaylistPagesUseTheirOwnParsers() {
        val (api, _) = api(
            """{"result":{"albums":{"total":1,"results":[{"id":11,"title":"Al","type":"single"}]}}}""",
        )
        val albums = (api.searchPage("tok", "1", "q", YandexSearchType.ALBUM, 0, 10) as ProviderResult.Success).value
        assertEquals(listOf("11"), albums.albums.map { it.id })
        assertEquals("single", albums.albums.single().type)

        val (api2, _) = api(
            """{"result":{"playlists":{"total":1,"results":[{"kind":"21","title":"L","owner":{"uid":"99"}}]}}}""",
        )
        val playlists = (api2.searchPage("tok", "99", "q", YandexSearchType.PLAYLIST, 0, 10) as ProviderResult.Success).value
        assertEquals(listOf("21"), playlists.playlists.map { it.kind })
        assertTrue(playlists.playlists.single().isOwn)
    }

    @Test
    fun missingSectionIsAnEmptyPageNotAnError() {
        val (api, _) = api("""{"result":{}}""")
        val page = (api.searchPage("tok", "1", "q", YandexSearchType.TRACK, 0, 10) as ProviderResult.Success).value
        assertEquals(emptyList<String>(), page.tracks.map { it.trackId })
        assertEquals(0, page.total)
    }

    @Test
    fun limitCapsEachPageAndNegativeLimitIsEmpty() {
        val body = """{"result":{"tracks":{"total":9,"results":[{"id":1,"title":"a"},{"id":2,"title":"b"},{"id":3,"title":"c"}]}}}"""
        val (api, _) = api(body)
        assertEquals(listOf("1"), (api.searchPage("tok", "1", "q", YandexSearchType.TRACK, 0, 1) as ProviderResult.Success).value.tracks.map { it.trackId })
        val (api2, _) = api(body)
        assertEquals(emptyList<String>(), (api2.searchPage("tok", "1", "q", YandexSearchType.TRACK, 0, -5) as ProviderResult.Success).value.tracks.map { it.trackId })
    }

    @Test
    fun negativePageIsClampedToZero() {
        val (api, http) = api("""{"result":{"tracks":{"results":[]}}}""")
        api.searchPage("tok", "1", "q", YandexSearchType.TRACK, page = -3, limit = 10)
        assertTrue(http.lastUrl!!.contains("page=0"))
    }

    @Test
    fun searchTypeWireRoundTrip() {
        assertEquals(YandexSearchType.TRACK, YandexSearchType.fromWire("track"))
        assertEquals(YandexSearchType.PLAYLIST, YandexSearchType.fromWire("playlist"))
        assertEquals(null, YandexSearchType.fromWire("podcast"))
    }

    @Test
    fun non2xxIsAFailure() {
        val http = object : YandexHttp() {
            override fun get(url: String, token: String?, paced: Boolean) = YandexResponse(404, "{}", null)
        }
        val result = YandexApi(http).searchPage("tok", "1", "q", YandexSearchType.TRACK, 0, 10)
        assertTrue(result is ProviderResult.Failure)
    }
}