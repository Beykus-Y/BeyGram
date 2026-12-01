package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class YandexLibraryTrackIdsTest {

    @Test
    fun readsIdsFromResultLibraryTracksInOrder() {
        val root = JSONObject(
            """{"result":{"library":{"tracks":[{"id":"12","albumId":"3"},{"id":"45"}]}}}"""
        )
        assertEquals(listOf("12", "45"), parseLibraryTrackIds(root))
    }

    @Test
    fun emptyOrMissingLibraryGivesNoIds() {
        assertEquals(emptyList<String>(), parseLibraryTrackIds(JSONObject("""{"result":{}}""")))
        assertEquals(emptyList<String>(), parseLibraryTrackIds(JSONObject("""{"result":{"library":{}}}""")))
    }
}
