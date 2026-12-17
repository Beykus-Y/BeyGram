package com.beykus.beygram.playback

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.soundcloud.ScTranscoding
import com.beykus.beygram.data.soundcloud.isSoundCloudMediaHost
import com.beykus.beygram.data.soundcloud.rankedSoundCloudTranscodings
import com.beykus.beygram.data.soundcloud.soundCloudHttpFailure
import com.beykus.beygram.diagnostics.SoundCloudTraceBuffer
import com.beykus.beygram.diagnostics.SoundCloudTraceBuffer.Phase
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCloudStreamingPolicyTest {
    private val stream = ProviderResult.Success(
        ProviderAudio("https://example.sndcdn.com/manifest", "aac", 96, ProviderAudioTransport.Hls),
    )

    @Test fun retriesOneTemporaryFailureAndDoesNotRequireAUrlSuffix() = runTest {
        var calls = 0
        val result = resolveSoundCloudWithRetry("fixture", null, resolve = { _, _ ->
            if (++calls == 1) ProviderResult.Failure(MusicProviderFailure.Network) else stream
        })
        assertEquals(2, calls)
        assertEquals(stream, result)
    }

    @Test fun rateLimitDoesNotRetryAutomaticallyOrPoisonTheNextPlay() = runTest {
        var calls = 0
        val resolve: ResolveSoundCloudAudio = { _, _ ->
            if (++calls == 1) ProviderResult.Failure(MusicProviderFailure.RateLimited) else stream
        }
        val result = resolveSoundCloudWithRetry("fixture", null, resolve)
        assertEquals(1, calls)
        assertEquals(ProviderResult.Failure(MusicProviderFailure.RateLimited), result)
        assertEquals(stream, resolveSoundCloudWithRetry("fixture", null, resolve))
        assertEquals(2, calls)
    }

    @Test fun permanentMissingIsNotRetriedAndAnUnresponsiveResolveStops() = runTest {
        var calls = 0
        val missing = resolveSoundCloudWithRetry("fixture", null, resolve = { _, _ ->
            calls++
            ProviderResult.Failure(MusicProviderFailure.NotFound)
        })
        assertEquals(1, calls)
        assertEquals(ProviderResult.Failure(MusicProviderFailure.NotFound), missing)
        val timeout = resolveSoundCloudWithRetry("fixture", null, { _, _ -> awaitCancellation() }, deadlineMs = 30)
        assertEquals(ProviderResult.Failure(MusicProviderFailure.Network), timeout)
    }

    @Test fun networkAndHttpFailuresHaveDistinctMeanings() {
        assertEquals(MusicProviderFailure.Network, soundCloudHttpFailure(null))
        assertEquals(MusicProviderFailure.Network, soundCloudHttpFailure(408))
        assertEquals(MusicProviderFailure.Unavailable, soundCloudHttpFailure(401))
        assertEquals(MusicProviderFailure.Unavailable, soundCloudHttpFailure(503))
        assertEquals(MusicProviderFailure.RateLimited, soundCloudHttpFailure(429))
        assertEquals(MusicProviderFailure.NotFound, soundCloudHttpFailure(404))
    }

    @Test fun selectionPrefersNativeHlsWithoutReenablingPreviewOrChangingDnsTrust() {
        val native = ScTranscoding("https://api-v2.soundcloud.com/a", "aac_96k", "hls", false, 96, "audio/mp4")
        val preview = native.copy(url = "https://api-v2.soundcloud.com/preview/b", snipped = true)
        val progressive = native.copy(protocol = "progressive")
        assertEquals(listOf(native, progressive), rankedSoundCloudTranscodings(listOf(preview, progressive, native)))
        assertTrue(isSoundCloudMediaHost("cf-media.sndcdn.com"))
        assertFalse(isSoundCloudMediaHost("soundsndcdn.com"))
        assertFalse(isSoundCloudMediaHost("sndcdn.com.example.test"))
    }

    @Test fun diagnosticBufferStartsOffAndClearsOldAttemptsWhenTurnedOff() {
        var now = 100L
        val trace = SoundCloudTraceBuffer { now }
        assertEquals(null, trace.newAttempt(manual = true))
        trace.setEnabled(true)
        val first = requireNotNull(trace.newAttempt(manual = true))
        now = 140
        first.step(Phase.Ready)
        first.step(Phase.Ready)
        first.playingAt(40)
        first.playingAt(100)
        assertEquals(listOf("#1  +0 ms  Play", "#1  +40 ms  Ready", "#1  +40 ms  PositionAdvancing"),
            trace.entries.value.map { it.line() })
        trace.setEnabled(false)
        first.step(Phase.FirstData)
        assertTrue(trace.entries.value.isEmpty())
        trace.setEnabled(true)
        repeat(80) { trace.newAttempt(manual = true) }
        assertEquals(64, trace.entries.value.size)
        assertEquals(80, trace.entries.value.last().attempt)
        trace.clear()
        assertTrue(trace.entries.value.isEmpty())
        assertTrue(trace.enabled.value)
    }
}
