package com.beykus.beygram.ui.components

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

abstract class MusicNavigationUiCases {
    @get:Rule val rule = createComposeRule()

    @Test fun optInShowsMusicAndBothTabsAreSelectable() {
        var visibility by mutableStateOf(TabVisibility())
        var selected by mutableStateOf(MainTab.Chats)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val music = context.getString(R.string.settings_music_title)
        rule.setContent {
            BeyGramTheme {
                val holder = rememberSaveableStateHolder()
                MainTabsScaffold("test", selected, visibility, { selected = it }, holder, player = { _, _ -> }) {
                    Text("content")
                }
            }
        }
        rule.onNodeWithText(music).assertDoesNotExist()
        rule.runOnIdle { visibility = visibility.withVisible(MainTab.Music, true) }
        rule.onNodeWithText(music).performClick()
        rule.runOnIdle { assertEquals(MainTab.Music, selected) }
        rule.onNodeWithText(context.getString(R.string.tabs_chats)).performClick()
        rule.runOnIdle { assertEquals(MainTab.Chats, selected) }
        rule.runOnIdle { visibility = visibility.withVisible(MainTab.Music, false) }
        rule.onNodeWithText(music).assertDoesNotExist()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp")
class MusicNavigationPhoneUiTest : MusicNavigationUiCases()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h800dp")
class MusicNavigationWideUiTest : MusicNavigationUiCases()
