package com.beykus.beygram

import android.util.Log
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.presence.LastSeenSettingsStore
import com.beykus.beygram.data.settings.ChatListStorySettingsStore
import com.beykus.beygram.data.settings.StealthSettingsStore
import com.beykus.beygram.data.settings.StealthStorage
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibRuntimeStatus
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.data.vpn.VpnBackend
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.ChatStories
import com.beykus.beygram.domain.model.StoryPreview
import com.beykus.beygram.domain.model.TelegramChatFolders
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.MainTabPreferences
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.notifications.NotificationRuntime
import com.beykus.beygram.ui.components.MainTabPageTagPrefix
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Test-only baseline. Real phone navigation, no TDLib JNI, account, network or live latency claims. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class ChatsStoryRefreshBaselineTest {
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<BeyGramApplication>()
    private val stealthStore = StealthSettingsStore(object : StealthStorage {
        override fun entries(): Map<String, *> = emptyMap<String, Any>()
        override fun replace(values: Map<String, Any>): Boolean = true
    })
    private val chat = ChatPreview(
        id = 41L, title = "Synthetic chat", initials = "SC",
        lastMessage = UiText.Raw("Cached chat message"), lastMessageTime = "",
        unreadCount = 0, avatarColorArgb = 0L,
    )
    private val addStoryDescription get() = app.getString(R.string.stories_a11y_add)
    private val chatsPage = "$MainTabPageTagPrefix-${MainTab.Chats.name}"

    @Test fun visibleCachedStoriesStillRefreshOnEveryRootTabReturn() = verify(visible = true)

    @Test fun hiddenStoriesStillRefreshOnEveryRootTabReturn() = verify(visible = false)

    private fun verify(visible: Boolean) {
        val store = ChatListStorySettingsStore.getInstance(app)
        val oldVisibility = store.visible.value
        val tabs = MainTabPreferences(app)
        val oldTabs = tabs.load()
        store.setVisible(visible)
        tabs.save(TabVisibility())
        // Enough authors to avoid hitting pagination at the start without a horizontal gesture.
        val entries = List(12) { index ->
            ChatStories(
                chatId = 100L + index, title = "Cached author $index", initials = "CA",
                avatarColorArgb = 0L, stories = listOf(StoryPreview(1, 1L)),
            )
        }
        val storyFlow = MutableStateFlow(entries)
        val refreshes = AtomicInteger()
        val pagination = AtomicInteger()
        val actual = mutableListOf<Int>()
        val repository = object : TelegramRepository by UnavailableTelegramRepository() {
            override val authState = MutableStateFlow<AuthState>(AuthState.Ready)
            override val connectionState = MutableStateFlow(TelegramConnectionState.Connected)
            override val chats = MutableStateFlow(listOf(chat)).asStateFlow()
            override val chatFolders = MutableStateFlow(TelegramChatFolders(initialized = true))
            override val activeStories = storyFlow.asStateFlow()
            override fun observeChat(chatId: Long) = MutableStateFlow(chat.takeIf { it.id == chatId }).asStateFlow()
            override suspend fun loadChat(chatId: Long) = Result.success(Unit)
            // While a refresh is pending or unchanged, the cache stays available; updates arrive separately.
            override fun refreshActiveStories() { refreshes.incrementAndGet() }
            override fun loadMoreActiveStories() { pagination.incrementAndGet() }
        }

        fun assertList(expectedRefreshes: Int, firstStory: ChatStories = entries.first()) {
            compose.waitForIdle()
            tab(R.string.tabs_chats).assertIsSelected()
            compose.onNodeWithTag(chatsPage).assertIsDisplayed()
            compose.onNode(hasText(chat.title) and hasAnyAncestor(hasTestTag(chatsPage))).assertIsDisplayed()
            val unread = app.getString(R.string.stories_a11y_author_unread, firstStory.title)
            if (visible) {
                compose.onNodeWithContentDescription(addStoryDescription).assertIsDisplayed()
                compose.onNodeWithContentDescription(unread).assertIsDisplayed()
            } else {
                compose.onNodeWithContentDescription(addStoryDescription).assertDoesNotExist()
                compose.onNodeWithContentDescription(unread).assertDoesNotExist()
            }
            compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and
                    hasAnyAncestor(hasTestTag(chatsPage))
            ).assertDoesNotExist()
            compose.runOnIdle {
                actual += refreshes.get()
                Log.i("ChatsStoryBaseline", "visible=$visible refreshTotals=$actual pagination=${pagination.get()}")
                assertEquals("refreshes after stable Chats page; visible=$visible; totals=$actual",
                    expectedRefreshes, refreshes.get())
                assertEquals("Warm refresh is not horizontal pagination", 0, pagination.get())
            }
        }

        try {
            showApp(repository)
            assertList(expectedRefreshes = 1)
            repeat(3) { returnIndex ->
                tab(R.string.settings_title).performClick()
                tab(R.string.settings_title).assertIsSelected()
                compose.onNodeWithTag("$MainTabPageTagPrefix-Settings").assertIsDisplayed()
                compose.onNodeWithText(app.getString(R.string.settings_page_appearance)).assertExists()
                compose.onNodeWithTag(chatsPage).assertDoesNotExist()
                compose.runOnIdle { assertEquals(1 + returnIndex, refreshes.get()) }
                tab(R.string.tabs_chats).performClick()
                assertList(expectedRefreshes = 2 + returnIndex)
            }

            // Incoming TDLib-like update is independent of root-tab refresh, and remains unread.
            val incoming = entries.first().copy(title = "Updated author", stories = listOf(StoryPreview(2, 2L)))
            compose.runOnIdle { storyFlow.value = listOf(incoming) + entries.drop(1) }
            assertList(expectedRefreshes = 4, firstStory = incoming)

            compose.onNodeWithText(chat.title).performClick()
            compose.onNodeWithTag(chatsPage).assertDoesNotExist()
            compose.onNodeWithText(chat.title).assertIsDisplayed()
            compose.runOnIdle { assertEquals("Chat overlay does not remount Chats", 4, refreshes.get()) }
            pressBack()
            assertList(expectedRefreshes = 4, firstStory = incoming)
        } finally {
            store.setVisible(oldVisibility)
            tabs.save(oldTabs)
        }
    }

    private fun tab(title: Int) = compose.onNode(
        hasText(app.getString(title)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    )

    private fun showApp(repository: TelegramRepository) {
        val unavailable = TdLibRuntimeStatus.Missing("Synthetic test session")
        val vpn = VpnBackend.getInstance(
            app, repository.connectionState, app.applicationScope,
            repository::setMihomoProxyEnabled, repository::isMihomoProxyEnabled
        )
        compose.setContent {
            BeyGramTheme {
                BeyGramAppContent(
                    legacyRepository = repository,
                    tdLibReadiness = TdLibReadiness(false, unavailable, unavailable),
                    appearance = AppearanceConfig(),
                    onAppearanceChange = {},
                    notificationRuntime = NotificationRuntime.get(app),
                    vpnBackend = vpn,
                    recordingSettings = VideoMessageSettingsStore(app),
                    lastSeenSettings = LastSeenSettingsStore(app),
                    notificationRequest = null,
                    onNotificationHandled = {},
                    incomingShare = null,
                    onIncomingShareHandled = {},
                    pendingDeepLink = null,
                    onDeepLinkBound = { _, _ -> },
                    onDeepLinkHandled = {},
                    onSecureScreenChange = {},
                    locked = false,
                    stealthStoreForRepository = { if (it === repository) stealthStore else null }
                )
            }
        }
    }
}
