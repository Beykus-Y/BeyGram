package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexPlaysBodyTest {

    private val event = YandexPlayEvent(
        trackId = "12345",
        albumId = "678",
        startedAtMs = 1_764_590_096_789L,
        playedSeconds = 62.5,
        playId = "p-1",
        from = "desktop-search-search-default",
        context = "search",
        trackLengthSeconds = 200.0,
        changeReason = "finish",
        addTracksToPlayerTime = "000000000001-1764590096",
        reportedAtMs = 1_764_590_159_289L,
    )

    @Test
    fun wrapsEventsInPlaysInOrderWithTheContractFields() {
        val plays = playsBody(listOf(event, event.copy(trackId = "999", playId = "p-2"))).getJSONArray("plays")
        assertEquals(2, plays.length())
        val first = plays.getJSONObject(0)
        assertEquals("p-1", first.getString("playId"))
        assertEquals("desktop-search-search-default", first.getString("from"))
        assertEquals("search", first.getString("context"))
        assertEquals("12345", first.getString("trackId"))
        assertEquals("678", first.getString("albumId"))
        assertEquals("2025-12-01T11:54:56.789Z", first.getString("startTimestamp"))
        assertEquals("2025-12-01T11:55:59.289Z", first.getString("timestamp"))
        assertEquals("000000000001-1764590096", first.getString("addTracksToPlayerTime"))
        assertEquals(62.5, first.getDouble("totalPlayedSeconds"), 0.0)
        assertEquals(62.5, first.getDouble("endPositionSeconds"), 0.0)
        assertEquals(200.0, first.getDouble("trackLengthSeconds"), 0.0)
        assertFalse(first.getBoolean("seek"))
        assertFalse(first.getBoolean("pause"))
        assertFalse(first.getBoolean("isRepeated"))
        assertEquals("finish", first.getString("changeReason"))
        assertEquals("999", plays.getJSONObject(1).getString("trackId"))
    }

    @Test
    fun leavesOutOptionalFieldsWhenTheyAreNull() {
        val json = playsBody(listOf(event.copy(albumId = null, changeReason = null))).getJSONArray("plays").getJSONObject(0)
        assertFalse(json.has("albumId"))
        assertFalse(json.has("changeReason"))
        assertFalse(json.has("contextItem"))
        assertFalse(json.has("playlistId"))
        assertFalse(json.has("radioSessionId"))
        assertFalse(json.has("batchId"))
    }

    @Test
    fun playlistContextCarriesItsPlaylistId() {
        val json = playsBody(listOf(event.copy(context = "playlist", playlistId = "42:1003"))).getJSONArray("plays").getJSONObject(0)
        assertEquals("42:1003", json.getString("playlistId"))
    }

    @Test
    fun pauseReportKeepsTheFlagAndTheTimestampsAreUtcWithMilliseconds() {
        val pause = playsBody(listOf(event.copy(pause = true, changeReason = null))).getJSONArray("plays").getJSONObject(0)
        assertTrue(pause.getBoolean("pause"))
        assertFalse(pause.has("changeReason"))
        assertTrue(pause.getString("timestamp").matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z""")))
    }

    @Test
    fun dropsEventsTheServerWouldNotAcceptInsteadOfSendingThemEmpty() {
        val plays = playsBody(
            listOf(
                event.copy(from = ""),
                event.copy(playId = " "),
                event.copy(reportedAtMs = null),
                event.copy(playId = "kept"),
            ),
        ).getJSONArray("plays")
        assertEquals(1, plays.length())
        assertEquals("kept", plays.getJSONObject(0).getString("playId"))
    }

    @Test
    fun aMissingAddTracksToPlayerTimeIsLeftOutNotDropped() {
        val json = playsBody(listOf(event.copy(addTracksToPlayerTime = null))).getJSONArray("plays").getJSONObject(0)
        assertFalse(json.has("addTracksToPlayerTime"))
        assertEquals("p-1", json.getString("playId"))
    }
}
