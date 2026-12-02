package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.R
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.CustomEmojiSetBrief
import com.beykus.beygram.domain.model.CustomReactionAccess
import com.beykus.beygram.domain.model.MessageReactionOptions
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
            override suspend fun messageReactionOptions(chatId: Long, messageId: Long): Result<MessageReactionOptions> =
                Result.success(MessageReactionOptions(if (chatId == 1L) listOf(ReactionOption("👍")) else secondOptions.await()))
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

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun premiumPickerOpensInstalledPacksWithoutListedCustomReactions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var picked: ReactionOption? = null
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override suspend fun messageReactionOptions(chatId: Long, messageId: Long) =
                Result.success(MessageReactionOptions(listOf(ReactionOption("👍")), CustomReactionAccess.Allowed))

            override suspend fun installedCustomEmojiSets() =
                Result.success(listOf(CustomEmojiSetBrief(70L, "Test pack", covers = listOf(88L))))

            override suspend fun customEmojiSetIds(setId: Long) = Result.success(listOf(99L))
        }
        compose.setContent {
            BeyGramTheme(darkTheme = true) {
                ThreadReactionPicker(
                    repository, 1L, ChatMessage(42L, 1L, "", "", false),
                    { MutableStateFlow(MediaFileState(it)) }, {}, { picked = it }, {}
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.premium_title)).performClick()
        compose.onNodeWithText("Test pack").performClick()
        val custom = context.getString(R.string.chat_reaction_custom_pick_description)
        compose.onNodeWithContentDescription(custom).performClick()
        compose.runOnIdle { assertEquals(ReactionOption("", 99L), picked) }
        if (java.lang.Boolean.getBoolean("roborazzi.test.compare")) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/reactions-premium-dark.png")
        }
    }

}
