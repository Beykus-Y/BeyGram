package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexTrackSearchPageTest {
    private class Fixture(private val body: String, private val code: Int = 200) : YandexHttp() {
        val urls = mutableListOf<String>()
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            urls += url
            return YandexResponse(code, body, null)
        }
    }

    private fun page(vararg ids: Int, total: Int? = null, perPage: Int? = null): YandexTrackSearchPage {
        val tracks = ids.joinToString(",") { """{"id":$it,"title":"Track $it"}""" }
        val http = Fixture("""{"result":{"tracks":{"total":${total ?: -1},"perPage":${perPage ?: 0},"results":[$tracks]}}}""")
        return (YandexApi(http).searchTrackPage("fixture-only", "fixture", 0) as ProviderResult.Success).value
    }

    @Test fun existingTrackEndpointUsesExplicitPageAndCountsRawRows() {
        val http = Fixture("""{"result":{"tracks":{"total":57,"perPage":20,"results":[{"id":5,"title":"Track"},{"title":"missing ID"}]}}}""")
        val response = YandexApi(http).searchTrackPage("fixture-only", "a & b", 2) as ProviderResult.Success
        assertEquals(listOf("5"), response.value.tracks.map { it.trackId })
        assertEquals(2, response.value.rawCount)
        assertEquals(57, response.value.total)
        assertEquals(20, response.value.perPage)
        assertTrue(http.urls.single().endsWith("/search?text=a+%26+b&type=track&page=2&nocorrect=false"))
        val client = YandexApi(http)
        assertTrue(client.searchTrackPage("fixture-only", "fixture", -1) is ProviderResult.Failure)
        assertTrue(client.searchTrackPage("fixture-only", "fixture", YANDEX_TRACK_SEARCH_PAGE_LIMIT) is ProviderResult.Failure)
        assertEquals(1, http.urls.size)
    }

    @Test fun malformedAndHttpFailuresAreNotAnEmptyTerminalPage() {
        for (body in listOf("""{"result":{}}""", """{"result":{"tracks":{"results":[{"title":"without ID"}]}}}""")) {
            assertEquals(
                ProviderResult.Failure(MusicProviderFailure.ServiceChanged),
                YandexApi(Fixture(body)).searchTrackPage("fixture-only", "fixture", 0),
            )
        }
        assertTrue(YandexApi(Fixture("{}", 429)).searchTrackPage("fixture-only", "fixture", 0) is ProviderResult.Failure)
        val empty = YandexApi(Fixture("""{"result":{"tracks":{"total":0,"results":[]}}}"""))
            .searchTrackPage("fixture-only", "fixture", 0) as ProviderResult.Success
        assertTrue(empty.value.tracks.isEmpty())
        assertEquals(0, empty.value.rawCount)
    }

    @Test fun failedPageCanBeRetriedWithoutLosingRowsAndDuplicatesDoNotMoveTheirPosition() {
        var state = YandexTrackSearchBrowse().begin().complete(0, ProviderResult.Success(page(3, 5)))
        assertEquals(1, state.nextPage)
        state = state.begin().complete(1, ProviderResult.Failure(MusicProviderFailure.Network))
        assertEquals(MusicProviderFailure.Network, state.failure)
        assertEquals(1, state.nextPage)
        assertEquals(listOf("3", "5"), state.tracks.map { it.trackId })
        state = state.begin().complete(1, ProviderResult.Success(page(5, 6, total = 4, perPage = 2)))
        assertEquals(listOf("3", "5", "6"), state.tracks.map { it.trackId })
        assertNull(state.nextPage)
        assertNull(state.failure)
    }

    @Test fun emptyOrRepeatedPageStopsAndUnreportedTotalsDoNotRunForever() {
        val initial = YandexTrackSearchBrowse().begin().complete(0, ProviderResult.Success(page(3)))
        assertNull(initial.begin().complete(1, ProviderResult.Success(page(3))).nextPage)
        assertNull(initial.begin().complete(1, ProviderResult.Success(page())).nextPage)
        var state = YandexTrackSearchBrowse()
        repeat(YANDEX_TRACK_SEARCH_PAGE_LIMIT) { index ->
            state = state.begin().complete(index, ProviderResult.Success(page(index + 1)))
        }
        assertTrue(state.limitReached)
        assertNull(state.nextPage)
        assertFalse(state.loading)
    }
}
