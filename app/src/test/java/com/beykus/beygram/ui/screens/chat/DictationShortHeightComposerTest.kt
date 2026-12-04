package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Landscape, split screen and the space above an open IME leave the composer far less height than the 40-frame
 * portrait matrix of #1588 exercises. This scene mounts the production field, live surface and finish control in the
 * same weighted order as ChatScreen: the header is measured with only what the short composer leaves. It fails if a
 * growing live-text preview pushes Pause, Cancel, Finish or the Failed recovery under the field's clip.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w780dp-h360dp-xhdpi", application = Application::class)
class DictationShortHeightComposerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun primaryActionsStayAboveTheKeyboardInListeningAndFailed() {
        val state = mutableStateOf(
            DictationUiState(
                phase = DictationPhase.Listening,
                elapsedMs = 41_000,
                level = 0.6f,
                stableText = "Please send the revised proposal before the end of the day",
                draftText = "and include the budget table",
            ),
        )
        val events = mutableListOf<String>()
        var availableBottom = 0f
        compose.setContent {
            BeyGramTheme {
                ShortDictationComposerScene(
                    state = state.value,
                    onPause = { events += "pause" },
                    onResume = { events += "resume" },
                    onCancel = { events += "cancel" },
                    onFinish = { events += "finish" },
                    onSendVoice = { events += "voice" },
                    onInsertPartial = { events += "insert" },
                    onAvailablePositioned = { availableBottom = it },
                )
            }
        }
        compose.waitForIdle()
        assertTrue("the strip above the keyboard must be laid out", availableBottom > 0f)

        compose.onNodeWithContentDescription("Finish recording").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithContentDescription("Pause").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithContentDescription("Cancel dictation").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithContentDescription("Finish recording").assertIsEnabled()
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithContentDescription("Cancel dictation").performClick()
        compose.onNodeWithContentDescription("Finish recording").performClick()
        compose.runOnIdle { assertEquals(listOf("pause", "cancel", "finish"), events) }

        compose.runOnIdle {
            state.value = DictationUiState(
                phase = DictationPhase.Failed,
                elapsedMs = 41_000,
                stableText = "Please send the revised proposal before the end of the day",
                failure = R.string.bg_speech_recognition_error,
                hasVoice = true,
            )
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Finish recording").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithContentDescription("Cancel dictation").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithText("Insert text").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithText("Send voice message").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithText("Insert text").performClick()
        compose.onNodeWithText("Send voice message").performClick()
        compose.runOnIdle { assertTrue(events.containsAll(listOf("insert", "voice"))) }
    }
}

/** A landscape phone keeps ~411 dp; an open IME (~190 dp) leaves only the bottom strip of ~220 dp. */
private val ShortComposerHeight = 220.dp
private val SimulatedTopChrome = 56.dp
private val SimulatedBottomInset = 24.dp

@Composable
private fun ShortDictationComposerScene(
    state: DictationUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
    onSendVoice: () -> Unit,
    onInsertPartial: () -> Unit,
    onAvailablePositioned: (Float) -> Unit,
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        Column(
            Modifier.fillMaxWidth()
                .height(ShortComposerHeight)
                .clipToBounds()
                .onGloballyPositioned { onAvailablePositioned(it.boundsInRoot().bottom) },
        ) {
            // The chat header keeps its height; the composer is measured with whatever remains, as in ChatScreen.
            Spacer(Modifier.height(SimulatedTopChrome))
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().padding(bottom = SimulatedBottomInset)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    FormattingTextField(
                        value = "",
                        entities = emptyList(),
                        onChange = {},
                        onEntitiesChange = {},
                        placeholder = "",
                        locked = false,
                        isError = false,
                        modifier = Modifier.weight(1f),
                        header = {
                            DictationLiveSurface(
                                ui = state,
                                onPause = onPause,
                                onResume = onResume,
                                onCancel = onCancel,
                                onSendVoice = onSendVoice,
                                onInsertPartial = onInsertPartial,
                            )
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    DictationFinishControl({ state }) { onFinish() }
                }
            }
        }
    }
}

private fun SemanticsNodeInteraction.assertInsideAvailableHeight(availableBottomPx: Float) {
    assertIsDisplayed()
    val bounds = fetchSemanticsNode().boundsInRoot
    assertTrue(
        "Action must stay inside the space above the keyboard: bottom=${bounds.bottom}px, available=${availableBottomPx}px",
        bounds.bottom <= availableBottomPx + 1f,
    )
}
