package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexPlaylistTracksTest {

    @Test
    fun insertOpCarriesIndexAndTracksWithAlbumWhenKnown() {
        val op = playlistInsertOp(0, listOf(YandexPlaylistTrack("12", "3"), YandexPlaylistTrack("45", null)))
        assertEquals(
            """{"op":"insert","at":0,"tracks":[{"id":"12","albumId":"3"},{"id":"45"}]}""",
            op.toString(),
        )
    }

    @Test
    fun deleteOpIsFromInclusiveToExclusive() {
        assertEquals("""{"op":"delete","from":5,"to":6}""", playlistDeleteOp(5, 6).toString())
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
}
