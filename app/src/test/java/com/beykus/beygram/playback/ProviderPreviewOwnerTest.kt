package com.beykus.beygram.playback

import com.beykus.beygram.domain.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderPreviewOwnerTest {
    @Test
    fun manualNextToAPausedRowRejectsLateLoadPreparedAndCompletion() {
        val callbacks = FakeCallbacks()
        // The user presses Next before the Media3 item transition is published.
        callbacks.snapshot = snapshot("A", skips = 11L)
        callbacks.deliverPendingCallbacks()
        // The new item is paused, which alone was indistinguishable from the preview's own pause.
        callbacks.snapshot = snapshot("B", index = 1, skips = 11L)
        callbacks.deliverPendingCallbacks()
        assertEquals(emptyList<String>(), callbacks.actions)

        val changedOccurrence = FakeCallbacks()
        changedOccurrence.snapshot = snapshot("B", index = 1)
        changedOccurrence.deliverPendingCallbacks()
        assertEquals(emptyList<String>(), changedOccurrence.actions)
    }

    @Test
    fun appAccountOrProviderGenerationChangeRejectsCallbacksAndResume() {
        val appSwitch = FakeCallbacks()
        appSwitch.snapshot = snapshot("A", appAccount = "another")
        appSwitch.deliverPendingCallbacks()
        assertEquals(emptyList<String>(), appSwitch.actions)

        val providerSwitch = FakeCallbacks()
        providerSwitch.generation = 8L
        providerSwitch.deliverPendingCallbacks()
        assertEquals(emptyList<String>(), providerSwitch.actions)
    }

    @Test
    fun normalPauseAndCloseStillPermitResumeInTheSameSession() {
        val callbacks = FakeCallbacks()
        callbacks.snapshot = snapshot("A", playing = false)
        callbacks.deliverPendingCallbacks()
        assertEquals(listOf("load", "start", "resume"), callbacks.actions)
    }

    private class FakeCallbacks {
        var snapshot = snapshot("A", playing = true)
        var generation: Long? = 7L
        val actions = mutableListOf<String>()
        private val request = ProviderPreviewOwner(snapshot, checkNotNull(generation))

        fun deliverPendingCallbacks() {
            listOf("load", "start", "resume").forEach { action ->
                if (request.matches(snapshot, generation)) actions += action
            }
        }
    }

    private companion object {
        fun snapshot(
            id: String,
            appAccount: String = "current",
            index: Int = 0,
            skips: Long = 10L,
            playing: Boolean = false,
        ) = PreviewPlaybackOwner.from(
            PlaybackState(
                item = PlaybackItem(
                    key = "ym:$id", kind = MediaKind.Audio, path = "", title = id, durationSeconds = 120,
                    accountId = "current", occurrenceId = "$id:$index",
                ),
                playing = playing,
                intentPlaying = playing,
                queueIndex = index,
            ),
            appAccountId = appAccount,
            manualSkips = skips,
        )
    }
}
