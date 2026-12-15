package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YandexPlaylistWritesTest {

    @Test
    fun readsKindAndRevisionFromTheHeader() {
        val header = parsePlaylistHeader(JSONObject("""{"result":{"kind":1003,"revision":17,"trackCount":2}}"""))
        assertEquals(YandexPlaylistHeader(kind = "1003", revision = 17L, trackCount = 2), header)
    }

    @Test
    fun readsTrackIdsFromRichOrFlatTracks() {
        val header = parsePlaylistHeader(
            JSONObject("""{"result":{"kind":1003,"revision":5,"tracks":[{"id":"11"},{"track":{"id":"22"}}]}}"""),
        )
        assertEquals(YandexPlaylistHeader(kind = "1003", revision = 5L, trackCount = 2, trackIds = listOf("11", "22")), header)
    }

    @Test
    fun aRevisionReadBeforeAnAccountSwitchCannotStartAMutationForTheNextAccount() = runTest {
        var currentGeneration = 11L
        var sentRequests = 0
        val result = changeVersionedYandexPlaylist(
            expectedGeneration = currentGeneration,
            readHeader = { expected ->
                assertEquals(11L, expected)
                ProviderResult.Success(YandexPlaylistHeader("1003", 17L, 1, listOf("track")))
            },
            operation = {
                // Both accounts can own kind 1003; the index/revision itself does not identify the account.
                currentGeneration = 12L
                JSONObject()
            },
            write = { expected, revision, _ ->
                assertEquals(11L, expected)
                assertEquals(17L, revision)
                if (expected != currentGeneration) ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
                else {
                    sentRequests++
                    error("The other account must never receive this mutation")
                }
            },
        )

        assertEquals(YandexChangeOutcome.Failed(MusicProviderFailure.NotSignedIn), result)
        assertEquals(0, sentRequests)
    }

    @Test
    fun oneAccountWritesItsOwnRevisionAndStaleTrackIndexStillSkipsTheWrite() = runTest {
        val op = JSONObject()
        val account = 11L
        val header = YandexPlaylistHeader("1003", 17L, 1, listOf("track"))
        val sent = mutableListOf<Pair<Long, Long>>()
        suspend fun execute(expectedTrack: String): YandexChangeOutcome = changeVersionedYandexPlaylist(
            expectedGeneration = account,
            readHeader = { ProviderResult.Success(header) },
            operation = { if (it.trackIds.first() == expectedTrack) op else null },
            write = { expected, revision, actual ->
                assertEquals(op, actual)
                sent += expected to revision
                ProviderResult.Success(YandexChangeOutcome.RevisionConflict)
            },
        )
        assertEquals(YandexChangeOutcome.RevisionConflict, execute("different"))
        assertEquals(emptyList<Pair<Long, Long>>(), sent)
        assertEquals(YandexChangeOutcome.RevisionConflict, execute("track"))
        assertEquals(listOf(11L to 17L), sent)
    }

    @Test
    fun anAnswerWithoutKindOrRevisionIsNoHeader() {
        assertNull(parsePlaylistHeader(JSONObject("""{"result":{"revision":17}}""")))
        assertNull(parsePlaylistHeader(JSONObject("""{"result":{"kind":1003}}""")))
    }
}
