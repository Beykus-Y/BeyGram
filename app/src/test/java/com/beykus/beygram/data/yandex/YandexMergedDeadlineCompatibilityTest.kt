package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.lyrics.*
import com.beykus.beygram.data.music.provider.*
import com.beykus.beygram.domain.lyrics.*
import com.beykus.beygram.domain.music.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class YandexMergedDeadlineCompatibilityTest {
    @Test fun repositoryDeadlineClosesYandexHttpAndReportsFailure() = runBlocking {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val received = CountDownLatch(1)
        val closed = CountDownLatch(1)
        Thread {
            try { server.accept().use { socket ->
                socket.soTimeout = 4_000
                val reader = socket.getInputStream().bufferedReader()
                while (true) if (reader.readLine().isNullOrEmpty()) break
                received.countDown()
                if (reader.read() == -1) closed.countDown()
            } } catch (_: Exception) { }
        }.apply { isDaemon = true; start() }
        val http = YandexHttp()
        val api = object : YandexApi(http) {
            override fun lyricsWithReport(token: String, trackId: String): Pair<ProviderResult<ProviderLyrics>, String> {
                http.get("http://127.0.0.1:${server.localPort}/")
                return ProviderResult.Failure(MusicProviderFailure.NotFound) to "test"
            }
        }
        val storage = object : YandexSessionStorage {
            override fun load() = YandexSession("test", null, Long.MAX_VALUE, "test", "test", true)
            override fun save(session: YandexSession) = Unit
            override fun clear() = Unit
            override fun deviceId() = "test"
        }
        val provider = YandexMusicProvider(storage, http, api, YandexAuth(http), isConfigured = { true })
        val repo = LyricsRepository(listOf(YandexLyricsSource { provider }), totalTimeoutMs = 1_000)
        val track = TrackIdentity("ym:1", "acc", TrackAudioSource.YandexMusic, "1", "Song", "Artist", "", 0, null, privacy = TrackPrivacyFlags(false, false, true))
        try {
            val task = async { repo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList() }
            assertTrue(withContext(Dispatchers.IO) { received.await(5, TimeUnit.SECONDS) })
            val result = withTimeout(3_000) { task.await() }.last()
            assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed), result)
            assertTrue(withContext(Dispatchers.IO) { closed.await(3, TimeUnit.SECONDS) })
        } finally { server.close() }
    }
}
