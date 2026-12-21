package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.data.music.provider.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SimpleMusicSearchSessionTest {
    private fun row(source: ProviderSource, id: Int) =
        ProviderTrack(id.toString(), "Song $id", listOf("Artist"), null, 123000, null, true, source = source)

    @Test fun typingNeverForwardsTextAndLocalResultsStayIndependent() = runBlocking {
        var calls = 0
        val local = listOf(SimpleRecording.Catalog(row(ProviderSource.SoundCloud,7), null))
        val t = SimpleSearchTarget(ProviderSource.SoundCloud, null, null, { true }) { _,_ ->
            calls++
            ProviderResult.Success(emptyList())
        }
        val s = SimpleSearchSession { 100L }
        s.edit("Art")
        yield()
        assertEquals(0,calls)
        assertEquals(listOf(local.first().id), filterSimpleMusic(local, s.query).map { it.id })
        s.edit("x")
        s.submit(this, listOf(t))
        yield()
        assertEquals(0,calls)
    }
    @Test fun explicitSubmitRunsOnlyShownTargetsInOrderWithBoundedResults() = runBlocking {
        val calls = mutableListOf<String>()
        val s = SimpleSearchSession { 100L }
        fun target(source: ProviderSource, uid: String?) = SimpleSearchTarget(source, uid, 7L.takeIf { uid != null }, { true }) { text,n ->
            calls += source.name + ":" + text + ":" + n
            yield()
            ProviderResult.Success((1..30).map { row(source,it) })
        }
        val shown = listOf(target(ProviderSource.Yandex,"owner"), target(ProviderSource.SoundCloud,null))
        s.edit("track")
        s.submit(this, shown)
        s.submit(this, shown)
        while(s.loading) yield()
        assertEquals(listOf("Yandex:track:12","SoundCloud:track:12"), calls)
        assertEquals(24,s.external.size)
        assertEquals(24,s.external.map { it.id }.distinct().size)
        assertEquals("owner",s.external.first().ownerUid)
        assertNull(s.external.last().ownerUid)
    }
    @Test fun accountLossAndChangedQueryDiscardLateData() = runBlocking {
        var available = true
        val s = SimpleSearchSession { 100L }
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val target = SimpleSearchTarget(ProviderSource.Yandex,"first",7,{ available }) { _,_ ->
            started.complete(Unit)
            withContext(NonCancellable) { release.await() }
            ProviderResult.Success(listOf(row(ProviderSource.Yandex,1)))
        }
        s.edit("first")
        s.submit(this, listOf(target))
        started.await()
        available = false
        s.edit("second")
        release.complete(Unit)
        yield()
        assertTrue(s.external.isEmpty())
        assertFalse(s.submitted)
    }
    @Test fun noSilentRetryWhileRateLimitedOrUnavailable() = runBlocking {
        val s = SimpleSearchSession { 100L }
        var calls = 0
        val t = SimpleSearchTarget(ProviderSource.SoundCloud,null,null,{ true }) { _,_ ->
            calls++
            ProviderResult.Failure(MusicProviderFailure.RateLimited, 120_000L)
        }
        for (text in listOf("first","second")) {
            s.edit(text)
            s.submit(this, listOf(t))
            while(s.loading) yield()
            assertTrue(s.incomplete)
        }
        assertEquals(1,calls)
    }
    @Test fun leavingSearchDropsQueryButCannotResetRetryAfter() = runBlocking {
        var clock = 5000L
        var calls = 0
        val budget = SimpleSearchBudget()
        val target = SimpleSearchTarget(ProviderSource.SoundCloud,null,null,{ true }) { _,_ ->
            calls++
            ProviderResult.Failure(MusicProviderFailure.RateLimited, 120_000L)
        }
        suspend fun visit(query: String) {
            val s = SimpleSearchSession(budget) { clock }
            assertEquals("",s.query)
            s.edit(query)
            s.submit(this@runBlocking,listOf(target))
            while(s.loading) yield()
            s.close()
        }
        visit("one")
        clock += 110_000L
        visit("another")
        assertEquals(1,calls)
        clock += 10_000L
        visit("after expiry")
        assertEquals(2,calls)
    }
}
