package com.beykus.beygram

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.presence.LastSeenSettingsStore
import com.beykus.beygram.data.settings.StealthSettingsStore
import com.beykus.beygram.data.settings.StealthStorage
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibRuntimeStatus
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.data.vpn.VpnBackend
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.navigation.MainTabPreferences
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.ui.components.MainTabDockTag
import com.beykus.beygram.ui.components.MainTabRailTag
import com.beykus.beygram.ui.screens.music.MusicPlayerLocalInsetTag
import com.beykus.beygram.ui.screens.music.MusicPlayerMainDockInsetTag
import com.beykus.beygram.notifications.NotificationRuntime
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

abstract class MusicTabRouteCases {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<BeyGramApplication>()
    private val stealth = StealthSettingsStore(object : StealthStorage {
        override fun entries(): Map<String, *> = emptyMap<String, Any>()
        override fun replace(values: Map<String, Any>): Boolean = true
    })
    private val chat = ChatPreview(id = 41L, title = "Synthetic navigation chat", initials = "SN",
        lastMessage = UiText.Raw(""), lastMessageTime = "", unreadCount = 0, avatarColorArgb = 0L)
    private fun tab(label: String) = compose.onNode(hasText(label) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    @Test fun chatsMusicBackReturnsToChats() {
        showApp(musicEnabled = true)
        tab(app.getString(R.string.tabs_chats)).performClick()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        tab(app.getString(R.string.settings_music_title)).performClick()
        compose.waitForIdle()
        tab(app.getString(R.string.settings_music_title)).assertIsSelected()
        assertMusicNavigationOwnership()
        pressBack()
        tab(app.getString(R.string.tabs_chats)).assertIsSelected()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
    }

    @Test fun defaultTabsRemainUsableWhenMusicIsOff() {
        showApp(musicEnabled = false)
        tab(app.getString(R.string.tabs_chats)).performClick()
        tab(app.getString(R.string.settings_music_title)).assertDoesNotExist()
        tab(app.getString(R.string.tabs_contacts)).performClick()
        tab(app.getString(R.string.tabs_contacts)).assertIsSelected()
        tab(app.getString(R.string.tabs_chats)).performClick()
        tab(app.getString(R.string.tabs_chats)).assertIsSelected()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
    }

    @Test fun musicDockKeepsDefaultLightMaterial() = captureMusicDock(
        AppearanceConfig(mode = ThemeMode.Light, designStyle = DesignStyle.Default), "default-light"
    )

    @Test fun musicDockKeepsDefaultDarkMaterial() = captureMusicDock(
        AppearanceConfig(mode = ThemeMode.Dark, designStyle = DesignStyle.Default), "default-dark"
    )

    @Test fun musicDockKeepsLiquidGlassMaterialInDarkTheme() = captureMusicDock(
        AppearanceConfig(
            mode = ThemeMode.Dark,
            designStyle = DesignStyle.LiquidGlass,
            glassQuality = GlassQuality.Balanced,
        ),
        "glass-dark",
    )

    private fun captureMusicDock(appearance: AppearanceConfig, suffix: String) {
        showApp(musicEnabled = true, appearance = appearance)
        tab(app.getString(R.string.settings_music_title)).performClick()
        tab(app.getString(R.string.settings_music_title)).assertIsSelected()
        assertMusicNavigationOwnership()
        if (javaClass.simpleName == "MusicTabPhoneRoutesUiTest" &&
            (System.getProperty("roborazzi.test.record") == "true" ||
            System.getProperty("roborazzi.test.compare") == "true"
            )
        ) {
            compose.onRoot().captureRoboImage(
                "build/outputs/roborazzi/review/music-dock-${javaClass.simpleName}-$suffix.png"
            )
        }
    }

    private fun assertMusicNavigationOwnership() {
        val wide = javaClass.simpleName == "MusicTabWideRoutesUiTest"
        if (wide) {
            compose.onNodeWithTag(MainTabRailTag, useUnmergedTree = true).assertExists()
            compose.onNodeWithTag(MusicPlayerLocalInsetTag, useUnmergedTree = true).assertExists()
            compose.onNodeWithTag(MusicPlayerMainDockInsetTag, useUnmergedTree = true).assertDoesNotExist()
        } else {
            assertEquals(1, compose.onAllNodesWithTag(MainTabDockTag).fetchSemanticsNodes().size)
            compose.onNodeWithTag(MusicPlayerMainDockInsetTag, useUnmergedTree = true).assertExists()
            compose.onNodeWithTag(MusicPlayerLocalInsetTag, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    private fun showApp(musicEnabled: Boolean, appearance: AppearanceConfig = AppearanceConfig()) {
        MainTabPreferences(app).save(TabVisibility(musicVisible = musicEnabled))
        val repository = object : TelegramRepository by UnavailableTelegramRepository() {
            override val authState = MutableStateFlow<AuthState>(AuthState.Ready)
            override val chats = MutableStateFlow(listOf(chat))
        }
        val unavailable = TdLibRuntimeStatus.Missing("Synthetic test session")
        val vpn = VpnBackend.getInstance(app, repository.connectionState, app.applicationScope,
            repository::setMihomoProxyEnabled, repository::isMihomoProxyEnabled)
        compose.setContent {
            BeyGramTheme {
                BeyGramAppContent(
                    legacyRepository = repository,
                    tdLibReadiness = TdLibReadiness(false, unavailable, unavailable),
                    appearance = appearance, onAppearanceChange = {},
                    notificationRuntime = NotificationRuntime.get(app), vpnBackend = vpn,
                    recordingSettings = VideoMessageSettingsStore(app), lastSeenSettings = LastSeenSettingsStore(app),
                    notificationRequest = null, onNotificationHandled = {}, incomingShare = null, onIncomingShareHandled = {},
                    pendingDeepLink = null, onDeepLinkBound = { _, _ -> }, onDeepLinkHandled = {},
                    onSecureScreenChange = {}, locked = false,
                    stealthStoreForRepository = { if (it === repository) stealth else null }
                )
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "en-rUS-w360dp-h720dp-xhdpi")
class MusicTabPhoneRoutesUiTest : MusicTabRouteCases()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "en-rUS-w1000dp-h800dp-xhdpi")
class MusicTabWideRoutesUiTest : MusicTabRouteCases()
