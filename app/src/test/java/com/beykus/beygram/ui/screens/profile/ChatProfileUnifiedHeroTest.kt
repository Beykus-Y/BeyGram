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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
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
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.ProfileState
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
    fun narrowIdentityKeepsMeasuredPortraitClearOfNameAndStatusWhileSettling() {
        // Layout-sized approximations of the raw 640px (320dp) / 200% native endpoint
        // rectangles: avatar ink plus conservative text boxes around the captured labels.
        val measured = ProfileCollapseGeometry().apply {
            expandedAvatarAtZero = Rect(232f, 290f, 408f, 466f)
            compactAvatar = Rect(112f, 97f, 192f, 177f)
            expandedTitleAtZero = Rect(110f, 486f, 530f, 552f)
            compactTitle = Rect(216f, 68f, 516f, 126f)
            expandedStatusAtZero = Rect(244f, 569f, 397f, 647f)
            compactStatus = Rect(216f, 132f, 363f, 185f)
        }
        fun gap(a: Rect, b: Rect): Float =
            maxOf(a.left - b.right, b.left - a.right, a.top - b.bottom, b.top - a.bottom)
        // The middle snapshot is where the former linear portrait covered the name;
        // sample both endpoint and interim sweeps, including the x/y handover.
        for (progress in listOf(0f, 0.18f, 0.42f, 0.63f, 1f) + (0..100).map { it / 100f }) {
            val frame = requireNotNull(narrowHorizonIdentityFrame(measured, progress))
            val status = requireNotNull(frame.status)
            assertTrue("portrait/name at $progress", gap(frame.avatar, frame.title) >= 8f)
            assertTrue("portrait/status at $progress", gap(frame.avatar, status) >= 8f)
            assertTrue("name overlaps status at $progress", frame.title.bottom <= status.top + 0.01f)
            for (box in listOf(frame.avatar, frame.title, status)) {
                assertTrue("art clipped at $progress", box.left >= 0f && box.right <= 640f && box.top >= 0f)
            }
        }
        val seamBefore = requireNotNull(narrowHorizonIdentityFrame(measured, 0.459f))
        val seamAfter = requireNotNull(narrowHorizonIdentityFrame(measured, 0.461f))
        assertEquals(seamBefore.avatar.left, seamAfter.avatar.left, 0.1f)
        assertEquals(seamBefore.title.top, seamAfter.title.top, 0.1f)
        assertEquals(measured.expandedAvatarAtZero, narrowHorizonIdentityFrame(measured, 0f)?.avatar)
        assertEquals(measured.compactAvatar, narrowHorizonIdentityFrame(measured, 1f)?.avatar)
        assertEquals(measured.compactTitle, narrowHorizonIdentityFrame(measured, 1f)?.title)
    }

    @Test
    fun narrowDoubleTextProfileKeepsOneHeadingOwnerAtEachSettledScrollPosition() {
        val name = "Lena Volkova"
        val profile = person.copy(
            title = name,
            status = ProfilePresence.Online,
            bio = "Offline test profile",
            phone = "+12025550146",
            address = (1..28).joinToString("\n") { "Profile details row $it" },
        )
        val appearance = AppearanceConfig(mode = ThemeMode.Amoled, designStyle = DesignStyle.LiquidGlass)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                BeyGramTheme(darkTheme = true, tokens = tokensFor(appearance, systemDark = false), design = rememberDesign(appearance)) {
                    Box(Modifier.width(320.dp).height(420.dp)) {
                        ProfileScreen(
                            state = ProfileState(profile), isOwnProfile = false,
                            observeFile = { MutableStateFlow(MediaFileState(id = it)) }, downloadFile = {},
                            onBack = {}, onRefresh = {}, onEdit = {}, setPhoto = { Result.success(Unit) },
                            lastSeenStyle = LastSeenStyle.Relative, accountId = "fixture",
                            protectedContent = false, chatHorizonEnabled = true, showChatReturnAction = true,
                        )
                    }
                }
            }
        }
        val nameMatch = hasContentDescription(name) or hasText(name)
        val heading = compose.onNode(hasContentDescription(name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val owner = heading.assertIsDisplayed().fetchSemanticsNode().id
        val scroll = compose.onNode(hasScrollAction())
        fun offset(): Float = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

        // Real settled profile scroll: expanded, three offsets within the measured
        // header, then beyond the header at the end of the long profile content.
        assertEquals(0f, offset(), 0.1f)
        assertEquals(1, compose.onAllNodes(nameMatch).fetchSemanticsNodes().size)
        for (dy in listOf(20f, 27f, 31f, 3_000f)) {
            val previous = offset()
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
            compose.waitUntil(5_000) { offset() > previous }
            compose.waitForIdle()
            assertEquals(1, compose.onAllNodes(nameMatch).fetchSemanticsNodes().size)
            assertEquals(owner, heading.assertIsDisplayed().fetchSemanticsNode().id)
        }
        assertTrue("The final gesture reached the compact title", offset() > 200f)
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
