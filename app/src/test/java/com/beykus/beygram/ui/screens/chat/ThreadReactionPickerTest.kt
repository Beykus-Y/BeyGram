package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class ThreadReactionPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyOffersReactionsForTheCurrentOwningChat() {
        var chatId by mutableLongStateOf(1)
        var picked: ReactionOption? = null
        val secondOptions = CompletableDeferred<List<ReactionOption>>()
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override suspend fun availableReactions(chatId: Long, messageId: Long): Result<List<ReactionOption>> =
                Result.success(if (chatId == 1L) listOf(ReactionOption("👍")) else secondOptions.await())
        }
        compose.setContent {
            BeyGramTheme {
                ThreadReactionPicker(
                    repository, chatId, ChatMessage(42, chatId, "", "", false),
                    { MutableStateFlow(MediaFileState(it)) }, {}, { picked = it }, {}
                )
            }
        }
        compose.onNodeWithContentDescription("👍", substring = true).assertExists()
        compose.runOnIdle { chatId = 2 }
        compose.onNodeWithContentDescription("👍", substring = true).assertDoesNotExist()
        compose.runOnIdle { secondOptions.complete(listOf(ReactionOption("🎉"))) }
        compose.onNodeWithContentDescription("🎉", substring = true).performClick()
        compose.runOnIdle { assertEquals(ReactionOption("🎉"), picked) }
    }
}
