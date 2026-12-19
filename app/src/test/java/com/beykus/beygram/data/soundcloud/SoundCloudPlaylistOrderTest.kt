package com.beykus.beygram.data.soundcloud

import com.beykus.beygram.data.music.provider.ProviderResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** Exercises the public catalog provider with in-process stock and batch responses, never a real service. */
class SoundCloudPlaylistOrderTest {
    @Test
    fun loadsStubsInTheirOriginalPlaylistPositions() = runBlocking {
        val batchRequests = CopyOnWriteArrayList<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url.encodedPath) {
                "/" -> """{"hydratable":"apiClient","data":{"id":"fixture"}}"""
                "/playlists/123" -> """
                    {
                      "id":123,"title":"Fixture","tracks":[
                        {"id":11,"title":"First"},
                        12,
                        {"track":{"id":13,"title":"Third"}},
                        {"id":14,"kind":"track"},
                        {"track":{"id":15,"kind":"track"}},
                        {"id":16,"kind":"track"},
                        null,
                        {"track":{"id":17,"kind":"track"}},
                        12
                      ]
                    }
                """.trimIndent()
                "/tracks" -> {
                    batchRequests += requireNotNull(request.url.queryParameter("ids"))
                    """[
                        {"id":17,"title":"After skipped entries"},
                        {"id":16,"title":"Blocked","policy":"BLOCK"},
                        {"id":14,"title":"Fourth"},
                        {"id":12,"title":"Second"},
                        {"id":99,"title":"Unrequested"}
                    ]"""
                }
                else -> error("Unexpected fixture route: ${request.url.encodedPath}")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("fixture").body(body.toResponseBody()).build()
        }.build()
        val http = SoundCloudHttp(client = client)
        val provider = SoundCloudMusicProvider(SoundCloudApi(SoundCloudClientIdStore(null, http), http))

        val result = provider.collection(SoundCloudKind.PLAYLIST + "123")

        assertTrue(result is ProviderResult.Success)
        val (title, tracks) = (result as ProviderResult.Success).value
        assertEquals("Fixture", title)
        assertEquals(listOf("11", "12", "13", "14", "17"), tracks.map { it.trackId })
        assertEquals(listOf("First", "Second", "Third", "Fourth", "After skipped entries"), tracks.map { it.title })
        assertEquals(listOf("12,14,15,16,17"), batchRequests.toList())
    }
}
