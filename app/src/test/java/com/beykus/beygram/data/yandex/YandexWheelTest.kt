package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic answers in the contract's shape (§5, PR-15); not yet checked against the live API. */
class YandexWheelTest {

    @Test
    fun requestBodyCarriesTheWaveContextAndSeeds() {
        val body = wheelRequestBody(listOf("user:onyourwave", "settingDiversity:discover"))
        val context = body.getJSONObject("context")
        assertEquals("WAVE", context.getString("type"))
        val seeds = context.getJSONObject("data").getJSONArray("seeds")
        assertEquals(2, seeds.length())
        assertEquals("user:onyourwave", seeds.getString(0))
        assertEquals("settingDiversity:discover", seeds.getString(1))
    }

    @Test
    fun readsWheelIdAndWaveCardsWithTheirOwnSeeds() {
        val wheel = parseWheel(
            JSONObject(
                """{"wheelId":"w-1","items":[
                  {"type":"WAVE","id":"c1","description":"d","data":{
                    "wave":{"name":"Настроение","description":"Весёлое","seeds":["mood:happy"]},
                    "agent":{"cover":{"uri":"avatars/x/%%","color":"#fff"},"entity":{"type":"artist"}}}},
                  {"type":"WAVE","id":"c2","style":"CONTROL_ACCENT","data":{
                    "wave":{"name":"Встряхнуть","seeds":["user:onyourwave"]}}}
                ]}""",
            ),
        )
        assertEquals("w-1", wheel.wheelId)
        assertEquals(2, wheel.items.size)
        val card = wheel.items[0]
        assertEquals("Настроение", card.title)
        assertEquals(listOf("mood:happy"), card.seeds)
        assertTrue(card.isArtistCover)
        assertTrue(card.coverUrl != null)
        assertFalse(card.isControl)
        assertTrue(wheel.items[1].isControl)
    }

    @Test
    fun controlCardsAreNotPlayableWaves() {
        val wheel = parseWheel(
            JSONObject(
                """{"wheelId":"w","items":[
                  {"type":"WAVE","id":"c1","style":"CONTROL_ACCENT","data":{"wave":{"name":"Назад","seeds":["user:onyourwave"]}}},
                  {"type":"WAVE","id":"c2","data":{"wave":{"name":"Волна","seeds":["mood:happy"]}}},
                  {"type":"WAVE","id":"c3","data":{"wave":{"name":"Пусто"}}}
                ]}""",
            ),
        )
        assertEquals(listOf("c2"), wheel.playableWaves.map { it.id })
    }

    @Test
    fun nonWaveCardsKeepTheirTypeButAreNotWaves() {
        val wheel = parseWheel(
            JSONObject(
                """{"wheelId":"w","items":[
                  {"type":"ALBUM","id":"a1","data":{"title":"Альбом","cover":{"uri":"avatars/y/%%"}}},
                  {"type":"PROMO_LINK","id":"p1","data":{"title":"Промо"}}
                ]}""",
            ),
        )
        assertEquals(listOf("ALBUM", "PROMO_LINK"), wheel.items.map { it.type })
        assertEquals("Альбом", wheel.items[0].title)
        assertTrue(wheel.items[0].coverUrl != null)
        assertTrue(wheel.playableWaves.isEmpty())
    }

    @Test
    fun emptyAnswerIsAnEmptyWheelNotAnError() {
        val noItems = parseWheel(JSONObject("""{"wheelId":"w"}"""))
        assertEquals("w", noItems.wheelId)
        assertTrue(noItems.items.isEmpty())

        val emptyItems = parseWheel(JSONObject("""{"wheelId":"w","items":[]}"""))
        assertTrue(emptyItems.items.isEmpty())
    }

    @Test
    fun cardsWithoutTypeOrIdAreSkippedAndMissingWheelIdIsNull() {
        val wheel = parseWheel(
            JSONObject(
                """{"items":[
                  {"id":"no-type"},
                  {"type":"WAVE"},
                  {"type":"WAVE","id":"ok","data":{"wave":{"seeds":["mood:happy"]}}}
                ]}""",
            ),
        )
        assertNull(wheel.wheelId)
        assertEquals(listOf("ok"), wheel.items.map { it.id })
    }

    @Test
    fun parsesAccentColorAndBuildsFeedbackBody() {
        val wheel = parseWheel(
            JSONObject(
                """{"wheelId":"w-7","items":[
                  {"type":"WAVE","id":"c1","data":{"wave":{"name":"Vibe","seeds":["mood:happy"]},
                    "agent":{"cover":{"uri":"avatars/x/%%","color":"#FF3366"},"entity":{"type":"artist"}}}}
                ]}""",
            ),
        )
        assertEquals("#FF3366", wheel.items.single().accentColor)

        val fb = wheelFeedbackBody("w-7", "CLICK", "WAVE", "c1", position = 0, timestampMs = 1764000000000L)
        val entry = fb.getJSONArray("feedbacks").getJSONObject(0)
        assertEquals("w-7", entry.getString("wheelId"))
        assertEquals("CLICK", entry.getString("eventType"))
        assertEquals(0, entry.getInt("position"))
        assertEquals("c1", entry.getJSONObject("item").getString("id"))
    }
}
