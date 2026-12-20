package com.beykus.beygram.ui.screens.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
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
    fun onlyTelegramSourceChecksDownloadedTracks() {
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
        val detail = mutableStateOf<String?>(null)
        val files = (101..104).associateWith { id ->
            MutableStateFlow(MediaFileState(id, localPath = if (id == 104) null else app.cacheDir.resolve("offline-$id.mp3").path))
        }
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

            override fun observeFile(fileId: Int) = files[fileId] ?: MutableStateFlow(MediaFileState(fileId))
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
                    val playlistId = detail.value
                    when {
                        !visible.value -> Text("Music outside viewport")
                        playlistId != null -> MusicPlaylistScreen(
                            accountId = ACCOUNT, telegram = repo, playlistId = playlistId,
                            onBack = { detail.value = null }, onSearch = {},
                        )
                        else -> MyMusicScreen(
                            accountId = ACCOUNT, telegram = repo, onBack = {}, onSearch = {},
                            onOpenPlaylist = { routes.add(it); detail.value = it }, previewProviderHosts = preview,
                        )
                    }
                }
            }

            fun providerEntry() {
                compose.runOnIdle { visible.value = true }
                compose.onNodeWithTag("advanced_music_source_provider").assertIsSelected()
                compose.onNodeWithText("Offline Yandex shelf").assertIsDisplayed()
                compose.runOnIdle { assertTrue("A provider screen must not read Telegram messages", lookups.isEmpty()) }
            }

            assertTrue(lookups.isEmpty())
            providerEntry()
            compose.runOnIdle { visible.value = false }
            compose.onNodeWithText("Music outside viewport").assertIsDisplayed()
            providerEntry()

            fun selectSource(source: MusicHomeSource) {
                // In this fixture both Telegram and Yandex are at the leading end of the rail.
                // Reveal them before clicking: clipped tabs intentionally ignore clicks.
                val rail = compose.onNodeWithTag("advanced_music_sources")
                val scroll = rail.fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
                if (scroll != null && scroll.value() > 0f) {
                    rail.performSemanticsAction(SemanticsActions.ScrollBy) { it(-500f, 0f) }
                }
                val tab = compose.onNodeWithTag("advanced_music_source_${source.storageKey}")
                tab.assertIsDisplayed().performClick()
                tab.assertIsSelected()
            }
            selectSource(MusicHomeSource.Telegram)
            compose.onNodeWithText("Offline Yandex shelf").assertDoesNotExist()
            val downloaded = app.getString(R.string.music_section_downloaded)
            compose.onNodeWithText(downloaded).assertIsDisplayed()
            // Explicitly settle composition/host work before observing the effect rather than waiting on a counter alone.
            compose.waitForIdle()
            compose.waitUntil(10_000) { lookups.size >= 4 }
            compose.runOnIdle { assertEquals(listOf(101L, 102L, 103L, 104L), lookups.toList().sorted()) }
            compose.onNode(hasText(downloaded) and hasText("3")).assertIsDisplayed()

            // A source round trip stays inside this mounted screen. Evict a file while Telegram is hidden.
            selectSource(MusicHomeSource.Provider)
            compose.onNodeWithText("Offline Yandex shelf").assertIsDisplayed()
            compose.onNodeWithText(downloaded).assertDoesNotExist()
            compose.runOnIdle {
                files.getValue(103).value = MediaFileState(103)
                assertEquals("Leaving Telegram does not query messages", 4, lookups.size)
            }
            selectSource(MusicHomeSource.Telegram)
            compose.onNodeWithText("Offline Yandex shelf").assertDoesNotExist()
            compose.onNode(hasText(downloaded) and hasText("2")).assertIsDisplayed()
            compose.runOnIdle { assertEquals("Returning to Telegram does not query messages again", 4, lookups.size) }

            // The same observer also tracks completion while Telegram is shown.
            compose.runOnIdle {
                files.getValue(103).value = MediaFileState(103, localPath = app.cacheDir.resolve("offline-103.mp3").path)
            }
            compose.onNode(hasText(downloaded) and hasText("3")).assertIsDisplayed()
            compose.runOnIdle { assertEquals("File-state updates do not need another message lookup", 4, lookups.size) }

            compose.onNode(hasText(downloaded) and hasText("3")).performClick()
            compose.onNodeWithText("Offline track 103").assertIsDisplayed()
            compose.onNodeWithText("Offline track 104").assertDoesNotExist()
            compose.runOnIdle { assertEquals(listOf(MusicCollectionKind.Downloaded.id), routes.toList()) }
            println("MUSIC_REPEAT_PROOF real_advanced_screen provider_cold=0 provider_warm=0 " +
                "telegram_first=4 telegram_yandex_telegram_additional=0 " +
                "downloaded_count=3/2/3 downloaded_route_and_filter=ok")
        } catch (failure: Throwable) {
            println("MUSIC_REPEAT_DIAGNOSTIC active=${library.activeAccountId} ready=${library.isLoaded.value} " +
                "origins=${library.library.value.favorites?.tracks.orEmpty().map { it.origin?.messageId }} lookups=${lookups.toList()}")
            runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 5) }.onSuccess { println(it) }
            throw failure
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
