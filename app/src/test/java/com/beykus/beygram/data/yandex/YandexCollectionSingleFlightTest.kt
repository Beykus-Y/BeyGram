package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class YandexCollectionSingleFlightTest {
    private val coalescingEnabled = System.getenv("YANDEX_SINGLEFLIGHT") != "false"
    private class Storage : YandexSessionStorage {
        @Volatile var session = YandexSession("synthetic-token", null, Long.MAX_VALUE, "synthetic-account", "Synthetic", true)
        override fun load() = session
        override fun save(session: YandexSession) = Unit
        override fun clear() = Unit
        override fun deviceId() = "synthetic-device"
    }

    private class Transport(private val target: Int, @Volatile var responseCode: Int = 200) : YandexHttp() {
        val calls = AtomicInteger()
        val urls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val firstEntered = CountDownLatch(1)
        val allEntered = CountDownLatch(target)
        val release = CountDownLatch(1)
        override fun get(url: String, token: String?, paced: Boolean): YandexResponse {
            urls.add(url)
            calls.incrementAndGet()
            firstEntered.countDown()
            allEntered.countDown()
            check(release.await(10, TimeUnit.SECONDS)) { "probe response not released" }
            return if (responseCode in 200..299) {
                YandexResponse(responseCode, "{\"result\":{\"title\":\"Synthetic\",\"items\":[]}}", null)
            } else {
                YandexResponse(responseCode, "{}", if (responseCode == 429) 2_000 else null)
            }
        }
    }

    @Test fun measureColdSamePageFanIn() = runBlocking {
        for (size in listOf(1, 5, 20)) repeat(5) {
            val transport = Transport(if (coalescingEnabled) 1 else size)
            val api = YandexApi(transport)
            val provider = YandexMusicProvider(Storage(), transport, api, YandexAuth(transport), isConfigured = { true })
            val callersStarted = CountDownLatch(size)
            val calls = (0 until size).map {
                async(Dispatchers.IO) {
                    callersStarted.countDown()
                    provider.collectionEntities("/landing/block/synthetic/entities", 0, 20)
                }
            }
            assertTrue("not all callers started", callersStarted.await(5, TimeUnit.SECONDS))
            assertTrue("only ${transport.calls.get()} of $size callers reached fake transport", transport.allEntered.await(5, TimeUnit.SECONDS))
            delay(100)
            transport.release.countDown()
            val results = calls.awaitAll()
            assertTrue(results.all { it is ProviderResult.Success })
            assertEquals(if (coalescingEnabled) 1 else size, transport.calls.get())
            val cached = provider.collectionEntities("/landing/block/synthetic/entities", 0, 20)
            assertTrue(cached is ProviderResult.Success)
            assertEquals(if (coalescingEnabled) 1 else size, transport.calls.get())
            println("CATALOG_SINGLEFLIGHT size=$size coldTransportCalls=${transport.calls.get()} errors=0 canceled=0 cacheHit=true")
        }
    }

    @Test fun measureErrorRetryAndCallerCancellation() = runBlocking {
        val expectedDuplicateCalls = if (coalescingEnabled) 1 else 5
        val errorTransport = Transport(expectedDuplicateCalls, responseCode = 500)
        val errorProvider = YandexMusicProvider(Storage(), errorTransport, YandexApi(errorTransport), YandexAuth(errorTransport), isConfigured = { true })
        val errorCallersStarted = CountDownLatch(5)
        val failedCalls = (0 until 5).map { async(Dispatchers.IO) {
            errorCallersStarted.countDown()
            errorProvider.collectionEntities("/landing/block/error/entities", 0, 20)
        } }
        assertTrue(errorCallersStarted.await(5, TimeUnit.SECONDS))
        assertTrue(errorTransport.allEntered.await(5, TimeUnit.SECONDS))
        delay(100)
        errorTransport.release.countDown()
        val failures = failedCalls.awaitAll().count { it is ProviderResult.Failure }
        val errorCalls = errorTransport.calls.get()
        assertEquals(expectedDuplicateCalls, errorCalls)
        errorTransport.responseCode = 200
        val retry = errorProvider.collectionEntities("/landing/block/error/entities", 0, 20)
        assertTrue(retry is ProviderResult.Success)
        assertEquals(expectedDuplicateCalls + 1, errorTransport.calls.get())
        println("CATALOG_SINGLEFLIGHT error=500 retryAfterMs=none callers=5 transportCalls=$errorCalls failures=$failures retryCalls=${errorTransport.calls.get()} retrySuccess=${retry is ProviderResult.Success}")

        val rateTransport = Transport(expectedDuplicateCalls, responseCode = 429)
        val rateProvider = YandexMusicProvider(Storage(), rateTransport, YandexApi(rateTransport), YandexAuth(rateTransport), isConfigured = { true })
        val rateCallersStarted = CountDownLatch(5)
        val rateCalls = (0 until 5).map { async(Dispatchers.IO) {
            rateCallersStarted.countDown()
            rateProvider.collectionEntities("/landing/block/rate/entities", 0, 20)
        } }
        assertTrue(rateCallersStarted.await(5, TimeUnit.SECONDS))
        assertTrue(rateTransport.allEntered.await(5, TimeUnit.SECONDS))
        delay(100)
        rateTransport.release.countDown()
        val rateResults = rateCalls.awaitAll()
        val retryAfterResult = (rateResults.first() as ProviderResult.Failure).failure
        assertEquals(com.beykus.beygram.data.music.provider.MusicProviderFailure.RateLimited, retryAfterResult)
        assertEquals(5, rateResults.count { (it as? ProviderResult.Failure)?.failure == com.beykus.beygram.data.music.provider.MusicProviderFailure.RateLimited })
        assertEquals(expectedDuplicateCalls, rateTransport.calls.get())
        rateTransport.responseCode = 200
        val rateRetry = rateProvider.collectionEntities("/landing/block/rate/entities", 0, 20)
        assertTrue(rateRetry is ProviderResult.Success)
        assertEquals(expectedDuplicateCalls + 1, rateTransport.calls.get())
        println("CATALOG_SINGLEFLIGHT error=429 retryAfterMs=2000 callers=5 transportCalls=${rateTransport.calls.get() - 1} failures=${rateResults.count { it is ProviderResult.Failure }} rateLimited=${rateResults.count { (it as? ProviderResult.Failure)?.failure == com.beykus.beygram.data.music.provider.MusicProviderFailure.RateLimited }} retryCalls=${rateTransport.calls.get()} retrySuccess=${rateRetry is ProviderResult.Success}")

        val cancelTransport = Transport(expectedDuplicateCalls)
        val cancelProvider = YandexMusicProvider(Storage(), cancelTransport, YandexApi(cancelTransport), YandexAuth(cancelTransport), isConfigured = { true })
        val cancelCallersStarted = CountDownLatch(5)
        val cancelCalls = (0 until 5).map { async(Dispatchers.IO) {
            cancelCallersStarted.countDown()
            cancelProvider.collectionEntities("/landing/block/cancel/entities", 0, 20)
        } }
        assertTrue(cancelCallersStarted.await(5, TimeUnit.SECONDS))
        assertTrue(cancelTransport.allEntered.await(5, TimeUnit.SECONDS))
        delay(100)
        cancelCalls.first().cancel()
        delay(100)
        cancelTransport.release.countDown()
        val uncancelled = cancelCalls.drop(1).awaitAll()
        assertTrue(cancelCalls.first().isCancelled)
        assertTrue(uncancelled.all { it is ProviderResult.Success })
        assertEquals(expectedDuplicateCalls, cancelTransport.calls.get())
        println("CATALOG_SINGLEFLIGHT cancel=1 callers=5 transportCalls=${cancelTransport.calls.get()} remainingSuccess=4")
    }

    @Test fun differentPagesAndAccountGenerationsDoNotShareRequests() = runBlocking {
        val transport = Transport(2)
        val storage = Storage()
        val provider = YandexMusicProvider(storage, transport, YandexApi(transport), YandexAuth(transport), isConfigured = { true })
        val pageRequests = listOf(
            async(Dispatchers.IO) { provider.collectionEntities("/landing/block/multi/entities", 0, 20) },
            async(Dispatchers.IO) { provider.collectionEntities("/landing/block/multi/entities", 1, 20) },
        )
        assertTrue(transport.allEntered.await(5, TimeUnit.SECONDS))
        assertEquals(2, transport.urls.distinct().size)
        transport.release.countDown()
        assertTrue(pageRequests.awaitAll().all { it is ProviderResult.Success })
        assertEquals(2, transport.calls.get())

        val accountTransport = Transport(2)
        val accountStorage = Storage()
        val accountProvider = YandexMusicProvider(accountStorage, accountTransport, YandexApi(accountTransport), YandexAuth(accountTransport), isConfigured = { true })
        val oldAccount = async(Dispatchers.IO) { accountProvider.collectionEntities("/landing/block/account/entities", 0, 20) }
        assertTrue(accountTransport.firstEntered.await(5, TimeUnit.SECONDS))
        accountProvider.signOut()
        accountStorage.session = YandexSession("token-b", null, Long.MAX_VALUE, "account-b", "Synthetic B", true)
        val newAccount = async(Dispatchers.IO) { accountProvider.collectionEntities("/landing/block/account/entities", 0, 20) }
        // The old response is still held by the fake transport, so both generations must issue their own request.
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (accountTransport.calls.get() < 2 && System.nanoTime() < deadline) delay(10)
        assertEquals(2, accountTransport.calls.get())
        accountTransport.release.countDown()
        assertEquals(
            com.beykus.beygram.data.music.provider.MusicProviderFailure.NotSignedIn,
            (oldAccount.await() as ProviderResult.Failure).failure,
        )
        assertTrue(newAccount.await() is ProviderResult.Success)
        println("CATALOG_SINGLEFLIGHT separatePages=2 accountGenerations=2 transportCalls=${accountTransport.calls.get()} staleAccountDiscarded=true")
    }
}
