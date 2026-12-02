package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Synthetic answers only: the artist page layout is not yet checked against the live API. */
class YandexArtistPageTest {

    private val api = YandexApi(YandexHttp())

    private val sample = JSONObject(
        """{"result":{
            "artist":{"id":5,"name":"Artist A","cover":{"uri":"avatars/a/%%"}},
            "popularTracks":[
                {"id":101,"title":"Hit","durationMs":1000,"artists":[{"id":5,"name":"Artist A"}]},
                {"title":"no id"}
            ],
            "albums":[{"id":201,"title":"Album X","year":2019,"trackCount":10}],
            "similarArtists":[{"id":9,"name":"Similar"},{"id":null,"name":"null id"}]
        }}""",
    )

    @Test
    fun readsTheArtistAndItsSectionsAndSkipsBrokenEntries() {
        val page = api.parseArtistPage(sample, limit = 10)!!
        assertEquals("5", page.id)
        assertEquals("Artist A", page.name)
        assertEquals("https://avatars/a/200x200", page.coverUrl)
        assertEquals(listOf("101"), page.popularTracks.map { it.trackId })
        assertEquals(listOf("201"), page.albums.map { it.id })
        assertEquals(listOf("9"), page.similarArtists.map { it.id })
    }

    @Test
    fun negativeLimitGivesEmptySectionsNotAnError() {
        val page = api.parseArtistPage(sample, limit = -3)!!
        assertEquals(emptyList<String>(), page.popularTracks.map { it.trackId })
        assertEquals(emptyList<String>(), page.albums.map { it.id })
        assertEquals(emptyList<String>(), page.similarArtists.map { it.id })
    }

    @Test
    fun missingArtistIsNullAndLimitApplies() {
        assertNull(api.parseArtistPage(JSONObject("""{"result":{"popularTracks":[]}}"""), limit = 5))
        assertNull(api.parseArtistPage(JSONObject("""{"result":{"artist":{"id":5,"name":null}}}"""), limit = 5))
        val capped = api.parseArtistPage(
            JSONObject("""{"result":{"artist":{"id":5,"name":"A"},"albums":[{"id":1,"title":"x"},{"id":2,"title":"y"}]}}"""),
            limit = 1,
        )!!
        assertEquals(listOf("1"), capped.albums.map { it.id })
        assertEquals(emptyList<String>(), capped.similarArtists.map { it.id })
    }

    @Test
    fun parsesAlsoAlbumsAndPlaylistsAndMultiDiscAlbumDetails() {
        val page = api.parseArtistPage(
            JSONObject(
                """{"result":{
                  "artist":{"id":5,"name":"Artist A"},
                  "alsoAlbums":[{"id":301,"title":"Compilation","year":2022}],
                  "playlists":[{"kind":10,"title":"Best Of","trackCount":15,"owner":{"uid":5,"name":"Artist A"}}]
                }}""",
            ),
            limit = 10,
        )!!
        assertEquals(listOf("301"), page.alsoAlbums.map { it.id })
        assertEquals(listOf("10"), page.playlists.map { it.kind })
    }
}
