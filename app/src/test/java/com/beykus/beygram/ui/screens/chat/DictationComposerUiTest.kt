package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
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
        var voiceSent = false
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
                        onSendVoice = { voiceSent = true },
                    )
                }
            }
        }

        rule.onNodeWithText("0:03").assertExists()
        rule.onNodeWithText("Listening…").assertExists()
        rule.onNodeWithText("hello wor").assertExists()
        rule.onNodeWithText("Send voice message").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("Pause").performClick()
        rule.onNodeWithContentDescription("Cancel dictation").performClick()
        rule.runOnIdle {
            assertTrue(paused)
            assertTrue(canceled)
            assertTrue(voiceSent)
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
        val failure = DictationUiState(
            phase = DictationPhase.Failed,
            stableText = "hello",
            failure = R.string.bg_speech_recognition_error,
            hasVoice = true,
        )
        rule.setContent {
            BeyGramTheme {
                Column {
                    DictationLiveSurface(
                        ui = failure,
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onSendVoice = { voiceSent = true },
                    )
                    DictationFinishControl({ failure }) { inserted = true }
                }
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
        rule.onNodeWithContentDescription("Finish and keep text in draft").assertIsEnabled().performClick()
        rule.runOnIdle { assertTrue(finished) }
    }

    @Test
    fun finishControlIsDisabledWhileFinalizing() {
        rule.setContent {
            BeyGramTheme {
                DictationFinishControl({ DictationUiState(phase = DictationPhase.Finalizing) }) {}
            }
        }
        rule.onNodeWithContentDescription("Finish and keep text in draft").assertIsNotEnabled()
    }

    @Test
    fun entryTransitionsInsideTheFieldAndCancelKeepsExistingDraft() {
        val current = mutableStateOf(DictationUiState())
        var draft = "Keep this typed draft"
        rule.setContent {
            BeyGramTheme {
                Column {
                    FormattingTextField(
                        value = draft,
                        entities = emptyList(),
                        onChange = { draft = it },
                        onEntitiesChange = {},
                        placeholder = "Message",
                        locked = false,
                        isError = false,
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                        header = {
                            ComposerDictationTransition(
                                ui = current.value,
                                enabled = true,
                                onStart = { current.value = DictationUiState(phase = DictationPhase.Listening) },
                                onPause = { current.value = current.value.copy(phase = DictationPhase.Paused) },
                                onResume = { current.value = current.value.copy(phase = DictationPhase.Listening) },
                                onCancel = { current.value = DictationUiState() },
                                onSendVoice = {},
                            )
                        },
                    )
                    DictationFinishControl({ current.value }) { current.value = DictationUiState() }
                }
            }
        }

        rule.onNodeWithTag("dictation_entry_surface").assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Listening…").assertExists()
        rule.onNodeWithContentDescription("Cancel dictation").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("dictation_entry_surface").assertIsDisplayed()
        rule.runOnIdle { assertTrue(draft == "Keep this typed draft") }
    }
}
