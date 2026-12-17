package com.beykus.beygram.data.soundcloud

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import com.beykus.beygram.data.music.provider.ProviderResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCloudApiTest {
    @Test fun extensionlessManifestRetainsExplicitHlsMimeAndTransport() = runBlocking<Unit> {
        val api = fixture { request ->
            when (request.url.encodedPath) {
                "/tracks/99" -> 200 to track("ALLOW")
                "/media/hls" -> 200 to """{"url":"https://media.sndcdn.com/manifest?fixture=true"}"""
                else -> error("Unexpected fixture route")
            }
        }
        val seen = mutableListOf<SoundCloudHttpClass>()
        val details = (api.track("99") { seen += it } as ProviderResult.Success).value
        val audio = (api.streamUrl(details) { seen += it } as ProviderResult.Success).value
        assertEquals(ProviderAudioTransport.Hls, audio.transport)
        assertEquals("application/x-mpegURL", audio.mimeType)
        assertEquals(listOf(SoundCloudHttpClass.Success, SoundCloudHttpClass.Success), seen)
    }

    @Test fun deniedTrackNeverRequestsATranscoding() = runBlocking<Unit> {
        var streamRequests = 0
        val api = fixture { request ->
            if (request.url.encodedPath == "/tracks/99") 200 to track("SNIP") else {
                streamRequests++
                500 to "unexpected"
            }
        }
        val details = (api.track("99") as ProviderResult.Success).value
        assertEquals(ProviderResult.Failure(MusicProviderFailure.NotFound), api.streamUrl(details))
        assertEquals(0, streamRequests)
    }

    @Test fun rateLimitAndBadSchemaNeverBecomeEmptySearchResults() = runBlocking<Unit> {
        var requestNumber = 0
        val api = fixture {
            when (++requestNumber) {
                1 -> 429 to "rate limited"
                2 -> 200 to """{"unexpected":[]}"""
                else -> 200 to """{"collection":[]}"""
            }
        }
        assertEquals(ProviderResult.Failure(MusicProviderFailure.RateLimited), api.searchTracks("fixture"))
        assertEquals(ProviderResult.Failure(MusicProviderFailure.ServiceChanged), api.searchTracks("fixture"))
        val empty = (api.searchTracks("fixture") as ProviderResult.Success).value
        assertTrue(empty.isEmpty())
    }

    private fun fixture(reply: (Request) -> Pair<Int, String>): SoundCloudApi {
        val client = OkHttpClient.Builder().addInterceptor { call ->
            val request = call.request()
            val (status, body) = if (request.url.host == "www.soundcloud.com") {
                200 to """{"hydratable":"apiClient","data":{"id":"fake-client-not-a-key"}}"""
            } else reply(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                .message("fixture").body(body.toResponseBody()).build()
        }.build()
        val http = SoundCloudHttp(client = client)
        return SoundCloudApi(SoundCloudClientIdStore(null, http), http)
    }

    private fun track(policy: String) = """
        {"id":99,"title":"Fixture","policy":"$policy","streamable":true,"media":{"transcodings":[
        {"url":"https://api-v2.soundcloud.com/media/hls","preset":"aac_96k",
        "format":{"protocol":"hls","mime_type":"audio/mp4"}}
        ]}}
    """.trimIndent()
}
