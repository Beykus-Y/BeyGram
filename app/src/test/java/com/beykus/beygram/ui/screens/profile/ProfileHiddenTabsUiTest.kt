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
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.navigation.MainTab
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
class ProfileHiddenTabsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun hiddenSettingsStillOpensBeforeOwnProfileDataIsAvailable() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val isLoading = mutableStateOf(true)
        val opened = mutableListOf<MainTab>()
        compose.setContent {
            BeyGramTheme {
                ProfileScreen(
                    state = ProfileState(isLoading = isLoading.value),
                    isOwnProfile = true,
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                    onBack = {},
                    onRefresh = {},
                    onEdit = {},
                    setPhoto = { error("Opening local Settings must not upload a photo") },
                    lastSeenStyle = LastSeenStyle.Relative,
                    hiddenTabs = listOf(MainTab.Settings),
                    onOpenTab = { opened += it },
                )
            }
        }

        val settings = compose.onNodeWithText(app.getString(R.string.settings_title))
        settings.performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { isLoading.value = false }
        settings.performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(MainTab.Settings, MainTab.Settings), opened) }
    }
}
