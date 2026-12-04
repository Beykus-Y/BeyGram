package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class DictationComposerUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun listeningShowsTheLiveTextAndExplicitControls() {
        var paused = false
        var canceled = false
        rule.setContent {
            BeyGramTheme {
                Box(Modifier.width(320.dp)) {
                    DictationLiveSurface(
                        ui = DictationUiState(
                            phase = DictationPhase.Listening,
                            elapsedMs = 3_400,
                            stableText = "hello",
                            draftText = "wor",
                        ),
                        onPause = { paused = true },
                        onResume = {},
                        onCancel = { canceled = true },
                        onSendVoice = {},
                        onInsertPartial = {},
                    )
                }
            }
        }

        rule.onNodeWithText("0:03").assertExists()
        rule.onNodeWithText("Listening…").assertExists()
        rule.onNodeWithText("hello wor").assertExists()
        rule.onNodeWithContentDescription("Pause").performClick()
        rule.onNodeWithContentDescription("Cancel dictation").performClick()
        rule.runOnIdle {
            assertTrue(paused)
            assertTrue(canceled)
        }
    }

    @Test
    fun pausedShowsResumeInsteadOfPause() {
        rule.setContent {
            BeyGramTheme {
                DictationLiveSurface(
                    ui = DictationUiState(phase = DictationPhase.Paused, stableText = "hello"),
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onSendVoice = {},
                    onInsertPartial = {},
                )
            }
        }
        rule.onNodeWithText("Paused").assertExists()
        rule.onNodeWithContentDescription("Resume").assertExists()
        rule.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun failureKeepsTheTextAndTheVoiceRecordingAvailable() {
        var inserted = false
        var voiceSent = false
        rule.setContent {
            BeyGramTheme {
                DictationLiveSurface(
                    ui = DictationUiState(
                        phase = DictationPhase.Failed,
                        stableText = "hello",
                        failure = R.string.bg_speech_recognition_error,
                        hasVoice = true,
                    ),
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onSendVoice = { voiceSent = true },
                    onInsertPartial = { inserted = true },
                )
            }
        }
        rule.onNodeWithText("Could not transcribe the recording.").assertExists()
        rule.onNodeWithText("The voice recording is kept.").assertExists()
        rule.onNodeWithText("Insert text").performClick()
        rule.onNodeWithText("Send voice message").performClick()
        rule.runOnIdle {
            assertTrue(inserted)
            assertTrue(voiceSent)
        }
    }

    @Test
    fun finishControlIsOnlyEnabledForALiveOrFailedSession() {
        var finished = false
        rule.setContent {
            BeyGramTheme {
                DictationFinishControl(
                    { DictationUiState(phase = DictationPhase.Listening) },
                ) { finished = true }
            }
        }
        rule.onNodeWithContentDescription("Finish recording").assertIsEnabled().performClick()
        rule.runOnIdle { assertTrue(finished) }
    }

    @Test
    fun finishControlIsDisabledWhileFinalizing() {
        rule.setContent {
            BeyGramTheme {
                DictationFinishControl({ DictationUiState(phase = DictationPhase.Finalizing) }) {}
            }
        }
        rule.onNodeWithContentDescription("Finish recording").assertIsNotEnabled()
    }
}
