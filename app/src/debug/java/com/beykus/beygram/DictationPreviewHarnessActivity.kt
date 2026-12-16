package com.beykus.beygram

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import com.beykus.beygram.ui.screens.chat.ComposerCursor
import com.beykus.beygram.ui.screens.chat.DictationEntryAction
import com.beykus.beygram.ui.screens.chat.DictationPrimaryVoiceSend
import com.beykus.beygram.ui.screens.chat.FormattingTextField
import java.util.Locale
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import com.beykus.beygram.ui.screens.chat.chatBottomInsets
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Full-window debug-only visual fixture. No account, microphone, recognition or TDLib. */
class DictationPreviewHarnessActivity : ComponentActivity() {
    private val counters = mutableMapOf<String, Int>()

    override fun attachBaseContext(newBase: Context) {
        val russian = Configuration(newBase.resources.configuration).apply { setLocale(Locale.forLanguageTag("ru-RU")) }
        super.attachBaseContext(newBase.createConfigurationContext(russian))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        val scenario = intent.getStringExtra("scenario").orEmpty().ifEmpty { "idle" }
        counters.clear()
        setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                DictationPreview(scenario)
            }
        }
    }

    private fun tapped(scenario: String, event: String) {
        val count = counters.getOrDefault(event, 0) + 1
        counters[event] = count
        Log.i("BeyGramDictationProof", "DictationProof scenario=$scenario event=$event count=$count")
    }

    @Composable
    private fun DictationPreview(scenario: String) {
        val palette = beyGramPalette()
        var state by remember(scenario) {
            mutableStateOf(
                when (scenario) {
                    "listening" -> demo(DictationPhase.Listening)
                    "paused" -> demo(DictationPhase.Paused)
                    "review", "review-keyboard" -> demo(DictationPhase.Reviewing)
                    else -> DictationUiState()
                }
            )
        }
        // Synthetic clock/meter only; no microphone, media permission or model download.
        LaunchedEffect(state.phase) {
            var step = 0
            while (state.phase == DictationPhase.Listening) {
                delay(240)
                if (state.phase != DictationPhase.Listening) break
                val meter = listOf(0.27f, 0.53f, 0.78f, 0.46f, 0.66f)
                state = state.copy(elapsedMs = state.elapsedMs + 240, level = meter[step++ % meter.size])
            }
        }
        var focus by remember(scenario) { mutableStateOf(scenario == "review-keyboard") }
        var draft by remember { mutableStateOf("") }
        val cursor = remember { ComposerCursor() }
        val noVoiceInside: () -> Unit = { error("The recording dock must not dispatch voice Send") }
        val cancel: () -> Unit = { tapped(scenario, "cancel"); focus = false; state = DictationUiState() }
        Column(Modifier.fillMaxSize().background(palette.screen).statusBarsPadding().imePadding()) {
            ChatTopBar(
                chat = chat, info = profile, lastSeenStyle = LastSeenStyle.Relative,
                onBack = {}, onInfo = {}, onSearch = {}, observeFile = { unusedFile }, downloadFile = {},
            )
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
            Box(Modifier.fillMaxWidth().background(palette.surface).chatBottomInsets(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                    if (state.isActive) {
                        Column(Modifier.weight(1f)) {
                            val reviewing = state.phase == DictationPhase.Reviewing ||
                                (state.sendingVoice && state.reviewedText.isNotEmpty())
                            if (reviewing) {
                                DictationInlineReview(
                                    ui = state, focusEditor = focus, allowCopy = true,
                                    onEdit = { if (!state.sendingVoice) state = state.copy(reviewedText = it) },
                                    onAccept = {
                                        tapped(scenario, "draft")
                                        draft = listOf(draft, state.reviewedText).filter(String::isNotBlank).joinToString("\n")
                                        focus = false
                                        state = DictationUiState()
                                    },
                                    onSendVoice = noVoiceInside, onCancel = cancel, externalVoiceSend = true,
                                )
                            } else {
                                DictationVoiceRecordingDock(
                                    ui = state, locked = true,
                                    onPause = { tapped(scenario, "pause"); state = state.copy(phase = DictationPhase.Paused, level = 0f) },
                                    onResume = { tapped(scenario, "resume"); state = state.copy(phase = DictationPhase.Listening, level = 0.62f) },
                                    onCancel = cancel,
                                    onUseText = {
                                        tapped(scenario, "edit")
                                        focus = true
                                        state = state.copy(phase = DictationPhase.Reviewing, reviewedText = transcript)
                                    },
                                    onSendVoice = noVoiceInside, inlineTranscript = true, externalVoiceSend = true,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        DictationPrimaryVoiceSend(ui = state) {
                            if (state.canSendVoice) {
                                tapped(scenario, "send")
                                // Explicit synthetic handoff; stays observable and refuses repeated taps.
                                state = state.copy(phase = DictationPhase.Finalizing, sendingVoice = true)
                            }
                        }
                    } else {
                        Column(Modifier.weight(1f)) {
                            FormattingTextField(
                                value = draft, entities = emptyList(), onChange = { draft = it }, onEntitiesChange = {},
                                placeholder = "Сообщение", locked = false, isError = false, cursor = cursor,
                                modifier = Modifier.fillMaxWidth(),
                                trailingAction = {
                                    DictationEntryAction(enabled = true) {
                                        tapped(scenario, "start")
                                        state = demo(DictationPhase.Listening)
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.width(56.dp))
                    }
                }
            }
        }
    }

    private val transcript = "Пришли, пожалуйста, обновлённый план до обеда."

    private fun demo(phase: DictationPhase) = DictationUiState(
        phase = phase, elapsedMs = 12_400, level = if (phase == DictationPhase.Listening) 0.62f else 0f,
        stableText = transcript, hasVoice = true, handsFree = true,
        reviewedText = if (phase == DictationPhase.Reviewing) transcript else "",
    )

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
