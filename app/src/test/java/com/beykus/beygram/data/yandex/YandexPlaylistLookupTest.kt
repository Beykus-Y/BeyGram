package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic answers only: `GET /playlist/{uuid}` is confirmed by MarshalX; the login-form lookup uses the confirmed
 * `/users/{owner}/playlists/{kind}` path, with login-as-id not yet live-checked.
 */
class YandexPlaylistLookupTest {

    private class ScriptedHttp(private val body: String) : YandexHttp() {
        var lastUrl: String? = null
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            lastUrl = url
            return YandexResponse(200, body, null)
        }
    }

    @Test
    fun playlistByUuidRequestsThePublicPlaylistPath() {
        val http = ScriptedHttp(
            """{"result":{"kind":"1250","title":"Public List","trackCount":8,"owner":{"uid":"777","name":"Owner"},"playlistUuid":"39a8f319-4740-d4ed-9629-b6a38b01a1dc"}}""",
        )
        val playlist = (YandexApi(http).playlistByUuid("tok", "99", "39a8f319-4740-d4ed-9629-b6a38b01a1dc") as ProviderResult.Success).value
        assertEquals("1250", playlist.kind)
        assertEquals("777", playlist.ownerUid)
        assertFalse(playlist.isOwn)
        assertEquals("39a8f319-4740-d4ed-9629-b6a38b01a1dc", playlist.uuid)
        assertTrue(http.lastUrl!!.contains("/playlist/39a8f319-4740-d4ed-9629-b6a38b01a1dc"))
    }

    @Test
    fun playlistByOwnerRequestsTheUsersPath() {
        val http = ScriptedHttp(
            """{"result":{"kind":"1250","title":"List","trackCount":3,"owner":{"uid":"777","login":"music-blog"}}}""",
        )
        val playlist = (YandexApi(http).playlistByOwner("tok", "99", "music-blog", "1250") as ProviderResult.Success).value
        assertEquals("1250", playlist.kind)
        assertEquals("777", playlist.ownerUid)
        assertTrue(http.lastUrl!!.contains("/users/music-blog/playlists/1250"))
    }

    @Test
    fun missingRequiredFieldsIsServiceChanged() {
        val http = ScriptedHttp("""{"result":{"title":"no kind"}}""")
        assertTrue(YandexApi(http).playlistByUuid("tok", "99", "u") is ProviderResult.Failure)
    }

    @Test
    fun non2xxIsAFailureSoTheCallerCanFallBackToTheBrowser() {
        val http = object : YandexHttp() {
            override fun get(url: String, token: String?, paced: Boolean) = YandexResponse(404, "{}", null)
        }
        assertTrue(YandexApi(http).playlistByOwner("tok", "99", "music-blog", "1250") is ProviderResult.Failure)
    }
}