package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.canChangeChatProfileSound
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.ProfileState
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
