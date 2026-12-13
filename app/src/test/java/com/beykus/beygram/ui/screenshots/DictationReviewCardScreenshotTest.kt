package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.domain.model.MessageDraft
import com.beykus.beygram.ui.screens.chat.ComposerCursor
import com.beykus.beygram.ui.screens.chat.DictationDraftOwner
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationInlineReview
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.DictationVoiceRecordingDock
import com.beykus.beygram.ui.screens.chat.RecordingControlButton
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class DictationReviewCardScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editableTextReturnsToDraftAndVoiceHasItsOwnAction() {
        val state = mutableStateOf(DictationUiState(
            phase = DictationPhase.Reviewing,
            reviewedText = "Could you send the updated draft before lunch?",
            hasVoice = true,
        ))
        val choice = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                Box(Modifier.width(360.dp).height(350.dp)) {
                DictationInlineReview(
                    ui = state.value, focusEditor = true, allowCopy = true,
                    onEdit = { state.value = state.value.copy(reviewedText = it) },
                    onAccept = { choice += "draft:${state.value.reviewedText}" },
                    onSendVoice = { choice += "voice" }, onCancel = {},
                    )
                }
            }
        }
        compose.onNode(hasSetTextAction(), useUnmergedTree = true)
            .assertIsFocused().performTextReplacement("Please send the updated draft before lunch.")
        compose.onNodeWithTag("dictation_review_accept_text").performClick()
        compose.onNodeWithTag("dictation_review_send_voice").performClick()
        assertEquals(listOf("draft:Please send the updated draft before lunch.", "voice"), choice)

        if (System.getProperty("roborazzi.test.record") == "true" || System.getProperty("roborazzi.test.compare") == "true") {
            val path = "build/outputs/roborazzi/review/composer-dictation-editable-text.png"
            java.io.File(path).parentFile?.mkdirs()
            compose.onNodeWithTag("dictation_review").captureRoboImage(path)
        }
    }

    @Test
    fun existingDraftRequiresInsertAndActionsStayReachableAtLargeFontInShortPane() {
        val choice = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                LocalSystemReducedMotion provides true,
            ) {
                Box(Modifier.width(250.dp).height(155.dp)) {
                    DictationInlineReview(
                        ui = DictationUiState(phase = DictationPhase.Reviewing, reviewedText = "Draft", hasVoice = true),
                        focusEditor = false, allowCopy = false, onEdit = {},
                        onAccept = { choice += "draft" },
                        onSendVoice = { choice += "voice" }, onCancel = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Send text").assertDoesNotExist()
        compose.onNodeWithContentDescription("Insert into draft").assertExists()
        compose.onNodeWithContentDescription("Send voice message").assertExists()
        compose.onNodeWithTag("dictation_voice_send_badge", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("dictation_review_accept_text").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("dictation_review_send_voice").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("draft", "voice"), choice)
        if (System.getProperty("roborazzi.test.record") == "true" || System.getProperty("roborazzi.test.compare") == "true") {
            val path = "build/outputs/roborazzi/review/composer-dictation-inline-250dp-font200.png"
            java.io.File(path).parentFile?.mkdirs()
            compose.onNodeWithTag("dictation_review").captureRoboImage(path)
        }
    }

    @Test
    fun refusedDraftRemainsEditableAndRetryReachableInShortLargeFontViewport() {
        val phrase = "A longer recovered transcript"
        val state = mutableStateOf(DictationUiState(phase = DictationPhase.Reviewing, reviewedText = phrase, hasVoice = true))
        val retries = AtomicInteger()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                Box(Modifier.width(220.dp).height(182.dp)) {
                    DictationInlineReview(
                        ui = state.value, focusEditor = false, allowCopy = false,
                        onEdit = { state.value = state.value.copy(reviewedText = it, failure = null) },
                        onAccept = { retries.incrementAndGet() }, onSendVoice = {}, onCancel = {},
                    )
                }
            }
        }
        compose.runOnIdle {
            state.value = state.value.copy(failure = com.beykus.beygram.R.string.bg_speech_draft_target_changed)
        }
        val field = compose.onNodeWithTag("dictation_review_text", useUnmergedTree = true)
        field.performScrollTo().assertIsDisplayed()
        field.assertTextEquals(phrase)
        compose.onNodeWithTag("dictation_review_accept_text").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, retries.get())
            assertEquals(phrase, state.value.reviewedText)
            assertEquals(true, state.value.hasVoice)
        }
    }

    @Test
    fun editorDoesNotMutateDraftOrSendAndRefusesChangedReplyUntilExplicitHandoff() {
        val reviewState = mutableStateOf(DictationUiState(phase = DictationPhase.Reviewing, reviewedText = "draft words", hasVoice = true))
        val original = MessageDraft("keep this draft", replyToMessageId = 12L)
        var repositoryDraft = original
        val owner = DictationDraftOwner("account", 11L, 3L, 3L, 12L, null)
        val cursor = ComposerCursor()
        cursor.update(original.text, TextRange(original.text.length))
        cursor.captureDictationTarget(owner, original.text)
        val sends = AtomicInteger()
        compose.setContent {
            BeyGramTheme {
                DictationInlineReview(
                    ui = reviewState.value, focusEditor = false, allowCopy = true,
                    onEdit = { reviewState.value = reviewState.value.copy(reviewedText = it, failure = null) },
                    onAccept = {
                        if (cursor.commitDictationDraft(owner, reviewState.value.reviewedText, { repositoryDraft }) {
                                repositoryDraft = it(repositoryDraft)
                            }) {
                            reviewState.value = DictationUiState()
                        } else {
                            reviewState.value = reviewState.value.copy(failure = com.beykus.beygram.R.string.bg_speech_draft_target_changed)
                        }
                    },
                    onSendVoice = { sends.incrementAndGet() }, onCancel = {},
                )
            }
        }
        val field = compose.onNode(hasSetTextAction(), useUnmergedTree = true)
        field.performTextReplacement("edited words")
        compose.runOnIdle {
            assertEquals(original, repositoryDraft)
            assertEquals(0, sends.get())
            repositoryDraft = original.copy(text = "newer draft", replyToMessageId = 99L)
        }
        compose.onNodeWithTag("dictation_review_accept_text").performClick()
        field.assertTextEquals("edited words")
        compose.onNodeWithTag("dictation_review_send_voice").assertExists()
        compose.runOnIdle {
            assertEquals(original.copy(text = "newer draft", replyToMessageId = 99L), repositoryDraft)
            assertEquals(true, reviewState.value.hasVoice)
            assertEquals(0, sends.get())
            repositoryDraft = original.copy(text = "newer draft")
        }
        compose.onNodeWithTag("dictation_review_accept_text").performClick()
        compose.runOnIdle {
            assertEquals(original.copy(text = "newer draft edited words"), repositoryDraft)
            assertEquals(DictationPhase.Idle, reviewState.value.phase)
            assertEquals(0, sends.get())
        }
    }

    @Test
    fun actualRecorderShowsWaveformWithNoSendClickAndDockOwnsVoiceAction() {
        var voiceActions = 0
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                Row(Modifier.width(360.dp).height(230.dp).testTag("recording_indicator_fixture")) {
                    DictationVoiceRecordingDock(
                        ui = DictationUiState(phase = DictationPhase.Paused, stableText = "Editable sample text", hasVoice = true),
                        locked = true,
                        modifier = Modifier.weight(1f),
                        onPause = {}, onResume = {}, onCancel = {}, onUseText = {},
                        onSendVoice = { voiceActions++ },
                    )
                    RecordingControlButton(
                        mode = ComposerRecordingMode.Voice, active = true, canceling = false, enabled = true,
                        onTap = {}, onStart = {}, onAccessibleStart = {}, onCanceling = {}, onLock = {}, onRelease = {},
                        activeDescription = "Dictation active", activeIcon = Icons.Rounded.GraphicEq,
                        activeEnabled = false, activeIndicator = true,
                    )
                }
            }
        }
        compose.onNodeWithTag("recording_control_dictation_indicator", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("dictation_audio_send_indicator", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Dictation active").assertHasNoClickAction()
        compose.onNodeWithText("Send voice message").performClick()
        assertEquals(1, voiceActions)
        if (System.getProperty("roborazzi.test.record") == "true" || System.getProperty("roborazzi.test.compare") == "true") {
            val path = "build/outputs/roborazzi/review/composer-dictation-recording-indicator.png"
            java.io.File(path).parentFile?.mkdirs()
            compose.onNodeWithTag("recording_indicator_fixture").captureRoboImage(path)
        }
    }


    @Test
    fun originalHoldReleasesButNewSwipeOnPausedIndicatorDoesNothing() {
        val active = mutableStateOf(false)
        val starts = AtomicInteger()
        val acceptedReleases = AtomicInteger()
        val canceledReleases = AtomicInteger()
        compose.setContent {
            val system = LocalViewConfiguration.current
            CompositionLocalProvider(LocalViewConfiguration provides object : ViewConfiguration by system {
                override val longPressTimeoutMillis: Long = 75
            }) {
                RecordingControlButton(
                    mode = ComposerRecordingMode.Voice, active = active.value, canceling = false, enabled = true,
                    onTap = {}, onStart = { starts.incrementAndGet(); active.value = true },
                    onAccessibleStart = {}, onCanceling = {}, onLock = {},
                    onRelease = { if (it) canceledReleases.incrementAndGet() else acceptedReleases.incrementAndGet() },
                    activeDescription = "Dictation active", activeIcon = Icons.Rounded.GraphicEq,
                    activeEnabled = false, activeIndicator = active.value,
                )
            }
        }
        val control = compose.onNodeWithTag("recording_control_button", useUnmergedTree = true)
        control.performTouchInput { down(center) }
        compose.waitUntil(5_000) { starts.get() == 1 }
        control.performTouchInput { up() }
        compose.waitUntil(5_000) { acceptedReleases.get() == 1 }
        assertEquals(0, canceledReleases.get())

        // The finger has gone up and release left the dictation active/paused. A different
        // down on its waveform is not a new long press or a route to discard the take.
        control.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        control.performTouchInput {
            moveBy(Offset(-140.dp.toPx(), 0f))
            up()
        }
        compose.waitForIdle()
        assertEquals(1, starts.get())
        assertEquals(1, acceptedReleases.get())
        assertEquals(0, canceledReleases.get())
    }

}
