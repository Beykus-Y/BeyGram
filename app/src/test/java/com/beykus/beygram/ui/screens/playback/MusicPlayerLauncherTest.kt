package com.beykus.beygram.ui.screens.playback

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicPlayerLauncherTest {
    @Test
    fun explicitLyricsReopenRequestKeepsTheLyricsPanel() = runBlocking {
        val request = async(start = CoroutineStart.UNDISPATCHED) {
            MusicPlayerLauncher.openRequests.first()
        }

        MusicPlayerLauncher.open(PlayerPanel.Lyrics)

        assertEquals(PlayerPanel.Lyrics, request.await())
    }

    @Test
    fun ordinaryOpenStillRequestsTheMainPlayerPanel() = runBlocking {
        val request = async(start = CoroutineStart.UNDISPATCHED) {
            MusicPlayerLauncher.openRequests.first()
        }

        MusicPlayerLauncher.open()

        assertEquals(PlayerPanel.Player, request.await())
    }

    @Test
    fun launcherRequestsChangeInitialPanelOnlyForANewCollapsedOverlay() {
        assertEquals(
            PlayerPanel.Lyrics,
            initialPanelForOpenRequest(
                currentInitialPanel = PlayerPanel.Player,
                requestedPanel = PlayerPanel.Lyrics,
                phase = PlayerExpansionPhase.Collapsed
            )
        )
        // A repeated ordinary open is a controller no-op while the visible Lyrics panel is mounted.
        assertEquals(
            PlayerPanel.Lyrics,
            initialPanelForOpenRequest(
                currentInitialPanel = PlayerPanel.Lyrics,
                requestedPanel = PlayerPanel.Player,
                phase = PlayerExpansionPhase.Expanded
            )
        )
        // Opening during reverse collapse must keep the mounted panel and only reverse the animation.
        assertEquals(
            PlayerPanel.Lyrics,
            initialPanelForOpenRequest(
                currentInitialPanel = PlayerPanel.Lyrics,
                requestedPanel = PlayerPanel.Player,
                phase = PlayerExpansionPhase.Collapsing
            )
        )
        // A normal open after the previous overlay fully closed still starts on Player.
        assertEquals(
            PlayerPanel.Player,
            initialPanelForOpenRequest(
                currentInitialPanel = PlayerPanel.Lyrics,
                requestedPanel = PlayerPanel.Player,
                phase = PlayerExpansionPhase.Collapsed
            )
        )
    }
}
