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
}
