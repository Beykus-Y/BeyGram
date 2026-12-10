package com.beykus.beygram.ui.screens.playback

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MusicVoiceCommandButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun foregroundEntryIsHiddenUnlessBothSpeechAndCommandsAreEnabled() {
        val settings = SpeechService.get(ApplicationProvider.getApplicationContext<Context>()).settings
        val initial = settings.settings.value
        try {
            settings.update { it.copy(enabled = true, musicVoiceCommands = false) }
            compose.setContent {
                BeyGramTheme { MusicVoiceCommandButton("test-track") }
            }
            compose.onNodeWithTag("music-voice-command").assertDoesNotExist()
            compose.runOnIdle { settings.update { it.copy(musicVoiceCommands = true) } }
            compose.onNodeWithTag("music-voice-command").assertIsDisplayed()
            compose.runOnIdle { settings.update { it.copy(enabled = false) } }
            compose.onNodeWithTag("music-voice-command").assertDoesNotExist()
        } finally {
            settings.update { initial }
        }
    }
}
