package com.beykus.beygram.ui.screens.chats

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.settings.ChatListStorySettingsStore
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ChatStories
import com.beykus.beygram.domain.model.TelegramChatFolders
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.screens.settings.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class ChatListStoriesVisibilityUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun narrowChatList() = verify(compact = true)
    @Test @Config(qualifiers = "en-rUS-w840dp-h720dp-xhdpi") fun wideChatList() = verify(compact = false)

    @Test fun restoredStoryBarCanRequestTheNextPageWhenScrolled() = verify(compact = true, pagination = true)

    @Test fun settingsSwitchUpdatesTheStoredPreference() {
        val context = RuntimeEnvironment.getApplication()
        val store = ChatListStorySettingsStore.getInstance(context)
        store.setVisible(true)
        try {
            compose.setContent { BeyGramTheme {
                SettingsScreen(
                    onNavigationSettings = {}, onAppearance = {}, onLastSeen = {}, onNotifications = {}, onStorage = {},
                    onProxy = {}, onVideoRecording = {}, onDiagnostics = {}, onUpdates = {}, onLanguage = {},
                    onSessions = {}, onSecondaryAccounts = {}, onPrivacy = {}, onAccountSecurity = {}, onAutoDownload = {},
                )
            } }
            compose.onNodeWithText(context.getString(R.string.settings_page_communication))
                .performScrollTo().performClick()
            val setting = compose.onNodeWithText(context.getString(R.string.settings_chat_list_stories))
            setting.performScrollTo().performClick()
            compose.runOnIdle { org.junit.Assert.assertFalse(store.visible.value) }
            setting.performScrollTo().performClick()
            compose.runOnIdle { org.junit.Assert.assertTrue(store.visible.value) }
        } finally { store.setVisible(true) }
    }

    private fun verify(compact: Boolean, pagination: Boolean = false) {
        val context = RuntimeEnvironment.getApplication()
        val store = ChatListStorySettingsStore.getInstance(context)
        store.setVisible(true)
        val description = context.getString(R.string.stories_a11y_add)
        val stories = if (pagination) List(20) { index ->
            ChatStories(chatId = index.toLong() + 1, title = "Story $index", initials = "S", avatarColorArgb = 0L)
        } else emptyList()
        var loadMoreCalls = 0
        try {
            compose.setContent {
                BeyGramTheme {
                    Box(Modifier.width(if (compact) 300.dp else 700.dp).fillMaxHeight()) {
                        ChatsScreen(
                            chats = emptyList(), archivedChats = emptyList(), folderSnapshot = TelegramChatFolders(initialized = true),
                            folderChats = emptyMap(), folderLoadStates = emptyMap(), connectionState = TelegramConnectionState.Connected,
                            accountId = "test", onFolderLoadMore = {}, onPinFolderChat = { _, _, _ -> Result.success(Unit) },
                            onLoadFolder = { Result.failure(IllegalStateException()) }, onSaveFolder = { Result.success(1) },
                            onDeleteFolder = { Result.success(Unit) }, onReorderFolders = { _, _ -> Result.success(Unit) },
                            stories = stories, onLoadMoreStories = { loadMoreCalls++ },
                            myProfile = null, observeFile = { MutableStateFlow(MediaFileState(it)) }, downloadFile = {},
                            onMyProfile = {}, onArchiveClick = {}, onMarkRead = { true }, onMarkUnread = { Result.success(Unit) },
                            onArchive = { true }, onPinChat = { _, _ -> Result.success(Unit) }, onMuteChat = { _, _ -> Result.success(Unit) },
                            onDeleteChat = { Result.success(Unit) }, onNewChat = {}, archiveHidden = false,
                            onArchiveHiddenChange = {}, onChatClick = {}, compactHeader = compact,
                        )
                    }
                }
            }
            compose.onNodeWithContentDescription(description).assertExists()
            capture(if (compact) "narrow-visible" else "wide-visible")
            compose.runOnIdle { store.setVisible(false) }
            compose.onNodeWithContentDescription(description).assertDoesNotExist()
            capture(if (compact) "narrow-hidden" else "wide-hidden")
            if (pagination) compose.runOnIdle { assertEquals(0, loadMoreCalls) }
            compose.runOnIdle { store.setVisible(true) }
            compose.onNodeWithContentDescription(description).assertExists()
            if (pagination) {
                compose.runOnIdle { assertEquals(0, loadMoreCalls) }
                compose.onNode(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
                        hasAnyDescendant(hasText("Story 0")), useUnmergedTree = true
                ).performScrollToIndex(stories.size)
                compose.runOnIdle { assertTrue("Scrolling the restored story bar should request the next page", loadMoreCalls > 0) }
            }
        } finally { store.setVisible(true) }
    }
    private fun capture(name: String) {
        System.getenv("BEYGRAM_CHAT_STORY_CAPTURE_DIR")?.let { dir ->
            compose.onRoot().captureRoboImage(File(dir, "$name.png").also { it.parentFile?.mkdirs() })
        }
    }

}
