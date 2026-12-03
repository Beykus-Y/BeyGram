package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.lyrics.LyricsRepository
import com.beykus.beygram.data.lyrics.LyricsSourceSettings
import com.beykus.beygram.data.lyrics.YandexLyricsSource
import com.beykus.beygram.data.music.provider.*
import com.beykus.beygram.domain.music.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class YandexLyricsTransportCancellationTest {
    private fun track() = TrackIdentity("ym:1", "acc", TrackAudioSource.YandexMusic, "1", "Song", "Artist", "", 0, null, privacy = TrackPrivacyFlags(false, false, true))

    @Test fun switchingTrackCancelsActiveHttpThroughRepository() = runBlocking {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val received = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val requests = AtomicInteger()
        val serverThread = Thread {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 4_000
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) if (reader.readLine().isNullOrEmpty()) break
                    requests.incrementAndGet(); received.countDown()
                    if (reader.read() == -1) closed.countDown()
                }
            } catch (_: Exception) { }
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
        val repo = LyricsRepository(listOf(YandexLyricsSource { provider }))
        try {
            val job = launch { repo.observeLyrics(track(), LyricsSourceSettings(externalLookupEnabled = true)).toList() }
            assertTrue(withContext(Dispatchers.IO) { received.await(5, TimeUnit.SECONDS) })
            job.cancel()
            withTimeout(2_000) { job.join() }
            assertTrue(withContext(Dispatchers.IO) { closed.await(3, TimeUnit.SECONDS) })
            assertEquals(1, requests.get())
        } finally { server.close() }
    }

    @Test fun timeoutCancelsActiveHttpInsteadOfReturningNoText() = runBlocking {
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
        try {
            val task = async(Dispatchers.IO) { withTimeout(800) { cancellableYandexLyrics { withContext(Dispatchers.IO) { http.get("http://127.0.0.1:${server.localPort}/") } } } }
            assertTrue(withContext(Dispatchers.IO) { received.await(5, TimeUnit.SECONDS) })
            try { task.await(); fail("deadline must cancel") } catch (_: TimeoutCancellationException) { }
            assertTrue(withContext(Dispatchers.IO) { closed.await(3, TimeUnit.SECONDS) })
        } finally { server.close() }
    }
    @Test fun cancelledLyricsWaitingForSharedQueueDoesNotStartRequest() = runBlocking {
        val gate = java.util.concurrent.locks.ReentrantLock()
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val attempted = CountDownLatch(1)
        val entered = AtomicInteger()
        val holder = Thread {
            gate.lock()
            try { holding.countDown(); release.await(4, TimeUnit.SECONDS) } finally { gate.unlock() }
        }.apply { isDaemon = true; start() }
        try {
            assertTrue(withContext(Dispatchers.IO) { holding.await(3, TimeUnit.SECONDS) })
            val waiting = launch(Dispatchers.IO) { cancellableYandexLyrics {
                attempted.countDown()
                gate.withLyricsCancellation { entered.incrementAndGet() }
            } }
            assertTrue(withContext(Dispatchers.IO) { attempted.await(3, TimeUnit.SECONDS) })
            waiting.cancel()
            withTimeout(2_000) { waiting.join() }
            assertEquals(0, entered.get())
            release.countDown()
            withContext(Dispatchers.IO) { gate.withLyricsCancellation { entered.incrementAndGet() } }
            assertEquals(1, entered.get())
        } finally { release.countDown() }
    }

    @Test fun cancelledLyricsDoesNotEnterBusyYandexQueueAndOtherRequestContinues() = runBlocking {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val requests = AtomicInteger()
        val queueHeld = CountDownLatch(1)
        val releaseQueue = CountDownLatch(1)
        val attempted = CountDownLatch(1)
        val clock = java.util.concurrent.atomic.AtomicLong(1_000)
        val serverThread = Thread {
            try {
                repeat(2) {
                    server.accept().use { socket ->
                        socket.soTimeout = 4_000
                        val reader = socket.getInputStream().bufferedReader()
                        while (true) if (reader.readLine().isNullOrEmpty()) break
                        requests.incrementAndGet()
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            } catch (_: Exception) { }
        }.apply { isDaemon = true; start() }
        val http = YandexHttp(now = { clock.get() }, pause = { ms ->
            queueHeld.countDown()
            check(releaseQueue.await(4, TimeUnit.SECONDS))
            clock.addAndGet(ms)
        })
        val url = "http://127.0.0.1:${server.localPort}/"
        try {
            withContext(Dispatchers.IO) { http.get(url) }
            val other = async(Dispatchers.IO) { http.get(url) }
            assertTrue(withContext(Dispatchers.IO) { queueHeld.await(3, TimeUnit.SECONDS) })
            val waiting = launch(Dispatchers.IO) { cancellableYandexLyrics {
                attempted.countDown()
                withContext(Dispatchers.IO) { http.get(url) }
            } }
            assertTrue(withContext(Dispatchers.IO) { attempted.await(3, TimeUnit.SECONDS) })
            waiting.cancel()
            withTimeout(2_000) { waiting.join() }
            assertEquals(1, requests.get())
            releaseQueue.countDown()
            assertEquals(200, withTimeout(3_000) { other.await() }.code)
            assertEquals(2, requests.get())
        } finally { releaseQueue.countDown(); server.close() }
    }

    @Test fun cancelled429StillDelaysTheNextOrdinaryRequest() = runBlocking {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val headersSent = CountDownLatch(1)
        val clock = java.util.concurrent.atomic.AtomicLong(1_000)
        val waited = java.util.concurrent.atomic.AtomicLong()
        Thread {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) if (reader.readLine().isNullOrEmpty()) break
                    socket.getOutputStream().write("HTTP/1.1 429 Too Many Requests\r\nRetry-After: 2\r\nContent-Length: 100\r\nConnection: close\r\n\r\n".toByteArray())
                    socket.getOutputStream().flush()
                    headersSent.countDown()
                    reader.read()
                }
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) if (reader.readLine().isNullOrEmpty()) break
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            } catch (_: Exception) { }
        }.apply { isDaemon = true; start() }
        val http = YandexHttp(now = { clock.get() }, pause = { ms -> waited.addAndGet(ms); clock.addAndGet(ms) })
        val url = "http://127.0.0.1:${server.localPort}/"
        try {
            val job = launch(Dispatchers.IO) { cancellableYandexLyrics { withContext(Dispatchers.IO) { http.get(url) } } }
            assertTrue(withContext(Dispatchers.IO) { headersSent.await(3, TimeUnit.SECONDS) })
            delay(200)
            job.cancel()
            withTimeout(2_000) { job.join() }
            assertEquals(200, withTimeout(3_000) { withContext(Dispatchers.IO) { http.get(url) } }.code)
            assertTrue("Retry-After should still apply", waited.get() >= 2_000)
        } finally { server.close() }
    }

}
