package com.beykus.beygram.data.soundcloud

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** In-process fake connections only: no DNS/network or upstream service calls. */
class SoundCloudMediaRedirectsTest {
    private val original = Request.Builder().url("https://playback.media-streaming.soundcloud.cloud/manifest")
        .header("Range", "bytes=0-1023")
        .header("Authorization", "fixture")
        .header("Cookie", "fixture")
        .header("Referer", "https://example.invalid/fixture")
        .build()

    @Test fun rejectsAnOutOfPolicyDestinationBeforeTheNextRequest() {
        val paths = mutableListOf<String>()
        val client = fixture { request ->
            paths += request.url.host
            reply(request, 302, "https://example.invalid/other")
        }
        assertThrows(SoundCloudMediaRejected::class.java) { client.newCall(original).execute().close() }
        assertEquals(listOf("playback.media-streaming.soundcloud.cloud"), paths)
    }

    @Test fun followsKnownHttpsMediaDestinationsButDoesNotForwardCredentials() {
        val calls = mutableListOf<Request>()
        val client = fixture { request ->
            calls += request
            when (request.url.encodedPath) {
                "/manifest" -> reply(request, 302, "/variant")
                "/variant" -> reply(request, 307, "https://cf-hls-media.sndcdn.com/playlist")
                else -> reply(request, 200, null)
            }
        }
        client.newCall(original).execute().use {
            assertEquals(200, it.code)
            assertEquals("cf-hls-media.sndcdn.com", it.request.url.host)
        }
        assertEquals(3, calls.size)
        for (request in calls) {
            assertEquals("bytes=0-1023", request.header("Range"))
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            assertNull(request.header("Referer"))
        }
    }

    @Test fun stopsRedirectLoopsAtTheHopLimit() {
        var calls = 0
        val client = fixture { request ->
            calls++
            reply(request, 302, "/manifest")
        }
        assertThrows(SoundCloudMediaRejected::class.java) { client.newCall(original).execute().close() }
        assertEquals(4, calls)
    }

    private fun fixture(reply: (Request) -> Response): OkHttpClient = soundCloudMediaClient.newBuilder()
        .addInterceptor { chain -> reply(chain.request()) }
        .build()

    private fun reply(request: Request, status: Int, location: String?): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(status).message("fixture").body("".toResponseBody())
            .apply { if (location != null) header("Location", location) }.build()
}
