package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.AttachmentButton
import com.beykus.beygram.ui.screens.chat.StickerPanelEntryButton
import com.beykus.beygram.ui.screens.chat.rememberAttachmentState
import com.beykus.beygram.ui.screens.chat.ChatTopBar
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationSetupEntry
import com.beykus.beygram.ui.screens.chat.DictationInlineReview
import com.beykus.beygram.ui.screens.chat.DictationTrailingVoiceAction
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.DictationVoiceRecordingDock
import com.beykus.beygram.ui.screens.chat.FormattingTextField
import com.beykus.beygram.ui.screens.chat.MessageBubble
import com.beykus.beygram.ui.screens.chat.RecordingControlButton
import com.beykus.beygram.ui.screens.chat.chatBottomInsets
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Review-only app-viewport images. Real UI components, fake chat/dictation data, no account, TDLib, audio or IME. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class DictationPortraitScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun portraitChatShowsListeningAndEditableDictationInContext() {
        val phase = mutableStateOf(DictationPhase.Idle)
        var accepted = 0
        var sent = 0
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                PortraitChatFixture(phase.value, onAccept = { accepted++ }, onSend = { sent++ })
            }
        }

        compose.onNodeWithText(chat.title).assertIsDisplayed()
        compose.onNodeWithText(messages.last().text).assertIsDisplayed()
        compose.onNodeWithTag("dictation_composer_entry").assertDoesNotExist()
        compose.onNodeWithTag("dictation_entry_action").assertDoesNotExist()
        compose.onNodeWithTag("dictation_swipe_hint").assertDoesNotExist()
        compose.onNodeWithTag("attachment_composer_button", useUnmergedTree = true).assertIsDisplayed()
        val microphone = compose.onNodeWithTag("recording_control_button", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        capture("idle")
        compose.runOnIdle { phase.value = DictationPhase.Reviewing }
        val editor = compose.onNodeWithTag("dictation_review_text").assertIsDisplayed().getUnclippedBoundsInRoot()
        val draftLabel = RuntimeEnvironment.getApplication().getString(R.string.bg_speech_to_draft)
        val draftAction = compose.onNodeWithTag("dictation_review_accept_text")
        compose.onNodeWithText(draftLabel, useUnmergedTree = true).assertIsDisplayed()
        draftAction.assertIsDisplayed().assertHeightIsEqualTo(48.dp)
        assertRightVoiceAction()
        compose.onNodeWithTag("dictation_review_send_voice").assertDoesNotExist()
        val reviewSend = compose.onNodeWithTag("dictation_primary_send").getUnclippedBoundsInRoot()
        assertEquals(microphone, reviewSend)
        assertTrue("The words precede the actions", editor.bottom <= draftAction.getUnclippedBoundsInRoot().top)
        capture("editable-review")
        draftAction.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, accepted)
            assertEquals(0, sent)
        }

        compose.runOnIdle { phase.value = DictationPhase.Listening }
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        compose.onNodeWithText(messages.last().text).assertIsDisplayed()
        compose.onNodeWithTag("dictation_voice_recording_dock").assertIsDisplayed()
        assertRightVoiceAction()
        compose.onNodeWithTag("recording_control_dictation_indicator", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
        compose.onNodeWithTag("dictation_pause").assertIsDisplayed()
        assertEquals(microphone, compose.onNodeWithTag("dictation_primary_send").getUnclippedBoundsInRoot())
        capture("listening")
        compose.onNodeWithTag("dictation_primary_send").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, accepted)
            assertEquals(1, sent)
        }
    }

    @Test
    fun narrowLargeTextKeepsOneVoiceActionAndAcceptsOnlyAnExplicitTap() {
        val phase = mutableStateOf(DictationPhase.Listening)
        var sends = 0
        var accepted = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                    PortraitChatFixture(
                        phase.value, width = 300.dp, onAccept = { accepted++ },
                        onSend = { sends++; phase.value = DictationPhase.Finalizing },
                    )
                }
            }
        }
        assertRightVoiceAction()
        compose.runOnIdle { assertEquals(0, sends) }
        capture("listening-narrow-large-text")
        val send = compose.onNodeWithTag("dictation_primary_send")
        send.performTouchInput { click() }
        send.assertIsNotEnabled()
        send.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, sends)
            assertEquals(0, accepted)
            phase.value = DictationPhase.Reviewing
        }
        val compactDraftAction = compose.onNodeWithTag("dictation_review_accept_text")
        compactDraftAction.assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            .assertContentDescriptionEquals(RuntimeEnvironment.getApplication().getString(R.string.bg_speech_insert_into_draft))
        capture("editable-review-narrow-large-text")
        compactDraftAction.performClick()
        send.performClick()
        compose.runOnIdle {
            assertEquals(2, sends)
            assertEquals(1, accepted)
        }
    }

    @Test
    fun originalMicGestureShowsHintAndSeparatesDictationLockCancelAndVideo() {
        val phase = mutableStateOf(DictationPhase.Idle)
        val locked = mutableStateOf(false)
        val mode = mutableStateOf(ComposerRecordingMode.Voice)
        val modelStatus = mutableStateOf(R.string.bg_speech_model_ready)
        val dictations = AtomicInteger()
        val holds = AtomicInteger()
        var acceptTakeover = true
        var attemptedTakeovers = 0
        lateinit var composeView: View
        var taps = 0
        var voiceLocks = 0
        var sends = 0
        var setupClicks = 0
        val releases = mutableListOf<Boolean>()
        compose.setContent {
            val system = LocalViewConfiguration.current
            val view = LocalView.current
            SideEffect { composeView = view }
            CompositionLocalProvider(LocalViewConfiguration provides object : ViewConfiguration by system {
                override val longPressTimeoutMillis: Long = 75
            }) {
                BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                    PortraitChatFixture(
                        phase.value, locked = locked.value, mode = mode.value, modelStatus = modelStatus.value,
                        onStartHold = { holds.incrementAndGet(); phase.value = DictationPhase.Listening },
                        onMicTap = { taps++ }, onVoiceLock = { voiceLocks++ },
                        onVoiceRelease = { releases += it }, onSend = { sends++ },
                        onDictation = {
                            attemptedTakeovers++
                            if (acceptTakeover) {
                                dictations.incrementAndGet()
                                locked.value = true
                                true
                            } else false
                        },
                        onSetup = { setupClicks++ },
                    )
                }
            }
        }
        val mic = compose.onNodeWithTag("recording_control_button", useUnmergedTree = true)
        val hint = compose.onNodeWithTag("dictation_swipe_hint")
        mic.performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, taps); assertEquals(0, holds.get()) }
        hint.assertDoesNotExist()

        fun hold(number: Int) {
            mic.performTouchInput { down(center) }
            compose.waitUntil(5_000) { holds.get() == number }
        }
        fun reset() = compose.runOnIdle {
            phase.value = DictationPhase.Idle
            locked.value = false
        }
        hold(1)
        hint.assertIsDisplayed()
        capture("gesture-hint")
        mic.performTouchInput { moveBy(Offset(-65.dp.toPx(), -65.dp.toPx())) }
        compose.waitUntil(5_000) { dictations.get() == 1 } // selection happens before finger lifts
        mic.performTouchInput { up() }
        hint.assertDoesNotExist()
        assertRightVoiceAction()
        compose.runOnIdle {
            assertEquals(0, sends)
            assertEquals(0, voiceLocks)
            assertTrue(releases.isEmpty())
        }

        reset()
        hold(2)
        mic.performTouchInput { moveBy(Offset(0f, -100.dp.toPx())); up() }
        compose.runOnIdle {
            assertEquals(1, voiceLocks)
            assertEquals(listOf(false), releases)
        }

        reset()
        hold(3)
        mic.performTouchInput { moveBy(Offset(-115.dp.toPx(), 0f)); up() }
        compose.runOnIdle { assertEquals(listOf(false, true), releases) }

        reset()
        hold(4)
        mic.performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(false, true, false), releases) }

        reset()
        compose.runOnIdle { mode.value = ComposerRecordingMode.Video }
        hold(5)
        hint.assertDoesNotExist()
        mic.performTouchInput { moveBy(Offset(-65.dp.toPx(), -65.dp.toPx())); up() }
        compose.runOnIdle {
            assertEquals(1, dictations.get())
            assertEquals(0, sends)
            assertEquals(listOf(false, true, false, false), releases)
        }

        reset()
        compose.runOnIdle {
            mode.value = ComposerRecordingMode.Voice
            modelStatus.value = R.string.bg_speech_model_missing
        }
        compose.onNodeWithTag("dictation_entry_action").assertDoesNotExist()
        compose.onNodeWithTag("dictation_composer_entry").assertIsDisplayed().performClick()
        hold(6)
        hint.assertDoesNotExist()
        mic.performTouchInput { moveBy(Offset(-65.dp.toPx(), -65.dp.toPx())); up() }
        compose.runOnIdle { assertEquals(1, setupClicks); assertEquals(1, dictations.get()); assertEquals(0, sends) }

        reset()
        compose.runOnIdle {
            modelStatus.value = R.string.bg_speech_model_ready
            acceptTakeover = false
        }
        hold(7)
        mic.performTouchInput { moveBy(Offset(-110.dp.toPx(), -80.dp.toPx())); up() }
        compose.runOnIdle {
            assertEquals(2, attemptedTakeovers)
            assertEquals(true, releases.last())
            assertEquals(1, dictations.get())
            assertEquals(0, sends)
            acceptTakeover = true
        }

        reset()
        val center = mic.fetchSemanticsNode().boundsInRoot.center
        var downTime = 0L
        fun dispatchPointer(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                composeView.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
        compose.runOnIdle {
            downTime = SystemClock.uptimeMillis()
            dispatchPointer(MotionEvent.ACTION_DOWN, center.x, center.y)
        }
        compose.waitUntil(5_000) { holds.get() == 8 }
        compose.runOnIdle {
            // Send a real Android UP with the final position and no preceding MOVE.
            val density = composeView.resources.displayMetrics.density
            dispatchPointer(MotionEvent.ACTION_UP, center.x - 110f * density, center.y - 80f * density)
        }
        compose.runOnIdle {
            assertEquals(2, attemptedTakeovers)
            assertEquals(listOf(false, true, false, false, false, true, true), releases)
            assertEquals(1, dictations.get())
            assertEquals(0, sends)
        }
    }

    private fun assertRightVoiceAction() {
        val action = compose.onNodeWithTag("dictation_primary_send")
        action.assertIsDisplayed().assertIsEnabled().assertWidthIsEqualTo(48.dp)
        val bounds = action.getUnclippedBoundsInRoot()
        val composer = compose.onNodeWithTag("portrait_chat_fixture").getUnclippedBoundsInRoot()
        assertTrue("Voice send must occupy the normal right composer position", composer.right - bounds.right <= 10.dp)
    }

    private fun capture(state: String) {
        if (System.getProperty("roborazzi.test.record") != "true" &&
            System.getProperty("roborazzi.test.compare") != "true") return
        val path = "build/outputs/roborazzi/review/composer-dictation-portrait-ru-$state.png"
        File(path).parentFile?.mkdirs()
        compose.onNodeWithTag("portrait_chat_fixture").captureRoboImage(path)
    }

    @Composable
    private fun PortraitChatFixture(
        phase: DictationPhase,
        width: Dp = 360.dp,
        onAccept: () -> Unit = {},
        onSend: () -> Unit = {},
        locked: Boolean = true,
        mode: ComposerRecordingMode = ComposerRecordingMode.Voice,
        modelStatus: Int = R.string.bg_speech_model_ready,
        onStartHold: () -> Unit = {},
        onMicTap: () -> Unit = {},
        onVoiceLock: () -> Unit = {},
        onVoiceRelease: (Boolean) -> Unit = {},
        onDictation: () -> Boolean = { false },
        onSetup: () -> Unit = {},
    ) {
        val palette = beyGramPalette()
        var transcript by remember { mutableStateOf("Пришли, пожалуйста, обновлённый план до обеда.") }
        val ui = DictationUiState(
            phase = phase, stableText = transcript, reviewedText = transcript,
            elapsedMs = 12_400, level = 0.62f, hasVoice = true,
        )
        Column(
            Modifier
                .size(width, 780.dp)
                .background(palette.screen)
                .testTag("portrait_chat_fixture")
                .statusBarsPadding(),
        ) {
            ChatTopBar(
                chat = chat, info = profile, lastSeenStyle = LastSeenStyle.Relative,
                onBack = {}, onInfo = {}, onSearch = {}, observeFile = { unusedFile }, downloadFile = {},
            )
            // The real timeline is newest-first and reverse laid out so the newest message
            // stays visible when the editor expands. A plain Column would crop it at the bottom.
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 10.dp),
                reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
            ) {
                items(messages.asReversed(), key = { it.id }) { message ->
                    MessageBubble(
                        message = message, observeFile = { unusedFile }, onDownloadFile = {},
                        isRead = true, onOpen = {}, onReaction = { _, _ -> },
                        observeCustomEmoji = { noEmoji }, showSenderHeader = false,
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().background(palette.surface).chatBottomInsets(WindowInsets.safeDrawing),
            ) {
                val canDictate = mode == ComposerRecordingMode.Voice && modelStatus == R.string.bg_speech_model_ready
                if (phase == DictationPhase.Idle) DictationSetupEntry(modelStatus, onClick = onSetup)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (phase == DictationPhase.Idle) {
                        val attachments = rememberAttachmentState(
                            chatId = chat.id, sendMedia = { _, _, _, _ -> error("No sends") },
                            sendSticker = { _, _ -> error("No stickers") }, sendExtra = { _, _ -> error("No extras") },
                        )
                        AttachmentButton(attachments)
                        Spacer(Modifier.width(8.dp))
                        FormattingTextField(
                            value = "", entities = emptyList(), onChange = {}, onEntitiesChange = {},
                            placeholder = stringResource(R.string.chat_message), locked = false, isError = false,
                            modifier = Modifier.weight(1f),
                            trailingAction = {
                                StickerPanelEntryButton(open = false, enabled = true, onClick = {})
                            },
                        )
                    } else if (phase == DictationPhase.Reviewing) {
                        Box(Modifier.weight(1f)) {
                            DictationInlineReview(
                                ui = ui, focusEditor = false, allowCopy = true,
                                onEdit = { transcript = it }, onAccept = onAccept, onCancel = {},
                            )
                        }
                    } else {
                        DictationVoiceRecordingDock(
                            ui = ui, locked = locked, modifier = Modifier.weight(1f),
                            onPause = {}, onResume = {}, onCancel = {}, onUseText = {},
                            inlineTranscript = true, sendVoiceInComposer = true, showDictationSwipeHint = canDictate,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    RecordingControlButton(
                        mode = mode, active = phase != DictationPhase.Idle, canceling = false, enabled = true,
                        onTap = onMicTap, onStart = onStartHold, onAccessibleStart = {}, onCanceling = {},
                        onLock = onVoiceLock, onRelease = onVoiceRelease,
                        dictationVoice = if (phase == DictationPhase.Idle) null else DictationTrailingVoiceAction(ui, locked = locked, onSend = onSend),
                        onDictationSwipe = onDictation.takeIf { canDictate },
                        idleActionLabel = if (canDictate) stringResource(R.string.bg_speech_entry_title) else null,
                        onIdleAction = { onDictation() },
                    )
                }
            }
        }
    }

    private val chat = ChatPreview(
        id = 100L, title = "Лена", initials = "Л", lastMessage = UiText.Raw("Успею до обеда."),
        lastMessageTime = "10:28", unreadCount = 0, avatarColorArgb = 0xff7560ce,
    )
    private val profile = ProfileInfo(id = chat.id, title = chat.title, firstName = chat.title, status = ProfilePresence.Online)
    private val unusedFile = MutableStateFlow(MediaFileState(0))
    private val noEmoji = MutableStateFlow<CustomEmoji?>(null)
    private val messages = listOf(
        "Привет! Смотрела план?" to true,
        "Да, только что дочитала." to false,
        "Что стоит поменять?" to true,
        "Я бы перенесла встречу на четверг." to false,
        "Хорошо, тогда обновлю документ." to false,
        "И добавь туда список вопросов." to true,
        "Успею до обеда." to false,
    ).mapIndexed { index, (text, outgoing) ->
        ChatMessage(
            id = index + 1L, chatId = chat.id, text = text,
            time = "10:${21 + index}", isOutgoing = outgoing,
        )
    }
}
