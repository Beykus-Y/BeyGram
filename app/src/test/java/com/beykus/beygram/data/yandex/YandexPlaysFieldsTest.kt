package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class YandexPlaysFieldsTest {

    @Test
    fun fromIsThePlatformPageCardAndLaunchAction() {
        assertEquals("mobile-album-track-default", YandexPlaysFrom.mobile("album", "track"))
        assertEquals("mobile-user_playlists-playlist-default", YandexPlaysFrom.mobile("user_playlists", "playlist"))
    }

    @Test
    fun addTracksToPlayerTimeIsSixteenDigitsDashUnixSeconds() {
        val value = newAddTracksToPlayerTime(1_764_590_096L, Random(7))
        assertTrue(value.matches(Regex("""\d{16}-1764590096""")))
        assertEquals(value, newAddTracksToPlayerTime(1_764_590_096L, Random(7)))
    }
}
