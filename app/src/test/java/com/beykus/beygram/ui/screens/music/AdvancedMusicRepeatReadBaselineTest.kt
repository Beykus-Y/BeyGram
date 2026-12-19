package com.beykus.beygram.ui.screens.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.BeyGramApplication
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.music.MUSIC_FAVORITES_PLAYLIST_ID
import com.beykus.beygram.data.music.MusicLibraries
import com.beykus.beygram.data.music.MusicOutcome
import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.resolveTokens
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Measures repository calls at the real Advanced screen boundary, not network activity or frame timing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "en-rUS-w480dp-h880dp-xhdpi")
class AdvancedMusicRepeatReadBaselineTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun providerColdAndWarmEntriesRunHiddenTelegramScan() {
        val app = ApplicationProvider.getApplicationContext<BeyGramApplication>()
        val library = MusicLibraries.get(app)
        val oldMode = MusicHomeModeStore.read(app)
        val oldOwner = library.activeAccountId
        val entries = (101L..104L).map { id ->
            PlaylistTrack(
                itemId = "test-$id", title = "Offline track $id", performer = "Offline artist", album = "",
                durationSeconds = 120, origin = PlaybackOrigin(CHAT_ID, id, ACCOUNT), addedAt = 1_000L + id,
            )
        }
        val visible = mutableStateOf(false)
        val lookups = ConcurrentLinkedQueue<Long>()
        val routes = ConcurrentLinkedQueue<String>()
        val chat = ChatPreview(
            id = CHAT_ID, title = "Offline music messages", initials = "OM",
            lastMessage = UiText.Raw(""), lastMessageTime = "", unreadCount = 0, avatarColorArgb = 0L,
        )
        val repo = object : TelegramRepository by UnavailableTelegramRepository() {
            override fun observeChat(chatId: Long) =
                MutableStateFlow<ChatPreview?>(chat.takeIf { chatId == CHAT_ID })

            override suspend fun singleMessage(chatId: Long, messageId: Long): Result<ChatMessage> {
                check(chatId == CHAT_ID && messageId in 101L..104L) { "Non-fixture message lookup" }
                lookups.add(messageId)
                return Result.success(ChatMessage(
                    id = messageId, chatId = chatId, text = "", time = "", isOutgoing = false,
                    media = MessageMedia(MediaKind.Audio, fileId = messageId.toInt(), fileName = "offline.mp3"),
                ))
            }

            override fun observeFile(fileId: Int) = MutableStateFlow(
                MediaFileState(fileId, localPath = if (fileId == 104) null else app.cacheDir.resolve("offline-$fileId.mp3").path)
            )
        }

        try {
            MusicHomeModeStore.write(app, MusicHomeMode.Advanced)
            runBlocking {
                library.setActiveAccount(ACCOUNT)
                check(library.addTracks(MUSIC_FAVORITES_PLAYLIST_ID, entries) is MusicOutcome.Done)
            }
            val appearance = AppearanceConfig()
            val preview = AdvancedMusicPreviewHosts(OfflineHost("Yandex"), OfflineHost("SoundCloud"), MusicHomeSource.Provider)
            compose.setContent {
                BeyGramTheme(darkTheme = false, tokens = resolveTokens(appearance, systemDark = false),
                    design = rememberDesign(appearance)) {
                    if (visible.value) MyMusicScreen(
                        accountId = ACCOUNT, telegram = repo, onBack = {}, onSearch = {},
                        onOpenPlaylist = { routes.add(it) }, previewProviderHosts = preview,
                    ) else Text("Music outside viewport")
                }
            }

            fun providerEntry(expected: Int) {
                compose.runOnIdle { visible.value = true }
                compose.onNodeWithText("Offline Yandex shelf").assertIsDisplayed()
                compose.waitUntil(10_000) { lookups.size >= expected }
                compose.runOnIdle { assertEquals(expected, lookups.size) }
            }

            assertTrue(lookups.isEmpty())
            providerEntry(4)
            assertEquals(listOf(101L, 102L, 103L, 104L), lookups.toList().sorted())
            compose.runOnIdle { visible.value = false }
            compose.onNodeWithText("Music outside viewport").assertIsDisplayed()
            providerEntry(8)
            assertEquals(listOf(101L, 102L, 103L, 104L), lookups.toList().drop(4).sorted())

            // Exercise the real Advanced source switch; the Downloaded tile is not part of either provider shelf.
            compose.onNodeWithText(app.getString(R.string.music_source_telegram)).performClick()
            compose.onNode(hasText(app.getString(R.string.music_section_downloaded)) and hasText("3")).performClick()
            compose.runOnIdle {
                assertEquals(8, lookups.size) // The Telegram switch consumes the scan already spent on the provider.
                assertEquals(listOf(MusicCollectionKind.Downloaded.id), routes.toList())
            }
            println("MUSIC_REPEAT_BASELINE real_advanced_screen provider_cold=4 provider_warm=4 " +
                "telegram_transition=0 downloaded_count=3 downloaded_route=ok")
        } finally {
            visible.value = false
            MusicHomeModeStore.write(app, oldMode)
            runBlocking {
                library.clearAccount(ACCOUNT)
                if (oldOwner != null) library.setActiveAccount(oldOwner)
            }
        }
    }

    private class OfflineHost(private val label: String) : ProviderMusicHost {
        @Composable override fun tabLabel() = label
        @Composable override fun rememberLibraryAccount() = MusicProviderAccount("fixture", "Offline", true)
        @Composable override fun isRefreshing() = false
        override fun refresh() = error("No live provider access")
        @Composable override fun SearchResults(query: String, onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
            limit: Int?, onMore: (() -> Unit)?) = Unit
        @Composable override fun CollectionScreen(ref: String, onBack: () -> Unit, onOpenCollection: (String) -> Unit) = Unit
        override fun albumRef(albumId: String) = albumId
        override fun artistRef(artistId: String) = artistId
        override fun playlistRef(playlist: ProviderPlaylist) = playlist.kind
        override fun LazyListScope.libraryItems(account: MusicProviderAccount?, columns: Int,
            onPlay: ((List<ProviderTrack>, Int) -> Unit)?, onSignIn: () -> Unit,
            onOpenCollection: ((String) -> Unit)?, topInset: Dp) {
            item("offline-provider") { Box(Modifier.padding(top = topInset + 24.dp)) { Text("Offline $label shelf") } }
        }
    }

    private companion object {
        const val ACCOUNT = "advanced-music-repeat-baseline"
        const val CHAT_ID = 41L
    }
}
