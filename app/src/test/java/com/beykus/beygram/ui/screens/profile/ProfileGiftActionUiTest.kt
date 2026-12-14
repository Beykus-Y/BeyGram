package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileInfo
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
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class ProfileGiftActionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun memberProfileDoesNotOfferToSendAGiftToTheSignedInUser() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val person = mutableStateOf(ProfileInfo(id = 123, title = "Me", isSelf = true))
        val opened = mutableListOf<Long>()
        compose.setContent {
            BeyGramTheme {
                ProfileScreen(
                    state = ProfileState(info = person.value),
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
        send.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(emptyList<Long>(), opened)
            person.value = ProfileInfo(id = 456, title = "Another member")
        }
        send.performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(456L), opened) }
    }
}
