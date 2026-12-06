package com.beykus.beygram.ui.screens.music.yandex

import com.beykus.beygram.data.yandex.YandexSearchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YandexSearchRefTest {

    @Test
    fun roundTripsEachTypeAndQuery() {
        for (type in YandexSearchType.entries) {
            val ref = YandexSearchRef.search("queen", type)
            assertEquals(type to "queen", YandexSearchRef.parse(ref))
        }
    }

    @Test
    fun queryMayContainColonsAndSpaces() {
        val ref = YandexSearchRef.search("AC/DC: live", YandexSearchType.ALBUM)
        assertEquals(YandexSearchType.ALBUM to "AC/DC: live", YandexSearchRef.parse(ref))
    }

    @Test
    fun emptyQueryStillParses() {
        assertEquals(YandexSearchType.TRACK to "", YandexSearchRef.parse(YandexSearchRef.search("", YandexSearchType.TRACK)))
    }

    @Test
    fun otherReferencesAndUnknownTypesDoNotParse() {
        assertNull(YandexSearchRef.parse("artist:5"))
        assertNull(YandexSearchRef.parse("album:5"))
        assertNull(YandexSearchRef.parse("search:podcast:q"))
        assertNull(YandexSearchRef.parse("search:track"))
        assertNull(YandexSearchRef.parse(""))
    }
}