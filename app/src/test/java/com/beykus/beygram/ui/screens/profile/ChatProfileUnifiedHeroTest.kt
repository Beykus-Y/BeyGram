package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.canChangeChatProfileSound
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileAudio
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.tokensFor
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatProfileUnifiedHeroTest {
    @get:Rule val compose = createComposeRule()

    private val person = ProfileInfo(id = 7L, title = "Profile", kind = ProfileKind.Person, ownIdentityKnown = true)
    private val chat = ChatPreview(7L, "Profile", "P", UiText.Raw(""), "", 0, 0L)

    @Test
    fun verifiedOrdinaryPeerGetsOnlyTheActionsItsChatAndProfileCanSupport() {
        assertTrue(canOfferProfileHeroGift(person, verifiedHero = true))
        assertFalse(canOfferProfileHeroGift(person, verifiedHero = false))
        assertFalse(canOfferProfileHeroGift(person.copy(isBlocked = true), verifiedHero = true))
        assertFalse(canOfferProfileHeroGift(person.copy(isSelf = true), verifiedHero = true))
        assertFalse(canOfferProfileHeroGift(person.copy(ownIdentityKnown = false), verifiedHero = true))
        assertFalse(canOfferProfileHeroGift(person.copy(kind = ProfileKind.Channel), verifiedHero = true))

        assertTrue(canChangeChatProfileSound(chat, person))
        assertTrue(canChangeChatProfileSound(chat.copy(isGroup = true), person.copy(kind = ProfileKind.Group)))
        assertTrue(canChangeChatProfileSound(chat.copy(isChannel = true), person.copy(kind = ProfileKind.Channel)))
        assertFalse(canChangeChatProfileSound(chat, null))
        assertFalse(canChangeChatProfileSound(chat, person.copy(kind = ProfileKind.Channel)))
        assertFalse(canChangeChatProfileSound(chat.copy(isSecret = true), person))
        assertFalse(canChangeChatProfileSound(chat.copy(hasProtectedContent = true), person))
        assertFalse(canChangeChatProfileSound(chat.copy(isSavedMessages = true), person))
        assertFalse(canChangeChatProfileSound(chat, person.copy(isBlocked = true)))
        assertFalse(canChangeChatProfileSound(chat, person.copy(ownIdentityKnown = false)))
        assertFalse(canChangeChatProfileSound(chat, person.copy(kind = ProfileKind.Bot, status = ProfilePresence.Bot)))
    }

    @Test
    fun horizonSecretChatLivesInOverflowAndCancelNeverCreates() {
        val app = RuntimeEnvironment.getApplication()
        val peer = mutableStateOf(person)
        var calls = 0
        assertTrue(canOfferProfileSecretChat(person, hasHandler = true))
        assertFalse(canOfferProfileSecretChat(person.copy(isSelf = true), hasHandler = true))
        assertFalse(canOfferProfileSecretChat(person.copy(status = ProfilePresence.DeletedAccount), hasHandler = true))
        assertFalse(canOfferProfileSecretChat(person, hasHandler = false))
        compose.setContent {
            ProfileScreen(
                state = ProfileState(peer.value), isOwnProfile = false,
                observeFile = { MutableStateFlow(MediaFileState(id = it)) }, downloadFile = {},
                onBack = {}, onRefresh = {}, onEdit = {}, setPhoto = { Result.success(Unit) },
                lastSeenStyle = LastSeenStyle.Relative, accountId = "fixture",
                protectedContent = false, chatHorizonEnabled = true, showChatReturnAction = true,
                startSecretChat = { calls++; Result.failure(IllegalStateException("fixture never creates")) },
            )
        }
        val secretLabel = app.getString(R.string.secret_chat_start_from_profile)
        val confirmTitle = app.getString(R.string.secret_chat_start_title)
        val overflow = compose.onNodeWithContentDescription(app.getString(R.string.feature_more_actions))
        compose.onNodeWithText(secretLabel).assertDoesNotExist()
        overflow.performClick()
        compose.onNodeWithText(secretLabel).assertIsDisplayed().assertHasClickAction().performClick()
        compose.onNodeWithText(confirmTitle).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        compose.onNodeWithText(confirmTitle).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, calls)
            peer.value = person.copy(isSelf = true)
        }
        overflow.performClick()
        compose.onNodeWithText(secretLabel).assertDoesNotExist()
    }

    @Test
    fun narrowDoubleTextProfileKeepsTheFixedHeadingAndOnlyFullyExposedActions() {
        val app = RuntimeEnvironment.getApplication()
        val name = "Lena Volkova"
        val account = "horizon-scroll-fixture"
        val track = ProfileAudio(
            fileId = 71, title = "Fixture song", performer = "Artist", fileName = "song.wav",
            durationSeconds = 120, mimeType = "audio/wav", sizeBytes = 10L,
        )
        var returns = 0
        var toggles = 0
        var gifts = 0
        var playFileReads = 0
        val profile = person.copy(
            profileAudios = listOf(track),
            title = name,
            status = ProfilePresence.Online,
            bio = "Offline test profile",
            phone = "+12025550146",
            address = (1..28).joinToString("\n") { "Profile details row $it" },
        )
        val appearance = AppearanceConfig(mode = ThemeMode.Amoled, designStyle = DesignStyle.LiquidGlass)
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 2f),
                LocalPlaybackAccountId provides account,
            ) {
                BeyGramTheme(darkTheme = true, tokens = tokensFor(appearance, systemDark = false), design = rememberDesign(appearance)) {
                    Box(Modifier.width(320.dp).height(480.dp)) {
                        ProfileScreen(
                            state = ProfileState(profile), isOwnProfile = false,
                            observeFile = {
                                if (it == track.fileId) playFileReads++
                                MutableStateFlow(MediaFileState(id = it))
                            },
                            downloadFile = {},
                            onBack = { returns++ }, onRefresh = {}, onEdit = {}, setPhoto = { Result.success(Unit) },
                            lastSeenStyle = LastSeenStyle.Relative, accountId = account,
                            protectedContent = false, chatHorizonEnabled = true, showChatReturnAction = true,
                            chatMuted = false, onToggleChatMute = { toggles++ }, onSendGift = { _, _ -> gifts++ },
                        )
                    }
                }
            }
        }
        val nameMatch = hasContentDescription(name) or hasText(name)
        val heading = compose.onNode(
            hasTestTag("horizon_fixed_profile_heading") and hasContentDescription(name) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        )
        val initial = heading.assertIsDisplayed().fetchSemanticsNode()
        val initialBounds = initial.boundsInRoot
        val owner = initial.id
        val scroll = compose.onNode(hasScrollAction())
        val portrait = compose.onAllNodes(hasTestTag("horizon_scroll_portrait"), useUnmergedTree = true)
        assertTrue("The expanded portrait is in the scrolling body",
            portrait.fetchSemanticsNodes().any { it.boundsInRoot.height >= 48f }
        )
        val actionLabels = linkedMapOf(
            "chat_profile_return" to app.getString(R.string.chat_unknown_title),
            "chat_profile_sound" to app.getString(R.string.chat_settings_sound),
            "chat_profile_gift" to app.getString(R.string.service_gift),
            ProfileMusicPlayTag to app.getString(R.string.profile_music_play),
            ProfileMusicOpenListTag to track.title,
        )
        val actionTags = actionLabels.keys
        val seen = mutableSetOf<String>()
        fun offset(): Float = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        fun verifyPartition() {
            assertEquals(1, compose.onAllNodes(nameMatch).fetchSemanticsNodes().size)
            val actual = heading.assertIsDisplayed().fetchSemanticsNode()
            assertEquals(owner, actual.id)
            assertEquals(initialBounds, actual.boundsInRoot)
            assertTrue("Heading fits its reserved toolbar height", actual.boundsInRoot.height >= 48f)
            assertTrue("The scroll viewport starts after the heading", scroll.fetchSemanticsNode().boundsInRoot.top >= initialBounds.bottom)
            for (p in portrait.fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.height > 0f }) {
                assertTrue("The clipped portrait never enters the title slot", p.top >= initialBounds.bottom)
            }
            for (tag in actionTags) {
                val match = hasTestTag(tag)
                val visible = compose.onAllNodes(match).fetchSemanticsNodes()
                    .singleOrNull()?.boundsInRoot?.takeIf { it.height > 0f } ?: continue
                assertTrue("Action $tag never enters the title slot", visible.top >= initialBounds.bottom)
                compose.onNode(match).assertHasClickAction()
                if (visible.width >= 48f && visible.height >= 48f) seen += tag
            }
        }

        fun scrollBy(dy: Float) {
            val previous = offset()
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
            compose.waitUntil(5_000) { if (dy > 0) offset() > previous else offset() < previous }
            compose.waitForIdle()
        }

        // Real settled profile scroll: expanded, three offsets within the measured
        // header, then beyond the header at the end of the long profile content.
        assertEquals(0f, offset(), 0.1f)
        verifyPartition()
        for (dy in listOf(20f, 27f, 31f, 3_000f)) {
            scrollBy(dy)
            verifyPartition()
        }
        assertEquals(actionTags, seen)
        assertTrue("The final gesture scrolled past the portrait", offset() > 200f)
        scrollBy(-offset())
        assertEquals(0f, offset(), 1f)

        // Sweep every actual control across the measured top edge, not its exported semantics
        // bounds after clipping: put half of the same originally visible rectangle out of view.
        for ((tag, label) in actionLabels) {
            val action = compose.onNode(hasTestTag(tag))
            val labeled = (hasText(label) or hasContentDescription(label)) and hasClickAction()
            compose.onNode(labeled).assertIsDisplayed()
            val full = action.assertIsDisplayed().assertHasClickAction().fetchSemanticsNode().boundsInRoot
            val cutoff = scroll.fetchSemanticsNode().boundsInRoot.top
            val before = offset()
            val travel = full.top - cutoff + full.height / 2f
            scrollBy(travel)
            assertEquals("Fixture reached the requested partial crop for $tag", before + travel, offset(), 2f)
            assertTrue(full.top - (offset() - before) < cutoff && full.bottom - (offset() - before) > cutoff)
            action.assertDoesNotExist()
            compose.onNode(labeled).assertDoesNotExist()
            verifyPartition()

            scrollBy(before - offset())
            val restored = action.assertIsDisplayed().assertHasClickAction().fetchSemanticsNode()
            assertTrue(restored.boundsInRoot.width >= 48f && restored.boundsInRoot.height >= 48f)
            assertTrue(restored.boundsInRoot.top >= cutoff)
            compose.onNode(labeled).assertIsDisplayed()
            val originalLabel = when (tag) {
                "chat_profile_return" -> app.getString(R.string.profile_action_return_chat)
                "chat_profile_sound" -> app.getString(R.string.feature_mute_chat)
                ProfileMusicOpenListTag -> app.getString(R.string.profile_music_open_list)
                else -> null
            }
            if (originalLabel != null) {
                assertEquals(originalLabel, restored.config.getOrNull(SemanticsActions.OnClick)?.label)
            }
            val readsBefore = compose.runOnIdle { playFileReads }
            action.performClick()
            if (tag == ProfileMusicPlayTag) compose.runOnIdle {
                // Real profile click dispatch, not a decoded-audio check.
                assertEquals(readsBefore + 1, playFileReads)
            }
        }
        compose.runOnIdle {
            assertEquals(1, returns)
            assertEquals(1, toggles)
            assertEquals(1, gifts)
        }
        compose.onNodeWithText(app.getString(R.string.profile_music_title)).assertIsDisplayed()
        compose.onNodeWithText("Artist — Fixture song").assertIsDisplayed()
    }

    @Test
    fun narrowProfileAboutDisclosureDisappearsAtTheBottomClipAndRestoresItsAction() {
        val app = RuntimeEnvironment.getApplication()
        val more = app.getString(R.string.search_show_more)
        val less = app.getString(R.string.music_show_less)
        val appearance = AppearanceConfig(mode = ThemeMode.Amoled, designStyle = DesignStyle.LiquidGlass)
        val profile = person.copy(
            bio = (1..5).joinToString("\n") { "Biography line $it" },
            phone = "+12025550146",
            address = (1..26).joinToString("\n") { "Profile details row $it" },
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                BeyGramTheme(darkTheme = true, tokens = tokensFor(appearance, systemDark = false), design = rememberDesign(appearance)) {
                    Box(Modifier.width(320.dp).height(400.dp)) {
                        ProfileScreen(
                            state = ProfileState(profile), isOwnProfile = false,
                            observeFile = { MutableStateFlow(MediaFileState(id = it)) }, downloadFile = {},
                            onBack = {}, onRefresh = {}, onEdit = {}, setPhoto = { Result.success(Unit) },
                            lastSeenStyle = LastSeenStyle.Relative, accountId = "about-clip-fixture",
                            protectedContent = false, chatHorizonEnabled = true, showChatReturnAction = true,
                        )
                    }
                }
            }
        }
        val scroll = compose.onNode(hasScrollAction())
        fun offset(): Float = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        fun move(dy: Float) {
            val before = offset()
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
            compose.waitUntil(5_000) { if (dy > 0) offset() > before else offset() < before }
            compose.waitForIdle()
        }
        fun clickable(label: String) = hasText(label) and hasClickAction()
        fun reveal(label: String) {
            val match = clickable(label)
            repeat(24) {
                val viewport = scroll.fetchSemanticsNode().boundsInRoot
                val bounds = compose.onAllNodes(match).fetchSemanticsNodes().singleOrNull()?.boundsInRoot
                if (bounds != null && bounds.width >= 48f && bounds.height >= 48f &&
                    bounds.top >= viewport.top && bounds.bottom <= viewport.bottom
                ) return
                move(24f)
            }
            error("The actual disclosure never became fully reachable: $label")
        }

        reveal(more)
        val show = compose.onNode(clickable(more))
        val full = show.assertIsDisplayed().fetchSemanticsNode()
        val staleClick = checkNotNull(full.config[SemanticsActions.OnClick].action)
        val fullBounds = full.boundsInRoot
        val edge = scroll.fetchSemanticsNode().boundsInRoot.bottom
        val before = offset()
        // Return toward the portrait by just enough to clip the lower half of the same visible button.
        val travel = edge - fullBounds.top - fullBounds.height / 2f
        assertTrue("Fixture can reach a partial bottom crop", travel > 0f && before >= travel)
        move(-travel)
        assertEquals(before - travel, offset(), 2f)
        val expectedTop = fullBounds.top + (before - offset())
        assertTrue(expectedTop < edge && expectedTop + fullBounds.height > edge)
        compose.onNode(hasText(more) and (
            hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused)
        )).assertDoesNotExist()
        // An event cached before clipping must not toggle the now-hidden action.
        compose.runOnIdle { staleClick() }

        move(before - offset())
        val restored = show.assertHasClickAction().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(restored.width >= 48f && restored.height >= 48f && restored.bottom <= edge)
        val collapsedDocumentTop = restored.top + offset()
        show.performClick()
        reveal(less)
        val collapse = compose.onNode(clickable(less)).assertIsDisplayed()
        assertTrue(collapse.fetchSemanticsNode().boundsInRoot.top + offset() > collapsedDocumentTop + 24f)
        collapse.performClick()
        val returnTravel = before - offset()
        if (kotlin.math.abs(returnTravel) >= 1f) move(returnTravel)
        assertEquals(collapsedDocumentTop, show.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top + offset(), 2f)
        compose.onNode(clickable(less)).assertDoesNotExist()
    }

    @Test
    fun longIntroKeepsFollowingActionsNearbyByDefaultAndExpandsOnRequest() {
        val app = RuntimeEnvironment.getApplication()
        // Explicit paragraphs make overflow independent of host font widths; short Phone must not add another action.
        val words = (1..9).joinToString("\n") { "Biography entry $it" }
        compose.setContent {
            Column(Modifier.width(260.dp)) {
                ChatProfileIntroDetails(listOf(ProfileDetailRow("About", words), ProfileDetailRow("Phone", "+12025550146")))
                Text("Following actions")
            }
        }
        val follow = compose.onNodeWithText("Following actions")
        val expandLabel = app.getString(R.string.search_show_more)
        val collapseLabel = app.getString(R.string.music_show_less)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(expandLabel).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, compose.onAllNodesWithText(expandLabel).fetchSemanticsNodes().size)
        val expand = compose.onNodeWithText(expandLabel)
        expand.assertIsDisplayed().assertHasClickAction()
        val collapsedTop = follow.fetchSemanticsNode().boundsInRoot.top
        expand.performClick()
        val collapse = compose.onNodeWithText(collapseLabel)
        collapse.assertIsDisplayed().assertHasClickAction()
        assertTrue(follow.fetchSemanticsNode().boundsInRoot.top > collapsedTop)
        collapse.performClick()
        expand.assertIsDisplayed().assertHasClickAction()
        assertEquals(collapsedTop, follow.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test
    fun introMovesOnlyTheAlreadyVisibleRowsWithoutDuplicates() {
        val context = RuntimeEnvironment.getApplication()
        val profile = person.copy(bio = "Short introduction", phone = "12025550146", username = "person_sample")
        val intro = profileIntroRows(context, profile)
        assertEquals(listOf("Short introduction", "+12025550146"), intro.map { it.value })
        val legacy = profileRows(context, profile, withSharedCounts = false)
        val remaining = profileRows(context, profile, withSharedCounts = false, includeIntro = false)
        assertEquals(legacy.toSet(), (intro + remaining).toSet())
        assertEquals(legacy.size, (intro + remaining).size)
        assertTrue(profileIntroRows(context, person).isEmpty())
    }
}
