package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class YandexMultivibeApiTest {
    private val roomFixture = """{"id":"r-1","name":"Together","owner":{"uid":"u1"},"members":[{"uid":"u1","name":"A","cover":"c1","status":"opaque-a"},{"uid":"u2","name":"B","status":"opaque-b"}],"wave":{"name":"Shared","description":"Fixture","seeds":["artist:42"],"type":"opaque-type"},"status":"opaque-room-status"}"""

    private open class FixtureHttp : YandexHttp() {
        var response = YandexResponse(200, "{}", null)
        val calls = mutableListOf<String>()
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse { calls += "GET $url"; return response }
        override fun postEmpty(url: String, token: String?): YandexResponse { calls += "POST $url"; return response }
        override fun putEmpty(url: String, token: String?): YandexResponse { calls += "PUT $url"; return response }
        override fun putJson(url: String, json: String, token: String?): YandexResponse { calls += "PUT $url $json"; return response }
    }

    @Test fun `create read list enter and exit use the confirmed paths and methods`() {
        val http = FixtureHttp().apply { response = YandexResponse(200, roomFixture, null) }
        val api = YandexApi(http)
        assertEquals("r-1", (api.multivibeCreate("fixture") as ProviderResult.Success).value.id)
        assertEquals("r-1", (api.multivibeGet("fixture", "r 1") as ProviderResult.Success).value.id)
        http.response = YandexResponse(200, "[$roomFixture]", null)
        assertEquals(listOf("r-1"), (api.multivibeList("fixture") as ProviderResult.Success).value.map { it.id })
        http.response = YandexResponse(200, roomFixture, null)
        assertEquals("r-1", (api.multivibeEnter("fixture", "r-1") as ProviderResult.Success).value.id)
        http.response = YandexResponse(204, "", null)
        assertTrue(api.multivibeExit("fixture", "r-1") is ProviderResult.Success)
        val base = YandexConfig.API_BASE
        assertEquals(
            listOf("POST $base/wave/rooms", "GET $base/wave/rooms/r+1", "GET $base/wave/rooms", "PUT $base/wave/rooms/r-1/enter", "PUT $base/wave/rooms/r-1/exit"),
            http.calls,
        )
    }

    @Test fun `rename sends only the observed name field and accepts the returned room`() {
        val http = FixtureHttp().apply { response = YandexResponse(200, roomFixture, null) }
        val result = YandexApi(http).multivibeRename("fixture", "r-1", "New name")
        assertEquals("r-1", (result as ProviderResult.Success).value.id)
        assertEquals("PUT ${YandexConfig.API_BASE}/wave/rooms/r-1 {\"name\":\"New name\"}", http.calls.single())
    }

    @Test fun `DTO keeps server status opaque and gates Rotor seeds by exact string shape`() {
        val room = parseYandexMultivibeRoom(JSONObject(roomFixture))!!
        assertEquals("opaque-room-status", room.status)
        assertEquals("opaque-a", room.members.first().status)
        assertEquals(listOf("artist:42"), room.wave!!.rotorSeedsOrNull())
        val empty = parseYandexMultivibeRoom(JSONObject(roomFixture.replace("[\"artist:42\"]", "[]")))!!
        assertNull(empty.wave!!.rotorSeedsOrNull())
        val unknown = parseYandexMultivibeRoom(JSONObject(roomFixture.replace("\"artist:42\"", "{\"id\":42}")))!!
        assertNull(unknown.wave!!.rotorSeedsOrNull())
        assertNull(parseYandexMultivibeRoom(JSONObject("""{"name":"missing id"}""")))
    }

    @Test fun `malformed fixtures and HTTP failures are reported without inventing room data`() {
        val http = FixtureHttp().apply { response = YandexResponse(200, "not json", null) }
        assertEquals(MusicProviderFailure.ServiceChanged, (YandexApi(http).multivibeGet("fixture", "x") as ProviderResult.Failure).failure)
        http.response = YandexResponse(403, "", null)
        assertTrue(YandexApi(http).multivibeList("fixture") is ProviderResult.Failure)
    }

    @Test fun `cancellation is propagated instead of converted to a service failure`() {
        val http = object : FixtureHttp() {
            override fun postEmpty(url: String, token: String?): YandexResponse = throw CancellationException("cancelled")
        }
        try {
            YandexApi(http).multivibeCreate("fixture")
            fail("expected cancellation")
        } catch (_: CancellationException) { }
    }
}
