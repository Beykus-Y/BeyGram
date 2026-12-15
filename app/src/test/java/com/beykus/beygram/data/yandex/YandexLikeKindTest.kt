package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Test

class YandexLikeKindTest {

    @Test
    fun eachKindHasItsPathAndCamelCaseKey() {
        assertEquals("albums", YandexLikeKind.ALBUM.path)
        assertEquals("albumIds", YandexLikeKind.ALBUM.formKey)
        assertEquals("artists", YandexLikeKind.ARTIST.path)
        assertEquals("artistIds", YandexLikeKind.ARTIST.formKey)
        assertEquals("playlists", YandexLikeKind.PLAYLIST.path)
        assertEquals("playlistIds", YandexLikeKind.PLAYLIST.formKey)
    }

    @Test
    fun playlistIdIsUidAndKind() {
        assertEquals("42:1003", YandexLikeKind.playlistId("42", "1003"))
    }
}
