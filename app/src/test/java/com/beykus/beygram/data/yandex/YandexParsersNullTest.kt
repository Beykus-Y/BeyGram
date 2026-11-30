package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JSON null in the shared parsers gives an absent value, never the text "null". */
class YandexParsersNullTest {

    private val api = YandexApi(YandexHttp())

    @Test
    fun trackWithNullTitleIsSkipped() {
        assertNull(api.parseTrack(JSONObject("""{"id":1,"title":null}""")))
    }

    @Test
    fun trackWithNullAlbumTitleAndNullVideoUriHasNoValues() {
        val track = api.parseTrack(
            JSONObject("""{"id":1,"title":"T","albums":[{"id":2,"title":null}],"backgroundVideoUri":null,"coverUri":null}"""),
        )!!
        assertNull(track.albumTitle)
        assertNull(track.backgroundVideoUri)
        assertNull(track.coverUrl)
    }

    @Test
    fun albumWithNullTitleIsSkippedAndNullArtistNameIsDropped() {
        assertNull(api.parseAlbum(JSONObject("""{"id":1,"title":null}""")))
        val album = api.parseAlbum(JSONObject("""{"id":1,"title":"A","artists":[{"name":null},{"name":"Real"}]}"""))!!
        assertEquals(listOf("Real"), album.artists)
    }

    @Test
    fun playlistWithNullTitleIsSkippedAndOwnerNameFallsBackToLogin() {
        assertNull(api.parsePlaylist(JSONObject("""{"kind":"3","title":null}"""), uid = "1"))
        val playlist = api.parsePlaylist(
            JSONObject("""{"kind":"3","title":"P","owner":{"uid":"1","name":null,"login":"lg"},"playlistUuid":null}"""),
            uid = "1",
        )!!
        assertEquals("lg", playlist.ownerName)
        assertNull(playlist.uuid)
    }
}
