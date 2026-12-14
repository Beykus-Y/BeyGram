package com.beykus.beygram.ui.screenshots

import android.app.Application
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
import com.beykus.beygram.ui.screens.chat.DictationIdleEntry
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
        val entry = compose.onNodeWithTag("dictation_entry_action")
        entry.assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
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
    fun readyEmptyComposerHasOnePhysicalDictationActionAndRetainsMicrophoneTap() {
        var dictations = 0
        var micTaps = 0
        val status = mutableStateOf(R.string.bg_speech_model_ready)
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                Column(Modifier.width(360.dp)) {
                    DictationIdleEntry(status.value, compactSlot = false, onClick = { dictations++ })
                    Row(verticalAlignment = Alignment.Bottom) {
                        FormattingTextField(
                            value = "", entities = emptyList(), onChange = {}, onEntitiesChange = {},
                            placeholder = stringResource(R.string.chat_message), locked = false, isError = false,
                            modifier = Modifier.weight(1f),
                            trailingAction = {
                                DictationIdleEntry(status.value, compactSlot = true, onClick = { dictations++ })
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        RecordingControlButton(
                            mode = ComposerRecordingMode.Voice, active = false, canceling = false, enabled = true,
                            onTap = { micTaps++ }, onStart = {}, onAccessibleStart = {},
                            onCanceling = {}, onLock = {}, onRelease = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("dictation_composer_entry").assertDoesNotExist()
        val entry = compose.onNodeWithTag("dictation_entry_action")
        entry.assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        entry.performTouchInput { click() }
        compose.onNodeWithTag("recording_control_button", useUnmergedTree = true).performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, dictations)
            assertEquals(1, micTaps)
            status.value = R.string.bg_speech_model_missing
        }
        entry.assertDoesNotExist()
        compose.onNodeWithTag("dictation_composer_entry").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(2, dictations)
            assertEquals(1, micTaps)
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
            Box(
                Modifier.fillMaxWidth().background(palette.surface).chatBottomInsets(WindowInsets.safeDrawing),
            ) {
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
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DictationIdleEntry(R.string.bg_speech_model_ready, compactSlot = true, onClick = {})
                                    StickerPanelEntryButton(open = false, enabled = true, onClick = {})
                                }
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
                            ui = ui, locked = true, modifier = Modifier.weight(1f),
                            onPause = {}, onResume = {}, onCancel = {}, onUseText = {},
                            inlineTranscript = true, sendVoiceInComposer = true,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    RecordingControlButton(
                        mode = ComposerRecordingMode.Voice, active = phase != DictationPhase.Idle, canceling = false, enabled = true,
                        onTap = {}, onStart = {}, onAccessibleStart = {}, onCanceling = {}, onLock = {}, onRelease = {},
                        dictationVoice = if (phase == DictationPhase.Idle) null else DictationTrailingVoiceAction(ui, locked = true, onSend = onSend),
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
