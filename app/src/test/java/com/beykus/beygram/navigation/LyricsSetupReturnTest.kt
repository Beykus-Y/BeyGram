package com.beykus.beygram.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSetupReturnTest {
    @Test
    fun speechSetupOpenedFromLyricsReturnsToSameHostAndReopensItsPlayer() {
        val destination = lyricsSetupReturnDestination(
            openedFromPlayer = true,
            returnRouteName = "Chats",
            settingsRouteName = "Settings",
            speechSettingsRouteName = "SpeechSettings",
        )

        assertEquals("Chats", destination.routeName)
        assertTrue(destination.reopenPlayer)
    }

    @Test
    fun directSettingsEntryReturnsToSettingsWithoutOpeningPlayer() {
        val destination = lyricsSetupReturnDestination(
            openedFromPlayer = false,
            returnRouteName = "Chats",
            settingsRouteName = "Settings",
            speechSettingsRouteName = "SpeechSettings",
        )

        assertEquals("Settings", destination.routeName)
        assertFalse(destination.reopenPlayer)
    }

    @Test
    fun invalidSavedRouteFailsBackToSettings() {
        val destination = lyricsSetupReturnDestination(
            openedFromPlayer = true,
            returnRouteName = "SpeechSettings",
            settingsRouteName = "Settings",
            speechSettingsRouteName = "SpeechSettings",
        )

        assertEquals("Settings", destination.routeName)
        assertFalse(destination.reopenPlayer)
    }
}
