package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class YandexLyricsInFlightTest {
    private fun session(uid: String) = YandexSession("test", null, Long.MAX_VALUE, uid, "test", true)

    private class Storage(var session: YandexSession?) : YandexSessionStorage {
        override fun load() = session
        override fun save(session: YandexSession) { this.session = session }
        override fun clear() { session = null }
        override fun deviceId() = "test"
    }

    private fun newProvider(api: YandexApi, storage: Storage) =
        YandexMusicProvider(storage, YandexHttp(), api, YandexAuth(YandexHttp()), isConfigured = { true })

    private fun failureOf(result: ProviderResult<ProviderLyrics>): MusicProviderFailure =
        (result as ProviderResult.Failure).failure

    private class Gate {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val cancelled = AtomicBoolean(false)
    }

    /**
     * Returns a distinct result per call and holds it until the test releases the gate. A registered cancellation
     * callback is what an active transport does: it observes the lyrics token, not the caller's job.
     */
    private class GatedApi(
        http: YandexHttp,
        private val failures: List<MusicProviderFailure>,
    ) : YandexApi(http) {
        val calls = AtomicInteger()
        private val gates = mutableListOf<Gate>()

        fun gate(index: Int): Gate = synchronized(gates) {
            gates.getOrNull(index) ?: Gate().also { gates.add(it) }
        }

        override fun lyricsWithReport(token: String, trackId: String): Pair<ProviderResult<ProviderLyrics>, String> {
            val index = calls.getAndIncrement()
            val gate = gate(index)
            gate.entered.countDown()
            val registration = lyricsCancellation.get()?.register {
                gate.cancelled.set(true)
                gate.release.countDown()
            }
            try {
                check(gate.release.await(5, TimeUnit.SECONDS)) { "test gate timed out" }
            } finally {
                registration?.close()
            }
            val failure = failures.getOrElse(index) { MusicProviderFailure.NotFound }
            return ProviderResult.Failure(failure) to "test"
        }
    }

    @Test
    fun identicalConcurrentMissesShareOneRequest() = runBlocking {
        val api = GatedApi(YandexHttp(), listOf(MusicProviderFailure.NotFound))
        val provider = newProvider(api, Storage(session("test")))
        val first = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(0).entered.await(5, TimeUnit.SECONDS))
        // Undispatched runs the second lookup to its await, so it is guaranteed to have joined the old request.
        val second = async(start = CoroutineStart.UNDISPATCHED) { provider.lyrics("track") }

        api.gate(0).release.countDown()
        val firstResult = withTimeout(5_000) { first.await() }
        val secondResult = withTimeout(5_000) { second.await() }

        assertEquals(1, api.calls.get())
        assertEquals(MusicProviderFailure.NotFound, failureOf(firstResult))
        assertEquals(MusicProviderFailure.NotFound, failureOf(secondResult))
        assertEquals(0, provider.lyricsInFlightCount())
    }

    @Test
    fun cancellingOnePeerKeepsSharedRequestAndTransportAlive() = runBlocking {
        val api = GatedApi(YandexHttp(), listOf(MusicProviderFailure.NotFound))
        val provider = newProvider(api, Storage(session("test")))
        val first = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(0).entered.await(5, TimeUnit.SECONDS))
        val second = async(start = CoroutineStart.UNDISPATCHED) { provider.lyrics("track") }

        first.cancelAndJoin()
        assertFalse("the remaining subscriber keeps the request alive", api.gate(0).cancelled.get())
        assertEquals(1, api.calls.get())

        api.gate(0).release.countDown()
        val result = withTimeout(5_000) { second.await() }
        assertEquals(MusicProviderFailure.NotFound, failureOf(result))
        assertEquals(1, api.calls.get())
        assertEquals(0, provider.lyricsInFlightCount())
    }

    @Test
    fun cancellingLastPeerCancelsTransportAndAllowsFreshRequest() = runBlocking {
        val api = GatedApi(
            YandexHttp(),
            listOf(MusicProviderFailure.NotFound, MusicProviderFailure.ServiceChanged),
        )
        val provider = newProvider(api, Storage(session("test")))
        val only = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(0).entered.await(5, TimeUnit.SECONDS))

        only.cancelAndJoin()
        assertTrue("the last subscriber cancels the active transport", api.gate(0).cancelled.get())
        assertEquals(0, provider.lyricsInFlightCount())

        val fresh = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(1).entered.await(5, TimeUnit.SECONDS))
        api.gate(1).release.countDown()
        val result = withTimeout(5_000) { fresh.await() }

        assertEquals(MusicProviderFailure.ServiceChanged, failureOf(result))
        assertEquals(2, api.calls.get())
        assertEquals(0, provider.lyricsInFlightCount())
    }

    @Test
    fun invalidationStartsFreshRequestAndLateOldResultCannotPoisonCache() = runBlocking {
        val api = GatedApi(
            YandexHttp(),
            listOf(MusicProviderFailure.NotFound, MusicProviderFailure.ServiceChanged),
        )
        val provider = newProvider(api, Storage(session("test")))
        val old = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(0).entered.await(5, TimeUnit.SECONDS))

        provider.invalidateLyrics("track")
        val fresh = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(1).entered.await(5, TimeUnit.SECONDS))

        // The fresh result is cached first; the old request finishes afterwards and must not overwrite it.
        api.gate(1).release.countDown()
        val freshResult = withTimeout(5_000) { fresh.await() }
        api.gate(0).release.countDown()
        val oldResult = withTimeout(5_000) { old.await() }

        assertEquals(MusicProviderFailure.ServiceChanged, failureOf(freshResult))
        assertEquals(MusicProviderFailure.NotFound, failureOf(oldResult))
        assertEquals(MusicProviderFailure.ServiceChanged, failureOf(provider.lyrics("track")))
        assertEquals(2, api.calls.get())
        assertEquals(0, provider.lyricsInFlightCount())
    }

    @Test
    fun accountReplacementDoesNotJoinOldRequestAndLateOldResultCannotPoisonCache() = runBlocking {
        val storage = Storage(session("account-1"))
        val api = GatedApi(
            YandexHttp(),
            listOf(MusicProviderFailure.NotFound, MusicProviderFailure.ServiceChanged),
        )
        val provider = newProvider(api, storage)
        val old = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(0).entered.await(5, TimeUnit.SECONDS))

        withTimeout(5_000) { provider.signOut() }
        storage.session = session("account-2")
        val fresh = async(Dispatchers.IO) { provider.lyrics("track") }
        assertTrue(api.gate(1).entered.await(5, TimeUnit.SECONDS))

        api.gate(1).release.countDown()
        val freshResult = withTimeout(5_000) { fresh.await() }
        api.gate(0).release.countDown()
        val oldResult = withTimeout(5_000) { old.await() }

        assertEquals(MusicProviderFailure.ServiceChanged, failureOf(freshResult))
        assertEquals(MusicProviderFailure.NotSignedIn, failureOf(oldResult))
        assertEquals(MusicProviderFailure.ServiceChanged, failureOf(provider.lyrics("track")))
        assertEquals(2, api.calls.get())
        assertEquals(0, provider.lyricsInFlightCount())
    }
}
