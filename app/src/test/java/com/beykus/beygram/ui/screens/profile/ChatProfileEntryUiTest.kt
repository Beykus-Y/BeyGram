package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.model.ChatMembersPage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfileMember
import com.beykus.beygram.domain.model.ProfileMemberRole
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "ru-rRU-w320dp-h760dp-xhdpi")
class ChatProfileEntryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun channelWithoutPreviewCanStillOpenMembersAndReturnToIt() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val allowed = mutableStateOf(false)
        var returns = 0
        var members = 0
        compose.setContent {
            BeyGramTheme {
                ProfileScreen(
                    state = ProfileState(ProfileInfo(1L, "Test Channel", ProfileKind.Channel, canListMembers = allowed.value)),
                    isOwnProfile = false,
                    observeFile = ::file, downloadFile = {},
                    onBack = { returns++ }, onRefresh = {}, onEdit = {},
                    setPhoto = { error("Not an own profile") },
                    lastSeenStyle = LastSeenStyle.Relative,
                    onMembers = { members++ },
                    showChatReturnAction = true,
                )
            }
        }
        compose.onNodeWithTag("chat_profile_all_members").assertDoesNotExist()
        val back = compose.onNodeWithText("Перейти в канал")
        back.performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, returns)
            assertEquals(0, members)
            allowed.value = true
        }
        compose.onNodeWithText(ctx.getString(R.string.profile_members_all_unknown))
            .performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, members) }
    }

    @Test
    fun groupDoesNotRequirePreviewRowsToOpenTheAllowedList() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var opens = 0
        compose.setContent {
            BeyGramTheme {
                ProfileScreen(
                    state = ProfileState(ProfileInfo(1L, "Test Group", ProfileKind.Group, memberCount = 42, canListMembers = true)),
                    isOwnProfile = false,
                    observeFile = ::file, downloadFile = {},
                    onBack = {}, onRefresh = {}, onEdit = {},
                    setPhoto = { error("Not an own profile") },
                    lastSeenStyle = LastSeenStyle.Relative,
                    onMembers = { opens++ },
                    showChatReturnAction = true,
                )
            }
        }
        compose.onNodeWithText("Перейти в чат").assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.profile_members_all, 42))
            .assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun peerReturnIsAvailableOnlyInTheChatProfileEntryAndIsARealTouchTarget() {
        val chatOrigin = mutableStateOf(false)
        var returns = 0
        compose.setContent {
            BeyGramTheme {
                ProfileScreen(
                    state = ProfileState(ProfileInfo(1L, "Test Peer", ProfileKind.Person)),
                    isOwnProfile = false,
                    observeFile = ::file, downloadFile = {},
                    onBack = { returns++ }, onRefresh = {}, onEdit = {},
                    setPhoto = { error("Not an own profile") },
                    lastSeenStyle = LastSeenStyle.Relative,
                    showChatReturnAction = chatOrigin.value,
                )
            }
        }
        compose.onNodeWithTag("chat_profile_return").assertDoesNotExist()
        compose.runOnIdle { chatOrigin.value = true }
        compose.onNodeWithText("Перейти в чат").performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, returns) }
    }

    @Test
    fun emptyProjectedPageDoesNotEndPagingOrTriggerAnUncontrolledChain() {
        val offsets = mutableListOf<Int>()
        compose.setContent {
            BeyGramTheme {
                ChatMembersScreen(
                    loadPage = { offset, _ ->
                        offsets += offset
                        Result.success(when (offset) {
                            0 -> ChatMembersPage(total = 3, members = emptyList(), fetched = 2)
                            2 -> ChatMembersPage(total = 3, members = listOf(TestMember), fetched = 1)
                            else -> error("Unexpected pagination offset")
                        })
                    },
                    observeFile = ::file, downloadFile = {}, onOpenUser = {}, onBack = {},
                )
            }
        }
        compose.runOnIdle { assertEquals(listOf(0), offsets) }
        compose.onNodeWithTag("profile_members_load_more").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText(TestMember.name).assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(0, 2), offsets) }
        compose.onNodeWithTag("profile_members_load_more").assertDoesNotExist()
    }

    companion object {
        private fun file(id: Int) = MutableStateFlow(MediaFileState(id))
        private val TestMember = ProfileMember(8L, "A later member", ProfileMemberRole.Member, false, false, "", null, 0xff7560ce)
    }
}
