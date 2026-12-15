package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.R
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.RecentEmojiHistory
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.playback.LocalPlaybackAccountId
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class RecentEmojiPanelScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun emptyRecentsRestoreOnlyOnRequestAndDiscardAnOldAccountsResult() {
        val account = mutableStateOf("recent-original")
        val response = CompletableDeferred<RecentEmojiHistory>()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        RecentEmojiStore.clearAccount(context, "recent-original")
        RecentEmojiStore.clearAccount(context, "recent-switched")
        var requests = 0
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override suspend fun recoverRecentEmoji(unicodeLimit: Int, customLimit: Int): Result<RecentEmojiHistory> {
                requests++
                return Result.success(response.await())
            }
        }
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(LocalPlaybackAccountId provides account.value) {
                    StickerPanelHost(
                        conversation = repository,
                        chatId = 12L,
                        replyId = null,
                        forumTopicId = 0L,
                        observeFile = { MutableStateFlow(MediaFileState(it)) },
                        downloadFile = {},
                        scope = rememberCoroutineScope(),
                        composerReserve = 0.dp,
                        keyboardHeightHint = 0.dp,
                        onReplyConsumed = {},
                        onAnimationAttach = {},
                        onStickerOptions = {},
                        onSendError = {},
                        onInsertEmoji = {},
                        onInsertCustomEmoji = {},
                        savedMessages = false,
                        onDeleteBackward = {},
                        onClose = {}
                    )
                }
            }
        }
        fun openEmoji() = compose.onNodeWithText(context.getString(R.string.sticker_panel_tab_emoji)).performClick()
        fun openMenu() = compose.onNodeWithContentDescription(context.getString(R.string.emoji_recent_options)).performClick()
        val restoreLabel = context.getString(R.string.emoji_restore_recent)
        openEmoji()
        openMenu()
        compose.onNodeWithText(restoreLabel).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.emoji_clear_recent)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, requests) }
        if (java.lang.Boolean.getBoolean("roborazzi.test.compare")) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/recent-emoji-menu-light.png")
        }

        compose.onNodeWithText(restoreLabel).performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            account.value = "recent-switched"
        }
        compose.waitForIdle()
        compose.runOnIdle { response.complete(RecentEmojiHistory(listOf("🎉"), listOf(21L))) }
        compose.runOnIdle {
            assertEquals(emptyList<String>(), RecentEmojiStore(context, "recent-original").load())
            assertEquals(emptyList<String>(), RecentEmojiStore(context, "recent-switched").load())
        }

        openEmoji()
        openMenu()
        compose.onNodeWithText(restoreLabel).performClick()
        compose.onNodeWithText(context.getString(R.string.emoji_restore_recent_done)).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, requests)
            val restored = RecentEmojiStore(context, "recent-switched")
            assertEquals(listOf("🎉"), restored.load())
            assertEquals(listOf(21L), restored.loadCustom())
        }
    }
}
