package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YandexTrackDetailsTest {

    @Test
    fun parsesCreditsAndSkipsBrokenEntries() {
        val credits = parseTrackCredits(
            JSONObject(
                """{"result":{"credits":[
                  {"title":"Автор текста","value":"Иван Иванов"},
                  {"title":"","value":"skip"},
                  {"title":"Композитор","value":"Пётр Петров"}
                ]}}""",
            ),
        )
        assertEquals(
            listOf(
                YandexTrackCredit("Автор текста", "Иван Иванов"),
                YandexTrackCredit("Композитор", "Пётр Петров"),
            ),
            credits,
        )
    }

    @Test
    fun parsesSupplementAndStripsHtml() {
        val text = parseTrackSupplement(
            JSONObject("""{"result":{"description":"<p>Гость &laquo;А&raquo;</p><p>Ведущие: <b>Б</b> &amp; В<br/>Слушайте</p>"}}"""),
        )
        assertEquals("Гость «А»\nВедущие: Б & В\nСлушайте", text)
        assertNull(parseTrackSupplement(JSONObject("""{"result":{"description":""}}""")))
    }

    @Test
    fun cacheIsolatesAccountsAndEvictsEldest() {
        val cache = YandexTrackDetailsCache(maxEntries = 2)
        val d1 = YandexTrackDetails("1", emptyList(), "a")
        val d2 = YandexTrackDetails("2", emptyList(), "b")
        val d3 = YandexTrackDetails("3", emptyList(), "c")
        cache.put("u1", d1)
        cache.put("u2", d2)
        assertEquals(d1, cache.get("u1", "1"))
        cache.put("u1", d3)
        assertNull(cache.get("u2", "2"))
        assertEquals(d1, cache.get("u1", "1"))
    }
}
