package com.beykus.beygram.playback

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderTrack
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ProviderPreviewBarActionTest {
    private val track = ProviderTrack("track", "Track", listOf("Artist"), null, 180_000L, null, true)
    private val token = PreviewRequestToken()

    @Test fun anOldStripCannotStopOrOpenAReplacementEvenForTheSameTrack() {
        val replacement = ProviderPreviewState.Playing(track, 20_000L, PreviewRequestToken())
        assertNull(replacement.trackForBarAction(token, requiresPlaying = false))
        assertNull(replacement.trackForBarAction(token, requiresPlaying = true))
    }

    @Test fun completedAndFailedPreviewsRejectOldActions() {
        val states = listOf(ProviderPreviewState.Idle, ProviderPreviewState.Failed(track, MusicProviderFailure.Unavailable))
        for (state in states) {
            assertNull(state.trackForBarAction(token, requiresPlaying = false))
            assertNull(state.trackForBarAction(token, requiresPlaying = true))
        }
    }

    @Test fun stopStaysValidThroughPreparationButFullRequiresPlaying() {
        val loading = ProviderPreviewState.Loading(track, token)
        val playing = ProviderPreviewState.Playing(track, 20_000L, token)

        assertSame(track, loading.trackForBarAction(token, requiresPlaying = false))
        assertNull(loading.trackForBarAction(token, requiresPlaying = true))
        assertSame(track, playing.trackForBarAction(token, requiresPlaying = false))
        assertSame(track, playing.trackForBarAction(token, requiresPlaying = true))
    }
}
