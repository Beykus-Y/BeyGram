package com.beykus.beygram.benchmarkfixture

import android.net.ConnectivityManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.screens.chat.MessageBubble
import com.beykus.beygram.ui.screens.chats.ChatListItem
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow

/** Shell-only devBenchmark activity. Product row/bubble rendering with no repository or send actions. */
class ChatProfileFixtureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(packageName == "com.beykus.beygram.dev.benchmark")
        check(BuildConfig.TELEGRAM_API_ID == 0 && BuildConfig.TELEGRAM_API_HASH.isEmpty() &&
            BuildConfig.DIAGNOSTICS_API_BASE_URL.isEmpty()) { "Build with the documented empty service configuration." }
        check(getSystemService(ConnectivityManager::class.java)?.activeNetwork == null) { "Use an offline disposable emulator." }
        setContent { BeyGramTheme(darkTheme = false) { ChatProfileFixture() } }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChatProfileFixture() {
    val chats = remember {
        List(200) { n ->
            ChatPreview(n.toLong() + 1, "Fixture chat ${n + 1}", "FC", UiText.Raw("Local sample ${n + 1}"),
                "12:00", n % 4, 0xff405d9aL)
        }
    }
    val noFile = remember { MutableStateFlow(MediaFileState(0)) }
    val noEmoji = remember { MutableStateFlow<CustomEmoji?>(null) }
    var selected by remember { mutableStateOf<ChatPreview?>(null) }
    val chat = selected
    BackHandler(enabled = chat != null) { selected = null }
    Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Text(chat?.title ?: "Synthetic chat list", Modifier.padding(12.dp))
            if (chat == null) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("bg_profile_chat_list")) {
                    items(chats, key = { it.id }) { row ->
                        Box(Modifier.fillMaxWidth().testTag("bg_profile_chat_${row.id}")) {
                            ChatListItem(row, { noFile }, {}, onClick = { selected = row }, observeCustomEmoji = { noEmoji })
                        }
                    }
                }
            } else {
                val history = remember(chat.id) {
                    List(500) { n ->
                        ChatMessage(n.toLong() + 1, chat.id,
                            "Local fixture message ${n + 1}. ${if (n % 3 == 0) "Second sentence." else ""}",
                            "12:00", isOutgoing = n % 2 == 0, senderName = "Fixture")
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("bg_profile_history")) {
                    items(history, key = { it.id }) { message ->
                        Box(Modifier.fillMaxWidth().testTag("bg_profile_message_${message.id}")) {
                            MessageBubble(
                                message, { noFile }, {}, isRead = true, onOpen = {}, onReaction = { _, _ -> },
                                observeCustomEmoji = { noEmoji }, showSenderHeader = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
