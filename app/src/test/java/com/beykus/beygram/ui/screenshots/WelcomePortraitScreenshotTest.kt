package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.graphics.BitmapFactory
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.junit4.StateRestorationTester
import com.beykus.beygram.R
import com.beykus.beygram.ui.screens.start.*
import com.beykus.beygram.ui.screens.chats.ChatsScreen
import com.beykus.beygram.ui.components.BeyGramModalHostProvider
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.rememberBeyGramModalHost
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.TelegramChatFolders
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import kotlinx.coroutines.flow.MutableStateFlow
import com.beykus.beygram.ui.screens.auth.LoginPhoneScreen
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.navigation.AppRoute
import com.beykus.beygram.data.appearance.WelcomeHistory
import com.beykus.beygram.data.appearance.WallpaperPresets
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import org.robolectric.RuntimeEnvironment
import androidx.compose.foundation.layout.fillMaxSize
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.screens.theme.AppearanceChatPreview
import com.beykus.beygram.ui.screens.theme.AppearancePage
import com.beykus.beygram.ui.screens.theme.ThemeSettingsScreen
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibRuntimeStatus
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.ui.theme.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Review captures of production composables with synthetic readiness, no TDLib user or device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class WelcomePortraitScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun portraits() = welcome("portrait")

    @Config(qualifiers = "de-rDE-w320dp-h568dp-xhdpi")
    @Test fun compact() = welcome("compact")

    private fun welcome(size: String) {
        var logins = 0
        var proxies = 0
        val tokens = mutableStateOf(LightTokens)
        val ready = TdLibReadiness(true, TdLibRuntimeStatus.Available, TdLibRuntimeStatus.Available)
        compose.setContent {
            BeyGramTheme(darkTheme = tokens.value != LightTokens, tokens = tokens.value) {
                Box(Modifier.fillMaxSize().testTag("viewport")) {
                    StartScreen(ready, AuthState.WaitingForPhone, { proxies++ }, { logins++ })
                }
            }
        }
        compose.onNodeWithTag("start-first-light").assertIsSelected()
        compose.onNodeWithTag("start-login").assertIsDisplayed()
        compose.onNodeWithTag("start-proxy").assertIsDisplayed()
        capture("$size-dawn")
        compose.onNodeWithTag("start-silk-tide").performClick().assertIsSelected()
        capture("$size-silk")
        compose.runOnIdle { tokens.value = DarkTokens }
        capture("$size-silk-night")
        compose.onNodeWithTag("start-first-light").performClick()
        capture("$size-dawn-night")
        compose.runOnIdle { tokens.value = DarkTokens.toAmoled() }
        capture("$size-dawn-black")
        compose.onNodeWithTag("start-login").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("start-proxy").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, logins)
            assertEquals(1, proxies)
        }
    }

    @Test fun tourCanCloseReplayAndPreviewWithoutCommittingASelection() {
        val showing = mutableStateOf(false)
        var preview: String? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            BeyGramTheme(darkTheme = true, tokens = DarkTokens) {
                Box(Modifier.fillMaxSize().background(DarkTokens.bg).testTag("viewport")) {
                    if (showing.value) {
                        Box(Modifier.align(Alignment.BottomCenter).verticalScroll(rememberScrollState())) {
                            WelcomeTour(onClose = { showing.value = false }) {
                                preview = (it as WelcomeAction.TryWallpaper).wallpaper.id
                            }
                        }
                    } else {
                        WelcomeEntry(onOpen = { showing.value = true }, onDismiss = {})
                    }
                }
            }
        }
        compose.onNodeWithTag("welcome-open").performClick()
        compose.onNodeWithTag("welcome-other").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("welcome-try").performClick()
        compose.runOnIdle { assertEquals("silk-tide", preview) }
        compose.onNodeWithTag("welcome-close").performClick()
        compose.onNodeWithTag("welcome-try").assertDoesNotExist()
        compose.onNodeWithTag("welcome-open").performClick()
        compose.onNodeWithTag("welcome-try").performClick()
        compose.runOnIdle { assertEquals("first-light", preview) }
    }

    @Test fun actualAppearancePreviewKeepsBothThemesReadableInChat() {
        val draft = mutableStateOf(AppearanceConfig())
        compose.setContent {
            CompositionLocalProvider(LocalSystemReducedMotion provides true) {
                Box(Modifier.fillMaxSize().testTag("viewport")) {
                    AppearanceChatPreview(
                        config = draft.value, compact = false, animate = false, replayKey = 0,
                        systemDark = false, modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        for (scene in listOf("first-light", "silk-tide", "polar-lights", "lagoon", "prism-glass", "deep-field")) {
            for (mode in listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.Amoled)) {
                compose.runOnIdle {
                    draft.value = AppearanceConfig(mode = mode, wallpaper = ChatWallpaper.Preset(scene))
                }
                capture("preview-$scene-$mode")
            }
        }
    }

    @Test fun restorationDoesNotOfferLoginAndMissingBindingsExposeOnlyRecovery() {
        val loading = mutableStateOf(true)
        val ready = TdLibReadiness(true, TdLibRuntimeStatus.Available, TdLibRuntimeStatus.Available)
        compose.setContent {
            BeyGramTheme {
                StartScreen(
                    if (loading.value) ready else ready.copy(credentialsConfigured = false),
                    AuthState.Loading, {}, { error("Unavailable") }
                )
            }
        }
        compose.onNodeWithTag("start-login").assertDoesNotExist()
        compose.onNodeWithTag("start-proxy").assertDoesNotExist()
        compose.runOnIdle { loading.value = false }
        compose.onNodeWithTag("start-login").assertDoesNotExist()
        compose.onNodeWithTag("start-proxy").performScrollTo().assertIsDisplayed()
    }

    @Test fun fullInboxEntryAndHostedTour() {
        val history = WelcomeHistory(
            RuntimeEnvironment.getApplication().getSharedPreferences("entry-test", android.content.Context.MODE_PRIVATE),
            100, 200
        )
        val chats = listOf("Избранное", "Студия", "Лена", "Дом", "Прогулки").mapIndexed { index, name ->
            ChatPreview(
                id = 100L + index, title = name, initials = name.take(1),
                lastMessage = UiText.Raw(listOf("Фото", "Встреча в пятницу", "До завтра!", "Голосовое сообщение", "Маршрут на выходные")[index]),
                lastMessageTime = "10:2$index", unreadCount = index % 2, avatarColorArgb = 0xff7560ce
            )
        }
        compose.setContent {
            var showEntry by remember { mutableStateOf(history.hasNews) }
            var open by remember { mutableStateOf(false) }
            val host = rememberBeyGramModalHost()
            val design = rememberDesign(AppearanceConfig(designStyle = DesignStyle.LiquidGlass, glassQuality = GlassQuality.High))
            BeyGramTheme(darkTheme = true, tokens = DarkTokens, design = design) {
                Box(Modifier.fillMaxSize().background(DarkTokens.bg).testTag("viewport")) {
                    BeyGramModalHostProvider(host = host) {
                        if (open) BeyGramSheet(onDismissRequest = { open = false }) {
                            WelcomeTour(onClose = { open = false }) { error("Preview was not requested") }
                        }
                        ChatsScreen(
                            chats = chats, archivedChats = emptyList(), folderSnapshot = TelegramChatFolders(initialized = true),
                            folderChats = emptyMap(), folderLoadStates = emptyMap(), connectionState = TelegramConnectionState.Connected,
                            accountId = "test", onFolderLoadMore = {}, onPinFolderChat = { _, _, _ -> Result.success(Unit) },
                            onLoadFolder = { Result.failure(IllegalStateException()) }, onSaveFolder = { Result.success(1) },
                            onDeleteFolder = { Result.success(Unit) }, onReorderFolders = { _, _ -> Result.success(Unit) },
                            myProfile = null, observeFile = { MutableStateFlow(MediaFileState(it)) }, downloadFile = {},
                            onMyProfile = {}, onArchiveClick = {}, onMarkRead = { true }, onMarkUnread = { Result.success(Unit) },
                            onArchive = { true }, onPinChat = { _, _ -> Result.success(Unit) }, onMuteChat = { _, _ -> Result.success(Unit) },
                            onDeleteChat = { Result.success(Unit) }, onNewChat = {}, archiveHidden = false,
                            onArchiveHiddenChange = {}, onChatClick = {},
                            welcome = if (showEntry) {
                                {
                                    WelcomeEntry(
                                        onOpen = { history.acknowledge(); showEntry = false; open = true },
                                        onDismiss = { history.acknowledge(); showEntry = false }
                                    )
                                }
                            } else null
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("welcome-open").assertIsDisplayed()
        capture("inbox")
        compose.onNodeWithTag("welcome-open").performClick()
        compose.onNodeWithTag("beyGramGlassSheet").assertIsDisplayed()
        capture("tour-dawn")
        compose.onNodeWithTag("welcome-other").assertIsDisplayed().performClick()
        capture("tour-silk")
        compose.onNodeWithTag("welcome-close").performClick()
        compose.onNodeWithTag("welcome-open").assertDoesNotExist()
        compose.runOnIdle { check(!history.hasNews) }
    }

    @Test fun tryOnlyChangesTheEditorDraftUntilExplicitApply() {
        val app = RuntimeEnvironment.getApplication()
        val previous = AppearanceConfig(wallpaper = ChatWallpaper.Solid(0xffdae5f4.toInt()))
        var saved by mutableStateOf(previous)
        var draft by mutableStateOf(previous)
        var saves = 0
        compose.setContent {
            var inEditor by remember { mutableStateOf(false) }
            BeyGramTheme(darkTheme = false, tokens = LightTokens) {
                Box(Modifier.fillMaxSize().testTag("viewport")) {
                    if (inEditor) {
                        ThemeSettingsScreen(
                            saved = saved, draft = draft, onDraftChange = { draft = it },
                            onSave = { saves++; saved = it; draft = it }, onBack = { inEditor = false },
                            manageWallpaperFiles = false, initialPageName = AppearancePage.Wallpapers.name
                        )
                    } else {
                        WelcomeTour(onClose = {}) { action ->
                            draft = saved.copy(wallpaper = (action as WelcomeAction.TryWallpaper).wallpaper)
                            inEditor = true
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("welcome-try").performClick()
        compose.onNodeWithText(app.getString(R.string.theme_apply)).assertIsEnabled()
        compose.runOnIdle {
            assertEquals(0, saves)
            assertEquals(previous, saved)
            assertEquals(ChatWallpaper.Preset("first-light"), draft.wallpaper)
        }
        val subtitle = app.getString(R.string.wallpaper_curated_subtitle, WallpaperPresets.size)
        check(subtitle.contains(WallpaperPresets.size.toString()))
        compose.onNodeWithText(subtitle).assertIsDisplayed()
        capture("wallpaper-draft")
        compose.onNodeWithText(app.getString(R.string.theme_editor_cancel)).performClick()
        compose.runOnIdle {
            assertEquals(previous, draft)
            assertEquals(0, saves)
        }
        compose.onNodeWithContentDescription(app.getString(R.string.wallpaper_preset_silk_tide))
            .performScrollTo().performClick()
        compose.onNodeWithText(app.getString(R.string.theme_apply)).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, saves)
            assertEquals(previous.copy(wallpaper = ChatWallpaper.Preset("silk-tide")), saved)
        }
    }

    @Test fun livePresetsUseTheExistingDraftAndApplyFlow() {
        val app = RuntimeEnvironment.getApplication()
        val previous = AppearanceConfig(wallpaper = ChatWallpaper.Preset("first-light", 17))
        var saved by mutableStateOf(previous)
        var draft by mutableStateOf(previous)
        var saves = 0
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens) {
                ThemeSettingsScreen(
                    saved = saved, draft = draft, onDraftChange = { draft = it },
                    onSave = { saves++; saved = it; draft = it }, onBack = {},
                    manageWallpaperFiles = false, initialPageName = AppearancePage.Wallpapers.name
                )
            }
        }
        compose.onNodeWithContentDescription(app.getString(R.string.wallpaper_preset_polar_lights))
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(previous, saved)
            assertEquals(ChatWallpaper.Preset("polar-lights", 17), draft.wallpaper)
        }
        compose.onNodeWithText(app.getString(R.string.wallpaper_live_hint)).assertExists()
        compose.onNodeWithContentDescription(app.getString(R.string.wallpaper_preset_lagoon))
            .performScrollTo().performClick()
        compose.onNodeWithText(app.getString(R.string.theme_apply)).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, saves)
            assertEquals(previous.copy(wallpaper = ChatWallpaper.Preset("lagoon", 17)), saved)
        }
    }

    @Test fun textOnlyEditionNeedsNeitherAPresetNorAnAction() {
        var closed = false
        val plain = WelcomeStory(42, R.string.welcome_news, listOf(WelcomePage(R.string.app_name, R.string.auth_phone_title)))
        compose.setContent {
            BeyGramTheme {
                WelcomeTour(onClose = { closed = true }, story = plain) { error("No action") }
            }
        }
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.auth_phone_title)).assertIsDisplayed()
        compose.onNodeWithTag("welcome-other").assertDoesNotExist()
        compose.onNodeWithTag("welcome-try").assertDoesNotExist()
        compose.onNodeWithTag("welcome-close").performClick()
        compose.runOnIdle { check(closed) }
    }

    @Test fun waitingForPhoneBackSurvivesRecreationWithoutRearmingSeenEdition() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("navigation-test", android.content.Context.MODE_PRIVATE)
        val history = WelcomeHistory(prefs, 100, 100)
        val ready = TdLibReadiness(true, TdLibRuntimeStatus.Available, TdLibRuntimeStatus.Available)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            var route by rememberSaveable { mutableStateOf(AppRoute.Start) }
            val intro = rememberWelcomeNavigation(history, "test")
            LaunchedEffect(route) { if (intro.redirectToPhone(route)) route = AppRoute.LoginPhone }
            BeyGramTheme {
                if (route == AppRoute.Start) {
                    StartScreen(ready, AuthState.WaitingForPhone, {}) { route = intro.continueToPhone() }
                } else {
                    LoginPhoneScreen(
                        authState = AuthState.WaitingForPhone, connectionState = TelegramConnectionState.Connected,
                        onBack = { route = intro.backToStart() }, onContinue = {}, onReconnect = {},
                        onProxySettings = {}, onQrLogin = {}, onCancelQrLogin = {}
                    )
                }
            }
        }
        compose.onNodeWithTag("start-login").performScrollTo().performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        compose.onNodeWithTag("start-login").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("start-login").performScrollTo().performClick()
        compose.onNodeWithText(app.getString(R.string.auth_phone_title)).assertIsDisplayed()
        compose.runOnIdle {
            check(!history.needsIntroduction && !history.hasNews)
            check(!WelcomeHistory(prefs, 100, 250).hasNews)
        }
    }

    // Review-only image, scoped to this file under build/. Never record over a checked-in golden.
    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(name: String) {
        compose.waitForIdle()
        val file = File("build/outputs/roborazzi/review/welcome-$name.png")
        file.parentFile?.mkdirs()
        compose.onNodeWithTag("viewport").captureRoboImage(file, RoborazziOptions(taskType = RoborazziTaskType.Record))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val compact = name.startsWith("compact-")
        assertEquals(if (compact) 640 else 720, bounds.outWidth)
        assertEquals(if (compact) 1136 else 1560, bounds.outHeight)
    }
}
