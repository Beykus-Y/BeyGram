package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The post-#1596 recording dock must keep its real actions inside the short strip above an open IME. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w780dp-h360dp-xhdpi", application = Application::class)
class DictationVoiceShortHeightComposerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun actionTargetsStayFullHeightAsVeryShortLockedDockFinalizes() {
        val ui = mutableStateOf(
            DictationUiState(
                phase = DictationPhase.Listening,
                elapsedMs = 33_000,
                stableText = "Long partial transcript",
            )
        )
        compose.setContent {
            BeyGramTheme {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    Box(Modifier.width(250.dp).height(68.dp).clipToBounds()) {
                        DictationVoiceRecordingDock(
                            ui = ui.value,
                            locked = true,
                            onPause = {},
                            onResume = {},
                            onCancel = {},
                            onUseText = {},
                        )
                    }
                }
            }
        }

        val cancel = compose.onNodeWithTag("dictation_cancel")
        val useText = compose.onNodeWithTag("dictation_use_text")
        compose.onNodeWithTag("dictation_pause").assertHeightIsEqualTo(48.dp)
        cancel.assertHeightIsEqualTo(48.dp).assertIsDisplayed()
        useText.assertHeightIsEqualTo(48.dp).assertIsDisplayed()
        compose.onNodeWithTag("dictation_locked_preview").assertDoesNotExist()
        val listeningCancelBounds = cancel.getUnclippedBoundsInRoot()

        compose.runOnIdle { ui.value = ui.value.copy(phase = DictationPhase.Finalizing) }
        cancel.assertHeightIsEqualTo(48.dp).assertIsDisplayed()
        useText.assertIsNotEnabled().assertHeightIsEqualTo(48.dp)
        assertEquals(listeningCancelBounds, cancel.getUnclippedBoundsInRoot())
    }

    @Test
    fun lockedRecordingHidesOptionalPreviewAndKeepsComposerActionsInShortStrip() {
        val ui = DictationUiState(
            phase = DictationPhase.Listening,
            elapsedMs = 41_000,
            level = 0.6f,
            stableText = "Please send the revised proposal before the end of the day",
            draftText = "and include the budget table",
        )
        var availableBottom = 0f
        compose.setContent {
            BeyGramTheme {
                ShortVoiceComposerScene(
                    ui = ui,
                    onAvailablePositioned = { availableBottom = it },
                )
            }
        }
        compose.waitForIdle()
        assertTrue("the measured composer strip must be present", availableBottom > 0f)

        compose.onNodeWithTag("dictation_locked_preview").assertDoesNotExist()
        compose.onNodeWithContentDescription("Pause").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithContentDescription("Cancel dictation").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithText("To draft").assertInsideAvailableHeight(availableBottom)
        compose.onNodeWithContentDescription("Send voice message").assertInsideAvailableHeight(availableBottom)
    }
}

private val ShortVoiceViewportHeight = 212.dp
private val SimulatedChatChromeHeight = 56.dp
private val SimulatedBottomInset = 24.dp

@Composable
private fun ShortVoiceComposerScene(ui: DictationUiState, onAvailablePositioned: (Float) -> Unit) {
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        Column(
            Modifier.fillMaxWidth()
                .height(ShortVoiceViewportHeight)
                .clipToBounds()
                .onGloballyPositioned {
                    onAvailablePositioned(it.boundsInRoot().bottom - with(density) { SimulatedBottomInset.toPx() })
                },
        ) {
            Spacer(Modifier.height(SimulatedChatChromeHeight))
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().padding(bottom = SimulatedBottomInset).clipToBounds()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    DictationVoiceRecordingDock(
                        ui = ui,
                        locked = true,
                        modifier = Modifier.weight(1f),
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onUseText = {},
                    )
                    Spacer(Modifier.width(8.dp))
                    RecordingControlButton(
                        mode = ComposerRecordingMode.Voice,
                        active = true,
                        canceling = false,
                        enabled = true,
                        onTap = {},
                        onStart = {},
                        onAccessibleStart = {},
                        onCanceling = {},
                        onLock = {},
                        onRelease = {},
                        activeDescription = "Send voice message",
                        activeIcon = Icons.AutoMirrored.Rounded.Send,
                        activeActionLabel = "Send voice message",
                        onActiveClick = {},
                        onActiveAction = {},
                    )
                }
            }
        }
    }
}

private fun SemanticsNodeInteraction.assertInsideAvailableHeight(availableBottomPx: Float) {
    assertIsDisplayed()
    val bounds = fetchSemanticsNode().boundsInRoot
    assertTrue(
        "Action must stay inside the space above the keyboard: bottom=${bounds.bottom}px, available=$availableBottomPx px",
        bounds.bottom <= availableBottomPx + 1f,
    )
}
