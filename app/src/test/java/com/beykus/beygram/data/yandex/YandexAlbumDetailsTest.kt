package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic answers only: `duplicates` (related releases) is an OpenAPI-confirmed Album field, not yet a live answer. */
class YandexAlbumDetailsTest {

    private class ScriptedHttp(private val body: String) : YandexHttp() {
        var lastUrl: String? = null
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            lastUrl = url
            return YandexResponse(200, body, null)
        }
    }

    @Test
    fun readsVolumesGenreLabelsAndRelatedReleases() {
        val http = ScriptedHttp(
            """{"result":{
                "id":10,"title":"Album","genre":"rock","labels":[{"id":1,"name":"Label X"}],
                "volumes":[
                    [{"id":1,"title":"T1"},{"id":2,"title":"T2"}],
                    [{"id":3,"title":"T3"}]
                ],
                "duplicates":[
                    {"id":11,"title":"Deluxe","year":2020},
                    {"id":10,"title":"Self"},
                    {"id":11,"title":"Deluxe dup"},
                    {"title":"no id"}
                ]
            }}""",
        )
        val details = (YandexApi(http).albumDetails("tok", "10") as ProviderResult.Success).value
        assertEquals(2, details.volumes.size)
        assertEquals(listOf("1", "2", "3"), details.tracks.map { it.trackId })
        // Every volume track inherits the album id when it has none.
        assertTrue(details.tracks.all { it.albumId == "10" })
        assertEquals("rock", details.genre)
        assertEquals(listOf("Label X"), details.labels)
        assertEquals(listOf("11"), details.relatedReleases.map { it.id })
        assertTrue(http.lastUrl!!.contains("/albums/10/with-tracks"))
    }

    @Test
    fun noDuplicatesGivesEmptyRelatedReleases() {
        val http = ScriptedHttp("""{"result":{"id":10,"title":"Album","volumes":[[{"id":1,"title":"T"}]]}}""")
        val details = (YandexApi(http).albumDetails("tok", "10") as ProviderResult.Success).value
        assertEquals(emptyList<String>(), details.relatedReleases.map { it.id })
    }

    @Test
    fun missingAlbumIsServiceChanged() {
        val http = ScriptedHttp("""{"result":{"volumes":[]}}""")
        assertTrue(YandexApi(http).albumDetails("tok", "10") is ProviderResult.Failure)
    }
}