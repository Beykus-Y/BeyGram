package com.beykus.beygram.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicVoiceCommandsTest {
    @Test
    fun onlyWholeLocalizedExplicitPhrasesAreCommands() {
        assertEquals(MusicVoiceCommand.Play, parseMusicVoiceCommand("ru", " ПРОДОЛЖИ   МУЗЫКУ! "))
        assertEquals(MusicVoiceCommand.Pause, parseMusicVoiceCommand("ru", "стоп."))
        assertEquals(MusicVoiceCommand.Next, parseMusicVoiceCommand("ru", "следующий трек"))
        assertEquals(MusicVoiceCommand.Previous, parseMusicVoiceCommand("en", "previous track"))
        assertNull(parseMusicVoiceCommand("ru", "не ставь на паузу"))
        assertNull(parseMusicVoiceCommand("ru", "в песне звучит стоп"))
        assertNull(parseMusicVoiceCommand("ru", "стоп потом дальше"))
        assertNull(parseMusicVoiceCommand("en", "do not stop"))
        assertNull(parseMusicVoiceCommand("de", "stop"))
        assertNull(parseMusicVoiceCommand("ru", ""))
    }

    @Test
    fun aFinalCannotBeRetriedOrAppliedAfterCancellationOrContextChange() {
        val once = MusicVoiceCommandTicket()
        assertEquals(MusicVoiceCommand.Next, once.acceptFinal("en", "next track", current = true))
        assertNull(once.acceptFinal("en", "next track", current = true))
        val cancelled = MusicVoiceCommandTicket()
        cancelled.cancel()
        assertNull(cancelled.acceptFinal("en", "stop", current = true))
        val stale = MusicVoiceCommandTicket()
        assertNull(stale.acceptFinal("en", "stop", current = false))
        assertNull(stale.acceptFinal("en", "stop", current = true))
        val unknown = MusicVoiceCommandTicket()
        assertNull(unknown.acceptFinal("en", "not a command", current = true))
        assertNull(unknown.acceptFinal("en", "stop", current = true))
    }
}
