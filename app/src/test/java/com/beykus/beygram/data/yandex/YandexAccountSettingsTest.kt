package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YandexAccountSettingsTest {

    @Test
    fun parsesKnownAccountSettingsAndKeepsMissingNull() {
        val parsed = parseAccountSettings(
            JSONObject("""{"result":{"childModEnabled":true,"userMusicVisibility":"PRIVATE"}}"""),
        )
        assertEquals(true, parsed.childModEnabled)
        assertEquals("PRIVATE", parsed.userMusicVisibility)

        val empty = parseAccountSettings(JSONObject("""{"result":{}}"""))
        assertNull(empty.childModEnabled)
        assertNull(empty.userMusicVisibility)
    }
}
