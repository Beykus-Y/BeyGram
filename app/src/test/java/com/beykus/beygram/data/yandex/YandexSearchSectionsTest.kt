package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic answers only: the search layout is not yet checked against the live API. */
class YandexSearchSectionsTest {

    private val api = YandexApi(YandexHttp())

    private val sample = JSONObject(
        """{"result":{
            "artists":{"results":[
                {"id":7,"name":"Artist A","cover":{"uri":"avatars/x/%%"}},
                {"id":8,"name":""},
                {"name":"no id"}
            ]},
            "albums":{"results":[
                {"id":11,"title":"Album B","artists":[{"name":"Artist A"}],"year":2020,"trackCount":3}
            ]},
            "playlists":{"results":[
                {"kind":"21","title":"List C","trackCount":5,"owner":{"uid":"99","login":"u"}}
            ]}
        }}""",
    )

    @Test
    fun readsEachSectionAndSkipsEntriesWithoutRequiredFields() {
        val sections = api.parseSearchSections(sample, uid = "99", limit = 10)
        assertEquals(listOf(YandexSearchArtist("7", "Artist A", "https://avatars/x/200x200")), sections.artists)
        assertEquals(listOf("11"), sections.albums.map { it.id })
        assertEquals(listOf("21"), sections.playlists.map { it.kind })
        assertTrue(sections.playlists.single().isOwn)
    }

    @Test
    fun jsonNullIsAbsentNotTheWordNull() {
        val root = JSONObject(
            """{"result":{"artists":{"results":[
                {"id":3,"name":null},
                {"id":4,"name":"Nullcover","cover":{"uri":null}}
            ]}}}""",
        )
        val artists = api.parseSearchSections(root, uid = "1", limit = 10).artists
        assertEquals(listOf(YandexSearchArtist("4", "Nullcover", null)), artists)
    }

    @Test
    fun negativeLimitGivesEmptySectionsNotAnError() {
        val sections = api.parseSearchSections(sample, uid = "99", limit = -1)
        assertEquals(emptyList<YandexSearchArtist>(), sections.artists)
        assertEquals(emptyList<String>(), sections.albums.map { it.id })
    }

    @Test
    fun missingSectionsAreEmptyAndLimitApplies() {
        val empty = api.parseSearchSections(JSONObject("""{"result":{}}"""), uid = "1", limit = 5)
        assertEquals(emptyList<YandexSearchArtist>(), empty.artists)
        assertEquals(emptyList<String>(), empty.albums.map { it.id })
        val capped = api.parseSearchSections(
            JSONObject("""{"result":{"artists":{"results":[{"id":1,"name":"a"},{"id":2,"name":"b"}]}}}"""),
            uid = "1",
            limit = 1,
        )
        assertEquals(listOf("1"), capped.artists.map { it.id })
    }
}
