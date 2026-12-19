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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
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
import com.beykus.beygram.ui.screens.chat.ChatTopBar
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationInlineReview
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.DictationVoiceRecordingDock
import com.beykus.beygram.ui.screens.chat.MessageBubble
import com.beykus.beygram.ui.screens.chat.ChatComposerSubmitButton
import com.beykus.beygram.ui.screens.chat.chatBottomInsets
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.res.stringResource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
        val phase = mutableStateOf(DictationPhase.Reviewing)
        var sends = 0
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                PortraitChatFixture(phase.value) { sends++ }
            }
        }

        compose.onNodeWithText(chat.title).assertIsDisplayed()
        compose.onNodeWithText(messages.last().text).assertIsDisplayed()
        compose.onNodeWithTag("dictation_review_text").assertIsDisplayed()
        compose.onNodeWithTag("dictation_review_accept_text").assertIsDisplayed()
        compose.onNodeWithText("В черновик").assertIsDisplayed()
        compose.onNodeWithTag("dictation_review_send_voice").assertDoesNotExist()
        val primary = compose.onNodeWithTag("dictation_primary_send_voice").assertIsDisplayed()
        val review = compose.onNodeWithTag("dictation_review").fetchSemanticsNode().boundsInRoot
        assertTrue(primary.fetchSemanticsNode().boundsInRoot.left >= review.right)
        capture("editable-review")

        compose.runOnIdle { phase.value = DictationPhase.Listening }
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        compose.onNodeWithText(messages.last().text).assertIsDisplayed()
        compose.onNodeWithTag("dictation_voice_recording_dock").assertIsDisplayed()
        primary.assertIsDisplayed()
        compose.onNodeWithTag("dictation_live_send_voice").assertDoesNotExist()
        compose.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
        compose.onNodeWithTag("dictation_pause").assertIsDisplayed()
        capture("listening")
        compose.runOnIdle { assertEquals(0, sends) }
        primary.performClick()
        primary.assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, sends) }
    }

    @Test
    fun chatOverflowOffersSpeechSettingsOnlyWhenTheIdleOwnerProvidesTheAction() {
        val idle = mutableStateOf(false)
        var settingsOpens = 0
        lateinit var moreText: String
        lateinit var settingsText: String
        compose.setContent {
            moreText = stringResource(R.string.feature_more_actions)
            settingsText = stringResource(R.string.bg_speech_open_settings)
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                ChatTopBar(
                    chat = chat, info = profile, lastSeenStyle = LastSeenStyle.Relative,
                    onBack = {}, onInfo = {}, onSearch = {}, observeFile = { unusedFile }, downloadFile = {},
                    onDictationSettings = if (idle.value) ({ settingsOpens++ }) else null,
                )
            }
        }
        compose.onNodeWithContentDescription(moreText).performClick()
        compose.onNodeWithText(settingsText).assertDoesNotExist()
        // The currently open menu reflects the owner becoming eligible without reopening the composer.
        compose.runOnIdle { idle.value = true }
        compose.onNodeWithText(settingsText).assertIsDisplayed().performClick()
        compose.onNodeWithText(settingsText).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, settingsOpens) }
    }

    private fun capture(state: String) {
        if (System.getProperty("roborazzi.test.record") != "true" &&
            System.getProperty("roborazzi.test.compare") != "true") return
        val path = "build/outputs/roborazzi/review/composer-dictation-portrait-ru-$state.png"
        File(path).parentFile?.mkdirs()
        compose.onNodeWithTag("portrait_chat_fixture").captureRoboImage(path)
    }

    @Composable
    private fun PortraitChatFixture(phase: DictationPhase, onVoice: () -> Unit) {
        val palette = beyGramPalette()
        var transcript by remember { mutableStateOf("Пришли, пожалуйста, обновлённый план до обеда.") }
        var sending by remember(phase) { mutableStateOf(false) }
        val ui = DictationUiState(
            phase = phase, elapsedMs = 12_400, level = 0.62f, hasVoice = true,
            stableText = transcript, reviewedText = if (phase == DictationPhase.Reviewing) transcript else "",
            sendingVoice = sending,
        )
        Column(
            Modifier
                .size(360.dp, 780.dp)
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
                    Column(Modifier.weight(1f)) {
                        if (phase == DictationPhase.Reviewing) {
                            DictationInlineReview(
                                ui = ui, focusEditor = false, allowCopy = true,
                                onEdit = { transcript = it }, onAccept = {},
                                onSendVoice = { error("review must not contain a second voice Send") },
                                onCancel = {}, externalVoiceSend = true,
                            )
                        } else {
                            DictationVoiceRecordingDock(
                                ui = ui, locked = true,
                                onPause = {}, onResume = {}, onCancel = {}, onUseText = {},
                                onSendVoice = { error("dock must not contain a second voice Send") },
                                inlineTranscript = true, externalVoiceSend = true,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    ChatComposerSubmitButton(
                        busy = sending,
                        canSend = ui.canSendVoice && !sending,
                        editing = false,
                        onOpenOptions = null,
                        onClick = {
                            if (!sending) {
                                sending = true
                                onVoice()
                            }
                        },
                        label = androidx.compose.ui.res.stringResource(R.string.bg_speech_send_voice),
                        voiceSend = true,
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
