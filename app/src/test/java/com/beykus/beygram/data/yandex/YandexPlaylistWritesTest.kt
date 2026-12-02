package com.beykus.beygram.data.yandex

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
    fun anAnswerWithoutKindOrRevisionIsNoHeader() {
        assertNull(parsePlaylistHeader(JSONObject("""{"result":{"revision":17}}""")))
        assertNull(parsePlaylistHeader(JSONObject("""{"result":{"kind":1003}}""")))
    }
}
