package com.beykus.beygram.ui.screens.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenSectionsTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun everySettingsDestinationIsReachableThroughItsHub() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val opened = mutableListOf<String>()
        composeRule.setContent {
            BeyGramTheme {
                SettingsScreen(
                    onNavigationSettings = { opened += "navigation" },
                    onAppearance = { opened += "appearance" },
                    onLastSeen = { opened += "lastSeen" },
                    onNotifications = { opened += "notifications" },
                    onStorage = { opened += "storage" },
                    onAutoDownload = { opened += "autoDownload" },
                    onProxy = { opened += "proxy" },
                    onVideoRecording = { opened += "video" },
                    onDiagnostics = { opened += "diagnostics" },
                    onUpdates = { opened += "updates" },
                    onLanguage = { opened += "language" },
                    onSessions = { opened += "sessions" },
                    onPrivacy = { opened += "privacy" },
                    onAccountSecurity = { opened += "accountSecurity" },
                    onSecondaryAccounts = { opened += "secondaryAccounts" },
                    onAppLock = { opened += "appLock" },
                    onEqualizer = { opened += "equalizer" },
                    onMusicLibrary = { opened += "music" },
                    onExperiments = { opened += "experiments" },
                    onTriggerWords = { opened += "triggerWords" },
                    onSpeech = { opened += "speech" },
                )
            }
        }

        val heading = SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit)
        listOf(R.string.settings_group_frequent, R.string.settings_group_all).forEach {
            composeRule.onNode(
                heading and androidx.compose.ui.test.hasText(context.getString(it))
            ).assertExists()
        }

        val hubs = listOf(
            R.string.settings_page_communication to listOf(
                R.string.notif_title to "notifications",
                R.string.trigger_title to "triggerWords",
                R.string.settings_video_recording_title to "video",
            ),
            R.string.settings_page_appearance to listOf(
                R.string.feature_language to "language",
                R.string.nav_title to "navigation",
                R.string.theme_title to "appearance",
                R.string.settings_equalizer_title to "equalizer",
                R.string.settings_music_title to "music",
            ),
            R.string.settings_page_privacy to listOf(
                R.string.account_security_title to "accountSecurity",
                R.string.app_lock_title to "appLock",
                R.string.privacy_title to "privacy",
                R.string.settings_last_seen_title to "lastSeen",
                R.string.feature_sessions to "sessions",
                R.string.secondary_accounts_title to "secondaryAccounts",
            ),
            R.string.settings_page_data to listOf(
                R.string.settings_storage_title to "storage",
                R.string.settings_auto_download_title to "autoDownload",
                R.string.start_proxy_settings to "proxy",
                R.string.bg_speech_title to "speech",
            ),
            R.string.settings_page_updates to listOf(
                R.string.updates_title to "updates",
                R.string.diagnostics_title to "diagnostics",
                R.string.settings_experiments_title to "experiments",
            ),
        )
        val back = context.getString(R.string.common_back)
        hubs.forEach { (hub, destinations) ->
            composeRule.onNodeWithText(context.getString(hub)).performScrollTo().performClick()
            destinations.forEach { (title, _) ->
                composeRule.onNodeWithText(context.getString(title)).performScrollTo().performClick()
            }
            composeRule.onNodeWithContentDescription(back).performClick()
        }

        assertEquals(
            hubs.flatMap { it.second }.map { it.second },
            opened,
        )
    }
}
