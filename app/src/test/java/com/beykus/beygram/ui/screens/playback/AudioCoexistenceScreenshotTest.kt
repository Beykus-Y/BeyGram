package com.beykus.beygram.ui.screens.playback

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
class AudioCoexistenceScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pausedSpeechLeavesTheNormalMusicControlsVisible() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val music = PlaybackState(PlaybackItem("track", MediaKind.Audio, "", "Track", 100))
        val speech = PlaybackState(PlaybackItem("voice", MediaKind.Voice, "", "Voice", 30))
        compose.setContent {
            BeyGramTheme {
                NowPlayingBarHost(mini = music.miniPlayerUi(), speech = speech, keyboardVisible = false)
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.player_stop)).assertExists()
        compose.onNodeWithContentDescription(
            context.getString(R.string.miniplayer_play_voice)
        ).assertDoesNotExist()
    }

    @Test
    fun speechAndMusicControlsDispatchIndependently() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val music = mutableStateOf<PlaybackState?>(
            PlaybackState(PlaybackItem("track", MediaKind.Audio, "", "Track", 100), intentPlaying = true)
        )
        val speech = PlaybackState(PlaybackItem("voice", MediaKind.Voice, "", "Voice", 30), positionMs = 12000, intentPlaying = true)
        val commands = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme {
                SpeechTransportBar(
                    music = music.value,
                    speech = speech,
                    bottomInset = false,
                    floatingDock = false,
                    compact = true,
                    onOpenMusic = {},
                    onToggleMusic = { commands += "music" },
                    onToggleSpeech = { commands += it },
                    onOpenSpeech = {},
                    onCloseSpeech = { commands += "close " + it },
                    onCloseMusic = { commands += "close music" },
                )
            }
        }
        System.getenv("BEYGRAM_AUDIO_COEXISTENCE_CAPTURE_DIR")?.let { directory ->
            val target = File(directory, "audio-coexistence-compact.png")
            target.parentFile?.mkdirs()
            compose.onRoot().captureRoboImage(target.absolutePath)
        }
        val musicControl = context.getString(R.string.miniplayer_pause_music)
        val voiceControl = context.getString(R.string.miniplayer_pause_voice)
        compose.onNodeWithContentDescription(musicControl).performClick()
        compose.onNodeWithContentDescription(voiceControl).performClick()
        val closeVoice = context.getString(R.string.miniplayer_stop_voice)
        compose.onNodeWithContentDescription(closeVoice).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.miniplayer_stop_music)).performClick()
        compose.runOnIdle {
            assertEquals(listOf("music", "voice", "close voice", "close music"), commands)
            music.value = null
        }
        compose.onNodeWithContentDescription(musicControl).assertDoesNotExist()
        compose.onNodeWithContentDescription(voiceControl).assertExists()
    }

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h640dp-xhdpi")
    fun videoNoteAnnouncesLocalizedActionsSeparatelyFromItsShortTitle() {
        val speech = mutableStateOf(
            PlaybackState(PlaybackItem("circle", MediaKind.VideoNote, "", "", 30), intentPlaying = true)
        )
        compose.setContent {
            BeyGramTheme {
                SpeechTransportBar(
                    music = null,
                    speech = speech.value,
                    bottomInset = false,
                    floatingDock = false,
                    compact = true,
                    onOpenMusic = {},
                    onToggleMusic = {},
                    onToggleSpeech = { speech.value = speech.value.copy(intentPlaying = false) },
                    onOpenSpeech = {},
                    onCloseSpeech = {},
                )
            }
        }
        compose.onNodeWithText("Кружок").assertExists()
        compose.onNodeWithContentDescription("Приостановить кружок").performClick()
        compose.onNodeWithContentDescription("Воспроизвести кружок").assertExists()
        compose.onNodeWithContentDescription("Остановить кружок").assertExists()
    }
}
