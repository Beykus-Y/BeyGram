package com.beykus.beygram.ui.screens.settings

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import com.beykus.beygram.LocalMainTabsCovered
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.settings.ChatListStorySettingsStore
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class SettingsScreenNavigationUiTest {
    @get:Rule val compose = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val storySettings: ChatListStorySettingsStore
        get() = ChatListStorySettingsStore.getInstance(app)

    @Before fun showStories() = storySettings.setVisible(true)

    @After fun restoreStories() = storySettings.setVisible(true)

    @Test fun rootIsShortAndExposesEveryHub() {
        val opened = mutableListOf<String>()
        render(opened)

        compose.onNodeWithContentDescription(app.getString(R.string.settings_search_placeholder)).assertExists()
        listOf(
            R.string.settings_group_frequent,
            R.string.settings_group_all,
            R.string.settings_page_communication,
            R.string.settings_page_appearance,
            R.string.settings_page_privacy,
            R.string.settings_page_data,
            R.string.settings_page_updates,
        ).forEach { compose.onNodeWithText(app.getString(it)).assertExists() }
        compose.onNodeWithText(app.getString(R.string.start_proxy_settings)).assertDoesNotExist()

        compose.onNodeWithText(app.getString(R.string.settings_page_privacy))
            .performScrollTo().performClick()
        compose.onNodeWithText(app.getString(R.string.app_lock_title)).assertExists()
        compose.onNodeWithText(app.getString(R.string.start_proxy_settings)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.settings_page_privacy)).assertExists()

        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        compose.onNodeWithText(app.getString(R.string.app_lock_title)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.settings_page_privacy)).assertExists()
    }

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h400dp-xhdpi")
    fun aSettingsHubStartsAtItsFirstRowWithoutLosingTheRootScrollPosition() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 2f)) {
                BeyGramTheme { SettingsScreenUnderTest(mutableListOf()) }
            }
        }

        val search = compose.onNodeWithContentDescription(app.getString(R.string.settings_search_placeholder))
        val privacyHub = compose.onNodeWithText(app.getString(R.string.settings_page_privacy))
        privacyHub.performScrollTo()
        search.assertIsNotDisplayed()
        privacyHub.performClick()

        compose.onNodeWithText(app.getString(R.string.account_security_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        privacyHub.assertIsDisplayed()
        search.assertIsNotDisplayed()
    }

    @Test fun everySettingsDestinationIsReachableThroughItsHub() {
        val opened = mutableListOf<String>()
        render(opened)

        val hubs = listOf(
            R.string.settings_page_communication to listOf(
                R.string.notif_title to "notifications",
                R.string.trigger_title to "triggerWords",
                R.string.settings_video_recording_title to "videoMessages",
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
        val back = app.getString(R.string.common_back)
        hubs.forEach { (hub, destinations) ->
            compose.onNodeWithText(app.getString(hub)).performScrollTo().performClick()
            destinations.forEach { (title, _) ->
                compose.onNodeWithText(app.getString(title)).performScrollTo().performClick()
            }
            if (hub == R.string.settings_page_communication) {
                compose.onNodeWithText(app.getString(R.string.settings_chat_list_stories))
                    .performScrollTo().performClick()
                assertTrue(!storySettings.visible.value)
            }
            compose.onNodeWithContentDescription(back).performClick()
        }

        assertEquals(hubs.flatMap { it.second }.map { it.second }, opened)
    }

    @Test fun searchOpensADestinationAndFindsTheStoriesToggle() {
        val opened = mutableListOf<String>()
        render(opened)
        val search = compose.onNode(hasSetTextAction())

        search.performTextInput("прокси")
        compose.onNodeWithText(app.getString(R.string.settings_page_data)).assertExists()
        compose.onNodeWithText(app.getString(R.string.start_proxy_settings))
            .performScrollTo().performClick()
        assertEquals(listOf("proxy"), opened)

        search.performTextClearance()
        search.performTextInput("истории")
        compose.onNodeWithText(app.getString(R.string.settings_chat_list_stories))
            .performScrollTo().performClick()
        assertTrue(!storySettings.visible.value)

        search.performTextClearance()
        search.performTextInput("нет такого пункта")
        compose.onNodeWithText(app.getString(R.string.settings_search_no_results)).assertExists()
    }

    @Test fun searchWithHubAndDestinationWordsOpensTheExistingProxySettings() {
        val opened = mutableListOf<String>()
        render(opened)

        compose.onNode(hasSetTextAction()).performTextInput("данные прокси")
        compose.onNodeWithText(app.getString(R.string.settings_search_no_results)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.start_proxy_settings))
            .performScrollTo().performClick()
        assertEquals(listOf("proxy"), opened)
    }

    @Test fun backFromAKeyboardOpenedSearchResultRestoresThatRowWithoutClearingTheQuery() {
        val covered = mutableStateOf(false)
        var keyboardMode: () -> Unit = {}
        compose.setContent {
            val input = LocalInputModeManager.current
            keyboardMode = { input.requestInputMode(InputMode.Keyboard); Unit }
            BeyGramTheme {
                Box {
                    CompositionLocalProvider(LocalMainTabsCovered provides covered.value) {
                        SettingsScreenUnderTest(mutableListOf(), onProxy = { covered.value = true })
                    }
                    if (covered.value) {
                        BackHandler { covered.value = false }
                        Button(onClick = {}) { Text("Child destination") }
                    }
                }
            }
        }

        compose.onNode(hasSetTextAction()).performTextInput("прокси")
        val result = compose.onNodeWithText(app.getString(R.string.start_proxy_settings))
        result.performScrollTo()
        compose.runOnIdle { keyboardMode() }
        result.performSemanticsAction(SemanticsActions.RequestFocus) { request -> request() }
        result.assertIsFocused()
        val position = result.fetchSemanticsNode().boundsInRoot
        result.performClick()
        val child = compose.onNodeWithText("Child destination")
        child.performSemanticsAction(SemanticsActions.RequestFocus) { request -> request() }
        child.assertIsFocused()

        pressBack()
        compose.onNodeWithText("Child destination").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("прокси")).assertExists()
        result.assertIsFocused().assertIsDisplayed()
        assertEquals(position, result.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun rootColumnsUseHeadingSemantics() {
        render(mutableListOf())
        val heading = SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit)
        listOf(R.string.settings_group_frequent, R.string.settings_group_all).forEach { title ->
            compose.onNode(heading and hasText(app.getString(title))).assertExists()
        }
        compose.onNodeWithText(app.getString(R.string.settings_page_communication))
            .performScrollTo().performClick()
        compose.onNode(heading and hasText(app.getString(R.string.settings_page_communication))).assertExists()
    }

    @Test fun rootRendersInEveryDesignStyle() {
        val style = mutableStateOf(DesignStyle.Default)
        val opened = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme(design = designFor(style.value)) {
                SettingsScreenUnderTest(opened)
            }
        }
        DesignStyle.entries.forEach { design ->
            compose.runOnIdle { style.value = design }
            compose.onNodeWithContentDescription(app.getString(R.string.settings_search_placeholder)).assertExists()
            compose.onNodeWithText(app.getString(R.string.settings_group_frequent), ignoreCase = true).assertExists()
            compose.onNodeWithText(app.getString(R.string.settings_page_communication)).assertExists()
        }
    }

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h740dp-xhdpi")
    fun narrowRootAndHubStayInsideTheViewportAtTwoHundredPercentText() {
        val opened = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 2f)) {
                BeyGramTheme { SettingsScreenUnderTest(opened) }
            }
        }
        val placeholder = app.getString(R.string.settings_search_placeholder)
        compose.onNodeWithContentDescription(placeholder).assertExists()
        compose.onNodeWithText(app.getString(R.string.settings_group_frequent)).assertExists()
        compose.onNodeWithText(app.getString(R.string.settings_group_all)).assertExists()

        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width
        val searchBounds = compose.onNodeWithContentDescription(placeholder).fetchSemanticsNode().boundsInRoot
        assertTrue("Search field overflows: $searchBounds", searchBounds.left >= 0f && searchBounds.right <= rootWidth + 1f)

        compose.onNodeWithText(app.getString(R.string.settings_page_privacy)).performScrollTo()
        val privacyBounds = compose.onNodeWithText(app.getString(R.string.settings_page_privacy))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Privacy hub row overflows: $privacyBounds", privacyBounds.left >= 0f && privacyBounds.right <= rootWidth + 1f)

        compose.onNodeWithText(app.getString(R.string.settings_page_updates)).performScrollTo().assertExists()
        compose.onNodeWithText(app.getString(R.string.settings_page_privacy)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).assertExists()
        compose.onNodeWithText(app.getString(R.string.secondary_accounts_title)).performScrollTo().assertExists()
        capture("settings_narrow_font200")
    }

    private fun render(opened: MutableList<String>) {
        compose.setContent {
            BeyGramTheme { SettingsScreenUnderTest(opened) }
        }
    }

    @Composable
    private fun SettingsScreenUnderTest(
        opened: MutableList<String>,
        onProxy: () -> Unit = { opened += "proxy" },
    ) {
        SettingsScreen(
            onNavigationSettings = { opened += "navigation" },
            onAppearance = { opened += "appearance" },
            onLastSeen = { opened += "lastSeen" },
            onNotifications = { opened += "notifications" },
            onStorage = { opened += "storage" },
            onProxy = onProxy,
            onVideoRecording = { opened += "videoMessages" },
            onDiagnostics = { opened += "diagnostics" },
            onUpdates = { opened += "updates" },
            onLanguage = { opened += "language" },
            onSessions = { opened += "sessions" },
            onSecondaryAccounts = { opened += "secondaryAccounts" },
            onPrivacy = { opened += "privacy" },
            onAccountSecurity = { opened += "accountSecurity" },
            onAutoDownload = { opened += "autoDownload" },
            onAppLock = { opened += "appLock" },
            onEqualizer = { opened += "equalizer" },
            onMusicLibrary = { opened += "music" },
            onExperiments = { opened += "experiments" },
            onTriggerWords = { opened += "triggerWords" },
            onSpeech = { opened += "speech" },
        )
    }

    private fun capture(name: String) {
        if (java.lang.Boolean.getBoolean("roborazzi.test.record") ||
            java.lang.Boolean.getBoolean("roborazzi.test.compare")
        ) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
        }
    }
}
