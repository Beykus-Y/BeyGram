package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.model.ChatMembersPage
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessageSearchPage
import com.beykus.beygram.domain.model.ProfileMember
import com.beykus.beygram.domain.model.ProfileMemberRole
import com.beykus.beygram.domain.model.SharedMediaKind
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
class ProfileAttachmentSectionsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun threePrimaryKindsAreVisibleAtRegularWidthWithoutSelectingOrLoadingAnything() {
        val actions = mutableListOf<SharedMediaKind>()
        compose.setContent {
            BeyGramTheme {
                Box(Modifier.width(360.dp)) {
                    ProfileAttachmentTabs(SharedMediaKind.entries, null, null, onSelect = { actions += it })
                }
            }
        }
        listOf("media", "files", "links").forEach { kind ->
            compose.onNodeWithTag("chat_profile_attachment_" + kind).assertIsDisplayed()
        }
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        compose.onNodeWithTag("chat_profile_attachment_files").performClick()
        compose.runOnIdle { assertEquals(listOf(SharedMediaKind.Files), actions) }
    }

    @Test
    fun largeFontFallbackDoesNotTruncatePrimaryActionsOrAutoSelectOne() {
        val actions = mutableListOf<SharedMediaKind>()
        compose.setContent {
            BeyGramTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.65f)) {
                    Box(Modifier.width(300.dp)) {
                        ProfileAttachmentTabs(SharedMediaKind.entries, null, null, onSelect = { actions += it })
                    }
                }
            }
        }
        compose.onNodeWithTag("chat_profile_attachment_selector").assertIsDisplayed()
        compose.onNodeWithTag("chat_profile_attachment_links").assertDoesNotExist()
        compose.onNodeWithTag("chat_profile_attachment_selector").performClick()
        compose.onNodeWithTag("chat_profile_attachment_links").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(SharedMediaKind.Links), actions) }
    }

    @Test
    fun hostCanSeparateTheStripAndOwnNullSelectionWithoutStartingOrDuplicatingAPage() {
        val selected = mutableStateOf<SharedMediaKind?>(null)
        val access = mutableStateOf(ProfileAttachmentAccess.Ordinary)
        val requested = mutableListOf<SharedMediaKind>()
        compose.setContent {
            BeyGramTheme {
                SharedMediaSection(
                    chatId = 42L, counts = null,
                    load = { kind, _, _ -> requested += kind; Result.success(MessageSearchPage(emptyList(), 0L)) },
                    observeFile = { MutableStateFlow(MediaFileState(it)) }, downloadFile = {},
                    confirmExport = { false }, messageRights = { null },
                    forwardMessage = { _, _ -> Result.failure(IllegalStateException()) }, chats = emptyList(),
                    onContentOpened = {}, onOpenMessage = { _, _ -> }, access = access.value,
                    showAttachmentTabs = false, selectedKind = selected.value, onSelectKind = { selected.value = it },
                )
            }
        }
        compose.onNodeWithTag("chat_profile_attachment_files").assertDoesNotExist()
        compose.runOnIdle { assertTrue(requested.isEmpty()); selected.value = SharedMediaKind.Files }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(SharedMediaKind.Files), requested)
            access.value = ProfileAttachmentAccess.Unknown
            selected.value = SharedMediaKind.Links
        }
        compose.onNodeWithText("Открыть в чате").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(SharedMediaKind.Files), requested) }
    }

    @Test
    fun sameSelectedCategoryCancelsOldAccessAndLoadsEachNewAllowedWindowExactlyOnce() {
        val selected = mutableStateOf<SharedMediaKind?>(null)
        val access = mutableStateOf(ProfileAttachmentAccess.Ordinary)
        val loads = mutableListOf<ProfileAttachmentAccess>()
        var abandoned = 0
        fun document(id: Long, name: String) = ChatMessage(id, 74L, "", "12:04", false,
            media = MessageMedia(MediaKind.Document, fileId = id.toInt(), fileName = name))
        compose.setContent {
            BeyGramTheme {
                SharedMediaSection(
                    chatId = 74L, counts = null,
                    load = { kind, anchor, newer ->
                        assertEquals(SharedMediaKind.Files, kind)
                        assertEquals(0L, anchor)
                        assertFalse(newer)
                        loads += access.value
                        if (loads.size == 1) {
                            try {
                                awaitCancellation()
                            } catch (_: CancellationException) {
                                abandoned++
                                // Deliberately model an adapter returning a stale Result on cancellation.
                                Result.success(MessageSearchPage(listOf(document(80L, "retired attachment")), 0L))
                            }
                        } else {
                            val item = if (access.value == ProfileAttachmentAccess.Protected)
                                document(81L, "restricted fixture name") else document(82L, "new ordinary attachment")
                            Result.success(MessageSearchPage(listOf(item), 0L))
                        }
                    },
                    observeFile = { MutableStateFlow(MediaFileState(it)) }, downloadFile = {},
                    confirmExport = { false }, messageRights = { null },
                    forwardMessage = { _, _ -> Result.failure(IllegalStateException()) }, chats = emptyList(),
                    onContentOpened = {}, onOpenMessage = { _, _ -> }, access = access.value,
                    showAttachmentTabs = false, selectedKind = selected.value, onSelectKind = { selected.value = it },
                )
            }
        }
        compose.runOnIdle { assertTrue(loads.isEmpty()); selected.value = SharedMediaKind.Files }
        compose.runOnIdle {
            assertEquals(listOf(ProfileAttachmentAccess.Ordinary), loads)
            access.value = ProfileAttachmentAccess.Protected // The category deliberately stays Files.
        }
        compose.onNodeWithTag("chat_profile_attachment_restricted").assertIsDisplayed()
        compose.onNodeWithText("restricted fixture name").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, abandoned)
            assertEquals(listOf(ProfileAttachmentAccess.Ordinary, ProfileAttachmentAccess.Protected), loads)
            access.value = ProfileAttachmentAccess.Unknown
        }
        compose.onNodeWithTag("chat_profile_attachment_restricted").assertDoesNotExist()
        compose.onNodeWithText("Открыть в чате").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, loads.size)
            access.value = ProfileAttachmentAccess.Ordinary
        }
        compose.onNodeWithText("new ordinary attachment", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("retired attachment", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(ProfileAttachmentAccess.Ordinary, ProfileAttachmentAccess.Protected,
                ProfileAttachmentAccess.Ordinary), loads)
        }
    }

    @Test
    fun shortHostUsesOneSelectorEvenAtWideDefaultFont() {
        compose.setContent {
            BeyGramTheme {
                Box(Modifier.width(360.dp)) {
                    SharedMediaSection(
                        chatId = 71L, counts = null,
                        load = { _, _, _ -> error("The fallback must not start a search on entry") },
                        observeFile = { MutableStateFlow(MediaFileState(it)) }, downloadFile = {},
                        confirmExport = { false }, messageRights = { null },
                        forwardMessage = { _, _ -> Result.failure(IllegalStateException()) }, chats = emptyList(),
                        onContentOpened = {}, onOpenMessage = { _, _ -> }, access = ProfileAttachmentAccess.Ordinary,
                        compactAttachmentTabs = true,
                    )
                }
            }
        }
        compose.onNodeWithTag("chat_profile_attachment_selector").assertIsDisplayed()
        compose.onNodeWithTag("chat_profile_attachment_files").assertDoesNotExist()
        compose.onNodeWithTag("chat_profile_attachment_more").assertDoesNotExist()
    }

    @Test
    fun sectionStartsNoQueryAndUnknownAccessDoesNotRetrieveAnAttachmentPage() {
        val access = mutableStateOf(ProfileAttachmentAccess.Unknown)
        val requested = mutableListOf<SharedMediaKind>()
        compose.setContent {
            BeyGramTheme {
                SharedMediaSection(
                    chatId = 41L, counts = null,
                    load = { kind, _, _ -> requested += kind; Result.success(MessageSearchPage(emptyList(), 0L)) },
                    observeFile = { error("text-link fixture must not read a file") },
                    downloadFile = { error("text-link fixture must not download") },
                    confirmExport = { false }, messageRights = { null },
                    forwardMessage = { _, _ -> Result.failure(IllegalStateException()) }, chats = emptyList(),
                    onContentOpened = {}, onOpenMessage = { _, _ -> }, access = access.value,
                )
            }
        }
        compose.runOnIdle { assertEquals(emptyList<SharedMediaKind>(), requested) }
        compose.onNodeWithTag("chat_profile_attachment_links").performClick()
        compose.onNodeWithText("Открыть в чате").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<SharedMediaKind>(), requested); access.value = ProfileAttachmentAccess.Ordinary }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(SharedMediaKind.Links), requested) }
    }

    @Test
    fun protectedRowDoesNotEvaluateAnyInlineFileOrRightsCallbacksAndReturnsToCanonicalMessage() {
        val routed = mutableListOf<Long>()
        val secret = MessageMedia(MediaKind.Document, fileId = 12, fileName = "internal-name")
        val item = ChatMessage(33L, 44L, "fixture", "12:04", false, media = secret)
        assertFalse(ProfileAttachmentAccess.fromProtected(null).allowsInlineMessage(item))
        assertFalse(ProfileAttachmentAccess.fromProtected(true).allowsInlineMessage(item))
        assertTrue(ProfileAttachmentAccess.fromProtected(false).allowsInlineMessage(item))
        assertFalse(ProfileAttachmentAccess.Ordinary.allowsInlineMessage(item.copy(media = secret.copy(isSecretChat = true))))
        compose.setContent {
            BeyGramTheme {
                SharedMediaRowItem(
                    kind = SharedMediaKind.Files, chatId = 44L, message = item,
                    observeFile = { error("restricted row read a file") },
                    downloadFile = { error("restricted row downloaded") },
                    confirmExport = { error("restricted row reached export") },
                    onContentOpened = { error("restricted row marked viewed") },
                    onOpenMessage = { routed += it },
                    protectedContent = true,
                )
            }
        }
        compose.onNodeWithText("internal-name").assertDoesNotExist()
        compose.onNodeWithTag("chat_profile_attachment_restricted").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(33L), routed) }
    }

    @Test
    fun revokingPermissionRetiresInflightPagerAndBecomingAllowedStartsFresh() {
        val allowed = mutableStateOf(true)
        val offsets = mutableListOf<Int>()
        var retired = 0
        val staff = ProfileMember(8L, "Sample owner", ProfileMemberRole.Owner, false, false, "", null, 0xff7560ce)
        compose.setContent {
            BeyGramTheme {
                ChatMembersScreen(
                    loadPage = { offset, _ ->
                        offsets += offset
                        if (offsets.size == 1) {
                            try { awaitCancellation() } finally { retired++ }
                        }
                        Result.success(ChatMembersPage(1, listOf(staff), 1))
                    },
                    observeFile = { MutableStateFlow(MediaFileState(it)) }, downloadFile = {},
                    onOpenUser = {}, onBack = {}, canListMembers = allowed.value,
                )
            }
        }
        compose.runOnIdle { assertEquals(listOf(0), offsets); allowed.value = false }
        compose.onNodeWithText("Список участников скрыт").assertIsDisplayed()
        compose.onNodeWithText("Sample owner").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, retired)
            assertEquals(listOf(0), offsets)
            allowed.value = true
        }
        compose.onNodeWithText("Sample owner", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(0, 0), offsets) }
    }
}
