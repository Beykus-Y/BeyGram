package com.beykus.beygram.data.music

import com.beykus.beygram.domain.model.AuthState
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicHistoryStartupTest {
    @Test fun coldStartAndUnresolvedSecondaryDoNotCreateARecorder() {
        val startup = MusicHistoryStartup()
        var starts = 0
        val recorder = Job()
        val start = { starts++; recorder }
        try {
            startup.startWhenReady(AuthState.Idle, hasRepository = false, start = start)
            startup.startWhenReady(AuthState.WaitingForPhone, hasRepository = true, start = start)
            startup.startWhenReady(AuthState.Ready, hasRepository = false, start = start)
            assertEquals(0, starts)

            startup.startWhenReady(AuthState.Ready, hasRepository = true, start = start)
            startup.startWhenReady(AuthState.Loading, hasRepository = true, start = start)
            startup.startWhenReady(AuthState.Ready, hasRepository = true, start = start)
            assertEquals(1, starts)
            assertTrue(recorder.isActive)
        } finally {
            recorder.cancel()
        }
    }
}
