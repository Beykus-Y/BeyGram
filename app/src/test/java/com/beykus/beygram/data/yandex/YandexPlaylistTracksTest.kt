package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexPlaylistTracksTest {

    @Test
    fun insertOpCarriesIndexAndTracksWithAlbumWhenKnown() {
        val op = playlistInsertOp(0, listOf(YandexPlaylistTrack("12", "3"), YandexPlaylistTrack("45", null)))
        assertEquals("insert", op.getString("op"))
        assertEquals(0, op.getInt("at"))
        val tracks = op.getJSONArray("tracks")
        assertEquals(2, tracks.length())
        assertEquals("12", tracks.getJSONObject(0).getString("id"))
        assertEquals("3", tracks.getJSONObject(0).getString("albumId"))
        assertEquals("45", tracks.getJSONObject(1).getString("id"))
        assertFalse(tracks.getJSONObject(1).has("albumId"))
    }

    @Test
    fun deleteOpIsFromInclusiveToExclusive() {
        val op = playlistDeleteOp(5, 6)
        assertEquals("delete", op.getString("op"))
        assertEquals(5, op.getInt("from"))
        assertEquals(6, op.getInt("to"))
    }

    @Test
    fun diffIsOneJsonArrayOfOps() {
        val diff = playlistDiff(listOf(playlistDeleteOp(5, 6), playlistInsertOp(0, listOf(YandexPlaylistTrack("1", null)))))
        assertEquals(2, diff.length())
        assertEquals("delete", diff.getJSONObject(0).getString("op"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aDeleteWithoutRangeIsRejected() {
        playlistDeleteOp(3, 3)
    }

    @Test
    fun a412IsARevisionConflictNotAFailure() {
        assertEquals(YandexChangeOutcome.RevisionConflict, classifyChangeAnswer(412, ""))
    }

    @Test
    fun aGoodAnswerWithHeaderIsChanged() {
        val outcome = classifyChangeAnswer(200, """{"result":{"kind":1003,"revision":18}}""")
        assertEquals(YandexChangeOutcome.Changed(YandexPlaylistHeader("1003", 18L)), outcome)
    }

    @Test
    fun a2xxWithoutHeaderIsAChangedShape() {
        assertEquals(
            YandexChangeOutcome.Failed(MusicProviderFailure.ServiceChanged),
            classifyChangeAnswer(200, """{"result":{}}"""),
        )
    }

    @Test
    fun otherErrorsMapToTheirFailure() {
        val outcome = classifyChangeAnswer(401, "")
        assertTrue(outcome is YandexChangeOutcome.Failed && outcome.failure == MusicProviderFailure.SessionExpired)
    }

    @Test
    fun theHeaderParserReadsAJsonObjectOnly() {
        assertEquals(YandexPlaylistHeader("7", 2L), parsePlaylistHeader(JSONObject("""{"result":{"kind":7,"revision":2}}""")))
    }
}
