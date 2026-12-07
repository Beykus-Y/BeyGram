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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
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
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.MainTabPreferences
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.ui.components.DefaultNavigationDockGap
import com.beykus.beygram.ui.components.MainTabDockTag
import com.beykus.beygram.ui.components.MainTabPageTagPrefix
import com.beykus.beygram.ui.components.MainTabRailTag
import com.beykus.beygram.ui.screens.music.MusicPlayerLocalInsetTag
import com.beykus.beygram.ui.screens.music.MusicPlayerMainDockInsetTag
import com.beykus.beygram.notifications.NotificationRuntime
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.resolveTokens
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.theme.LocalBeyGramDarkTheme
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

abstract class MusicTabRouteCases {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<BeyGramApplication>()
    private val playbackState = PlaybackEngine::class.java.getDeclaredField("_state").apply { isAccessible = true }
        .get(PlaybackEngine) as MutableStateFlow<PlaybackState>
    private var previousPlaybackState: PlaybackState? = null
    private val stealth = StealthSettingsStore(object : StealthStorage {
        override fun entries(): Map<String, *> = emptyMap<String, Any>()
        override fun replace(values: Map<String, Any>): Boolean = true
    })
    private val chat = ChatPreview(id = 41L, title = "Synthetic navigation chat", initials = "SN",
        lastMessage = UiText.Raw(""), lastMessageTime = "", unreadCount = 0, avatarColorArgb = 0L)
    private fun tab(label: String) = compose.onNode(hasText(label) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    @Before
    fun seedSyntheticMiniPlayer() {
        previousPlaybackState = playbackState.value
        val track = PlaybackItem(
            key = "synthetic-music-tab-track",
            kind = MediaKind.Audio,
            path = "",
            title = "Synthetic music title",
            trackTitle = "Synthetic music title",
            performer = "Synthetic artist",
            album = "Synthetic album",
            durationSeconds = 181,
            accountId = "synthetic-route-test",
        )
        playbackState.value = PlaybackState(item = track, queue = listOf(track), queueIndex = 0)
    }

    @After
    fun restorePlaybackState() {
        previousPlaybackState?.let { playbackState.value = it }
        previousPlaybackState = null
    }

    @Test fun chatsMusicBackReturnsToChats() {
        showApp(musicEnabled = true)
        tab(app.getString(R.string.tabs_chats)).performClick()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        tab(app.getString(R.string.settings_music_title)).performClick()
        compose.waitForIdle()
        tab(app.getString(R.string.settings_music_title)).assertIsSelected()
        assertMusicNavigationOwnership()
        compose.onNodeWithText("Synthetic music title").assertIsDisplayed()
        compose.onNodeWithText("Synthetic artist").assertIsDisplayed()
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

    @Test fun hiddenMusicStillOpensFromSettingsAndBackReturnsThere() {
        assumeTrue(javaClass.simpleName == "MusicTabPhoneRoutesUiTest")
        showApp(musicEnabled = false)
        val settings = app.getString(R.string.settings_title)
        val appearance = app.getString(R.string.settings_page_appearance)
        val music = app.getString(R.string.settings_music_title)
        tab(settings).performClick()
        compose.onNodeWithText(appearance).performScrollTo().performClick()
        compose.onNodeWithText(music).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Synthetic music title").assertIsDisplayed()
        tab(music).assertDoesNotExist()

        pressBack()
        compose.waitForIdle()
        tab(settings).assertIsSelected()
        compose.onNodeWithText(music).assertExists()

        pressBack()
        compose.waitForIdle()
        tab(settings).assertIsSelected()
        compose.onNodeWithText(appearance).assertExists()
        compose.onNodeWithText(music).assertDoesNotExist()
    }

    @Test fun musicTabUsesTheSharedEdgeToEdgeSlideAndKeepsDockAndPlayer() {
        assumeTrue(javaClass.simpleName == "MusicTabPhoneRoutesUiTest")
        // Floating placement exercises the measured mini-player gap from #1637/#1645.
        showApp(
            musicEnabled = true,
            appearance = AppearanceConfig(navigationPlacement = NavigationPlacement.Floating),
        )
        tab(app.getString(R.string.tabs_chats)).performClick()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width.toFloat()
        val dockBefore = compose.onNodeWithTag(MainTabDockTag).fetchSemanticsNode()
        val dockX = dockBefore.positionInRoot.x
        val dockY = dockBefore.positionInRoot.y

        compose.mainClock.autoAdvance = false
        tab(app.getString(R.string.settings_music_title)).performClick()
        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        val musicX = positionX(pageTag(MainTab.Music))
        val chatsX = positionX(pageTag(MainTab.Chats))
        assertTrue("Music must enter from the trailing edge like the other tabs, x=$musicX", musicX > 0f)
        assertTrue(
            "Chats must slide out edge-to-edge, not with the shorter push parallax, x=$chatsX",
            chatsX < -rootWidth * 0.4f,
        )
        assertDockStable(dockBefore.id, dockX, dockY)

        compose.mainClock.advanceTimeBy(500L)
        compose.waitForIdle()
        tab(app.getString(R.string.settings_music_title)).assertIsSelected()
        compose.onNodeWithText("Synthetic music title").assertIsDisplayed()
        assertMusicNavigationOwnership()
        val player = compose.onNodeWithTag(MusicPlayerMainDockInsetTag, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val dock = compose.onNodeWithTag(MainTabDockTag).fetchSemanticsNode().boundsInRoot
        assertEquals(
            "The page-owned mini-player keeps the shared dock gap",
            with(compose.density) { DefaultNavigationDockGap.toPx() },
            dock.top - player.bottom,
            1f,
        )

        compose.mainClock.autoAdvance = true
        pressBack()
        compose.waitForIdle()
        tab(app.getString(R.string.tabs_chats)).assertIsSelected()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
    }

    @Test fun musicDockReverseAndRapidSwitchKeepOneStationaryHost() {
        assumeTrue(javaClass.simpleName == "MusicTabPhoneRoutesUiTest")
        showApp(musicEnabled = true)
        tab(app.getString(R.string.tabs_chats)).performClick()
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        val dockBefore = compose.onNodeWithTag(MainTabDockTag).fetchSemanticsNode()
        val dockX = dockBefore.positionInRoot.x
        val dockY = dockBefore.positionInRoot.y

        compose.mainClock.autoAdvance = false
        tab(app.getString(R.string.settings_music_title)).performClick()
        compose.mainClock.advanceTimeBy(80L)
        tab(app.getString(R.string.tabs_chats)).performClick()
        compose.mainClock.advanceTimeBy(60L)
        compose.waitForIdle()

        assertTrue(
            "Music must retreat toward the trailing edge on the reverse slide, x=${positionX(pageTag(MainTab.Music))}",
            positionX(pageTag(MainTab.Music)) > 0f,
        )
        assertTrue(
            "Chats must return from the leading edge on the reverse slide, x=${positionX(pageTag(MainTab.Chats))}",
            positionX(pageTag(MainTab.Chats)) < 0f,
        )
        assertDockStable(dockBefore.id, dockX, dockY)

        compose.mainClock.advanceTimeBy(500L)
        compose.waitForIdle()
        tab(app.getString(R.string.tabs_chats)).assertIsSelected()

        // Interrupt a fresh Music slide with Calls before the first transition settles.
        tab(app.getString(R.string.settings_music_title)).performClick()
        compose.mainClock.advanceTimeBy(60L)
        tab(app.getString(R.string.tabs_calls)).performClick()
        compose.mainClock.advanceTimeBy(60L)
        assertDockStable(dockBefore.id, dockX, dockY)

        compose.mainClock.advanceTimeBy(500L)
        compose.waitForIdle()
        tab(app.getString(R.string.tabs_calls)).assertIsSelected()
        assertEquals(
            0,
            compose.onAllNodesWithTag(pageTag(MainTab.Music), useUnmergedTree = true).fetchSemanticsNodes().size,
        )
    }

    private fun pageTag(tab: MainTab): String = "$MainTabPageTagPrefix-${tab.name}"

    private fun positionX(tag: String): Float =
        compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x

    private fun assertDockStable(dockId: Int, x: Float, y: Float) {
        val dock = compose.onNodeWithTag(MainTabDockTag).fetchSemanticsNode()
        assertEquals(1, compose.onAllNodesWithTag(MainTabDockTag).fetchSemanticsNodes().size)
        assertEquals(dockId, dock.id)
        assertEquals(x, dock.positionInRoot.x, 1f)
        assertEquals(y, dock.positionInRoot.y, 1f)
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
        compose.onNodeWithTag("applied-theme-${appearance.designStyle.name}-${appearance.mode.isDark(systemDark = false)}").assertExists()
        tab(app.getString(R.string.settings_music_title)).performClick()
        compose.waitForIdle()
        tab(app.getString(R.string.settings_music_title)).assertIsSelected()
        assertMusicNavigationOwnership()
        compose.onNodeWithText("Synthetic music title").assertIsDisplayed()
        compose.onNodeWithText("Synthetic artist").assertIsDisplayed()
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
            val systemDark = false // The test qualifiers are explicitly light; requested modes are resolved as in MainActivity.
            val design = rememberDesign(appearance)
            val appliedDark = appearance.mode.isDark(systemDark)
            val glassBackdrop = rememberGlassBackdrop()
            BeyGramTheme(
                darkTheme = appliedDark,
                tokens = resolveTokens(appearance, systemDark),
                design = design,
                messageTextSizeSp = appearance.messageTextSizeSp,
                messageLineSpacing = appearance.messageLineSpacing,
            ) {
                // MainActivity resolves persisted appearance before entering BeyGramAppContent and provides the
                // matching theme/design locals. Mirror that production boundary here rather than testing Default light.
                CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop) {
                    Box(Modifier.fillMaxSize().testTag("applied-theme-${LocalDesignSystem.current.style.name}-${LocalBeyGramDarkTheme.current}")) {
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
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "en-rUS-w360dp-h720dp-xhdpi")
class MusicTabPhoneRoutesUiTest : MusicTabRouteCases()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = BeyGramApplication::class, qualifiers = "en-rUS-w1000dp-h800dp-xhdpi")
class MusicTabWideRoutesUiTest : MusicTabRouteCases()
