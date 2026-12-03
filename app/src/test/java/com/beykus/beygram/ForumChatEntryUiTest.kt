package com.beykus.beygram

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.presence.LastSeenSettingsStore
import com.beykus.beygram.data.settings.StealthSettingsStore
import com.beykus.beygram.data.settings.StealthStorage
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibRuntimeStatus
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.data.vpn.VpnBackend
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.ForumTopic
import com.beykus.beygram.domain.model.ForumTopicsPage
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.notifications.NotificationRuntime
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "ru-w360dp-h720dp-xhdpi")
class ForumChatEntryUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<BeyGramApplication>()
    private val stealthStore = StealthSettingsStore(object : StealthStorage {
        override fun entries(): Map<String, *> = emptyMap<String, Any>()
        override fun replace(values: Map<String, Any>): Boolean = true
    })

    @Test
    fun privateChatOpensChatScreenWithoutRequestingForumTopics() {
        val chat = ChatPreview(
            id = 41L,
            title = "Synthetic private chat",
            initials = "SP",
            lastMessage = UiText.Raw(""),
            lastMessageTime = "",
            unreadCount = 0,
            avatarColorArgb = 0L
        )
        val topicRequests = AtomicInteger()
        val repository = object : TelegramRepository by UnavailableTelegramRepository() {
            override val authState = MutableStateFlow<AuthState>(AuthState.Ready)
            override val chats = MutableStateFlow(listOf(chat)).asStateFlow()
            override fun observeChat(chatId: Long) = MutableStateFlow(chat.takeIf { it.id == chatId }).asStateFlow()
            override suspend fun loadChat(chatId: Long) = Result.success(Unit)
            override suspend fun forumTopicsPage(
                chatId: Long,
                query: String,
                onPage: (ForumTopicsPage) -> Unit
            ): Result<ForumTopicsPage?> {
                topicRequests.incrementAndGet()
                return Result.success(null)
            }
        }
        showApp(repository)

        compose.onNodeWithText(app.getString(R.string.tabs_chats)).performClick()
        compose.onNodeWithText(chat.title).performClick()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.forum_topics_loading)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, topicRequests.get()) }
    }

    @Test
    fun visibleTopicsStayOnScreenWhileReturningToListRefreshIsPending() {
        val chat = ChatPreview(
            id = 42L,
            title = "Synthetic forum",
            initials = "SF",
            lastMessage = UiText.Raw(""),
            lastMessageTime = "",
            unreadCount = 0,
            avatarColorArgb = 0L,
            isGroup = true,
            isForum = true
        )
        val page = ForumTopicsPage(listOf(ForumTopic(9L, "Kept topic")), totalCount = 1, isComplete = true)
        val topicRequests = AtomicInteger()
        val refreshStarted = CompletableDeferred<Unit>()
        val finishRefresh = CompletableDeferred<ForumTopicsPage?>()
        val repository = object : TelegramRepository by UnavailableTelegramRepository() {
            override val authState = MutableStateFlow<AuthState>(AuthState.Ready)
            override val chats = MutableStateFlow(listOf(chat)).asStateFlow()
            override fun observeChat(chatId: Long) = MutableStateFlow(chat.takeIf { it.id == chatId }).asStateFlow()
            override suspend fun loadChat(chatId: Long) = Result.success(Unit)
            override suspend fun forumTopicsPage(
                chatId: Long,
                query: String,
                onPage: (ForumTopicsPage) -> Unit
            ): Result<ForumTopicsPage?> {
                if (topicRequests.incrementAndGet() == 1) return Result.success(page)
                refreshStarted.complete(Unit)
                return Result.success(finishRefresh.await())
            }
        }
        showApp(repository)

        compose.onNodeWithText(app.getString(R.string.tabs_chats)).performClick()
        compose.onNodeWithText(chat.title).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Kept topic").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Kept topic").assertIsDisplayed()
        compose.onNodeWithText("Kept topic").performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        compose.waitUntil(5_000) { refreshStarted.isCompleted }

        compose.onNodeWithText("Kept topic").assertIsDisplayed()
        finishRefresh.complete(page)
        compose.waitForIdle()
    }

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
