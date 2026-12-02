package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YandexHistoryTest {

    private val api = YandexApi(YandexHttp())

    private fun trackJson(id: String, title: String) = JSONObject(
        """{"id":$id,"title":"$title","available":true,"artists":[{"id":1,"name":"Artist"}],"albums":[{"id":10,"title":"Album"}]}""",
    )

    @Test
    fun parsesDaysGroupsAndRespectsMaxTracksCap() {
        val root = JSONObject(
            """{"result":{"historyTabs":[
              {"date":"2026-12-01","items":[
                {"context":{"type":"album","data":{"fullModel":{"album":{"id":10,"title":"My Album","coverUri":"avatars/1/%%"},"artists":[{"name":"Artist"}]}}},
                 "tracks":[
                   {"type":"track","data":{"itemId":{"trackId":"1"},"fullModel":${trackJson("1", "One")}}},
                   {"type":"track","data":{"itemId":{"trackId":"2"},"fullModel":${trackJson("2", "Two")}}}
                 ]},
                {"context":{"type":"wave","data":{"itemId":{"seeds":["mood:happy"]},"fullModel":{"wave":{"title":"Моя волна","header":"Весёлая"}}}},
                 "tracks":[
                   {"type":"track","data":{"itemId":{"trackId":"3"},"fullModel":${trackJson("3", "Three")}}}
                 ]}
              ]}
            ]}}""",
        )
        val days = parseMusicHistory(root, maxTracks = 2) { api.parseTrack(it) }!!
        assertEquals(1, days.size)
        assertEquals("2026-12-01", days[0].date)
        assertEquals(1, days[0].groups.size)
        assertEquals(YandexHistoryContextKind.ALBUM, days[0].groups[0].kind)
        assertEquals("album:10", days[0].groups[0].target)
        assertEquals(2, days[0].groups[0].tracks.size)
    }

    @Test
    fun collectsAndMergesMissingFullModels() {
        val root = JSONObject(
            """{"result":{"historyTabs":[
              {"date":"2026-12-01","items":[
                {"context":{"type":"artist","data":{"itemId":"42"}},
                 "tracks":[{"type":"track","data":{"itemId":{"trackId":"99"}}}]}
              ]}
            ]}}""",
        )
        val missing = collectMissingHistoryItems(root)
        assertEquals(2, missing.size)
        val resolved = JSONObject(
            """{"result":{"items":[
              {"type":"artist","data":{"itemId":"42","fullModel":{"artist":{"id":42,"name":"Band"}}}},
              {"type":"track","data":{"itemId":{"trackId":"99"},"fullModel":${trackJson("99", "Ninety-Nine")}}}
            ]}}""",
        )
        mergeHistoryFullModels(root, resolved)
        val days = parseMusicHistory(root) { api.parseTrack(it) }!!
        assertEquals(YandexHistoryContextKind.ARTIST, days.single().groups.single().kind)
        assertEquals("Band", days.single().groups.single().title)
        assertEquals("Ninety-Nine", days.single().groups.single().tracks.single().title)
    }

    @Test
    fun missingHistoryTabsReturnsNull() {
        assertNull(parseMusicHistory(JSONObject("""{"result":{}}""")) { null })
    }

    @Test
    fun cacheIsolatesAndEvictsAccounts() {
        val cache = YandexHistoryCache(maxAccounts = 2)
        val d1 = listOf(YandexHistoryDay("2026-12-01", emptyList()))
        val d2 = listOf(YandexHistoryDay("2026-12-02", emptyList()))
        val d3 = listOf(YandexHistoryDay("2026-12-03", emptyList()))
        cache.put("1", d1)
        cache.put("2", d2)
        assertEquals(d1, cache.get("1"))
        cache.put("3", d3)
        assertNull(cache.get("2"))
        assertEquals(d1, cache.get("1"))
        assertEquals(d3, cache.get("3"))
    }
}
