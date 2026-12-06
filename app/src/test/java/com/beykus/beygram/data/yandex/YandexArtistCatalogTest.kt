package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic answers only: familiar tracks, the discography lists and the release-type field are cross-checked against
 * other clients and the OpenAPI spec, not yet live answers.
 */
class YandexArtistCatalogTest {

    private class ScriptedHttp(private val body: String) : YandexHttp() {
        var lastUrl: String? = null
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            lastUrl = url
            return YandexResponse(200, body, null)
        }
    }

    @Test
    fun familiarTracksMergeCollectionThenWaveAndDeduplicate() {
        val http = ScriptedHttp(
            """{"result":{
                "collection":{"tracks":[{"track":{"id":1,"title":"Known"}},{"id":2,"title":"Bare"}]},
                "wave":{"tracks":[{"id":2,"title":"Dup"},{"id":3,"title":"Heard"}]}
            }}""",
        )
        val tracks = (YandexApi(http).artistFamiliar("tok", "5", limit = 10) as ProviderResult.Success).value
        assertEquals(listOf("1", "2", "3"), tracks.map { it.trackId })
        assertTrue(http.lastUrl!!.contains("/artists/5/familiar-you"))
        assertTrue(http.lastUrl!!.contains("collectionTracksLimit=100"))
    }

    @Test
    fun familiarTracksEmptyWhenNoSectionsAndLimitApplies() {
        val http = ScriptedHttp("""{"result":{}}""")
        assertEquals(emptyList<String>(), (YandexApi(http).artistFamiliar("tok", "5", 10) as ProviderResult.Success).value.map { it.trackId })
        val http2 = ScriptedHttp("""{"result":{"collection":{"tracks":[{"id":1,"title":"a"},{"id":2,"title":"b"}]}}}""")
        assertEquals(listOf("1"), (YandexApi(http2).artistFamiliar("tok", "5", 1) as ProviderResult.Success).value.map { it.trackId })
    }

    @Test
    fun discographyPathIsRequestedAndAlbumsSortedNewestFirst() {
        val http = ScriptedHttp(
            """{"result":{"albums":[
                {"id":1,"title":"Old","year":2000},
                {"id":2,"title":"New","year":2020},
                {"id":2,"title":"New dup","year":2020}
            ]}}""",
        )
        val albums = (YandexApi(http).artistAlbums("tok", "5", limit = 10, path = "also-albums") as ProviderResult.Success).value
        assertEquals(listOf("2", "1"), albums.map { it.id })
        assertTrue(http.lastUrl!!.contains("/artists/5/also-albums"))
        assertTrue(http.lastUrl!!.contains("sort-by=year"))
    }

    @Test
    fun albumTypeAndCoverUriFallbackAndReleaseDateYear() {
        val api = YandexApi(YandexHttp())
        val single = api.parseAlbum(JSONObject("""{"id":1,"title":"S","type":"single","cover":{"uri":"avatars/c/%%"},"releaseDate":"2021-05-01"}"""))!!
        assertEquals("single", single.type)
        assertEquals("https://avatars/c/200x200", single.coverUrl)
        assertEquals(2021, single.year)
        val compilation = api.parseAlbum(JSONObject("""{"id":2,"title":"C","albumType":"compilation"}"""))!!
        assertEquals("compilation", compilation.type)
        val plain = api.parseAlbum(JSONObject("""{"id":3,"title":"A"}"""))!!
        assertNull(plain.type)
    }

    @Test
    fun similarArtistsCarryTheirCover() {
        val api = YandexApi(YandexHttp())
        val page = api.parseArtistPage(
            JSONObject(
                """{"result":{
                    "artist":{"id":5,"name":"A"},
                    "similarArtists":[
                        {"id":9,"name":"S","cover":{"uri":"avatars/s/%%"}},
                        {"id":10,"name":"T","ogImage":"avatars/t/og.jpg"},
                        {"id":11,"name":"U"}
                    ]
                }}""",
            ),
            limit = 10,
        )!!
        assertEquals("https://avatars/s/200x200", page.similarArtists[0].coverUrl)
        assertEquals("https://avatars/t/og.jpg", page.similarArtists[1].coverUrl)
        assertNull(page.similarArtists[2].coverUrl)
    }

    @Test
    fun artistCoverFallsBackToOgImage() {
        val api = YandexApi(YandexHttp())
        val page = api.parseArtistPage(
            JSONObject("""{"result":{"artist":{"id":5,"name":"A","ogImage":"avatars/og.jpg"}}}"""),
            limit = 10,
        )!!
        assertEquals("https://avatars/og.jpg", page.coverUrl)
    }
}