package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.content.Context
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.data.tdlib.MediaFileStore
import com.beykus.beygram.data.tdlib.TdProfiles
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class ProfileGiftActionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun memberGiftActionWaitsForIdentityAndOnlyOpensTheShopForAConfirmedOtherUser() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val profiles = TdProfiles({ error("This flow must not query TDLib") }, MediaFileStore())
        val chatId = mutableLongStateOf(123L)
        val opened = mutableListOf<Long>()
        profiles.putChat(privateChat(123L, "Me"))
        profiles.putChat(privateChat(456L, "Another member"))
        compose.setContent {
            val currentChatId = chatId.longValue
            val profile = remember(currentChatId) { profiles.observe(currentChatId) }
            val info = key(currentChatId) { profile.collectAsStateWithLifecycle().value }
            BeyGramTheme {
                ProfileScreen(
                    state = info,
                    isOwnProfile = false, // The member profile route, not the dedicated own-profile screen.
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                    onBack = {},
                    onRefresh = {},
                    onEdit = {},
                    setPhoto = { error("This flow must not upload a photo") },
                    lastSeenStyle = LastSeenStyle.Relative,
                    onSendGift = { id, _ -> opened += id },
                )
            }
        }

        val send = compose.onNodeWithText(app.getString(R.string.profile_monetization_gifts_send))
        send.assertDoesNotExist() // Chat shell: target user and owner both unknown.
        compose.runOnIdle { profiles.handle(TdApi.UpdateUser(user(123L, "Me"))) }
        send.assertDoesNotExist() // Known target, but GetMe has not identified the current owner.
        compose.runOnIdle { profiles.rememberMe(user(123L, "Me")) }
        send.assertDoesNotExist() // Known self on the member route.
        compose.runOnIdle { chatId.longValue = 456L }
        send.assertDoesNotExist() // Known owner, but the new target is still a chat shell.
        compose.runOnIdle {
            assertEquals(emptyList<Long>(), opened)
            profiles.handle(TdApi.UpdateUser(user(456L, "Another member")))
        }
        send.performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(456L), opened) }
    }

    private fun privateChat(userId: Long, name: String) = TdApi.Chat().apply {
        id = userId
        title = name
        type = TdApi.ChatTypePrivate(userId)
    }

    private fun user(userId: Long, name: String) = TdApi.User().apply {
        id = userId
        firstName = name
        lastName = ""
        type = TdApi.UserTypeRegular()
    }
}
