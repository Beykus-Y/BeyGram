package com.beykus.beygram

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.beykus.beygram.data.archive.ArchiveSettingsStore
import com.beykus.beygram.data.archive.archivePreferencesName
import com.beykus.beygram.data.music.MusicLibraries
import com.beykus.beygram.data.tdlib.TdLibBootstrap
import com.beykus.beygram.data.tdlib.AccountDeletionTracker
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibTelegramRepository
import com.beykus.beygram.data.tdlib.TdSecondaryAccountController
import com.beykus.beygram.data.tdlib.TdAccountRegistry
import com.beykus.beygram.data.tdlib.TdAccountStorageLayout
import com.beykus.beygram.data.update.AutomaticUpdateChecks
import com.beykus.beygram.data.update.UpdateCoordinator
import com.beykus.beygram.data.update.UpdateNoticeStore
import com.beykus.beygram.data.update.updateBannerState
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.deeplink.YandexMusicTarget
import com.beykus.beygram.deeplink.yandexHasSubscription
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.ui.screens.playback.PlayerExpansionHost
import com.beykus.beygram.ui.screens.playback.PlayerExpansion
import com.beykus.beygram.ui.screens.playback.PlayerModalUnderlay
import com.beykus.beygram.ui.screens.chat.openWithSystemHandler
import com.beykus.beygram.deeplink.PendingTelegramDeepLink
import com.beykus.beygram.deeplink.TelegramDeepLinkParser
import com.beykus.beygram.deeplink.TelegramDeepLinkRoute
import com.beykus.beygram.deeplink.TelegramDeepLinkRouter
import com.beykus.beygram.diagnostics.MultiAccountDiagnostics
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.UserMessageException
import com.beykus.beygram.domain.model.ArchiveSettings
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.domain.model.ChatInvitePreview
import com.beykus.beygram.domain.model.ForumTopic
import com.beykus.beygram.domain.model.ForumTopicIcon
import com.beykus.beygram.domain.model.InviteJoinOutcome
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.domain.model.TelegramProxyDraft
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.navigation.AppRoute
import com.beykus.beygram.navigation.appRouteFromStored
import com.beykus.beygram.navigation.equalizerBackRouteName
import com.beykus.beygram.navigation.equalizerEntryReturnRouteName
import com.beykus.beygram.navigation.lyricsSetupReturnDestination
import com.beykus.beygram.navigation.accountRouteCanRender
import com.beykus.beygram.navigation.LegacyAuthRouteGate
import com.beykus.beygram.navigation.legacyAuthRouteGate
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.MainTabPreferences
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.hasConfirmedForumTopics
import com.beykus.beygram.ui.screens.chat.isCurrentForumRequest
import com.beykus.beygram.ui.screens.chat.forumTopicsResultAtRequestStart
import com.beykus.beygram.domain.model.canOpenGroupStatistics
import com.beykus.beygram.domain.model.PublicChatOpenResult
import com.beykus.beygram.domain.model.InteractionEffect
import com.beykus.beygram.domain.model.StealthBlockedException
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackNotice
import com.beykus.beygram.playback.MusicSessionStore
import com.beykus.beygram.playback.restoreMusicSession
import com.beykus.beygram.playback.saveableMusicSession
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.EqualizerRuntime
import com.beykus.beygram.playback.EqualizerStore
import com.beykus.beygram.ui.components.MainTabRail
import com.beykus.beygram.ui.components.LocalRailCreateChat
import com.beykus.beygram.ui.components.LocalWindowLayout
import com.beykus.beygram.ui.components.WindowNavigation
import com.beykus.beygram.ui.components.WindowLayout
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.components.MainTabsScaffold
import com.beykus.beygram.ui.components.MainTabsHost
import com.beykus.beygram.ui.components.MusicRootTabsScaffold
import com.beykus.beygram.ui.components.LocalMainTabTransitionOrigin
import com.beykus.beygram.ui.components.LocalBackgroundMediaDownload
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.BeyGramModalHost
import com.beykus.beygram.ui.components.BeyGramModalHostProvider
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.auth.LoginCodeScreen
import com.beykus.beygram.ui.screens.auth.LoginPasswordScreen
import com.beykus.beygram.ui.screens.auth.LoginPhoneScreen
import com.beykus.beygram.ui.screens.archive.ArchiveScreen
import com.beykus.beygram.ui.screens.calls.CallsScreen
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.NavigationHistory
import com.beykus.beygram.ui.motion.NavigationMove
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.motion.rememberRouteTransitionSpec
import com.beykus.beygram.ui.motion.rememberChatProfileTransitionController
import com.beykus.beygram.ui.motion.ChatProfileBackOrchestration
import com.beykus.beygram.ui.motion.ChatProfileFlightVisuals
import com.beykus.beygram.ui.motion.ChatProfilePushOrchestration
import com.beykus.beygram.ui.motion.ChatProfileTransitionOverlay
import com.beykus.beygram.ui.motion.ChatProfileWindowFingerprint
import com.beykus.beygram.ui.motion.chatProfilePairContentTransform
import com.beykus.beygram.ui.components.ChatAvatar
import com.beykus.beygram.ui.screens.chat.chatPresenceLine
import com.beykus.beygram.ui.accessibility.rememberSystemReducedMotion
import com.beykus.beygram.ui.screens.chat.ChatAnimationPreferences
import com.beykus.beygram.ui.screens.chat.ChatScreen
import com.beykus.beygram.ui.screens.chat.isWaveChat
import com.beykus.beygram.ui.screens.chat.preparedTimeline
import com.beykus.beygram.ui.screens.chat.LocalChatAnimationPreferences
import com.beykus.beygram.ui.screens.chat.LocalAutoDownloadFile
import com.beykus.beygram.ui.screens.chat.VideoNoteDelivery
import com.beykus.beygram.ui.screens.chat.VideoNoteExportCenter
import com.beykus.beygram.ui.screens.chat.MessageThreadScreen
import com.beykus.beygram.ui.screens.chat.ForumTopicsScreen
import com.beykus.beygram.ui.screens.chat.ForumTopicsLoadingScreen
import com.beykus.beygram.ui.screens.chat.ForumTopicsFailureScreen
import com.beykus.beygram.ui.screens.chat.ForumTopicRailPane
import com.beykus.beygram.ui.screens.chat.ForumTopicTabStrip
import com.beykus.beygram.ui.screens.chat.initialPanelTopicId
import com.beykus.beygram.ui.screens.chats.ChatsScreen
import com.beykus.beygram.ui.screens.chats.ChatsDetailPlaceholder
import com.beykus.beygram.ui.screens.chats.ChatsTwoPaneScaffold
import com.beykus.beygram.ui.screens.chats.chatListHighlightedId
import com.beykus.beygram.ui.screens.chats.chatListPaneWidthDp
import com.beykus.beygram.ui.screens.chats.isTwoPaneChatsWidth
import com.beykus.beygram.ui.screens.chats.rememberChatsScreenState
import com.beykus.beygram.ui.screens.chats.CreateChannelScreen
import com.beykus.beygram.ui.screens.chats.CreateGroupScreen
import com.beykus.beygram.ui.screens.chats.NewChatScreen
import com.beykus.beygram.ui.screens.chats.GlobalSearchScreen
import com.beykus.beygram.ui.screens.chats.GlobalSearchSession
import com.beykus.beygram.ui.screens.chats.MarkReadConfirmationDialog
import com.beykus.beygram.ui.screens.chats.MarkReadConfirmationState
import com.beykus.beygram.ui.screens.chats.MarkReadRequest
import com.beykus.beygram.ui.screens.stories.StoryPublisherScreen
import com.beykus.beygram.ui.screens.stories.StoryViewerScreen
import com.beykus.beygram.ui.screens.contacts.ContactsScreen
import com.beykus.beygram.ui.screens.contacts.ContactsScreenState
import com.beykus.beygram.ui.screens.diagnostics.ConnectionDiagnosticsScreen
import com.beykus.beygram.ui.screens.diagnostics.DiagnosticsScreen
import com.beykus.beygram.ui.screens.diagnostics.ResourcesScreen
import com.beykus.beygram.ui.screens.diagnostics.ReportProblemScreen
import com.beykus.beygram.ui.screens.settings.LastSeenSettingsScreen
import com.beykus.beygram.ui.screens.settings.ExperimentsScreen
import com.beykus.beygram.ui.screens.settings.ProviderSettingsHosts
import com.beykus.beygram.ui.screens.settings.NavigationSettingsScreen
import com.beykus.beygram.ui.screens.settings.PrivacySettingsScreen
import com.beykus.beygram.ui.screens.settings.StealthSettingsScreen
import com.beykus.beygram.ui.screens.settings.rememberStealthSettings
import com.beykus.beygram.ui.screens.settings.AccountSecurityScreen
import com.beykus.beygram.ui.screens.settings.BlockedSendersScreen
import com.beykus.beygram.ui.screens.settings.StorageSettingsScreen
import com.beykus.beygram.ui.screens.settings.AutoDownloadSettingsScreen
import com.beykus.beygram.ui.screens.settings.SpeechSettingsScreen
import com.beykus.beygram.ui.screens.settings.VideoMessageSettingsScreen
import com.beykus.beygram.ui.screens.settings.SettingsScreen
import com.beykus.beygram.ui.screens.settings.AppLockSettingsScreen
import com.beykus.beygram.ui.screens.settings.AccountSwitcherSheet
import com.beykus.beygram.ui.screens.settings.AccountSwitcherMeta
import com.beykus.beygram.ui.screens.settings.AccountSwitcherIdentity
import com.beykus.beygram.ui.screens.settings.AccountRecoveryScreen
import com.beykus.beygram.ui.screens.settings.accountSwitcherErrorReason
import com.beykus.beygram.ui.screens.settings.accountSwitcherErrorResource
import com.beykus.beygram.ui.screens.settings.ActiveSessionsScreen
import com.beykus.beygram.ui.screens.settings.LanguageScreen
import com.beykus.beygram.ui.screens.settings.StableUpdatesScreen
import com.beykus.beygram.ui.screens.start.StartScreen
import com.beykus.beygram.ui.screens.start.WelcomeEntry
import com.beykus.beygram.ui.screens.start.WelcomeTour
import com.beykus.beygram.ui.screens.start.WelcomeAction
import com.beykus.beygram.ui.screens.start.rememberWelcomeNavigation
import com.beykus.beygram.data.appearance.WelcomeHistory
import com.beykus.beygram.ui.screens.profile.ChannelStatisticsScreen
import com.beykus.beygram.ui.screens.profile.ChatMembersScreen
import com.beykus.beygram.ui.screens.profile.GiftFileAccess
import com.beykus.beygram.ui.screens.profile.GiftsScreen
import com.beykus.beygram.ui.screens.profile.ProvideGiftFileAccess
import com.beykus.beygram.ui.screens.profile.PremiumScreen
import com.beykus.beygram.ui.screens.profile.GroupManagementScreen
import com.beykus.beygram.ui.screens.profile.LocalAddProfileAudio
import com.beykus.beygram.ui.screens.profile.ProfileScreen
import com.beykus.beygram.ui.screens.profile.canOfferProfileSecretChat
import com.beykus.beygram.ui.screens.profile.addPlaybackItemToProfile
import com.beykus.beygram.ui.screens.profile.StarsScreen
import com.beykus.beygram.ui.screens.theme.AppearanceDraftSaver
import com.beykus.beygram.ui.screens.theme.ThemeSettingsScreen
import com.beykus.beygram.ui.screens.profile.EditProfileScreen
import com.beykus.beygram.domain.model.NotificationOpenRequest
import com.beykus.beygram.notifications.NotificationRuntime
import com.beykus.beygram.notifications.TriggerWordsStore
import com.beykus.beygram.ui.screens.notifications.NotificationSettingsScreen
import com.beykus.beygram.ui.screens.notifications.TriggerMentionsScreen
import com.beykus.beygram.ui.screens.notifications.TriggerWordsScreen
import com.beykus.beygram.data.vpn.VpnBackend
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.motion.MotionSettingsStore
import com.beykus.beygram.data.settings.ChatAnimationSettingsStore
import com.beykus.beygram.data.settings.ChatOverridesStore
import com.beykus.beygram.data.settings.DelayedSendSettingsStore
import com.beykus.beygram.data.settings.ForumNavigationMode
import com.beykus.beygram.data.settings.ForumNavigationStore
import com.beykus.beygram.data.settings.TranslationSettingsStore
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.presence.LastSeenSettingsStore
import com.beykus.beygram.data.settings.StealthSettingsStore
import com.beykus.beygram.ui.screens.proxy.ProxyConnectScreen
import com.beykus.beygram.ui.screens.proxy.ProxyConnectTab
import com.beykus.beygram.ui.screens.proxy.ProxyListScreen
import com.beykus.beygram.ui.screens.proxy.SecondaryProxySettingsScreen
import com.beykus.beygram.ui.screens.proxy.ProxyRestoreDialog
import com.beykus.beygram.ui.screens.notifications.NotificationPermissionCoordinator
import com.beykus.beygram.share.IncomingShare
import com.beykus.beygram.share.ShareSessions
import com.beykus.beygram.share.DirectShareShortcuts
import com.beykus.beygram.ui.screens.share.ShareTargetScreen
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beykus.beygram.ui.screens.playback.MusicPlayerLauncher
import com.beykus.beygram.ui.screens.playback.PlayerPanel
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import com.beykus.beygram.ui.screens.playback.EqualizerScreen
import com.beykus.beygram.ui.screens.playback.MusicSearchScreen
import com.beykus.beygram.ui.screens.playback.LocalOpenEqualizer
import com.beykus.beygram.ui.screens.playback.LocalOpenMusicSearch
import com.beykus.beygram.ui.screens.playback.LocalOpenMyMusic
import com.beykus.beygram.ui.screens.playback.LocalOpenSpeechSettings
import com.beykus.beygram.ui.screens.playback.LocalOpenSpeechExperiments
import com.beykus.beygram.ui.screens.bgmusic.LocalOpenMusicPlaylist
import com.beykus.beygram.ui.screens.music.ProviderMusicHosts
import com.beykus.beygram.ui.screens.music.LocalOpenProviderAlbum
import com.beykus.beygram.ui.screens.music.LocalOpenProviderArtist
import com.beykus.beygram.ui.screens.music.LocalOpenProviderPlaylist
import com.beykus.beygram.ui.screens.music.LocalOpenMusicSettings
import com.beykus.beygram.ui.screens.music.MusicSettingsScreen
import com.beykus.beygram.ui.screens.music.MyMusicScreen
import com.beykus.beygram.ui.screens.music.MusicHomeSource
import com.beykus.beygram.ui.screens.music.MusicPlaylistScreen
import com.beykus.beygram.ui.screens.music.ChatLibraryLink
import com.beykus.beygram.ui.screens.music.chatCollectionId
import com.beykus.beygram.ui.screens.playback.LocalPlaybackRepositorySource
import com.beykus.beygram.ui.screens.playback.PlaybackRepositorySource
import com.beykus.beygram.ui.text.resolve
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine

/** Экраны, где мини-плеер встроен в свою разметку: над нижним меню или над полем ввода. На остальных экранах он стоит снизу. */
private val playerBarHostRoutes = setOf(
    AppRoute.Chats, AppRoute.Calls, AppRoute.Contacts, AppRoute.Settings, AppRoute.Chat, AppRoute.MessageThread,
    AppRoute.Stories, AppRoute.StoryPublisher,
    AppRoute.MyMusic, AppRoute.MusicPlaylist, AppRoute.MusicCollection
)

/** Корни нижнего меню: переход между ними — переключение вкладки, а не push или pop. */
private val tabRootRoutes = MainTab.entries.mapTo(HashSet()) { it.route }

/** Экраны чатов делят одну панель на широком экране, поэтому переход между ними там не анимируется. */
private val chatSlotRoutes = setOf(AppRoute.Chats, AppRoute.Chat, AppRoute.MessageThread)

// Secondary screens that take one pane of the split layout instead of the whole window: these replace the list...
private val listPaneRoutes = setOf(AppRoute.Archive, AppRoute.GlobalSearch, AppRoute.NewChat)

// ...and these replace the open chat, so the list stays where it is.
private val detailPaneRoutes = setOf(AppRoute.ChatInfo, AppRoute.ChatMembers, AppRoute.ChatManagement, AppRoute.MemberProfile)

private val twoPaneSlotRoutes = chatSlotRoutes + listPaneRoutes + detailPaneRoutes

@Composable
fun BeyGramApp(
    appearance: AppearanceConfig,
    onAppearanceChange: (AppearanceConfig) -> Unit,
    notificationRequest: NotificationOpenRequest? = null,
    onNotificationHandled: (Long) -> Unit = {},
    incomingShare: IncomingShare? = null,
    onIncomingShareHandled: (Long) -> Unit = {},
    pendingDeepLink: PendingTelegramDeepLink? = null,
    onDeepLinkBound: (Long, String) -> Unit = { _, _ -> },
    onDeepLinkHandled: (Long) -> Unit = {},
    onSecureScreenChange: (Boolean) -> Unit = {},
    locked: Boolean = false,
    /** A tap on the update notification. Consumed only once the Updates screen is actually shown. */
    openUpdates: Boolean = false,
    onOpenUpdatesHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val videoMessageSettings = remember(context) { VideoMessageSettingsStore(context) }
    val lastSeenSettings = remember(context) { LastSeenSettingsStore(context) }
    val tdLibReadiness = remember(context) {
        TdLibBootstrap(context).readiness()
    }
    val notificationRuntime = remember(context) { NotificationRuntime.get(context) }
    val repository = remember(context, tdLibReadiness) {
        if (tdLibReadiness.canCreateClient) {
            TdLibTelegramRepository.getInstance(context.applicationContext)
        } else {
            UnavailableTelegramRepository()
        }
    }
    // Бэкенд прокси живёт в процессе: его область работы — область приложения, а не экрана.
    val vpnBackend = remember(context, repository) {
        VpnBackend.getInstance(
            context = context.applicationContext,
            connectionState = repository.connectionState,
            scope = (context.applicationContext as BeyGramApplication).applicationScope,
            setTdLibProxy = repository::setMihomoProxyEnabled,
            isTdLibProxyEnabled = repository::isMihomoProxyEnabled
        )
    }
    // A background restore that could not start the listener is retried here, where the system allows starting it.
    LaunchedEffect(vpnBackend) { vpnBackend.restoreFromScreen() }
    DisposableEffect(repository, notificationRuntime) { notificationRuntime.attach(repository); onDispose { } }

    BeyGramAppContent(
        legacyRepository = repository,
        tdLibReadiness = tdLibReadiness,
        appearance = appearance,
        onAppearanceChange = onAppearanceChange,
        notificationRuntime = notificationRuntime,
        vpnBackend = vpnBackend,
        recordingSettings = videoMessageSettings,
        lastSeenSettings = lastSeenSettings,
        notificationRequest = notificationRequest,
        onNotificationHandled = onNotificationHandled,
        incomingShare = incomingShare,
        onIncomingShareHandled = onIncomingShareHandled,
        pendingDeepLink = pendingDeepLink,
        onDeepLinkBound = onDeepLinkBound,
        onDeepLinkHandled = onDeepLinkHandled,
        onSecureScreenChange = onSecureScreenChange,
        locked = locked,
        openUpdates = openUpdates,
        onOpenUpdatesHandled = onOpenUpdatesHandled
    )
}

@Composable
internal fun BeyGramAppContent(
    legacyRepository: TelegramRepository,
    tdLibReadiness: TdLibReadiness,
    appearance: AppearanceConfig,
    onAppearanceChange: (AppearanceConfig) -> Unit,
    notificationRuntime: NotificationRuntime,
    vpnBackend: VpnBackend,
    recordingSettings: VideoMessageSettingsStore,
    lastSeenSettings: LastSeenSettingsStore,
    notificationRequest: NotificationOpenRequest?,
    onNotificationHandled: (Long) -> Unit,
    incomingShare: IncomingShare?,
    onIncomingShareHandled: (Long) -> Unit,
    pendingDeepLink: PendingTelegramDeepLink?,
    onDeepLinkBound: (Long, String) -> Unit,
    onDeepLinkHandled: (Long) -> Unit,
    onSecureScreenChange: (Boolean) -> Unit,
    locked: Boolean,
    // Defaults keep existing callers (including tests added by other work) source-compatible.
    openUpdates: Boolean = false,
    onOpenUpdatesHandled: () -> Unit = {},
    stealthStoreForRepository: (TelegramRepository) -> StealthSettingsStore? = {
        (it as? TdLibTelegramRepository)?.stealthSettings
    }
) {
    val context = LocalContext.current
    // ---- Реактивное состояние ------------------------------------------------
    // The original TDLib singleton is always the legacy session. It must NOT
    // be reused as a stand-in for an offline or newly selected second account.
    val secondaryAccountController = remember(context, legacyRepository) {
        TdSecondaryAccountController.get(context, primaryRoute = { legacyRepository.currentRoute().getOrNull() })
    }
    val musicSessionStore = remember(context) { MusicSessionStore(context) }
    val accountRegistry = remember(context) { TdAccountRegistry(context.applicationContext.filesDir) }
    // Saved alongside route/chat IDs: never briefly present restored secondary navigation
    // through legacy TDLib during Activity recreation.
    var selectedAccountId by rememberSaveable { mutableStateOf(TdAccountStorageLayout.LEGACY_ACCOUNT_ID) }
    var accountRegistryReady by remember { mutableStateOf(false) }
    var accountRegistryError by remember { mutableStateOf(false) }
    val accountChoice = secondaryAccountController.coordinator.snapshot.collectAsStateWithLifecycle().value

    val accountRow = accountChoice.accounts.firstOrNull { it.accountId == selectedAccountId }
    // produceState keeps its previous value until the producer reassigns it. The account ID travels with the
    // repository, so a switch never exposes the previous account's repository in the frame that selects the new one.
    val producedRepository by produceState<Pair<String, TelegramRepository?>>(
        initialValue = selectedAccountId to
            (if (selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID) legacyRepository else null),
        selectedAccountId, accountRow?.phase, accountRow?.networkSuspended
    ) {
        // Read the key once: a producer must never label its result with a selection made after it started.
        val accountId = selectedAccountId
        val row = accountRow
        val target: TelegramRepository? = when {
            accountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID -> legacyRepository
            row?.connectedInThisProcess != true ||
                row.phase != com.beykus.beygram.data.tdlib.TdAccountAuthPhase.READY ||
                row.networkSuspended -> null
            else -> try {
                withContext(Dispatchers.IO) {
                    secondaryAccountController.coordinator.fullRepository(
                        accountId, context.applicationContext
                    )
                }
            } catch (cancelled: CancellationException) {
                // A cancelled producer must not publish its stale result over the new selection.
                throw cancelled
            } catch (_: Throwable) {
                // Any other failure leaves the selected account without a repository, as runCatching did before.
                null
            }
        }
        value = accountId to target
    }
    // The legacy repository needs no async work. A secondary repository is null until it is produced for this selection.
    val repositorySelection: TelegramRepository? =
        if (selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID) legacyRepository
        else producedRepository.takeIf { it.first == selectedAccountId }?.second
    // The unavailable repository is intentionally EMPTY, not legacy data.
    // No caller of a secondary route may fall back to the first account.
    val unavailableAccountRepository = remember { UnavailableTelegramRepository() }
    val repository = repositorySelection ?: unavailableAccountRepository
    // Delivery of auto-approved video notes is owned by the app, not by an open chat screen (#1228). Bind it to the
    // account whose repository is actually available; drafts of other accounts stay queued until they become active.
    LaunchedEffect(repositorySelection, selectedAccountId) {
        val active = repositorySelection
        if (active == null) {
            // No repository yet for the newly selected account: never keep delivering the previous one.
            VideoNoteExportCenter.unbindDelivery()
        } else {
            VideoNoteExportCenter.bindDelivery(
                VideoNoteDelivery(selectedAccountId) { chatId, topicId, media, reply ->
                    active.sendMedia(chatId, media, "", reply, forumTopicId = topicId).map { Unit }
                }
            )
        }
    }
    val selectedAuthState by repository.authState.collectAsStateWithLifecycle()
    val legacyAuthState by legacyRepository.authState.collectAsStateWithLifecycle()
    val primaryAccountSelected = selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID
    val authState = if (primaryAccountSelected) legacyAuthState else selectedAuthState
    // ---- Автопроверка обновлений ---------------------------------------------
    // One process-wide coordinator, one stored release, one snooze record. The banner is a projection of that state,
    // it never creates a second source of "an update is available".
    val updateCoordinator = remember(context) { UpdateCoordinator.get(context) }
    val updateUiState by updateCoordinator.state.collectAsStateWithLifecycle()
    val updateNoticeStore = remember(context) { UpdateNoticeStore(context) }
    val welcome = remember(context) { WelcomeHistory.open(context) }
    val welcomeNav = rememberWelcomeNavigation(welcome, selectedAccountId)
    var newsAvailable by remember(welcome) { mutableStateOf(welcome.hasNews) }
    var tourOpen by rememberSaveable(selectedAccountId) { mutableStateOf(false) }
    val dismissNews = {
        welcome.acknowledge()
        newsAvailable = false
    }
    val openTour = {
        dismissNews()
        tourOpen = true
    }
    var updateSnoozeRevision by remember { mutableIntStateOf(0) }
    // The installed version decides whether an offer is still an offer; it changes only after an install.
    val installedUpdateCode = remember(updateUiState.status) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }
            .getOrDefault(0L)
    }
    val updateSnoozedUntil = remember(updateNoticeStore, updateSnoozeRevision) { updateNoticeStore.snoozedUntil() }
    LaunchedEffect(updateSnoozedUntil) {
        val until = updateSnoozedUntil ?: return@LaunchedEffect
        var remaining = until - System.currentTimeMillis()
        if (remaining <= 0L) return@LaunchedEffect
        while (remaining > 0L) {
            delay(remaining)
            remaining = until - System.currentTimeMillis()
        }
        updateSnoozeRevision++
    }
    val updateBanner = remember(updateUiState, installedUpdateCode, updateSnoozeRevision) {
        updateBannerState(
            state = updateUiState,
            installedCode = installedUpdateCode,
            now = System.currentTimeMillis(),
            snoozedCode = updateNoticeStore.snoozedVersionCode(),
            snoozedUntil = updateSnoozedUntil,
        )
    }
    // Keyed by the account's repository: a question asked for one account is dropped when the user switches to another.
    val markReadConfirmation = remember(repository) { MarkReadConfirmationState() }
    val stealthSettings by rememberStealthSettings((repository as? TdLibTelegramRepository)?.stealthSettings)
    val markChatRead: suspend (ChatPreview) -> Boolean = { chat ->
        repository.markChatRead(chat.id).onFailure { failure ->
            // A stealth refusal waits for the answer in the dialog. The swipe action ignores this result, so nothing shows.
            if (failure is StealthBlockedException) markReadConfirmation.ask(MarkReadRequest.Chat(chat))
        }.isSuccess
    }
    val markAllReadScope = rememberCoroutineScope()
    val archiveChat: suspend (ChatPreview) -> Boolean = { chat -> repository.setChatArchived(chat.id, true).isSuccess }
    val unarchiveChat: suspend (ChatPreview) -> Boolean = { chat -> repository.setChatArchived(chat.id, false).isSuccess }
    val connectionState by repository.connectionState.collectAsStateWithLifecycle()
    // Direct-share shortcuts and their bare IDs originate ONLY from legacy.
    LaunchedEffect(legacyRepository) {
        (context.applicationContext as BeyGramApplication).startDirectShare(legacyRepository)
    }
    val myProfile by repository.myProfile.collectAsStateWithLifecycle()
    val bioLimit by repository.bioLengthLimit.collectAsStateWithLifecycle()
    val lastSeenStyle by lastSeenSettings.style.collectAsStateWithLifecycle()
    // A chat concealed by the lock gate is not a visible chat: do not suppress its
    // notifications or advance their handled watermark while locked.
    LifecycleResumeEffect(repository, locked) {
        val visible = !locked
        repository.setAppForeground(visible)
        // После репозитория: отметка «прослушано» уходит через него, и ему нужен уже действующий передний план.
        PlaybackEngine.setForeground(visible)
        onPauseOrDispose {
            repository.setAppForeground(false)
            // Checkpoint the actual seek position on backgrounding, rather than waiting up to five seconds.
            saveableMusicSession(PlaybackEngine.state.value, selectedAccountId)?.let(musicSessionStore::save)
            PlaybackEngine.setForeground(false)
        }
    }

    // ---- Локальный UI-state --------------------------------------------------
    var routeName by rememberSaveable { mutableStateOf(AppRoute.Start.name) }
    var speechSettingsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Settings.name) }
    var speechSettingsOpenedFromLyrics by rememberSaveable { mutableStateOf(false) }
    // Equalizer always exits to Settings in its own back handler; remember where it was opened, so both that handler
    // and the toolbar return to the chat/profile/settings that actually opened it.
    var equalizerReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Settings.name) }
    // The equalizer was opened from the full player: Back reopens the player instead of leaving only the bare screen.
    var equalizerOpenedFromPlayer by rememberSaveable { mutableStateOf(false) }
    // Search can open from Settings or a global player on any screen; Back returns to that origin.
    var musicSearchReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Settings.name) }
    var myMusicReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Settings.name) }
    // The music sign-in opens from Experiments or from the source tab of the music screen; Back returns there.
    var musicSignInReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Experiments.name) }
    // Set when the music screen opened the search from its field: the keyboard comes up at once.
    var musicSearchFocusOnOpen by rememberSaveable { mutableStateOf(false) }
    // Set when that field was on the source tab: the source's results come first.
    var musicSearchHomeSource by rememberSaveable { mutableStateOf<MusicHomeSource?>(null) }
    // Collection screens of the optional music source, one per line: an album opened from a playlist stacks on it,
    // and Back returns through them to the route the first one was opened from.
    var musicCollectionStack by rememberSaveable { mutableStateOf("") }
    var musicCollectionReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyMusic.name) }
    var musicPlaylistId by rememberSaveable { mutableStateOf("") }
    // Where Back from the playlist goes: My Music, the chat whose `.bgmusic` preview opened it, or the chat info
    // when the playlist is a chat's collection.
    var musicPlaylistReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyMusic.name) }
    var musicSettingsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyMusic.name) }
    // The account that opened the playlist. Playlists belong to an account, so a switch leaves the playlist behind.
    var musicPlaylistAccountId by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(selectedAccountId) {
        if (routeName == AppRoute.MusicPlaylist.name && musicPlaylistAccountId != selectedAccountId) {
            musicPlaylistId = ""
            musicPlaylistAccountId = ""
            routeName = AppRoute.MyMusic.name
        }
    }
    var previousRouteName by rememberSaveable { mutableStateOf(AppRoute.Start.name) }
    // One shared account switcher is rendered above every route.
    var accountSwitcherVisible by rememberSaveable { mutableStateOf(false) }
    var accountSwitcherAddMode by rememberSaveable { mutableStateOf(false) }
    var accountSwitcherRouteAccountId by rememberSaveable { mutableStateOf<String?>(null) }

    fun openAccountsFrom(source: String) {
        if (MultiAccountDiagnostics.isVerbose()) {
            MultiAccountDiagnostics.milestone(
                code = "account_switcher_open",
                stage = "requested",
                attrs = mapOf("source" to source, "ready" to (!locked).toString())
            )
        }
        accountSwitcherVisible = true
    }
    // A restored secondary account may be selected before its native session is up.
    var recoveryBusy by remember { mutableStateOf(false) }
    var recoveryError by remember { mutableStateOf<UiText?>(null) }
    // A restored session can take a moment to attach its full repository. Show
    // a neutral loading state briefly instead of flashing an error recovery UI.
    var recoveryGrace by remember(selectedAccountId) { mutableStateOf(true) }
    LaunchedEffect(selectedAccountId) {
        recoveryGrace = true
        kotlinx.coroutines.delay(8_000)
        recoveryGrace = false
    }
    // Route carries the source account; never fall back to legacy on missing ID.
    var notificationSecondaryChatId by rememberSaveable { mutableStateOf<Long?>(null) }
    var notificationSecondaryChatToken by rememberSaveable { mutableStateOf<Long?>(null) }
    var notificationSecondaryTopicId by rememberSaveable { mutableStateOf(0L) }
    var globalSearchQuery by rememberSaveable { mutableStateOf("") }
    val globalSearchSession = rememberSaveable(saver = GlobalSearchSession.stateSaver) { GlobalSearchSession(globalSearchQuery) }
    val globalSearchNavScope = rememberCoroutineScope()
    // The choice made on the appearance screen but not applied yet. Every subsection edits this same draft,
    // so navigation, the full preview and Activity recreation never lose pending choices.
    var appearanceDraft by rememberSaveable(stateSaver = AppearanceDraftSaver) { mutableStateOf<AppearanceConfig?>(null) }
    var phone by rememberSaveable { mutableStateOf("") }
    var selectedChatId by rememberSaveable { mutableStateOf(0L) }
    // A channel post's discussion thread is an overlay over the same chat visit; only ids survive recreation.
    var threadChannelChatId by rememberSaveable { mutableStateOf(0L) }
    var threadPostId by rememberSaveable { mutableStateOf(0L) }
    // Inspecting a commenter temporarily leaves the thread overlay; keep the composer outside it.
    var threadDraftText by rememberSaveable { mutableStateOf("") }
    var threadDraftEntities by rememberSaveable { mutableStateOf(ArrayList<MessageTextEntity>()) }
    var threadDraftReplyId by rememberSaveable { mutableStateOf(0L) }
    // The selected forum topic follows its parent chat. Other chats must never inherit the previous topic.
    var selectedTopicChatId by rememberSaveable { mutableStateOf(0L) }
    var selectedForumTopicId by rememberSaveable { mutableStateOf(0L) }
    // The all-messages feed of a forum: the messages of every topic in the chat's own history. It belongs to one chat visit, so a
    // chat or account switch starts with the topic list again; opening a topic or leaving for the chat list ends it.
    var forumAllMessages by rememberSaveable(selectedAccountId, selectedChatId) { mutableStateOf(false) }
    LaunchedEffect(selectedForumTopicId) {
        if (selectedForumTopicId > 0L) forumAllMessages = false
    }
    LaunchedEffect(routeName) {
        if (routeName == AppRoute.Chats.name) forumAllMessages = false
    }
    // A topic named by a notification or shared media may be hidden from the visible topics list.
    var trustedForumTopicId by rememberSaveable { mutableStateOf(0L) }
    // Вложение из профиля открывает чат у своего сообщения; 0 значит, что переход не нужен.
    var chatFocusMessageId by rememberSaveable { mutableStateOf(0L) }
    // Профиль участника открывается по его личному чату; запоминаем чат и экран, куда вернуться.
    var memberChatId by rememberSaveable { mutableStateOf(0L) }
    var memberReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.ChatInfo.name) }
    // Куда вернуться из открытого чата: из архива — в архив, из контактов — в контакты, иначе — в список чатов.
    var chatBackRouteName by rememberSaveable { mutableStateOf(AppRoute.Chats.name) }
    // A link opened from a chat keeps one level of chat history, so Back returns to the conversation that was read.
    var linkReturnChatId by rememberSaveable { mutableStateOf(0L) }
    var linkReturnTopicChatId by rememberSaveable { mutableStateOf(0L) }
    var linkReturnTopicId by rememberSaveable { mutableStateOf(0L) }
    var linkReturnChatBackRouteName by rememberSaveable { mutableStateOf<String?>(null) }
    var linkReturnRouteName by rememberSaveable { mutableStateOf<String?>(null) }
    // Открытый из статистики пост возвращает в статистику, а сама статистика — в исходный чат.
    var statisticsChatBackRouteName by rememberSaveable { mutableStateOf(AppRoute.Chats.name) }
    // Статистику можно открыть из чата или из профиля супергруппы; возврат должен вести туда же.
    var statisticsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Chat.name) }
    // Заголовок зависит от точки входа: канал и супергруппа подписываются по-разному.
    var statisticsHeaderTitleRes by rememberSaveable { mutableIntStateOf(R.string.channel_statistics_title) }
    // Account badges are expensive: subscribe only while the shared account
    // switcher, a system share chooser or the recovery screen is visible.
    val accountMetadataVisible = accountSwitcherVisible || incomingShare != null ||
        selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
            !accountRouteCanRender(
                appRouteFromStored(routeName), selectedAccountId,
                (repositorySelection as? TdLibTelegramRepository)?.accountId
            )
    val accountMetadata by produceState<Map<String, AccountSwitcherMeta>>(
        initialValue = emptyMap(), accountMetadataVisible, accountChoice.accounts
    ) {
        if (!accountMetadataVisible) {
            value = emptyMap()
            return@produceState
        }
        kotlinx.coroutines.coroutineScope {
            launch {
                combine(
                    legacyRepository.myProfile,
                    legacyRepository.chats,
                    legacyRepository.archivedChats,
                    legacyRepository.connectionState
                ) { profile, chats, archived, connection ->
                    AccountSwitcherMeta(
                        identity = AccountSwitcherIdentity(
                            title = profile.info?.title.orEmpty(),
                            username = profile.info?.username.orEmpty(),
                            phone = profile.info?.phone.orEmpty(),
                            unread = (chats + archived).distinctBy { it.id }
                                .sumOf { it.unreadCount.coerceAtLeast(0) },
                            photo = profile.info?.photo,
                            connection = connection
                        ),
                        observeFile = legacyRepository::observeFile,
                        downloadFile = legacyRepository::downloadFile
                    )
                }.collect { item ->
                    val old = value[TdAccountStorageLayout.LEGACY_ACCOUNT_ID]
                    if (old?.identity != item.identity)
                        value = value + (TdAccountStorageLayout.LEGACY_ACCOUNT_ID to item)
                }
            }
            accountChoice.accounts.filter {
                it.connectedInThisProcess &&
                    it.phase == com.beykus.beygram.data.tdlib.TdAccountAuthPhase.READY &&
                    !it.networkSuspended
            }.forEach { row ->
                launch {
                    val source = runCatching {
                        withContext(Dispatchers.IO) {
                            secondaryAccountController.coordinator.fullRepository(row.accountId, context.applicationContext)
                        }
                    }.getOrNull() ?: return@launch
                    combine(
                        source.myProfile,
                        source.chats,
                        source.archivedChats,
                        source.connectionState
                    ) { profile, chats, archived, connection ->
                        AccountSwitcherMeta(
                            identity = AccountSwitcherIdentity(
                                title = profile.info?.title.orEmpty(),
                                username = profile.info?.username.orEmpty(),
                                phone = profile.info?.phone.orEmpty(),
                                unread = (chats + archived).distinctBy { it.id }
                                    .sumOf { it.unreadCount.coerceAtLeast(0) },
                                photo = profile.info?.photo,
                                connection = connection
                            ),
                            observeFile = source::observeFile,
                            downloadFile = source::downloadFile
                        )
                    }.collect { item ->
                        val old = value[row.accountId]
                        if (old?.identity != item.identity)
                            value = value + (row.accountId to item)
                    }
                }
            }
        }
    }
    var noticeError by remember { mutableStateOf<UiText?>(null) }
    // A protected chat and its info can be composed together while a route transition runs. Each holds its own claim,
    // so the outgoing screen releasing its claim cannot clear the flag the incoming screen still needs.
    var secureScreenClaims by remember { mutableIntStateOf(0) }
    val changeSecureScreenClaims: (Int) -> Unit = { delta ->
        secureScreenClaims += delta
        onSecureScreenChange(secureScreenClaims > 0)
    }
    // Server account deletion outlives this composition. Sticky cleanup errors are
    // delivered through the process-owned tracker, including after Activity recreation.
    val accountDeletion by AccountDeletionTracker.state.collectAsStateWithLifecycle()
    LaunchedEffect(accountDeletion.error) {
        val error = accountDeletion.error ?: return@LaunchedEffect
        noticeError = error
        AccountDeletionTracker.clearError()
    }
    LaunchedEffect(accountRegistry) {
        try {
            val state = withContext(Dispatchers.IO) { accountRegistry.loadOrCreate() }
            // A persisted route/chat may belong to a deleted or previously
            // selected account. Discard it BEFORE rendering can be unlocked.
            if (selectedAccountId != state.activeAccountId) {
                selectedChatId = 0L
                linkReturnChatId = 0L
                threadChannelChatId = 0L
                threadPostId = 0L
                selectedTopicChatId = 0L
                selectedForumTopicId = 0L
                trustedForumTopicId = 0L
                chatFocusMessageId = 0L
                memberChatId = 0L
                routeName = AppRoute.Chats.name
                globalSearchQuery = ""
                globalSearchSession.reset("")
            }
            selectedAccountId = state.activeAccountId
            MultiAccountDiagnostics.milestone(
                code = "account_selection_restore",
                stage = "loaded",
                accountId = state.activeAccountId,
                attrs = mapOf("count" to state.accountIds.size.toString())
            )
            secondaryAccountController.coordinator.refresh()
        } catch (_: Exception) {
            accountRegistryError = true
        } finally { accountRegistryReady = true }
    }

    fun resetAccountScopedState() {
        PlaybackEngine.stopAll()
        selectedChatId = 0L
        linkReturnChatId = 0L
        threadChannelChatId = 0L
        threadPostId = 0L
        selectedForumTopicId = 0L
        selectedTopicChatId = 0L
        trustedForumTopicId = 0L
        chatFocusMessageId = 0L
        memberChatId = 0L
        notificationSecondaryChatId = null
        notificationSecondaryChatToken = null
        notificationSecondaryTopicId = 0L
        globalSearchQuery = ""
        globalSearchSession.reset("")
    }
    val accountSwitchScope = rememberCoroutineScope()
    // Account deletion must survive Activity recreation; TDLib requests cannot be
    // cancelled once dispatched, so completion and local cleanup belong to the process.
    val applicationScope = remember(context) {
        (context.applicationContext as BeyGramApplication).applicationScope
    }
    val applyAccountSelection: suspend (String) -> Result<Unit> = { target ->
        val operation = MultiAccountDiagnostics.begin(
            "active_account_switch",
            target,
            mapOf("source" to selectedAccountId)
        )
        try {
            // Re-selecting the account already on screen must not reconnect it
            // or discard its chat position.
            val alreadySelected = target == selectedAccountId &&
                (target == TdAccountStorageLayout.LEGACY_ACCOUNT_ID || repositorySelection != null)
            if (!alreadySelected) {
                if (target != TdAccountStorageLayout.LEGACY_ACCOUNT_ID) {
                    // A persisted registry slot is not a running repository:
                    // restore the exact native session and prove that its full
                    // repository attaches before committing the selection.
                    withContext(Dispatchers.IO) {
                        operation.trace("ensure_native_ready")
                        secondaryAccountController.ensureReady(target)
                        operation.trace("native_ready")
                        secondaryAccountController.readyRepository(target, context.applicationContext)
                        operation.trace("repository_ready")
                    }
                }
                withContext(Dispatchers.IO) {
                    operation.trace("registry_select")
                    accountRegistry.selectAccount(target)
                }
                resetAccountScopedState()
                recoveryError = null
                selectedAccountId = target
                routeName = when {
                    target != TdAccountStorageLayout.LEGACY_ACCOUNT_ID -> AppRoute.Chats.name
                    legacyRepository.authState.value is AuthState.WaitingForPhone -> AppRoute.LoginPhone.name
                    legacyRepository.authState.value is AuthState.WaitingForQr -> AppRoute.LoginPhone.name
                    legacyRepository.authState.value is AuthState.WaitingForCode -> AppRoute.LoginCode.name
                    legacyRepository.authState.value is AuthState.WaitingForPassword -> AppRoute.LoginPassword.name
                    legacyRepository.authState.value == AuthState.Ready -> AppRoute.Chats.name
                    // A signed-out or still loading primary must not open an
                    // empty chat list: Start owns the retry/sign-in entry point.
                    else -> AppRoute.Start.name
                }
                operation.success(
                    "switched",
                    attrs = mapOf(
                        "route" to routeName,
                        "ready" to if (repositorySelection != null) "yes" else "no"
                    )
                )
            } else {
                operation.success("already_selected")
            }
            Result.success(Unit)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            operation.failure("switch_cancelled", cancelled)
            throw cancelled
        } catch (failure: Throwable) {
            operation.failure("switch", failure)
            Result.failure(failure)
        }
    }
    val chooseAccount: (String) -> Unit = { target ->
        accountSwitchScope.launch {
            applyAccountSelection(target).onFailure { failure ->
                noticeError = UiText.Raw(
                    context.getString(
                        accountSwitcherErrorResource(accountSwitcherErrorReason(failure))
                    )
                )
            }
        }
    }
    // Navigation after a confirmed server deletion is deliberately composition-owned.
    // The request itself runs in applicationScope; this effect lets a recreated
    // Activity finish the switch to the primary account if the old UI disappeared.
    LaunchedEffect(accountDeletion.running, accountDeletion.serverDeleted, accountDeletion.accountId) {
        if (accountDeletion.running || !accountDeletion.serverDeleted) return@LaunchedEffect
        val deletedAccountId = accountDeletion.accountId ?: return@LaunchedEffect
        if (deletedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID) {
            if (selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID) {
                routeName = AppRoute.Start.name
            }
        } else if (selectedAccountId == deletedAccountId) {
            applyAccountSelection(TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                .onFailure { failure ->
                    noticeError = UiText.Raw(
                        context.getString(
                            accountSwitcherErrorResource(accountSwitcherErrorReason(failure))
                        )
                    )
                }
        }
        AccountDeletionTracker.clearTerminal()
    }
    // «Показать в чате» из мини-плеера открывает сообщение, из которого запущен файл. Назад из чата: из архива — в архив, из контактов — в контакты, иначе — в список чатов.
    val currentAuthState by rememberUpdatedState(authState)
    // Выход из аккаунта останавливает общий плеер: его файл и «Показать в чате» относятся к прошлой сессии.
    LaunchedEffect(authState) { if (authState != AuthState.Ready) PlaybackEngine.stopAll() }
    val readyAccountsForLyricsCleanup = remember { mutableSetOf<String>() }
    LaunchedEffect(selectedAccountId, authState) {
        when (authState) {
            is AuthState.Ready -> readyAccountsForLyricsCleanup += selectedAccountId
            is AuthState.WaitingForPhone -> if (readyAccountsForLyricsCleanup.remove(selectedAccountId)) {
                com.beykus.beygram.data.lyrics.AppLyricsRepository.get(context)
                    .clearAccountCacheOffMain(selectedAccountId)
            }
            else -> Unit
        }
    }
    // Смена выбранного аккаунта не должна оставлять музыку/очередь прошлого аккаунта в общем плеере.
    LaunchedEffect(selectedAccountId) {
        PlaybackEngine.setActiveAccount(selectedAccountId)
        com.beykus.beygram.media.bgbeat.BgBeatManager.getInstance(context).onAccountChanged(selectedAccountId)
        if (com.beykus.beygram.media.bgmotion.BgMascotSettingsStore.getInstance(context).enabled.value) {
            com.beykus.beygram.media.bgmotion.BgMascotManager.getInstance(context).onAccountChanged(selectedAccountId)
        }
    }
    // Set up the process-owned recorder only once a real selected account can play music.
    // It still counts playback after the Activity goes away.
    LaunchedEffect(authState, repositorySelection) {
        (context.applicationContext as BeyGramApplication).startListenHistoryWhenReady(
            authState, hasRepository = repositorySelection != null
        )
    }
    // The music library follows the selected account.
    val musicLibrary = remember(context) { MusicLibraries.get(context) }
    LaunchedEffect(selectedAccountId) { musicLibrary.setActiveAccount(selectedAccountId) }
    // Restore only after the selected account's real repository is authorized and online. Paused restoration never
    // prepares a stream or starts a service. Identity is validated against TDLib before creating a queue.
    // Each account gets one pass per launch: a reconnect does not check the saved messages again. A pass that was
    // cut short by a lost connection is not marked done, so the next connection runs it.
    val musicRestorePassed = remember { mutableSetOf<String>() }
    val connected = connectionState == TelegramConnectionState.Connected
    LaunchedEffect(authState, selectedAccountId, repositorySelection, connected) {
        if (authState != AuthState.Ready || repositorySelection == null) return@LaunchedEffect
        val owner = selectedAccountId
        PlaybackEngine.setActiveAccount(owner)
        if (!connected || owner in musicRestorePassed) return@LaunchedEffect
        val saved = musicSessionStore.load(owner)
        // Writing is done by the playback layer for the whole process; this effect only restores after sign-in.
        if (saved != null && PlaybackEngine.state.value.item == null) {
            restoreMusicSession(context, repositorySelection, saved)
        }
        musicRestorePassed += owner
    }
    // One collector: the track-skipped notice is shown once per event.
    LaunchedEffect(Unit) {
        PlaybackEngine.notices.collect { notice ->
            when (notice) {
                PlaybackNotice.TrackSkipped ->
                    Toast.makeText(context, context.getString(R.string.playback_track_skipped), Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(Unit) {
        PlaybackEngine.showInChat.collect { origin ->
            if (currentAuthState != AuthState.Ready ||
                origin.accountId != selectedAccountId) return@collect
            if (routeName != AppRoute.Chat.name) {
                chatBackRouteName = when (routeName) {
                    AppRoute.Archive.name, AppRoute.Contacts.name -> routeName
                    else -> AppRoute.Chats.name
                }
            }
            selectedChatId = origin.chatId
            linkReturnChatId = 0L
            chatFocusMessageId = origin.messageId
            routeName = AppRoute.Chat.name
        }
    }
    // Скрытый архив остаётся скрытым после перезапуска: флаг лежит в настройках приложения.
    val chatPreferences = remember(context, selectedAccountId) {
        context.applicationContext.getSharedPreferences(archivePreferencesName(selectedAccountId), Context.MODE_PRIVATE)
    }
    var archiveHidden by remember(chatPreferences) {
        mutableStateOf(chatPreferences.getBoolean("archive_hidden", false))
    }
    val onArchiveHiddenChange: (Boolean) -> Unit = { hidden ->
        archiveHidden = hidden
        chatPreferences.edit().putBoolean("archive_hidden", hidden).apply()
    }
    val archiveSettingsStore = remember(context, selectedAccountId) {
        ArchiveSettingsStore.get(context, selectedAccountId)
    }
    val translationSettings = remember(context, selectedAccountId) {
        TranslationSettingsStore(context.applicationContext, selectedAccountId)
    }
    val chatOverrides = remember(context, selectedAccountId) {
        ChatOverridesStore(context.applicationContext, selectedAccountId)
    }
    // The forum view choices are local to this device and account; they never reach the server.
    val forumNavigation = remember(context, selectedAccountId) {
        ForumNavigationStore(context.applicationContext, selectedAccountId)
    }
    // Decorative chat animations are global and account-independent; the flow updates an open chat immediately.
    val chatAnimationStore = remember(context) { ChatAnimationSettingsStore(context.applicationContext) }
    val chatAnimationSettings by chatAnimationStore.state.collectAsStateWithLifecycle()
    // Equalizer preferences are device-local playback state, not Telegram-account data.
    val equalizerStore = remember(context) { EqualizerStore.get(context.applicationContext) }
    val equalizerSettings by equalizerStore.state.collectAsStateWithLifecycle()
    val equalizerRuntimeState by EqualizerRuntime.state.collectAsStateWithLifecycle()
    val chatAnimationPreferences = remember(chatAnimationSettings) {
        ChatAnimationPreferences(
            animatedEmoji = chatAnimationSettings.animatedEmoji,
            messageEffects = chatAnimationSettings.messageEffects
        )
    }
    // One observer for the whole app; every emoji/effect reads LocalSystemReducedMotion instead of polling the system.
    val reducedMotion = rememberSystemReducedMotion()
    // Motion presets and categories are global; every animated adapter resolves tokens against this state.
    val motionSettingsStore = remember(context) { MotionSettingsStore(context.applicationContext) }
    val motionSettings by motionSettingsStore.state.collectAsStateWithLifecycle()
    val archiveSettings by archiveSettingsStore.state.collectAsStateWithLifecycle()
    val archiveSettingsScope = rememberCoroutineScope()
    val onArchiveSettingsChange: (ArchiveSettings) -> Unit = { next ->
        val previous = archiveSettingsStore.state.value
        archiveSettingsStore.update(next)
        // Возврат из архива — настройка аккаунта: при ошибке записи возвращаем переключатель назад.
        if (next.returnOnNewMessage != previous.returnOnNewMessage) {
            archiveSettingsScope.launch {
                repository.setArchiveReturnsOnNewMessage(next.returnOnNewMessage).onFailure {
                    // Запись не прошла: показываем значение аккаунта, а не то, что было до нажатия.
                    val actual = repository.archiveReturnsOnNewMessage().getOrDefault(previous.returnOnNewMessage)
                    archiveSettingsStore.update(archiveSettingsStore.state.value.copy(returnOnNewMessage = actual))
                }
            }
        }
    }
    // Нижнее меню: какие разделы видны. Скрытые разделы открываются из профиля; настройка сохраняется между запусками.
    val tabPreferences = remember(context) { MainTabPreferences(context) }
    var tabVisibility by remember { mutableStateOf(tabPreferences.load()) }
    val onTabVisibilityChange: (TabVisibility) -> Unit = { visibility ->
        tabVisibility = visibility
        tabPreferences.save(visibility)
    }
    // Music is a dock root only while its optional tab is visible. A hidden Music opened from Settings keeps the
    // ordinary pushed route and its own Back destination.
    val musicTabInDock = tabVisibility.isVisible(MainTab.Music)
    val tabStateHolder = rememberSaveableStateHolder()
    // Поиск, папка и позиция списка живут выше раскладки: телефон, две панели, поворот и
    // складка переиспользуют одно состояние, а не создают список заново. Ключ аккаунта
    // не даёт поиску и id папок прошлого аккаунта перейти в следующий.
    val chatsScreenState = key(selectedAccountId) { rememberChatsScreenState() }
    // Куда вернуться из раздела нижнего меню и из уведомлений: их открывают из разных мест.
    var tabReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Chats.name) }
    var notificationsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Chats.name) }
    var triggerWordsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Notifications.name) }
    // The story viewer and publisher are full-screen routes; both return to where they were opened.
    var storyReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Chats.name) }
    var storyChatId by rememberSaveable { mutableLongStateOf(0L) }
    var storyInitialId by rememberSaveable { mutableIntStateOf(0) }
    // Оформление открывают из профиля и из настроек: запоминаем, откуда пришли.
    var appearanceReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyProfile.name) }
    // Premium, Stars и Gifts — read-only screens opened from profiles; keep the exact source route.
    var monetizationReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyProfile.name) }
    var starsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyProfile.name) }
    var giftsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.MyProfile.name) }
    var giftsProfileId by rememberSaveable { mutableStateOf(0L) }
    var giftsProfileSelf by rememberSaveable { mutableStateOf(false) }
    var giftsProfileTitle by rememberSaveable { mutableStateOf("") }
    var giftsInitialTab by rememberSaveable { mutableStateOf(com.beykus.beygram.domain.model.GiftsScreenTab.Received) }
    val openPremium: (AppRoute) -> Unit = { returnTo ->
        monetizationReturnRouteName = returnTo.name
        routeName = AppRoute.Premium.name
    }
    val openStars: (AppRoute) -> Unit = { returnTo ->
        starsReturnRouteName = returnTo.name
        routeName = AppRoute.Stars.name
    }
    val openGifts: (Long, Boolean, String, AppRoute) -> Unit = { profileId, self, title, returnTo ->
        giftsProfileId = profileId
        giftsProfileSelf = self
        giftsProfileTitle = title
        giftsInitialTab = com.beykus.beygram.domain.model.GiftsScreenTab.Received
        giftsReturnRouteName = returnTo.name
        routeName = AppRoute.Gifts.name
    }
    val openGiftShop: (Long, String, AppRoute) -> Unit = { profileId, title, returnTo ->
        giftsProfileId = profileId
        giftsProfileSelf = false
        giftsProfileTitle = title
        giftsInitialTab = com.beykus.beygram.domain.model.GiftsScreenTab.Shop
        giftsReturnRouteName = returnTo.name
        routeName = AppRoute.Gifts.name
    }
    val openTab: (MainTab, AppRoute) -> Unit = { tab, returnTo ->
        tabReturnRouteName = returnTo.name
        routeName = tab.route.name
    }
    val selectTab: (MainTab) -> Unit = { tab ->
        // A second tap on the active Chats tab brings its list back to the top instead of reopening the same screen.
        if (tab == MainTab.Chats && routeName == MainTab.Chats.route.name) chatsScreenState.requestScrollToTop()
        else if (tab == MainTab.Music) {
            // A dock tap always makes Chats the Back destination, exactly like the other roots, even when Music is
            // already open after being entered from Settings.
            myMusicReturnRouteName = AppRoute.Chats.name
            if (routeName != AppRoute.MyMusic.name) openTab(tab, AppRoute.Chats)
        } else openTab(tab, AppRoute.Chats)
    }
    val openNotifications: (AppRoute) -> Unit = { returnTo ->
        notificationsReturnRouteName = returnTo.name
        routeName = AppRoute.Notifications.name
    }
    val openTriggerWords: (AppRoute) -> Unit = { returnTo ->
        triggerWordsReturnRouteName = returnTo.name
        routeName = AppRoute.TriggerWords.name
    }
    // Проверка подключения открывается из уведомлений и из «Диагностики»: запоминаем, куда вернуться.
    var connectionDiagnosticsReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Notifications.name) }
    val openConnectionDiagnostics: (AppRoute) -> Unit = { returnTo ->
        connectionDiagnosticsReturnRouteName = returnTo.name
        routeName = AppRoute.ConnectionDiagnostics.name
    }
    // Экраны прокси открываются из нескольких мест: запоминаем, куда вернуться, и какую вкладку показать.
    var proxyReturnRouteName by rememberSaveable { mutableStateOf(AppRoute.Start.name) }
    var proxyConnectTabName by rememberSaveable { mutableStateOf(ProxyConnectTab.MTPROTO.name) }
    val openProxy: (AppRoute) -> Unit = { returnTo ->
        proxyReturnRouteName = returnTo.name
        routeName = AppRoute.Proxy.name
    }
    val openProxyConnect: (ProxyConnectTab) -> Unit = { tab ->
        proxyConnectTabName = tab.name
        routeName = AppRoute.ProxyConnect.name
    }
    // Профиль участника: открываем его личный чат и показываем сведения; назад возвращаемся туда, откуда открыли.
    val memberScope = rememberCoroutineScope()
    // Ответ на прежнее нажатие может прийти позже нового: тогда он не должен заменить выбранного участника.
    var latestMemberUserId by rememberSaveable { mutableStateOf(0L) }
    val openUserProfile: (Long, AppRoute) -> Unit = { userId, returnTo ->
        val sourceAccountId = selectedAccountId
        val sourceRepository = repository
        latestMemberUserId = userId
        memberScope.launch {
            sourceRepository.openPrivateChat(userId)
                .onSuccess { chatId ->
                    if (selectedAccountId == sourceAccountId && latestMemberUserId == userId) {
                        memberChatId = chatId
                        memberReturnRouteName = returnTo.name
                        routeName = AppRoute.MemberProfile.name
                    }
                }
                .onFailure { error ->
                    if (selectedAccountId == sourceAccountId && latestMemberUserId == userId)
                        noticeError = (error as? UserMessageException)?.text ?: UiText.Res(R.string.profile_member_open_failed)
                }
        }
    }
    // ---- External Telegram links --------------------------------------------
    // The parser only classifies the link. Every lookup is done by the selected account's repository, and joining a
    // chat or saving a proxy waits for the confirmation dialogs below.
    var deepLinkInvite by remember { mutableStateOf<DeepLinkInvitePrompt?>(null) }
    var deepLinkProxy by remember { mutableStateOf<DeepLinkProxyPrompt?>(null) }
    var deepLinkBusy by remember { mutableStateOf(false) }
    val deepLinkScope = rememberCoroutineScope()
    var entityLinkBusy by remember { mutableStateOf(false) }
    var inAppInviteToken by remember { mutableStateOf(0L) }
    fun openLinkedChat(chatId: Long, messageId: Long = 0L, topicId: Long = 0L) {
        val fromChat = routeName == AppRoute.Chat.name || routeName == AppRoute.MessageThread.name
        val sameChat = selectedChatId == chatId
        if (fromChat && !sameChat) {
            linkReturnChatId = selectedChatId
            linkReturnTopicChatId = selectedTopicChatId
            linkReturnTopicId = selectedForumTopicId
            linkReturnChatBackRouteName = chatBackRouteName
            linkReturnRouteName = routeName
        } else if (!fromChat) {
            linkReturnChatId = 0L
            linkReturnTopicChatId = 0L
            linkReturnTopicId = 0L
            linkReturnChatBackRouteName = null
            linkReturnRouteName = null
        }
        // A link to the already open chat only moves the focus; it must keep the origin saved by the link that
        // brought the reader here. Only an actual chat switch needs the chat-list fallback.
        if (!sameChat) chatBackRouteName = AppRoute.Chats.name
        selectedChatId = chatId
        selectedTopicChatId = if (topicId > 0L) chatId else 0L
        selectedForumTopicId = topicId
        trustedForumTopicId = topicId
        chatFocusMessageId = messageId
        routeName = AppRoute.Chat.name
    }
    fun openDeepLinkChat(chatId: Long, messageId: Long = 0L, topicId: Long = 0L) {
        linkReturnChatId = 0L
        selectedChatId = chatId
        selectedTopicChatId = if (topicId > 0L) chatId else 0L
        selectedForumTopicId = topicId
        trustedForumTopicId = topicId
        chatFocusMessageId = messageId
        chatBackRouteName = AppRoute.Chats.name
        routeName = AppRoute.Chat.name
    }
    // Opens a collection screen of a music source. Declared before the message link handler, which uses it for albums.
    fun openMusicCollection(ref: String) {
        if (routeName == AppRoute.MusicCollection.name) {
            musicCollectionStack = (musicCollectionStack.lines().filter { it.isNotBlank() } + ref).joinToString("\n")
        } else {
            musicCollectionReturnRouteName = routeName
            musicCollectionStack = ref
            routeName = AppRoute.MusicCollection.name
        }
    }
    // A link inside a message must be resolved by the selected account, never by a stale repository or browser.
    // The visible notice is the only failure path: a tap is never allowed to become a silent no-op.
    val openMessageEntity: (MessageEntityLink) -> Unit = { target ->
        if (!entityLinkBusy) {
            entityLinkBusy = true
            val sourceAccountId = selectedAccountId
            val sourceRepository = repository
            deepLinkScope.launch {
                try {
                    when (target) {
                        is MessageEntityLink.PublicChat -> {
                            val resolved = sourceRepository.resolvePublicChat(target.username)
                            if (selectedAccountId != sourceAccountId) return@launch
                            val chatId = resolved.getOrNull()
                            if (chatId == null) {
                                noticeError = (resolved.exceptionOrNull() as? UserMessageException)?.text
                                    ?: UiText.Res(R.string.message_link_username_failed, listOf("@${target.username}"))
                                return@launch
                            }
                            val opened = sourceRepository.openPublicChat(chatId)
                            if (selectedAccountId != sourceAccountId) return@launch
                            opened
                                .onSuccess { outcome ->
                                    when (outcome) {
                                        is PublicChatOpenResult.Opened -> openLinkedChat(outcome.chatId)
                                        PublicChatOpenResult.JoinRequestSent ->
                                            noticeError = UiText.Res(R.string.global_search_public_join_request_sent)
                                    }
                                }
                                .onFailure { failure ->
                                    noticeError = (failure as? UserMessageException)?.text
                                        ?: UiText.Res(R.string.message_link_username_failed, listOf("@${target.username}"))
                                }
                        }
                        is MessageEntityLink.User -> {
                            val opened = sourceRepository.openPrivateChat(target.userId)
                            if (selectedAccountId != sourceAccountId) return@launch
                            opened
                                .onSuccess { chatId -> openLinkedChat(chatId) }
                                .onFailure { failure ->
                                    noticeError = (failure as? UserMessageException)?.text
                                        ?: UiText.Res(R.string.err_app_open_chat_failed)
                                }
                        }
                        is MessageEntityLink.TelegramMessage -> {
                            val resolved = sourceRepository.resolveMessageLink(target.url)
                            if (selectedAccountId != sourceAccountId) return@launch
                            resolved
                                .onSuccess { message -> openLinkedChat(message.chatId, message.messageId, message.forumTopicId) }
                                .onFailure { failure ->
                                    noticeError = (failure as? UserMessageException)?.text
                                        ?: UiText.Res(R.string.chat_message_open_failed)
                                }
                        }
                        is MessageEntityLink.TelegramInvite -> {
                            val checked = sourceRepository.checkInviteLink(target.url)
                            if (selectedAccountId != sourceAccountId) return@launch
                            checked
                                .onSuccess { preview ->
                                    inAppInviteToken -= 1
                                    deepLinkInvite = DeepLinkInvitePrompt(
                                        token = inAppInviteToken,
                                        accountId = sourceAccountId,
                                        url = target.url,
                                        preview = preview,
                                        fromMessage = true
                                    )
                                }
                                .onFailure { failure ->
                                    noticeError = (failure as? UserMessageException)?.text
                                        ?: UiText.Res(R.string.err_app_open_chat_failed)
                                }
                        }
                        is MessageEntityLink.TelegramPhone -> {
                            val resolved = sourceRepository.resolvePhoneNumber(target.phone)
                            if (selectedAccountId != sourceAccountId) return@launch
                            resolved
                                .onSuccess { chatId -> openLinkedChat(chatId) }
                                .onFailure { failure ->
                                    noticeError = (failure as? UserMessageException)?.text
                                        ?: UiText.Res(R.string.err_app_open_chat_failed)
                                }
                        }
                        is MessageEntityLink.TelegramProxy -> {
                            inAppInviteToken -= 1
                            deepLinkProxy = DeepLinkProxyPrompt(
                                token = inAppInviteToken,
                                accountId = sourceAccountId,
                                draft = target.draft
                            )
                        }
                        // Yandex Music links the chat can play: an album opens its screen, a track starts playing.
                        // A failed lookup falls back to the browser, so a tap never ends without a result.
                        is MessageEntityLink.YandexMusic -> when (val music = target.target) {
                            is YandexMusicTarget.Album -> {
                                val host = ProviderMusicHosts.yandex()
                                if (host != null) openMusicCollection(host.albumRef(music.albumId))
                                else openWithSystemHandler(context, target.url)
                            }
                            is YandexMusicTarget.Track -> {
                                val result = MusicProviders.yandex(context)?.tracks(listOf(music.trackId))
                                if (selectedAccountId != sourceAccountId) return@launch
                                val track = when (val loaded = result) {
                                    is ProviderResult.Success -> loaded.value.firstOrNull()
                                    else -> null
                                }
                                // Only a loaded, available track can play. Without a subscription its album screen shows the notice instead.
                                val playable = track?.takeIf { it.isAvailable }
                                val albumId = track?.albumId ?: music.albumId
                                val host = ProviderMusicHosts.yandex()
                                when {
                                    playable != null && yandexHasSubscription(context) ->
                                        ProviderArtwork.playTracks(context, listOf(playable), 0)
                                    playable != null && albumId != null && host != null ->
                                        openMusicCollection(host.albumRef(albumId))
                                    else -> openWithSystemHandler(context, target.url)
                                }
                            }
                            is YandexMusicTarget.Playlist -> {
                                // Opens the playlist in the app when the account owns or follows it; any other gives the browser.
                                val result = MusicProviders.yandex(context)?.playlistByUuid(music.uuid)
                                if (selectedAccountId != sourceAccountId) return@launch
                                val playlist = when (val loaded = result) {
                                    is ProviderResult.Success -> loaded.value
                                    else -> null
                                }
                                val host = ProviderMusicHosts.yandex()
                                if (playlist != null && host != null) openMusicCollection(host.playlistRef(playlist))
                                else openWithSystemHandler(context, target.url)
                            }
                        }
                        // External URLs, email and phone are owned by the formatter's system-handler path.
                        is MessageEntityLink.ExternalUrl,
                        is MessageEntityLink.Email,
                        is MessageEntityLink.Phone -> Unit
                    }
                } finally {
                    entityLinkBusy = false
                }
            }
        }
    }
    LaunchedEffect(
        pendingDeepLink?.token,
        pendingDeepLink?.accountId,
        accountRegistryReady,
        accountRegistryError,
        selectedAccountId,
        authState,
        repositorySelection
    ) {
        val pending = pendingDeepLink ?: return@LaunchedEffect
        if (!accountRegistryReady || accountRegistryError) return@LaunchedEffect
        // A link already bound to another account waits until that account is selected again.
        if (pending.accountId != null && pending.accountId != selectedAccountId) return@LaunchedEffect
        // Signed-out links stay pending without an account binding and apply only after AuthState.Ready.
        if (authState != AuthState.Ready || repositorySelection == null) return@LaunchedEffect
        if (selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
            (repositorySelection as? TdLibTelegramRepository)?.accountId != selectedAccountId
        ) return@LaunchedEffect
        // Fix the account before the first lookup so a later account switch cannot apply this link elsewhere.
        if (pending.accountId == null) {
            onDeepLinkBound(pending.token, selectedAccountId)
            return@LaunchedEffect
        }
        val accountId = pending.accountId ?: return@LaunchedEffect
        // The confirmation already belongs to this link; an unrelated recomposition must not repeat the TDLib lookup.
        if (deepLinkInvite?.token == pending.token || deepLinkProxy?.token == pending.token) return@LaunchedEffect

        when (val target = TelegramDeepLinkRouter.route(TelegramDeepLinkParser.parse(pending.raw))) {
            TelegramDeepLinkRoute.Ignore -> onDeepLinkHandled(pending.token)
            is TelegramDeepLinkRoute.Chat -> {
                deepLinkBusy = true
                try {
                    val result = repository.resolvePublicChat(target.username)
                    if (selectedAccountId != accountId) return@LaunchedEffect
                    result
                        .onSuccess { chatId -> openDeepLinkChat(chatId) }
                        .onFailure { error ->
                            noticeError = (error as? UserMessageException)?.text
                                ?: UiText.Res(R.string.err_app_open_chat_failed)
                        }
                    onDeepLinkHandled(pending.token)
                } finally {
                    deepLinkBusy = false
                }
            }
            is TelegramDeepLinkRoute.Phone -> {
                deepLinkBusy = true
                try {
                    val result = repository.resolvePhoneNumber(target.phone)
                    if (selectedAccountId != accountId) return@LaunchedEffect
                    result
                        .onSuccess { chatId -> openDeepLinkChat(chatId) }
                        .onFailure { error ->
                            noticeError = (error as? UserMessageException)?.text
                                ?: UiText.Res(R.string.err_app_open_chat_failed)
                        }
                    onDeepLinkHandled(pending.token)
                } finally {
                    deepLinkBusy = false
                }
            }
            is TelegramDeepLinkRoute.UserId -> {
                deepLinkBusy = true
                try {
                    val result = repository.openPrivateChat(target.userId)
                    if (selectedAccountId != accountId) return@LaunchedEffect
                    result
                        .onSuccess { chatId -> openDeepLinkChat(chatId) }
                        .onFailure { error ->
                            noticeError = (error as? UserMessageException)?.text
                                ?: UiText.Res(R.string.err_app_open_chat_failed)
                        }
                    onDeepLinkHandled(pending.token)
                } finally {
                    deepLinkBusy = false
                }
            }
            is TelegramDeepLinkRoute.Message -> {
                deepLinkBusy = true
                try {
                    val result = repository.resolveMessageLink(target.url)
                    if (selectedAccountId != accountId) return@LaunchedEffect
                    result
                        .onSuccess { resolved ->
                            openDeepLinkChat(resolved.chatId, resolved.messageId, resolved.forumTopicId)
                        }
                        .onFailure { error ->
                            noticeError = (error as? UserMessageException)?.text
                                ?: UiText.Res(R.string.chat_message_open_failed)
                        }
                    onDeepLinkHandled(pending.token)
                } finally {
                    deepLinkBusy = false
                }
            }
            is TelegramDeepLinkRoute.Invite -> {
                deepLinkBusy = true
                try {
                    val result = repository.checkInviteLink(target.url)
                    if (selectedAccountId != accountId) return@LaunchedEffect
                    result
                        .onSuccess { preview ->
                            deepLinkInvite = DeepLinkInvitePrompt(
                                token = pending.token,
                                accountId = accountId,
                                url = target.url,
                                preview = preview
                            )
                        }
                        .onFailure { error ->
                            noticeError = (error as? UserMessageException)?.text
                                ?: UiText.Res(R.string.err_app_open_chat_failed)
                            onDeepLinkHandled(pending.token)
                        }
                } finally {
                    deepLinkBusy = false
                }
            }
            is TelegramDeepLinkRoute.Proxy -> {
                deepLinkProxy = DeepLinkProxyPrompt(
                    token = pending.token,
                    accountId = accountId,
                    draft = target.draft
                )
            }
        }
    }
    // A pending prompt belongs to the account that resolved it; switching accounts must not apply it elsewhere.
    LaunchedEffect(selectedAccountId) {
        if (deepLinkInvite?.accountId != selectedAccountId) deepLinkInvite = null
        if (deepLinkProxy?.accountId != selectedAccountId) deepLinkProxy = null
    }
    // A newer external link replaces a prompt that belonged to the previous one. An in-app invite has no pending
    // token (and a negative local one), so it must not be cleared just because the external deep-link slot is empty.
    LaunchedEffect(pendingDeepLink?.token) {
        val pendingToken = pendingDeepLink?.token ?: return@LaunchedEffect
        if (deepLinkInvite?.token != pendingToken) deepLinkInvite = null
        if (deepLinkProxy?.token != pendingToken) deepLinkProxy = null
    }
    // Signing out keeps the pending link but hides an action that belonged to the previous session.
    LaunchedEffect(authState) {
        if (authState != AuthState.Ready) {
            deepLinkInvite = null
            deepLinkProxy = null
        }
    }
    // A tap on the update notification opens the existing Updates screen. Until the account is ready and the app lock is
    // gone the request stays pending, so the screen is never opened behind a lock or before login.
    LaunchedEffect(openUpdates, authState, locked) {
        if (!openUpdates || locked) return@LaunchedEffect
        if (authState != AuthState.Ready) return@LaunchedEffect
        routeName = AppRoute.Updates.name
        onOpenUpdatesHandled()
    }
    // The first drawn frame is the user's own launch: the one moment a check may ignore how recent the last one was.
    LaunchedEffect(Unit) {
        AutomaticUpdateChecks.get(context, (context.applicationContext as BeyGramApplication).applicationScope)
            .onLaunch()
    }
    if (authState == AuthState.Ready && !locked) NotificationPermissionCoordinator(notificationRuntime)
    LaunchedEffect(authState, legacyAuthState, notificationRequest?.token, accountRegistryReady) {
        if (!accountRegistryReady || accountRegistryError) return@LaunchedEffect
        val request = notificationRequest ?: return@LaunchedEffect
        if (request.accountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID) {
            // Never reinterpret a secondary account notification's bare chat ID
            // as a legacy chat. Select the exact durable account source first.
            val target = request.accountId
            val operation = MultiAccountDiagnostics.begin("notification_account_open", target)
            try {
                check(request.chatId != null && request.chatId != 0L)
                val registryState = withContext(Dispatchers.IO) { accountRegistry.loadOrCreate() }
                check(target in registryState.accountIds)
                // The notification is authoritative only after this exact
                // account's full repository exists; otherwise its bare chat ID
                // could be rendered by a different source.
                withContext(Dispatchers.IO) {
                    operation.trace("ensure_native_ready")
                    secondaryAccountController.ensureReady(target)
                    operation.trace("native_ready")
                    secondaryAccountController.readyRepository(target, context.applicationContext)
                    operation.trace("repository_ready")
                    accountRegistry.selectAccount(target)
                }
                resetAccountScopedState()
                notificationSecondaryChatId = request.chatId
                notificationSecondaryChatToken = request.token
                notificationSecondaryTopicId = request.topicId
                selectedAccountId = target
                routeName = AppRoute.Chats.name
                operation.success("notification_switched")
            } catch (cancelled: CancellationException) {
                operation.failure("notification_switch_cancelled", cancelled)
                throw cancelled
            } catch (failure: Exception) {
                operation.failure("notification_switch", failure)
                noticeError = UiText.Raw(
                    context.getString(
                        accountSwitcherErrorResource(accountSwitcherErrorReason(failure))
                    )
                )
            } finally {
                onNotificationHandled(request.token)
            }
            return@LaunchedEffect
        }
        if (legacyAuthState != AuthState.Ready) return@LaunchedEffect
        // Legacy notifications always resolve against the legacy TDLib session.
        if (selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID) {
            try {
                withContext(Dispatchers.IO) {
                    accountRegistry.selectAccount(TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                }
            } catch (_: Exception) {
                noticeError = UiText.Raw(context.getString(R.string.secondary_accounts_registry_error))
                onNotificationHandled(request.token)
                return@LaunchedEffect
            }
            resetAccountScopedState()
            selectedAccountId = TdAccountStorageLayout.LEGACY_ACCOUNT_ID
        }
        if (request.proxy) openProxy(AppRoute.Chats)
        else if (request.settings) openNotifications(AppRoute.Chats)
        else request.chatId?.let { chatId ->
            val result = legacyRepository.loadChat(chatId)
            if (selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID) return@let
            if (result.isSuccess) {
                selectedChatId = chatId
                linkReturnChatId = 0L
                selectedTopicChatId = chatId
                selectedForumTopicId = request.topicId
                trustedForumTopicId = request.topicId
                chatBackRouteName = AppRoute.Chats.name
                routeName = AppRoute.Chat.name
            }
            else noticeError = (result.exceptionOrNull() as? UserMessageException)?.text ?: UiText.Res(R.string.err_app_open_chat_failed)
        }
        onNotificationHandled(request.token)
    }
    // A generic Android ACTION_SEND has no trustworthy Telegram account
    // identity. Require an explicit account choice BEFORE resolving numeric
    // chat IDs; published Direct Share shortcuts remain legacy-only.
    var shareAccountTarget by rememberSaveable(incomingShare?.requestId) {
        mutableStateOf(incomingShare?.let { ShareSessions.deliveryAccount(it.requestId) }
            ?: if (incomingShare?.targetChatId?.let { it != 0L } == true) TdAccountStorageLayout.LEGACY_ACCOUNT_ID else null)
    }
    val startedShareAccount = incomingShare?.let { ShareSessions.deliveryAccount(it.requestId) }
    LaunchedEffect(startedShareAccount) {
        if (startedShareAccount != null) shareAccountTarget = startedShareAccount
    }
    // A legacy Direct Share shortcut's numeric chat ID belongs ONLY to legacy.
    // Choosing another account discards that shortcut but keeps the attachment.
    var shareLegacyShortcut by rememberSaveable(incomingShare?.requestId) {
        mutableStateOf(incomingShare?.targetChatId?.let { it != 0L } == true)
    }
    val shareLegacyFinalLogout = legacyAuthState is AuthState.WaitingForPhone ||
        legacyAuthState is AuthState.WaitingForQr ||
        legacyAuthState is AuthState.WaitingForCode ||
        legacyAuthState is AuthState.WaitingForPassword
    if (incomingShare != null && shareLegacyShortcut &&
        shareAccountTarget == TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
        selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
        shareLegacyFinalLogout && accountRegistryReady && !accountRegistryError) {
        BeyGramDialog(
            onDismissRequest = { /* Keep the incoming URI grant until explicit cancel. */ },
            title = stringResource(R.string.multi_share_unavailable_title),
            message = stringResource(R.string.multi_share_unavailable_note),
            confirmText = stringResource(R.string.multi_share_choose_other),
            onConfirm = {
                shareLegacyShortcut = false
                shareAccountTarget = null
            },
            dismissText = stringResource(R.string.common_close),
            onDismiss = { onIncomingShareHandled(incomingShare.requestId) }
        )
    }
    // Starting TDLib with an inactive process can take seconds. This is NOT
    // a logout: keep the incoming content and never flash an error dialog.
    if (incomingShare != null && shareLegacyShortcut &&
        shareAccountTarget == TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
        selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
        legacyAuthState != AuthState.Ready && !shareLegacyFinalLogout &&
        accountRegistryReady && !accountRegistryError) {
        BeyGramDialog(
            onDismissRequest = { /* Wait for readiness or explicit account choice. */ },
            title = stringResource(R.string.multi_share_pick_title),
            message = stringResource(R.string.multi_share_wait_legacy),
            confirmText = stringResource(R.string.multi_share_choose_other),
            onConfirm = {
                shareLegacyShortcut = false
                shareAccountTarget = null
            },
            dismissText = stringResource(R.string.common_close),
            onDismiss = { onIncomingShareHandled(incomingShare.requestId) }
        )
    }
    if (incomingShare != null && shareAccountTarget == null && accountRegistryReady && !accountRegistryError) {
        BeyGramDialog(
            onDismissRequest = { onIncomingShareHandled(incomingShare.requestId) },
            title = stringResource(R.string.multi_share_pick_title),
            message = stringResource(R.string.multi_share_pick_note),
            content = {
                Column {
                    if (legacyAuthState == AuthState.Ready) {
                        TextButton(onClick = { shareAccountTarget = TdAccountStorageLayout.LEGACY_ACCOUNT_ID
                            if (selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID) chooseAccount(TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                        }) { Text(stringResource(R.string.secondary_accounts_primary)) }
                    }
                    accountChoice.accounts.forEachIndexed { index, row ->
                        val ready = row.phase == com.beykus.beygram.data.tdlib.TdAccountAuthPhase.READY &&
                            row.connectedInThisProcess && !row.networkSuspended
                        val label = accountMetadata[row.accountId]?.identity?.title?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.secondary_accounts_account_label, index + 2)
                        TextButton(
                            enabled = ready,
                            onClick = {
                                shareAccountTarget = row.accountId
                                if (selectedAccountId != row.accountId) chooseAccount(row.accountId)
                            }
                        ) {
                            Text(if (ready) label else "$label · " +
                                context.getString(R.string.account_switcher_status_not_connected))
                        }
                    }
                }
            },
            confirmText = stringResource(R.string.account_switcher_add),
            onConfirm = {
                accountSwitcherAddMode = true
                accountSwitcherVisible = true
            },
            dismissText = stringResource(R.string.common_close),
            onDismiss = { onIncomingShareHandled(incomingShare.requestId) }
        )
    }
    if (incomingShare != null && shareAccountTarget != null &&
        shareAccountTarget != selectedAccountId && accountRegistryReady && !accountRegistryError) {
        val target = shareAccountTarget!!
        val cancelSwitch: () -> Unit = {
            if (startedShareAccount != null) onIncomingShareHandled(incomingShare.requestId)
            else shareAccountTarget = null
        }
        BeyGramDialog(
            onDismissRequest = cancelSwitch,
            title = stringResource(R.string.multi_share_switch_title),
            message = stringResource(R.string.multi_share_switch_note),
            confirmText = stringResource(R.string.multi_share_switch_action),
            onConfirm = { chooseAccount(target) },
            dismissText = stringResource(if (startedShareAccount != null) R.string.common_close else R.string.multi_share_choose_other),
            onDismiss = cancelSwitch
        )
    }
    if (incomingShare != null && shareAccountTarget == selectedAccountId &&
        (startedShareAccount == null || startedShareAccount == selectedAccountId) && authState == AuthState.Ready && accountRegistryReady && !accountRegistryError) {
        // Архивные чаты тоже можно выбрать: отправка в них не требует вынимать их из архива.
        val shareChats by repository.chats.collectAsStateWithLifecycle()
        val shareArchivedChats by repository.archivedChats.collectAsStateWithLifecycle()
        val shareCaptionLimit = repository.messageLimits.collectAsStateWithLifecycle().value.caption
        // Отправка идёт в этой сессии. Пока она не закончилась, диалог не закрывается: иначе результат и частичная отправка пропадают вместе с ним.
        val shareSession = remember(incomingShare.requestId, selectedAccountId) { ShareSessions.of(context, incomingShare.requestId, incomingShare.uris, incomingShare.text, selectedAccountId) }
        // Новый запрос из «Поделиться» получает свежее состояние выбора, даже если диалог уже открыт.
        key(incomingShare.requestId, selectedAccountId) {
            ShareTargetScreen(
                requestId = incomingShare.requestId,
                initialChatId = if (shareLegacyShortcut &&
                    selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                    incomingShare.targetChatId else 0L,
                text = incomingShare.text,
                uris = incomingShare.uris,
                session = shareSession,
                captionLimit = shareCaptionLimit,
                observeFile = repository::observeFile,
                downloadFile = repository::downloadFile,
                chats = shareChats + shareArchivedChats,
                recipientRepository = repository,
                loadTopics = { chatId -> repository.forumTopics(chatId) },
                sendText = { chatId, topicId, text ->
                    repository.sendMessage(chatId, text, forumTopicId = topicId, clearDraft = false)
                },
                sendMedia = { chatId, topicId, media, caption ->
                    if (media.size == 1) repository.sendMedia(chatId, media.single(), caption, forumTopicId = topicId, options = com.beykus.beygram.domain.model.MessageSendOptions(shareDelivery = true))
                    else repository.sendMediaAlbum(chatId, media, caption, forumTopicId = topicId, options = com.beykus.beygram.domain.model.MessageSendOptions(shareDelivery = true))
                },
                onSent = { chatId, topicId ->
                    onIncomingShareHandled(incomingShare.requestId)
                    selectedTopicChatId = chatId
                    selectedForumTopicId = topicId
                    trustedForumTopicId = topicId
                    selectedChatId = chatId
                    linkReturnChatId = 0L
                    chatBackRouteName = AppRoute.Chats.name
                    routeName = AppRoute.Chat.name
                },
                onCancel = { onIncomingShareHandled(incomingShare.requestId) }
            )
        }
    }

    // Open a notification's chat in its EXACT full repository. Never pass
    // its numeric ID into the legacy repository when the native session is
    // restoring. A consumed request will not reopen on Back/navigation.
    LaunchedEffect(selectedAccountId, repositorySelection, notificationSecondaryChatToken) {
        if (selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
            repositorySelection != null && notificationSecondaryChatId != null) {
            val id = notificationSecondaryChatId ?: return@LaunchedEffect
            val token = notificationSecondaryChatToken
            val source = repositorySelection as? TdLibTelegramRepository
                ?: return@LaunchedEffect
            val loaded = source.loadChat(id)
            // Do not navigate or consume another account's request if a switch
            // occurred while the network call was suspended.
            if (selectedAccountId != source.accountId ||
                token != notificationSecondaryChatToken) return@LaunchedEffect
            notificationSecondaryChatId = null
            notificationSecondaryChatToken = null
            val topic = notificationSecondaryTopicId
            notificationSecondaryTopicId = 0L
            if (loaded.isSuccess) {
                selectedChatId = id
                selectedTopicChatId = id
                selectedForumTopicId = topic
                trustedForumTopicId = topic
                chatBackRouteName = AppRoute.Chats.name
                routeName = AppRoute.Chat.name
            } else {
                noticeError = (loaded.exceptionOrNull() as? UserMessageException)?.text
                    ?: UiText.Res(R.string.err_app_open_chat_failed)
            }
        }
    }

    // ---- Реактивная навигация по AuthState -----------------------------------
    // Следим за authState и автоматически переходим на нужный экран.
    // Это гарантирует, что переход происходит ПОСЛЕ того, как TDLib подтвердил
    // успешную смену состояния, а не при нажатии кнопки.
    // Resolve legacy saved routes before auth redirection; the removed ThemeEditor route maps to Appearance.
    val storedRoute = appRouteFromStored(routeName)
    // Equalizer's own back handler still writes Settings. Intercept that transition in the route derivation so the
    // user returns to the screen that opened the equalizer without waiting for a Settings frame. Settings remains the
    // destination when the equalizer was opened from Settings.
    val requestedRoute = appRouteFromStored(
        equalizerBackRouteName(
            storedRouteName = storedRoute.name,
            previousRouteName = previousRouteName,
            equalizerRouteName = AppRoute.Equalizer.name,
            settingsRouteName = AppRoute.Settings.name,
            returnRouteName = equalizerReturnRouteName
        )
    )
    val legacyRouteGate = legacyAuthRouteGate(primaryAccountSelected, authState, requestedRoute)
    val route = when (legacyRouteGate) {
        LegacyAuthRouteGate.Allow -> requestedRoute
        LegacyAuthRouteGate.WaitForSession -> AppRoute.Start
        LegacyAuthRouteGate.RequireSignIn -> AppRoute.LoginPhone
    }
    // Направление перехода берётся из порядка открытия экранов: назад — pop, новый экран — push, вкладки — сдвиг по порядку панели.
    // Keep back-stack direction local to the active account. A route visited in another account
    // must not turn a new screen into a backwards transition after switching accounts.
    val routeHistory = remember(selectedAccountId, musicTabInDock) {
        NavigationHistory(
            initial = route,
            isRoot = { isTabRoot(it, musicTabInDock) },
            rootIndex = { MainTab.entries.indexOfFirst { tab -> tab.route == it } }
        )
    }
    val routeMove = routeHistory.visit(route)
    val canShowTour = !locked && authState == AuthState.Ready &&
        (route == AppRoute.Chats || route == AppRoute.Updates) &&
        incomingShare == null && notificationRequest == null && pendingDeepLink == null &&
        !openUpdates && !accountSwitcherVisible && deepLinkInvite == null && deepLinkProxy == null
    LaunchedEffect(canShowTour) { if (!canShowTour) tourOpen = false }
    val selectTwoPaneTab: (MainTab) -> Unit = { tab ->
        if (tab != MainTab.Chats && route != MainTab.Chats.route) {
            routeHistory.prepareTabSwitch(MainTab.Chats.route)
        }
        selectTab(tab)
    }
    LaunchedEffect(route, previousRouteName, legacyRouteGate) {
        when (legacyRouteGate) {
            // A cold resume may still restore the saved TDLib session. Do not lose its route while waiting.
            LegacyAuthRouteGate.WaitForSession -> return@LaunchedEffect
            LegacyAuthRouteGate.RequireSignIn -> {
                resetAccountScopedState()
                routeName = route.name
                return@LaunchedEffect
            }
            LegacyAuthRouteGate.Allow -> Unit
        }
        // Every Equalizer entry (player, Settings, profile) records its caller here. The Settings shortcut used to
        // bypass LocalOpenEqualizer; this common transition keeps the return destination correct for all entries.
        equalizerReturnRouteName = equalizerEntryReturnRouteName(
            routeName = route.name,
            previousRouteName = previousRouteName,
            equalizerRouteName = AppRoute.Equalizer.name,
            startRouteName = AppRoute.Start.name,
            currentReturnRouteName = equalizerReturnRouteName
        )
        if (routeName != route.name) routeName = route.name
        previousRouteName = route.name
    }
    LaunchedEffect(route) {
        if (route == AppRoute.Equalizer || !equalizerOpenedFromPlayer) return@LaunchedEffect
        equalizerOpenedFromPlayer = false
        // The player belongs to the screen the equalizer returned to, so it opens once that screen is composed.
        delay(350L)
        MusicPlayerLauncher.open()
    }
    LaunchedEffect(route) {
        if (route == AppRoute.SpeechSettings || !speechSettingsOpenedFromLyrics) return@LaunchedEffect
        val destination = lyricsSetupReturnDestination(
            openedFromPlayer = speechSettingsOpenedFromLyrics,
            returnRouteName = speechSettingsReturnRouteName,
            settingsRouteName = AppRoute.Settings.name,
            speechSettingsRouteName = AppRoute.SpeechSettings.name,
        )
        speechSettingsOpenedFromLyrics = false
        if (destination.reopenPlayer && route.name == destination.routeName) {
            // The overlay's panel state was disposed with the overlay; restore Lyrics explicitly with the unchanged track.
            delay(350L)
            MusicPlayerLauncher.open(PlayerPanel.Lyrics)
        }
    }
    LaunchedEffect(authState, route) {
        val currentRoute = route
        when (authState) {
            is AuthState.WaitingForPhone -> {
                // Stay on the first-run screen until the user chooses Sign in. QR, code, 2FA and
                // restored sessions below always win; no timer or re-authorization is required.
                if (welcomeNav.redirectToPhone(currentRoute)) {
                    routeName = AppRoute.LoginPhone.name
                }
            }
            is AuthState.WaitingForQr -> {
                // QR is rendered inside the phone login screen; don't leave it on the start/code/password screen.
                if (currentRoute in listOf(
                        AppRoute.Start, AppRoute.LoginPhone, AppRoute.LoginCode, AppRoute.LoginPassword
                    )) {
                    routeName = AppRoute.LoginPhone.name
                }
            }
            is AuthState.WaitingForCode -> {
                phone = (authState as AuthState.WaitingForCode).phone.ifEmpty { phone }
                routeName = AppRoute.LoginCode.name
            }
            is AuthState.WaitingForPassword -> {
                routeName = AppRoute.LoginPassword.name
            }
            is AuthState.Ready -> {
                welcomeNav.finish()
                if (currentRoute in listOf(AppRoute.Start, AppRoute.LoginPhone, AppRoute.LoginCode, AppRoute.LoginPassword)) routeName = AppRoute.Chats.name
            }
            else -> Unit // Idle, Loading, Error — навигацию не трогаем
        }
    }

    // ---- Маршрутизация -------------------------------------------------------
    // The same screens are now used for all READY account repositories.
    // An unavailable second session is handled before route rendering.
    // Назад из разделов нижнего меню ведёт туда, откуда раздел открыли: в чаты или в профиль.
    BackHandler(enabled = route == AppRoute.Calls || route == AppRoute.Contacts || route == AppRoute.Settings) {
        routeName = tabReturnRouteName
    }
    BackHandler(enabled = route == AppRoute.Proxy || route == AppRoute.ProxyConnect) {
        routeName = if (route == AppRoute.ProxyConnect) AppRoute.Proxy.name else proxyReturnRouteName
    }
    BackHandler(enabled = route == AppRoute.Updates) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.VideoMessageSettings) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.Experiments) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.MusicAccountSignIn) { routeName = musicSignInReturnRouteName }
    BackHandler(enabled = route == AppRoute.StorageSettings) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.Equalizer) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.MusicSearch) { routeName = musicSearchReturnRouteName }
    BackHandler(enabled = route == AppRoute.MyMusic) { routeName = myMusicReturnRouteName }
    fun closeMusicCollection() {
        val rest = musicCollectionStack.lines().filter { it.isNotBlank() }.dropLast(1)
        musicCollectionStack = rest.joinToString("\n")
        if (rest.isEmpty()) routeName = musicCollectionReturnRouteName
    }
    BackHandler(enabled = route == AppRoute.MusicCollection) { closeMusicCollection() }
    BackHandler(enabled = route == AppRoute.MusicPlaylist) { routeName = musicPlaylistReturnRouteName }
    BackHandler(enabled = route == AppRoute.MusicSettings) { routeName = musicSettingsReturnRouteName }
    BackHandler(enabled = route == AppRoute.AutoDownloadSettings) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.SpeechSettings) {
        routeName = lyricsSetupReturnDestination(
            openedFromPlayer = speechSettingsOpenedFromLyrics,
            returnRouteName = speechSettingsReturnRouteName,
            settingsRouteName = AppRoute.Settings.name,
            speechSettingsRouteName = AppRoute.SpeechSettings.name,
        ).routeName
    }
    BackHandler(enabled = route == AppRoute.Language || route == AppRoute.Sessions) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.AppLock) { routeName = AppRoute.Settings.name }
    BackHandler(enabled = route == AppRoute.NewChat) { routeName = AppRoute.Chats.name }
    BackHandler(enabled = route == AppRoute.CreateChannel) { routeName = AppRoute.NewChat.name }
    BackHandler(enabled = route == AppRoute.CreateGroup) {
        repository.acknowledgeGroupCreation() // clear an earlier explicit failure when leaving
        routeName = AppRoute.NewChat.name
    }
    BackHandler(enabled = route == AppRoute.Diagnostics || route == AppRoute.ReportProblem) { routeName = AppRoute.Settings.name }

    // Потоки собирает сам раздел, которому они нужны: обновление списка чатов перерисовывает только открытый раздел, а не всё приложение.
    // [twoPane] true только на широком экране: тогда список стоит слева, а открытый чат — справа.
    // [chatOpen] отмечает строку чата, который действительно открыт справа, а не просто выбран раньше.
    val chatsList: @Composable (Boolean, Boolean) -> Unit = { twoPane, chatOpen ->
        val chats by repository.chats.collectAsStateWithLifecycle()
        val archivedChats by repository.archivedChats.collectAsStateWithLifecycle()
        val folders by repository.chatFolders.collectAsStateWithLifecycle()
        val folderLists by repository.folderChats.collectAsStateWithLifecycle()
        val folderLoading by repository.folderLoadStates.collectAsStateWithLifecycle()
        val activeStories by repository.activeStories.collectAsStateWithLifecycle()
        // Правая панель ищет чат через observeChat, а список — запасной вариант из основного
        // списка. Подсветка должна использовать тот же источник: иначе чат из папки, которого
        // нет в основном списке, открывается справа без выделения.
        val observedChat by remember(repository, selectedChatId) {
            repository.observeChat(selectedChatId)
        }.collectAsStateWithLifecycle()
        val selectedChatResolved = selectedChatId != 0L &&
            (observedChat?.id == selectedChatId || chats.any { it.id == selectedChatId })
        LaunchedEffect(repository, authState) {
            if (authState == AuthState.Ready) repository.refreshActiveStories()
        }
        ChatsScreen(
            chats = chats,
            archivedChats = archivedChats,
            folderSnapshot = folders,
            folderChats = folderLists,
            folderLoadStates = folderLoading,
            connectionState = connectionState,
            accountId = selectedAccountId,
            onFolderLoadMore = { id ->
                archiveSettingsScope.launch { repository.loadMoreFolderChats(id) }
            },
            onPinFolderChat = repository::setFolderChatPinned,
            onLoadFolder = repository::getFolderDraft,
            onSaveFolder = repository::saveFolderDraft,
            onDeleteFolder = repository::deleteServerFolder,
            onReorderFolders = repository::reorderServerFolders,
            stories = activeStories,
            onOpenStories = { entry ->
                storyChatId = entry.chatId
                storyInitialId = entry.firstUnreadStoryId
                storyReturnRouteName = AppRoute.Chats.name
                routeName = AppRoute.Stories.name
            },
            onAddStory = {
                storyReturnRouteName = AppRoute.Chats.name
                routeName = AppRoute.StoryPublisher.name
            },
            onLoadMoreStories = repository::loadMoreActiveStories,
            myProfile = myProfile.info,
            observeFile = repository::observeFile,
            downloadFile = repository::downloadFile,
            observeForumTopic = repository::observeForumTopicInfo,
            observeCustomEmoji = repository::observeCustomEmoji,
            // Same route as a chat tap, but the chat opens on the topic that the row names.
            onForumTopicClick = { chat -> openDeepLinkChat(chat.id, 0L, chat.lastMessageForumTopicId) },
            onMyProfile = { routeName = AppRoute.MyProfile.name },
            onAccountPicker = { openAccountsFrom("chats") },
            onArchiveClick = { routeName = AppRoute.Archive.name },
            onMarkRead = markChatRead,
            onMarkAllRead = { chats ->
                // Stealth mode may refuse some of these reads: ask once for the whole list. Cancelling runs nothing.
                val refused = chats.count { !stealthSettings.allows(InteractionEffect.ReadHistory, it.id) }
                if (refused > 0) {
                    markReadConfirmation.ask(MarkReadRequest.All(chats, refused))
                } else {
                    markAllReadScope.launch { chats.forEach { repository.markChatRead(it.id) } }
                }
            },
            onMarkUnread = { chat -> repository.markChatUnread(chat.id) },
            onPeekChat = { chat -> repository.peekMessages(chat.id) },
            onArchive = archiveChat,
            onUnarchive = unarchiveChat,
            onPinChat = repository::setChatPinned,
            onMuteChat = repository::setChatMuted,
            onDeleteChat = repository::deleteChatForSelf,
            onNewChat = { routeName = AppRoute.NewChat.name },
            archiveHidden = archiveHidden,
            onArchiveHiddenChange = onArchiveHiddenChange,
            onGlobalSearch = { typed ->
                globalSearchQuery = typed
                globalSearchSession.reset(typed)
                routeName = AppRoute.GlobalSearch.name
            },
            onOpenMusic = {
                // Keep the actual origin: a split-screen chat must return to that chat on Back.
                myMusicReturnRouteName = routeName
                routeName = AppRoute.MyMusic.name
            },
            onChatClick = { chat ->
                selectedChatId = chat.id
                linkReturnChatId = 0L
                chatBackRouteName = AppRoute.Chats.name
                routeName = AppRoute.Chat.name
            },
            welcome = if (newsAvailable && canShowTour && route == AppRoute.Chats) {
                { WelcomeEntry(onOpen = openTour, onDismiss = dismissNews) }
            } else null,
            updateBanner = updateBanner,
            onUpdateBannerOpen = { routeName = AppRoute.Updates.name },
            onUpdateBannerSnooze = {
                updateBanner?.let { banner ->
                    updateNoticeStore.snoozeBanner(
                        banner.versionCode,
                        System.currentTimeMillis() + UpdateNoticeStore.BANNER_SNOOZE_MS,
                    )
                    updateSnoozeRevision++
                }
            },
            highlightedChatId = chatListHighlightedId(
                showChat = twoPane && chatOpen,
                selectedChatId = selectedChatId,
                chatResolved = selectedChatResolved
            ),
            compactHeader = twoPane,
            state = chatsScreenState
        )
    }
    val callsTabContent: @Composable () -> Unit = {
        CallsScreen(loadCalls = repository::loadCallHistory, observeFile = repository::observeFile, downloadFile = repository::downloadFile, accountId = selectedAccountId)
    }
    // Keep only the selected account's snapshot above the animated tab. A replaced repository, loss of
    // authorization or a different Telegram identity (including reuse of the legacy slot) starts empty.
    val contactsOwnerSlot = selectedAccountId
    val contactsAuthorized = repositorySelection != null && authState == AuthState.Ready
    val contactsOwnerUserId = myProfile.info?.id
    val contactsScreenState = remember(contactsOwnerSlot, repositorySelection, contactsAuthorized, contactsOwnerUserId) {
        ContactsScreenState()
    }
    val contactsTabContent: @Composable () -> Unit = {
        val contactChats by repository.chats.collectAsStateWithLifecycle()
        val contactArchivedChats by repository.archivedChats.collectAsStateWithLifecycle()
        key(contactsAuthorized, contactsOwnerUserId) {
            ContactsScreen(
                accountId = contactsOwnerSlot,
                state = contactsScreenState,
                isStillOwner = {
                    selectedAccountId == contactsOwnerSlot &&
                        repository.authState.value == AuthState.Ready &&
                        repository.myProfile.value.info?.id == contactsOwnerUserId
                },
                loadContacts = repository::loadContacts,
                addContact = repository::addContact,
                updateContact = repository::updateContact,
                deleteContact = repository::deleteContact,
                sendContact = repository::sendContact,
                recipientRepository = repository,
                loadShareTopics = { repository.forumTopics(it) },
                sendContactToTopic = { chatId, userId, topicId -> repository.sendContactCard(chatId, userId, forumTopicId = topicId) },
                chats = contactChats + contactArchivedChats,
                openPrivateChat = repository::openPrivateChat,
                observeFile = repository::observeFile,
                downloadFile = repository::downloadFile,
                onChatOpened = { chatId ->
                    selectedChatId = chatId
                    chatBackRouteName = AppRoute.Contacts.name
                    routeName = AppRoute.Chat.name
                }
            )
        }
    }
    val settingsTabContent: @Composable () -> Unit = {
        SettingsScreen(
            onNavigationSettings = { routeName = AppRoute.NavigationSettings.name },
            onAppearance = { appearanceDraft = appearance; appearanceReturnRouteName = AppRoute.Settings.name; routeName = AppRoute.Appearance.name },
            onLastSeen = { routeName = AppRoute.LastSeenSettings.name },
            onNotifications = { openNotifications(AppRoute.Settings) },
            onTriggerWords = { openTriggerWords(AppRoute.Settings) },
            onStorage = { routeName = AppRoute.StorageSettings.name },
            onAutoDownload = { routeName = AppRoute.AutoDownloadSettings.name },
            onSpeech = { routeName = AppRoute.SpeechSettings.name },
            onProxy = { openProxy(AppRoute.Settings) },
            onVideoRecording = { routeName = AppRoute.VideoMessageSettings.name },
            onDiagnostics = { routeName = AppRoute.Diagnostics.name },
            onUpdates = { routeName = AppRoute.Updates.name },
            onLanguage = { routeName = AppRoute.Language.name },
            onSessions = { routeName = AppRoute.Sessions.name },
            onPrivacy = { routeName = AppRoute.PrivacySettings.name },
            onAccountSecurity = { routeName = AppRoute.AccountSecurity.name },
            onSecondaryAccounts = { openAccountsFrom("settings") },
            onAppLock = { routeName = AppRoute.AppLock.name },
            onEqualizer = { routeName = AppRoute.Equalizer.name },
            onExperiments = { routeName = AppRoute.Experiments.name },
            onMusicLibrary = {
                myMusicReturnRouteName = AppRoute.Settings.name
                routeName = AppRoute.MyMusic.name
            }
        )
    }
    // The same Music page feeds the shared phone tab host and the wide/hidden standalone route. The host owns the dock,
    // so only the standalone page asks the mini-player to keep its own system bottom inset.
    val musicTabContent: @Composable (Boolean) -> Unit = { miniPlayerBottomInset ->
        MyMusicScreen(
            accountId = selectedAccountId,
            telegram = repository,
            onBack = { routeName = myMusicReturnRouteName },
            onSearch = { source ->
                musicSearchReturnRouteName = AppRoute.MyMusic.name
                musicSearchFocusOnOpen = true
                musicSearchHomeSource = source
                routeName = AppRoute.MusicSearch.name
            },
            onOpenPlaylist = { playlistId ->
                musicPlaylistReturnRouteName = AppRoute.MyMusic.name
                musicPlaylistId = playlistId
                musicPlaylistAccountId = selectedAccountId
                routeName = AppRoute.MusicPlaylist.name
            },
            onProviderSignIn = {
                musicSignInReturnRouteName = AppRoute.MyMusic.name
                routeName = AppRoute.MusicAccountSignIn.name
            },
            onOpenCollection = ::openMusicCollection,
            onOpenSettings = {
                musicSettingsReturnRouteName = AppRoute.MyMusic.name
                routeName = AppRoute.MusicSettings.name
            },
            miniPlayerBottomInset = miniPlayerBottomInset
        )
    }
    // Fallback while an individual chat is loading; keep its saved state separate from the outgoing main-tab slot.
    val chatsTab: @Composable () -> Unit = {
        MainTabsScaffold("${selectedAccountId}:chat-loading-fallback", MainTab.Chats, tabVisibility, selectTab, tabStateHolder, contentUnderDock = true) {
            chatsList(false, false)
        }
    }
    val archiveRoute: @Composable () -> Unit = {
        val archivedChats by repository.archivedChats.collectAsStateWithLifecycle()
        // Переключатель показывает настройку аккаунта: её могли поменять на другом устройстве.
        LaunchedEffect(repository) {
            repository.archiveReturnsOnNewMessage().onSuccess { returns ->
                archiveSettingsStore.update(archiveSettingsStore.state.value.copy(returnOnNewMessage = returns))
            }
        }
        ArchiveScreen(
            chats = archivedChats,
            observeFile = repository::observeFile,
            downloadFile = repository::downloadFile,
            onMarkRead = markChatRead,
            onUnarchive = unarchiveChat,
            settings = archiveSettings,
            onSettingsChange = onArchiveSettingsChange,
            onBack = { routeName = AppRoute.Chats.name },
            onChatClick = { chat ->
                selectedChatId = chat.id
                linkReturnChatId = 0L
                chatBackRouteName = AppRoute.Archive.name
                routeName = AppRoute.Chat.name
            }
        )
    }
    // ---- Переход чат ↔ профиль (#999) ----------------------------------------
    // The flight controller lives at the app root: both route contents unmount while a flight is
    // still running, so neither screen may own it. Per account, so one account's geometry is
    // never used for another's avatar.
    val chatProfileTransition = rememberChatProfileTransitionController(selectedAccountId)
    val chatProfilePushSpec = rememberMotionSpec(MotionToken.NavigationPush)
    val chatProfilePopSpec = rememberMotionSpec(MotionToken.NavigationPop)

    // [twoPane] true when this chat is the right-hand pane of the wide layout. A chat that cannot be
    // resolved must not replace the whole tab there: the list is already beside it.
    val chatRoute: @Composable (Boolean) -> Unit = { twoPane ->
        val chatsState = repository.chats.collectAsStateWithLifecycle()
        val forwardArchivedChatsState = repository.archivedChats.collectAsStateWithLifecycle()
        val myAccount by repository.myProfile.collectAsStateWithLifecycle()
        val accountLabel = myAccount.info?.title?.takeIf { it.isNotBlank() } ?: myAccount.info?.phone.orEmpty()
        val selectedChat by remember(repository, selectedChatId) { repository.observeChat(selectedChatId) }.collectAsStateWithLifecycle()
        // The collected state can still hold the previous selection for a composition after a chat switch.
        // The chat list is read only when the selected chat is missing, and recomposes only when the found chat changes.
        val fallbackChat by remember(chatsState, selectedChatId) { derivedStateOf { chatsState.value.firstOrNull { it.id == selectedChatId } } }
        val chat = selectedChat?.takeIf { it.id == selectedChatId } ?: fallbackChat
        // A secret or protected chat must not appear in screenshots or a screen recording.
        // The Activity owns the window flag; this effect only reports the current screen policy.
        val chatSecure = chat != null && (chat.isSecret || chat.hasProtectedContent)
        DisposableEffect(chatSecure) {
            if (chatSecure) changeSecureScreenClaims(1)
            onDispose { if (chatSecure) changeSecureScreenClaims(-1) }
        }
        LaunchedEffect(authState, selectedChatId) {
            if (authState == AuthState.Ready && chat == null && selectedChatId != 0L) {
                val loaded = repository.loadChat(selectedChatId)
                if (loaded.isFailure) {
                    // A chat that cannot be loaded must not leave the user on a screen that silently shows the list.
                    noticeError = (loaded.exceptionOrNull() as? UserMessageException)?.text
                        ?: UiText.Res(R.string.err_app_open_chat_failed)
                }
            }
        }
        if (chat == null) {
            if (twoPane) ChatsDetailPlaceholder() else chatsTab()
        } else {
            // Capture this screen's destination, rather than reading the mutable selection inside a suspended action.
            val forumChatId = chat.id
            val forumAccountId = selectedAccountId
            val forumRepository = repository
            val currentRepositoryState = rememberUpdatedState(repository)
            val confirmedForumState = rememberUpdatedState(chat.hasConfirmedForumTopics())
            fun isCurrentForum(): Boolean =
                isCurrentForumRequest(
                    targetAccountId = forumAccountId,
                    currentAccountId = selectedAccountId,
                    targetChatId = forumChatId,
                    currentChatId = selectedChatId,
                    targetRepository = forumRepository,
                    currentRepository = currentRepositoryState.value,
                    forumConfirmed = confirmedForumState.value
                )
            var topicsResult by remember(repository, selectedAccountId, selectedChatId) {
                mutableStateOf<Result<com.beykus.beygram.domain.model.ForumTopicsPage?>?>(null)
            }
            var wasForumConfirmed by remember(repository, selectedAccountId, selectedChatId) {
                mutableStateOf<Boolean?>(null)
            }
            // A topic found through server search may not be in the loaded pages yet. Keep the tapped row so the
            // chat header still has its title, icon and closed state while the background list catches up, including
            // across configuration changes.
            var selectedTopicSnapshot by rememberSaveable(
                selectedAccountId,
                selectedChatId,
                stateSaver = ForumTopicHeaderSaver
            ) {
                mutableStateOf<com.beykus.beygram.domain.model.ForumTopic?>(null)
            }
            // A removed topic or a forum turned into a regular group must fall back to the parent chat.
            val activeTopicId = if (
                chat.hasConfirmedForumTopics() && selectedTopicChatId == selectedChatId &&
                (
                    topicsResult?.getOrNull()?.topics?.any { it.id == selectedForumTopicId } == true ||
                        // A hidden General topic may not appear in the visible topics list;
                        // its message ID from global search is still an authoritative target.
                        chatBackRouteName == AppRoute.GlobalSearch.name && selectedForumTopicId > 0L ||
                        selectedForumTopicId > 0L && selectedForumTopicId == trustedForumTopicId
                )
            ) selectedForumTopicId else 0L
            // The all-messages feed is ChatScreen without a topic: the chat's history of every topic. It never coexists with a topic.
            val allMessagesOpen = chat.hasConfirmedForumTopics() && forumAllMessages && activeTopicId == 0L
            // A link can lead to a forum group, whose first screen is the topic list rather than ChatScreen. Every
            // Back path in this route consumes the same saved origin so it does not fall through to the chat list.
            fun restoreLinkReturnChat(): Boolean {
                if (linkReturnChatId == 0L || linkReturnChatId == selectedChatId) return false
                selectedChatId = linkReturnChatId
                selectedTopicChatId = linkReturnTopicChatId
                selectedForumTopicId = linkReturnTopicId
                trustedForumTopicId = linkReturnTopicId
                chatFocusMessageId = 0L
                chatBackRouteName = linkReturnChatBackRouteName ?: AppRoute.Chats.name
                routeName = linkReturnRouteName ?: AppRoute.Chat.name
                linkReturnChatId = 0L
                linkReturnTopicChatId = 0L
                linkReturnTopicId = 0L
                linkReturnChatBackRouteName = null
                linkReturnRouteName = null
                return true
            }
            var topicsReload by remember(repository, selectedAccountId, selectedChatId) { mutableIntStateOf(0) }
            var topicsLoading by remember(repository, selectedAccountId, selectedChatId) { mutableStateOf(true) }
            var topicsLoadError by remember(repository, selectedAccountId, selectedChatId) { mutableStateOf(false) }
            var canCreateTopic by remember(repository, selectedAccountId, selectedChatId) { mutableStateOf(false) }
            var forumBusy by remember(repository, selectedAccountId, selectedChatId) { mutableStateOf(false) }
            var forumActionError by remember(repository, selectedAccountId, selectedChatId) { mutableStateOf<String?>(null) }
            val forumScope = rememberCoroutineScope()
            LaunchedEffect(repository, selectedAccountId, selectedChatId, chat.hasConfirmedForumTopics()) {
                if (!chat.hasConfirmedForumTopics()) {
                    canCreateTopic = false
                    return@LaunchedEffect
                }
                val canCreate = repository.canCreateForumTopic(selectedChatId).getOrDefault(false)
                if (isCurrentForum()) canCreateTopic = canCreate
            }
            fun forumAction(action: suspend () -> Result<Unit>) {
                if (forumBusy || !isCurrentForum()) return
                forumBusy = true; forumActionError = null
                forumScope.launch {
                    try {
                        val outcome = action()
                        if (outcome.isSuccess) topicsReload++
                        else forumActionError = context.getString(R.string.forum_action_failed)
                    } finally { forumBusy = false }
                }
            }
            /**
             * Same action path, but reports the outcome so the name dialog can close on success or keep the input.
             * [failure] is the message for a failed action; the reorder passes its own, so the banner names what failed.
             */
            fun forumActionWithResult(action: suspend () -> Result<Unit>, onResult: (String?) -> Unit, failure: Int = R.string.forum_action_failed) {
                if (forumBusy || !isCurrentForum()) {
                    onResult(context.getString(failure))
                    return
                }
                forumBusy = true; forumActionError = null
                forumScope.launch {
                    var error: String? = null
                    try {
                        if (action().isSuccess) topicsReload++
                        else error = context.getString(failure)
                    } finally {
                        forumBusy = false
                        forumActionError = error
                        onResult(error)
                    }
                }
            }
            LaunchedEffect(repository, selectedAccountId, selectedChatId, chat.hasConfirmedForumTopics(), topicsReload) {
                val forumConfirmed = chat.hasConfirmedForumTopics()
                topicsResult = forumTopicsResultAtRequestStart(
                    previous = topicsResult,
                    wasForumConfirmed = wasForumConfirmed,
                    isForumConfirmed = forumConfirmed
                )
                wasForumConfirmed = forumConfirmed
                if (!forumConfirmed) {
                    topicsLoading = false
                    topicsLoadError = false
                    return@LaunchedEffect
                }
                topicsLoading = true
                topicsLoadError = false
                try {
                    // The page cap is a safety stop, not a failure: isComplete stays false so the header can say the load is partial.
                    val completed = repository.forumTopicsPage(forumChatId) { partial ->
                        // The user can open a topic as soon as the first page arrives. A reload merges into the list on
                        // screen, so a retry does not shrink it to the first page.
                        if (isCurrentForum()) topicsResult = Result.success(mergeForumTopics(topicsResult?.getOrNull(), partial))
                    }
                    // Keep rendered pages on a late failure but clearly offer retry.
                    if (isCurrentForum()) {
                        if (completed.isSuccess) {
                            // A safety-capped/repeated-cursor load is still partial. Keep previously visible rows
                            // until the server supplies a complete snapshot; a null result is a non-forum chat.
                            topicsResult = Result.success(completed.getOrNull()?.let { mergeForumTopics(topicsResult?.getOrNull(), it) })
                        } else if (topicsResult == null) topicsResult = completed
                        if (completed.isFailure && topicsResult?.isSuccess == true) topicsLoadError = true
                    }
                } finally {
                    if (isCurrentForum()) topicsLoading = false
                }
            }
            val topicsPage = topicsResult?.getOrNull().takeIf { chat.hasConfirmedForumTopics() }
            val topics = topicsPage?.topics
            // The feed names each message's topic and opens it; this lookup keeps those labels off the list scan.
            val forumTopicsById = remember(topics) { topics.orEmpty().associateBy { it.id } }
            val selectedTopic = topics?.firstOrNull { it.id == activeTopicId }
                ?: selectedTopicSnapshot?.takeIf { it.id == activeTopicId }
            val historyFlow = remember(repository, selectedChatId, activeTopicId) {
                if (activeTopicId > 0L) repository.observeForumTopicHistory(selectedChatId, activeTopicId)
                else repository.observeChatHistory(selectedChatId)
            }
            val history by historyFlow.collectAsStateWithLifecycle()
            val chatInfoFlow = remember(repository, selectedChatId) { repository.observeChatInfo(selectedChatId) }
            val chatInfo by chatInfoFlow.collectAsStateWithLifecycle()
            DisposableEffect(repository, selectedChatId) {
                val openedChatId = selectedChatId
                repository.openChat(openedChatId)
                onDispose { repository.closeChat(openedChatId) }
            }
            LaunchedEffect(repository, selectedChatId, activeTopicId) {
                if (activeTopicId > 0L) repository.loadForumTopicHistory(selectedChatId, activeTopicId)
            }
            // A trusted target missing from the topic list whose history can't load was deleted: show the list.
            LaunchedEffect(activeTopicId, history.error, topics) {
                if (activeTopicId > 0L && history.error != null && history.messages.isEmpty() &&
                    topics != null && topics.none { it.id == activeTopicId }
                ) {
                    trustedForumTopicId = 0L
                    selectedForumTopicId = 0L
                }
            }
            // The view this forum opens in. Tabs and Rail keep the topics beside the open topic; Classic is the topic list.
            val forumNavigationModes by forumNavigation.modes.collectAsStateWithLifecycle()
            val forumMode = forumNavigationModes[forumChatId] ?: ForumNavigationMode.Classic
            // "All topics" in a panel view shows the list while the open topic stays open, and Back returns to that topic.
            var forumListRequested by rememberSaveable(selectedAccountId, selectedChatId) { mutableStateOf(false) }
            val topicPanelsActive = chat.hasConfirmedForumTopics() && topics != null && forumMode != ForumNavigationMode.Classic
            val topicTabsActive = topicPanelsActive && forumMode == ForumNavigationMode.Tabs
            val topicRailActive = topicPanelsActive && forumMode == ForumNavigationMode.Rail
            // A panel view with no open topic opens one at once, so the topic list does not flash in between.
            val topicPanelOpenPending = topicPanelsActive && activeTopicId == 0L && !forumListRequested && !allMessagesOpen && !topics.isNullOrEmpty()
            val topicTabsState = rememberLazyListState()
            val topicRailState = rememberLazyListState()
            // Opens a topic in this chat and remembers it as the topic to open first next time.
            fun openTopic(topic: com.beykus.beygram.domain.model.ForumTopic) {
                if (!isCurrentForum()) return
                selectedTopicChatId = forumChatId
                selectedForumTopicId = topic.id
                // Server search can return a topic outside the loaded pages; trust the user's explicit choice.
                trustedForumTopicId = topic.id
                selectedTopicSnapshot = topic
                forumListRequested = false
                forumAllMessages = false
                forumNavigation.setLastTopic(forumChatId, topic.id)
            }
            val setForumMode: (ForumNavigationMode) -> Unit = { mode ->
                // Choosing the view that is current still leaves the all-messages feed, which is not a view of its own.
                if (isCurrentForum() && (mode != forumMode || allMessagesOpen)) {
                    forumNavigation.setMode(forumChatId, mode)
                    forumListRequested = false
                    forumAllMessages = false
                    // Classic opens on the topic list, as it always has.
                    if (mode == ForumNavigationMode.Classic) selectedForumTopicId = 0L
                }
            }
            // The feed of every topic's messages. Its selection clears the open topic, so the topic list and the panels stay one tap away.
            val openAllMessages: () -> Unit = {
                if (isCurrentForum()) {
                    selectedForumTopicId = 0L
                    forumListRequested = false
                    forumAllMessages = true
                }
            }
            val openPanelList: () -> Unit = { if (isCurrentForum()) { forumAllMessages = false; forumListRequested = true } }
            val selectPanelTopic: (com.beykus.beygram.domain.model.ForumTopic) -> Unit = { topic -> openTopic(topic) }
            val panelTopics = topics.orEmpty()
            LaunchedEffect(topicPanelOpenPending, topics, topicsLoading) {
                if (topicPanelOpenPending) {
                    val lastTopicId = forumNavigation.lastTopic(forumChatId)
                    // The remembered topic may sit on a page that has not arrived yet: wait for it rather than
                    // opening the first topic and overwriting the remembered one.
                    if (lastTopicId > 0L && topicsLoading && panelTopics.none { it.id == lastTopicId }) return@LaunchedEffect
                    val target = initialPanelTopicId(panelTopics, lastTopicId)
                    panelTopics.firstOrNull { it.id == target }?.let { openTopic(it) }
                }
            }
            val tabStrip: @Composable () -> Unit = {
                ForumTopicTabStrip(
                    topics = panelTopics,
                    selectedTopicId = activeTopicId,
                    parentMuted = chat.isMuted,
                    onSelect = selectPanelTopic,
                    onOpenList = openPanelList,
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile,
                    observeCustomEmoji = repository::observeCustomEmoji,
                    listState = topicTabsState,
                    allMessagesSelected = allMessagesOpen,
                    onAllMessages = openAllMessages
                )
            }
            when {
                chat.hasConfirmedForumTopics() && topicsResult == null -> ForumTopicsLoadingScreen(
                    chat = chat,
                    onBack = { if (!restoreLinkReturnChat()) routeName = chatBackRouteName },
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile
                )
                chat.hasConfirmedForumTopics() && topicsResult?.isFailure == true && activeTopicId == 0L && !allMessagesOpen -> ForumTopicsFailureScreen(
                    chat = chat,
                    onBack = { if (!restoreLinkReturnChat()) routeName = chatBackRouteName },
                    onRetry = { topicsReload++ },
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile
                )
                // A panel view opens its topic at once; this frame stays until the topic is open.
                topicPanelOpenPending -> ForumTopicsLoadingScreen(
                    chat = chat,
                    onBack = { if (!restoreLinkReturnChat()) routeName = chatBackRouteName },
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile
                )
                chat.hasConfirmedForumTopics() && topics != null && !allMessagesOpen && (activeTopicId == 0L || topicPanelsActive && forumListRequested) -> ForumTopicsScreen(
                    accountId = selectedAccountId,
                    chatId = selectedChatId,
                    chat = chat,
                    chatInfo = chatInfo.info,
                    topics = topics,
                    totalCount = topicsPage?.effectiveTotalCount ?: topics.size,
                    topicsComplete = topicsPage?.isComplete == true,
                    searchTopics = { query, onPage ->
                        repository.forumTopicsPage(forumChatId, query) { page ->
                            if (isCurrentForum()) onPage(page.topics)
                        }
                            .map { it?.topics.orEmpty() }
                    },
                    canCreate = canCreateTopic,
                    busy = forumBusy,
                    loadingTopics = topicsLoading,
                    loadError = topicsLoadError,
                    onRetryLoad = { topicsReload++ },
                    actionError = forumActionError,
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile,
                    observeCustomEmoji = repository::observeCustomEmoji,
                    onOpenGroupInfo = { routeName = AppRoute.ChatInfo.name },
                    onBack = {
                        if (topicPanelsActive && activeTopicId > 0L) {
                            // "All topics" was opened from a panel view: Back returns to the topic that is still open.
                            forumListRequested = false
                        } else if (!restoreLinkReturnChat()) {
                            routeName = chatBackRouteName
                        }
                    },
                    onTopic = selectPanelTopic,
                    onCreate = { name, topicIcon, done ->
                        if (!forumBusy && isCurrentForum()) {
                            // The user may switch chats while the request is in flight; never apply the new id elsewhere.
                            val targetChatId = forumChatId
                            val targetAccountId = forumAccountId
                            forumBusy = true; forumActionError = null
                            forumScope.launch {
                                var error: String? = null
                                try {
                                    repository.createForumTopic(targetChatId, name, topicIcon)
                                        .onSuccess { newId ->
                                            if (selectedAccountId == targetAccountId && selectedChatId == targetChatId) {
                                                selectedTopicChatId = targetChatId
                                                selectedForumTopicId = newId
                                                forumListRequested = false
                                                // Open the newly created topic at once; the list reload catches up later.
                                                trustedForumTopicId = newId
                                                selectedTopicSnapshot = com.beykus.beygram.domain.model.ForumTopic(
                                                    id = newId,
                                                    title = name,
                                                    canWrite = true,
                                                    canManage = true,
                                                    canPin = true,
                                                    isOutgoing = true,
                                                    icon = topicIcon
                                                )
                                                topicsReload++
                                            }
                                        }
                                        .onFailure { error = context.getString(R.string.forum_action_failed) }
                                } finally {
                                    forumBusy = false
                                    if (selectedAccountId == targetAccountId && selectedChatId == targetChatId) {
                                        forumActionError = error
                                    }
                                    done(error)
                                }
                            }
                        } else {
                            done(context.getString(R.string.forum_action_failed))
                        }
                    },
                    onEdit = { topic, name, iconCustomEmojiId, done ->
                        forumActionWithResult({ repository.editForumTopic(forumChatId, topic.id, name, iconCustomEmojiId) }, done)
                    },
                    loadDefaultIcons = { repository.forumTopicDefaultIcons() },
                    premium = myAccount.info?.isPremium == true,
                    loadCustomEmojiSets = { repository.installedCustomEmojiSets() },
                    loadCustomEmojiSetIds = { setId -> repository.customEmojiSetIds(setId) },
                    onClosed = { topic, closed -> forumAction { repository.setForumTopicClosed(forumChatId, topic.id, closed) } },
                    onPinned = { topic, pinned -> forumAction { repository.setForumTopicPinned(forumChatId, topic.id, pinned) } },
                    onPinnedOrder = { order, done ->
                        forumActionWithResult({ repository.setPinnedForumTopicsOrder(forumChatId, order) }, done, R.string.forum_topics_reorder_failed)
                    },
                    onMuted = { topic, muted -> forumAction { repository.setForumTopicMuted(forumChatId, topic.id, muted) } },
                    onDelete = { topic -> forumAction { repository.deleteForumTopic(forumChatId, topic.id) } },
                    onDismissActionError = { forumActionError = null },
                    navigationMode = forumMode,
                    onNavigationMode = setForumMode,
                    onAllMessages = openAllMessages
                )
                else -> key(selectedAccountId, selectedChatId, activeTopicId, allMessagesOpen) {
                    val commentsOpen = route == AppRoute.MessageThread &&
                        threadChannelChatId == selectedChatId && threadPostId > 0L
                    LaunchedEffect(route, commentsOpen) {
                        if (route == AppRoute.MessageThread && !commentsOpen) routeName = AppRoute.Chat.name
                    }
                    // The timeline rows of the history are grouped off the main thread. The state lives in this key block,
                    // because a collected state keeps its old value: a chat switch must not show the previous chat's rows.
                    val waveChatFlag = isWaveChat(chat)
                    val preparedFlow = remember(historyFlow, waveChatFlag) { historyFlow.preparedTimeline(waveChatFlag) }
                    val prepared by preparedFlow.collectAsStateWithLifecycle(initialValue = null)
                    // Shared-element transition to the profile (#999). The flight flies this chat's
                    // header identity; a topic view or the all-messages feed keeps the plain
                    // transition, because its header shows the topic, not the chat's identity.
                    val chatProfileChat = rememberUpdatedState(chat)
                    val chatProfileInfo = rememberUpdatedState(chatInfo.info)
                    val chatProfileTopicView = rememberUpdatedState(activeTopicId > 0L || allMessagesOpen)
                    val chatProfileLastSeen = rememberUpdatedState(lastSeenStyle)
                    val chatProfilePushSpecState = rememberUpdatedState(chatProfilePushSpec)
                    val chatProfilePopSpecState = rememberUpdatedState(chatProfilePopSpec)
                    val chatProfileWindow = LocalWindowInfo.current
                    val chatProfileDensity = LocalDensity.current.density
                    val chatProfileFingerprint = remember(chatProfileWindow.containerSize, chatProfileDensity) {
                        ChatProfileWindowFingerprint(
                            chatProfileWindow.containerSize.width,
                            chatProfileWindow.containerSize.height,
                            chatProfileDensity
                        )
                    }
                    val chatProfileFingerprintState = rememberUpdatedState(chatProfileFingerprint)
                    val chatProfileSource = if (twoPane) null else remember(chatProfileTransition, selectedChatId) {
                        chatProfileTransition.chatHeaderSource(selectedChatId, ChatProfilePushOrchestration(
                            visuals = {
                                val sourceChat = chatProfileChat.value
                                // A profile whose info is not loaded composes no header to land on, so it starts no flight.
                                if (chatProfileTopicView.value || sourceChat == null || chatProfileInfo.value == null) null
                                else ChatProfileFlightVisuals(
                                    avatar = { size -> ChatAvatar(sourceChat, size, repository::observeFile, repository::downloadFile) },
                                    chatTitle = sourceChat.title,
                                    chatStatus = chatPresenceLine(
                                        sourceChat, chatProfileInfo.value, chatProfileLastSeen.value, System.currentTimeMillis()
                                    ).resolve(context),
                                    avatarSize = 112.dp
                                )
                            },
                            fingerprint = { chatProfileFingerprintState.value },
                            pushSpec = { chatProfilePushSpecState.value },
                            popSpec = { chatProfilePopSpecState.value },
                            navigate = { routeName = AppRoute.ChatInfo.name }
                        ))
                    }
                    val chatContent: @Composable () -> Unit = {
                        ChatScreen(
                            chat = chat,
                            accountId = selectedAccountId,
                            accountLabel = accountLabel,
                            info = chatInfo.info,
                            lastSeenStyle = lastSeenStyle,
                            // Rows and history come from the same snapshot; the raw history is used only until the first one is ready.
                            history = prepared?.history ?: history,
                            preparedTimeline = prepared,
                            conversation = repository,
                            chats = remember(chatsState, forwardArchivedChatsState) { { chatsState.value + forwardArchivedChatsState.value } },
                            observeFile = repository::observeFile,
                            onDownloadFile = repository::downloadFile,
                            onAutoDownloadFile = repository::autoDownloadFile,
                            playbackCoordinator = repository.playbackCoordinator,
                            onBack = {
                                if (!restoreLinkReturnChat()) {
                                    // Back from the feed returns to the topic list, or to the open topic in a panel view.
                                    if (allMessagesOpen) {
                                        forumAllMessages = false
                                    } else if (chatBackRouteName == AppRoute.GlobalSearch.name) {
                                        chatFocusMessageId = 0L
                                        selectedForumTopicId = 0L
                                        routeName = AppRoute.GlobalSearch.name
                                    } else if (topicPanelsActive) {
                                        // The panel views keep the topic list one tap away, so Back leaves the forum.
                                        selectedForumTopicId = 0L
                                        forumListRequested = false
                                        routeName = chatBackRouteName
                                    } else if (activeTopicId > 0L) {
                                        selectedForumTopicId = 0L
                                        topicsReload++
                                    } else routeName = chatBackRouteName
                                }
                            },
                            onChatInfo = { if (chatProfileSource != null) chatProfileSource.open() else routeName = AppRoute.ChatInfo.name },
                            onStatistics = if (chat.isChannel && (chat.isChannelAdmin || chat.canPost)) {
                                {
                                    if (chatBackRouteName != AppRoute.ChannelStatistics.name) {
                                        statisticsChatBackRouteName = chatBackRouteName
                                    }
                                    statisticsReturnRouteName = AppRoute.Chat.name
                                    statisticsHeaderTitleRes = R.string.channel_statistics_title
                                    routeName = AppRoute.ChannelStatistics.name
                                }
                            } else null,
                            connectionState = connectionState,
                            recordingSettings = recordingSettings,
                            forumTopicId = activeTopicId,
                            forumTopicTitle = selectedTopic?.title,
                            forumTopic = selectedTopic,
                            topicCanPost = selectedTopic?.canWrite ?: true,
                            topicUnreadCount = selectedTopic?.unreadCount ?: 0,
                            topicUnreadMentionCount = selectedTopic?.unreadMentionCount ?: 0,
                            topicUnreadReactionCount = selectedTopic?.unreadReactionCount ?: 0,
                            onServiceUser = { userId -> openUserProfile(userId, AppRoute.Chat) },
                            isPremiumAccount = myAccount.info?.isPremium == true,
                            onPremium = { openPremium(AppRoute.Chat) },
                            onOpenMessageEntity = openMessageEntity,
                            onOpenUserChat = { userId ->
                                val sourceAccountId = selectedAccountId
                                val sourceRepository = repository
                                memberScope.launch {
                                    sourceRepository.openPrivateChat(userId)
                                        .onSuccess { chatId ->
                                            if (selectedAccountId == sourceAccountId) {
                                                selectedChatId = chatId
                                                selectedTopicChatId = 0L
                                                selectedForumTopicId = 0L
                                                chatBackRouteName = AppRoute.Chats.name
                                                routeName = AppRoute.Chat.name
                                            }
                                        }
                                        .onFailure { error ->
                                            if (selectedAccountId == sourceAccountId) {
                                                noticeError = (error as? UserMessageException)?.text
                                                    ?: UiText.Res(R.string.profile_member_open_failed)
                                            }
                                        }
                                }
                            },
                            onOpenComments = { post ->
                                threadChannelChatId = selectedChatId
                                threadPostId = post.id
                                threadDraftText = ""
                                threadDraftEntities = ArrayList()
                                threadDraftReplyId = 0L
                                routeName = AppRoute.MessageThread.name
                            },
                            threadOpen = commentsOpen,
                            focusMessageId = chatFocusMessageId, onFocusHandled = { chatFocusMessageId = 0L },
                            messageAnimations = appearance.messageAnimations,
                            translationSettings = translationSettings,
                            chatOverrides = chatOverrides,
                            topicStrip = if (topicTabsActive) tabStrip else null,
                            forumNavigationMode = if (topics != null) forumMode else null,
                            onForumNavigationMode = if (topics != null) setForumMode else null,
                            forumAllMessages = allMessagesOpen,
                            forumTopicsById = forumTopicsById,
                            onOpenForumTopic = { topic -> openTopic(topic) },
                            profileTransition = chatProfileSource
                        )
                    }
                    if (topicRailActive) {
                        ForumTopicRailPane(
                            topics = panelTopics,
                            selectedTopicId = activeTopicId,
                            parentMuted = chat.isMuted,
                            onSelect = selectPanelTopic,
                            onOpenList = openPanelList,
                            observeFile = repository::observeFile,
                            downloadFile = repository::downloadFile,
                            observeCustomEmoji = repository::observeCustomEmoji,
                            listState = topicRailState,
                            allMessagesSelected = allMessagesOpen,
                            onAllMessages = openAllMessages
                        ) {
                            chatContent()
                        }
                    } else {
                        chatContent()
                    }
                    // The channel ChatScreen stays composed under this overlay: closing the thread restores its
                    // exact list position without reopening or reloading the channel.
                    if (commentsOpen) {
                        val draftAccountId = selectedAccountId
                        val draftChatId = selectedChatId
                        val draftPostId = threadPostId
                        MessageThreadScreen(
                            accountId = selectedAccountId,
                            channelChatId = selectedChatId,
                            channelTitle = chat.title,
                            postId = threadPostId,
                            initialPost = history.messages.firstOrNull { it.id == threadPostId },
                            conversation = repository,
                            chatOverrides = chatOverrides,
                            observeFile = repository::observeFile,
                            downloadFile = repository::downloadFile,
                            initialDraftText = threadDraftText,
                            initialDraftEntities = threadDraftEntities,
                            initialReplyToId = threadDraftReplyId,
                            onDraftChange = { text, entities, replyId ->
                                threadDraftText = text
                                threadDraftEntities = ArrayList(entities)
                                threadDraftReplyId = replyId
                            },
                            onDraftCommitted = { text, entities, replyId ->
                                if (selectedAccountId == draftAccountId && selectedChatId == draftChatId &&
                                    threadPostId == draftPostId && threadDraftText == text &&
                                    threadDraftEntities == entities && threadDraftReplyId == replyId) {
                                    threadDraftText = ""
                                    threadDraftEntities = ArrayList()
                                    threadDraftReplyId = 0L
                                }
                            },
                            onBack = { routeName = AppRoute.Chat.name },
                            onOpenProfile = { userId -> openUserProfile(userId, AppRoute.MessageThread) },
                            onOpenMessageEntity = openMessageEntity,
                            autoDownloadFile = repository::autoDownloadFile
                        )
                    }
                }
            }
        }
    }
    val chatInfoRoute: @Composable () -> Unit = {
        val mediaChatId = selectedChatId
        val mediaRepository = repository
        val profileAccount = selectedAccountId
        val chats by repository.chats.collectAsStateWithLifecycle()
        val forwardArchivedChats by repository.archivedChats.collectAsStateWithLifecycle()
        val chatInfoChatFlow = remember(repository, mediaChatId) { repository.observeChat(mediaChatId) }
        val selectedChat by chatInfoChatFlow.collectAsStateWithLifecycle()
        // Chat information includes shared media; a protected chat must stay out of screenshots here too.
        val verifiedChat = selectedChat?.takeIf { it.id == selectedChatId }
        val chatInfoProtection = verifiedChat?.let { it.isSecret || it.hasProtectedContent }
        val chatInfoSecure = chatInfoProtection == true
        DisposableEffect(chatInfoSecure) {
            if (chatInfoSecure) changeSecureScreenClaims(1)
            onDispose { if (chatInfoSecure) changeSecureScreenClaims(-1) }
        }
        val infoFlow = remember(repository, selectedChatId) { repository.observeChatInfo(selectedChatId) }
        val info = key(selectedAccountId, repository, selectedChatId) { infoFlow.collectAsStateWithLifecycle().value }
        LaunchedEffect(repository, selectedChatId) { repository.refreshChatInfo(selectedChatId) }
        // The chat's tracks in the library, as a collection of their own. No row for a protected chat, nor while the chat is loading.
        val openChatMusic: (Long) -> Unit = { chatId ->
            musicPlaylistId = chatCollectionId(chatId)
            musicPlaylistAccountId = selectedAccountId
            musicPlaylistReturnRouteName = AppRoute.ChatInfo.name
            routeName = AppRoute.MusicPlaylist.name
        }
        // The return flight to the chat (#999). The handle owns everything Back needs, so the
        // profile screen drives the flight without knowing the navigation host.
        val chatProfileWindow = LocalWindowInfo.current
        val chatProfileDensity = LocalDensity.current.density
        val chatProfileFingerprint = remember(chatProfileWindow.containerSize, chatProfileDensity) {
            ChatProfileWindowFingerprint(
                chatProfileWindow.containerSize.width,
                chatProfileWindow.containerSize.height,
                chatProfileDensity
            )
        }
        val chatProfileFingerprintState = rememberUpdatedState(chatProfileFingerprint)
        val chatProfilePopSpecState = rememberUpdatedState(chatProfilePopSpec)
        val chatProfileLastSeenState = rememberUpdatedState(lastSeenStyle)
        val chatProfileInfoState = rememberUpdatedState(info.info)
        val windowLayoutNow = LocalWindowLayout.current
        val chatProfileTarget = if (windowLayoutNow.twoPane) null else remember(chatProfileTransition, selectedChatId) {
            chatProfileTransition.profileTarget(selectedChatId, ChatProfileBackOrchestration(
                visuals = {
                    val sourceChat = selectedChat
                    if (sourceChat == null) null
                    else ChatProfileFlightVisuals(
                        avatar = { size -> ChatAvatar(sourceChat, size, repository::observeFile, repository::downloadFile) },
                        chatTitle = sourceChat.title,
                        chatStatus = chatPresenceLine(
                            sourceChat, chatProfileInfoState.value, chatProfileLastSeenState.value, System.currentTimeMillis()
                        ).resolve(context),
                        avatarSize = 112.dp
                    )
                },
                fingerprint = { chatProfileFingerprintState.value },
                popSpec = { chatProfilePopSpecState.value },
                navigate = { routeName = AppRoute.Chat.name }
            ))
        }
        var chatShowcaseGifts by remember(selectedAccountId, selectedChatId) {
            mutableStateOf(emptyList<com.beykus.beygram.domain.model.ReceivedGiftItem>())
        }
        LaunchedEffect(selectedAccountId, selectedChatId, chatInfoProtection, info.info?.kind, info.info?.isSelf) {
            val targetInfo = info.info
            if (chatInfoProtection == false && targetInfo != null && !targetInfo.isSelf &&
                (targetInfo.kind == com.beykus.beygram.domain.model.ProfileKind.Person || targetInfo.kind == com.beykus.beygram.domain.model.ProfileKind.Bot)
            ) {
                chatShowcaseGifts = loadProfileShowcaseGifts(repository, targetInfo.id)
            } else {
                chatShowcaseGifts = emptyList()
            }
        }
        // The layout slot can host another peer in two-pane mode; its collapse and media state must not follow it.
        val currentProfileOwner = rememberUpdatedState(Triple(selectedAccountId, repositorySelection, selectedChatId))
        key(profileAccount, mediaRepository, mediaChatId) {
            val profileActionScope = rememberCoroutineScope()
            var soundRequestRunning by remember { mutableStateOf(false) }
            val chatSound = verifiedChat?.takeIf {
                authState is AuthState.Ready && repositorySelection === mediaRepository &&
                    canChangeChatProfileSound(it, info.info)
            }
            val changeChatSound: (() -> Unit)? = if (chatSound == null) null else ({
                if (!soundRequestRunning) profileActionScope.launch {
                    // The button displays a TDLib snapshot, not an optimistic toggle. Revalidate exact ownership and
                    // the latest settings/role now; a stale duplicate press must not undo the first request.
                    val (activeAccount, activeRepository, activeChat) = currentProfileOwner.value
                    val fresh = chatInfoChatFlow.value
                    if (routeName != AppRoute.ChatInfo.name || activeAccount != profileAccount ||
                        activeRepository !== mediaRepository || selectedAccountId != profileAccount ||
                        activeChat != mediaChatId || selectedChatId != mediaChatId || authState !is AuthState.Ready ||
                        fresh == null || fresh.id != mediaChatId || fresh.isMuted != chatSound.isMuted ||
                        !canChangeChatProfileSound(fresh, infoFlow.value.info)
                    ) return@launch
                    soundRequestRunning = true
                    try {
                        mediaRepository.setChatMuted(mediaChatId, !fresh.isMuted).onFailure {
                            noticeError = (it as? UserMessageException)?.text ?: UiText.Res(R.string.feature_action_failed)
                        }
                    } finally {
                        soundRequestRunning = false
                    }
                }
            })
            fun isActiveChatProfileOwner(): Boolean {
                val (activeAccount, activeRepository, activeChat) = currentProfileOwner.value
                return routeName == AppRoute.ChatInfo.name && activeAccount == profileAccount &&
                    selectedAccountId == profileAccount && activeRepository === mediaRepository &&
                    activeChat == mediaChatId && selectedChatId == mediaChatId && authState is AuthState.Ready &&
                    chatInfoChatFlow.value?.id == mediaChatId
            }
            val createProfileSecret: (suspend (Long) -> Result<Long>)? =
                if (repositorySelection !== mediaRepository || authState !is AuthState.Ready) null else ({ userId ->
                    val fresh = infoFlow.value.info
                    if (!isActiveChatProfileOwner() || fresh?.id != userId || !canOfferProfileSecretChat(fresh, hasHandler = true)) {
                        Result.failure(IllegalStateException("Chat profile changed"))
                    } else mediaRepository.createSecretChat(userId)
                })
            ProfileScreen(info, false, repository::observeFile, repository::downloadFile, onOpenMessageEntity = openMessageEntity,
                onBack = { routeName = AppRoute.Chat.name }, onRefresh = { repository.refreshChatInfo(selectedChatId) },
                profileTransition = chatProfileTarget,
                accountId = selectedAccountId,
                onMembers = { if (info.info?.canListMembers == true) routeName = AppRoute.ChatMembers.name },
                onManage = { routeName = AppRoute.ChatManagement.name },
                chatLibrary = if (chatInfoProtection != false) null else ChatLibraryLink(selectedAccountId, openChatMusic),
                onStatistics = if (canOpenGroupStatistics(info.info)) {
                    {
                        statisticsReturnRouteName = AppRoute.ChatInfo.name
                        statisticsHeaderTitleRes = R.string.group_statistics_title
                        routeName = AppRoute.ChannelStatistics.name
                    }
                } else null,
                onEdit = { routeName = AppRoute.MyProfile.name }, setPhoto = repository::setMyProfilePhoto,
                loadProfilePhotos = repository::loadProfilePhotos, deleteMyProfilePhoto = repository::deleteMyProfilePhoto,
                setPreviousProfilePhoto = repository::setPreviousProfilePhoto,
                onSetBlocked = { blocked ->
                    repository.setPrivateChatBlocked(selectedChatId, blocked)
                        .onSuccess { repository.refreshChatInfo(selectedChatId) }
                },
                onReportSpam = { repository.reportSpam(selectedChatId) },
                onDelete = { repository.deleteChatForSelf(selectedChatId) },
                onDeleted = { routeName = AppRoute.Chats.name },
                onOpenLinkedChannel = { channelId ->
                    selectedChatId = channelId
                    chatBackRouteName = AppRoute.Chats.name
                    routeName = AppRoute.Chat.name
                },
                lastSeenStyle = lastSeenStyle,
                sharedMessages = { kind, fromMessageId, newer ->
                    // A retained music queue keeps paging its original chat, even after navigation.
                    mediaRepository.sharedMessages(mediaChatId, kind, fromMessageId, newer)
                },
                confirmExport = { messageId -> repository.messageCapabilities(selectedChatId, messageId).getOrNull()?.canSave == true },
                messageRights = { messageId -> repository.messageCapabilities(selectedChatId, messageId).getOrNull() },
                forwardMessage = { messageId, toChatId -> mediaRepository.forwardMessage(mediaChatId, messageId, toChatId) }, chats = chats + forwardArchivedChats,
                recipientRepository = mediaRepository,
                loadForwardTopics = { mediaRepository.forumTopics(it) },
                forwardToTopic = { messageId, toChatId, topicId ->
                    mediaRepository.forwardMessage(mediaChatId, messageId, toChatId, messageThreadId = topicId)
                },
                onContentOpened = { messageId -> repository.openMessageContent(selectedChatId, messageId) },
                onOpenMessage = { messageId, topicId ->
                    if (topicId > 0L) {
                        selectedTopicChatId = selectedChatId
                        selectedForumTopicId = topicId
                        trustedForumTopicId = topicId
                    }
                    chatFocusMessageId = messageId
                    routeName = AppRoute.Chat.name
                },
                onGifts = { profileId, self, title -> openGifts(profileId, self, title, AppRoute.ChatInfo) },
                onSendGift = { profileId, title -> openGiftShop(profileId, title, AppRoute.ChatInfo) },
                autoDownloadFile = repository::autoDownloadFile,
                protectedContent = chatInfoProtection,
                startSecretChat = createProfileSecret,
                onSecretChatOpened = { chatId ->
                    if (isActiveChatProfileOwner()) {
                        selectedChatId = chatId
                        chatBackRouteName = AppRoute.Chats.name
                        routeName = AppRoute.Chat.name
                    }
                },
                profileGifts = chatShowcaseGifts.takeIf { chatInfoProtection == false && info.info?.isSelf == false }.orEmpty(),
                showChatReturnAction = true,
                chatHorizonEnabled = verifiedChat != null,
                chatMuted = chatSound?.isMuted,
                onToggleChatMute = changeChatSound)
        }
    }

    val chatMembersRoute: @Composable () -> Unit = {
        key(selectedAccountId, repository, selectedChatId) {
            val membersInfo by remember(repository, selectedChatId) { repository.observeChatInfo(selectedChatId) }
                .collectAsStateWithLifecycle()
            ChatMembersScreen(loadPage = { offset, limit -> repository.loadChatMembers(selectedChatId, offset, limit) },
                observeFile = repository::observeFile, downloadFile = repository::downloadFile,
                canListMembers = membersInfo.info?.canListMembers == true,
                onOpenUser = { userId -> openUserProfile(userId, AppRoute.ChatMembers) },
                onBack = { routeName = AppRoute.ChatInfo.name })
        }
    }
    val chatManagementRoute: @Composable () -> Unit = {
        key(selectedChatId) {
            GroupManagementScreen(
                chatId = selectedChatId,
                repository = repository,
                observeFile = repository::observeFile,
                downloadFile = repository::downloadFile,
                onOpenUser = { userId -> openUserProfile(userId, AppRoute.ChatManagement) },
                onBack = { routeName = AppRoute.ChatInfo.name }
            )
        }
    }
    val memberProfileRoute: @Composable () -> Unit = {
        val infoFlow = remember(repository, memberChatId) { repository.observeChatInfo(memberChatId) }
        val info = key(selectedAccountId, repository, memberChatId) { infoFlow.collectAsStateWithLifecycle().value }
        LaunchedEffect(repository, memberChatId) { repository.refreshChatInfo(memberChatId) }
        var memberShowcaseGifts by remember(selectedAccountId, memberChatId) {
            mutableStateOf(emptyList<com.beykus.beygram.domain.model.ReceivedGiftItem>())
        }
        LaunchedEffect(selectedAccountId, memberChatId, info.info?.kind) {
            val targetInfo = info.info
            if (targetInfo != null && (targetInfo.kind == com.beykus.beygram.domain.model.ProfileKind.Person || targetInfo.kind == com.beykus.beygram.domain.model.ProfileKind.Bot)) {
                memberShowcaseGifts = loadProfileShowcaseGifts(repository, targetInfo.id)
            } else {
                memberShowcaseGifts = emptyList()
            }
        }
        ProfileScreen(info, false, repository::observeFile, repository::downloadFile, onOpenMessageEntity = openMessageEntity,
            onBack = { routeName = memberReturnRouteName }, onRefresh = { repository.refreshChatInfo(memberChatId) },
            accountId = selectedAccountId,
            onEdit = {}, setPhoto = repository::setMyProfilePhoto,
            loadProfilePhotos = repository::loadProfilePhotos, deleteMyProfilePhoto = repository::deleteMyProfilePhoto,
            setPreviousProfilePhoto = repository::setPreviousProfilePhoto,
            onSetBlocked = { blocked ->
                repository.setPrivateChatBlocked(memberChatId, blocked)
                    .onSuccess { repository.refreshChatInfo(memberChatId) }
            },
            onReportSpam = { repository.reportSpam(memberChatId) },
            onDelete = { repository.deleteChatForSelf(memberChatId) },
            onDeleted = { routeName = memberReturnRouteName },
            onOpenLinkedChannel = { channelId ->
                selectedChatId = channelId; chatBackRouteName = AppRoute.Chats.name; routeName = AppRoute.Chat.name
            },
            lastSeenStyle = lastSeenStyle,
            onGifts = { profileId, self, title -> openGifts(profileId, self, title, AppRoute.MemberProfile) },
            onSendGift = { profileId, title -> openGiftShop(profileId, title, AppRoute.MemberProfile) },
            autoDownloadFile = repository::autoDownloadFile,
            startSecretChat = repository::createSecretChat,
            onSecretChatOpened = { chatId ->
                selectedChatId = chatId
                chatBackRouteName = AppRoute.Chats.name
                routeName = AppRoute.Chat.name
            },
            profileGifts = memberShowcaseGifts)
    }

    CompositionLocalProvider(
        LocalPlaybackAccountId provides selectedAccountId,
        LocalPlaybackRepositorySource provides repositorySelection?.let { PlaybackRepositorySource(selectedAccountId, it) },
        LocalChatAnimationPreferences provides chatAnimationPreferences,
        LocalSystemReducedMotion provides reducedMotion,
        LocalMotionSettings provides motionSettings,
        LocalAutoDownloadFile provides repository::autoDownloadFile,
        LocalBackgroundMediaDownload provides repository::downloadFileInBackground,
        LocalOpenEqualizer provides {
            equalizerOpenedFromPlayer = true
            routeName = AppRoute.Equalizer.name
        },
        LocalAddProfileAudio provides repository::addPlaybackItemToProfile,
        LocalOpenMusicSearch provides {
            musicSearchReturnRouteName = routeName
            musicSearchFocusOnOpen = false
            musicSearchHomeSource = null
            routeName = AppRoute.MusicSearch.name
        },
        LocalOpenProviderAlbum provides { albumId: String ->
            ProviderMusicHosts.yandex()?.let { host -> openMusicCollection(host.albumRef(albumId)) }
        },
        LocalOpenProviderArtist provides { artistId: String ->
            ProviderMusicHosts.yandex()?.let { host -> openMusicCollection(host.artistRef(artistId)) }
        },
        LocalOpenProviderPlaylist provides { playlist: ProviderPlaylist ->
            ProviderMusicHosts.yandex()?.let { host -> openMusicCollection(host.playlistRef(playlist)) }
        },
        LocalOpenMusicSettings provides {
            musicSettingsReturnRouteName = routeName
            routeName = AppRoute.MusicSettings.name
        },
        LocalOpenSpeechSettings provides {
            speechSettingsReturnRouteName = routeName
            speechSettingsOpenedFromLyrics = true
            PlayerExpansion.dismissImmediately()
            routeName = AppRoute.SpeechSettings.name
        },
        LocalOpenSpeechExperiments provides {
            PlayerExpansion.dismissImmediately()
            routeName = AppRoute.Experiments.name
        },
        LocalRailCreateChat provides { routeName = AppRoute.NewChat.name },
        LocalOpenMyMusic provides {
            if (routeName == AppRoute.MyMusic.name) {
                // Already open: the player sheet closes and My Music stays as it is.
            } else if (routeName == AppRoute.MusicPlaylist.name) {
                // The playlist is part of My Music, so Back still returns to the route My Music was opened from.
                routeName = AppRoute.MyMusic.name
            } else {
                myMusicReturnRouteName = routeName
                routeName = AppRoute.MyMusic.name
            }
        },
        // A playlist opened from a chat (its `.bgmusic` preview) returns to that chat with Back.
        LocalOpenMusicPlaylist provides { playlistId: String ->
            musicPlaylistReturnRouteName = routeName
            musicPlaylistId = playlistId
            musicPlaylistAccountId = selectedAccountId
            routeName = AppRoute.MusicPlaylist.name
        }
    ) {
    // Routes that also fill one pane of the split layout, so they are built once and placed by the host below.
    val newChatRoute: @Composable () -> Unit = {
NewChatScreen(
                    loadContacts = repository::loadContacts,
                    openPrivateChat = repository::openPrivateChat,
                    createSecretChat = repository::createSecretChat,
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile,
                    onBack = { routeName = AppRoute.Chats.name },
                    onNewGroup = { routeName = AppRoute.CreateGroup.name },
                    onNewChannel = { routeName = AppRoute.CreateChannel.name },
                    onAddContact = { openTab(MainTab.Contacts, AppRoute.NewChat) },
                    resolvePublicChat = repository::resolvePublicChat,
                    checkInviteLink = repository::checkInviteLink,
                    joinInviteLink = repository::joinInviteLink,
                    onChatOpened = { chatId ->
                        selectedChatId = chatId
                        linkReturnChatId = 0L
                        chatBackRouteName = AppRoute.Chats.name
                        routeName = AppRoute.Chat.name
                    }
                )
    }
    val globalSearchRoute: @Composable () -> Unit = {
    val recentSearchChats by repository.chats.collectAsStateWithLifecycle()
GlobalSearchScreen(
                    initialQuery = globalSearchQuery,
                    conversation = repository,
                    observeFile = repository::observeFile,
                    downloadFile = repository::downloadFile,
                    onOpenChat = { chat ->
                        val sourceAccountId = selectedAccountId
                        val sourceRepository = repository
                        globalSearchNavScope.launch {
                            val loaded = sourceRepository.loadChat(chat.id)
                            if (selectedAccountId != sourceAccountId) return@launch
                            if (loaded.isSuccess) {
                                selectedChatId = chat.id
                                linkReturnChatId = 0L
                                selectedTopicChatId = chat.id
                                selectedForumTopicId = 0L
                                trustedForumTopicId = 0L
                                chatFocusMessageId = 0L
                                chatBackRouteName = AppRoute.GlobalSearch.name
                                routeName = AppRoute.Chat.name
                            } else {
                                chatFocusMessageId = 0L
                                noticeError = UiText.Res(R.string.err_app_open_chat_failed)
                            }
                        }
                    },
                    onOpenProfile = { userId -> openUserProfile(userId, AppRoute.GlobalSearch) },
                    onOpenPublicChat = { chat ->
                        val sourceAccountId = selectedAccountId
                        val sourceRepository = repository
                        globalSearchNavScope.launch {
                            sourceRepository.openPublicChat(chat.id)
                                .onSuccess { result ->
                                    if (selectedAccountId == sourceAccountId) {
                                        when (result) {
                                            is PublicChatOpenResult.Opened -> {
                                                selectedChatId = result.chatId
                                                linkReturnChatId = 0L
                                                selectedTopicChatId = result.chatId
                                                selectedForumTopicId = 0L
                                                trustedForumTopicId = 0L
                                                chatFocusMessageId = 0L
                                                chatBackRouteName = AppRoute.GlobalSearch.name
                                                routeName = AppRoute.Chat.name
                                            }
                                            PublicChatOpenResult.JoinRequestSent ->
                                                noticeError = UiText.Res(R.string.global_search_public_join_request_sent)
                                        }
                                    }
                                }
                                .onFailure { error ->
                                    if (selectedAccountId == sourceAccountId) {
                                        noticeError = (error as? UserMessageException)?.text
                                            ?: UiText.Res(R.string.global_search_public_open_failed)
                                    }
                                }
                        }
                    },
                    onOpenMessage = { chatId, forumTopicId, messageId ->
                        val sourceAccountId = selectedAccountId
                        val sourceRepository = repository
                        globalSearchNavScope.launch {
                            // A deleted or inaccessible chat must not leave a focus message
                            // that later opens in the next unrelated chat.
                            val loaded = sourceRepository.loadChat(chatId)
                            // A completion from another account cannot navigate the newly selected UI.
                            if (selectedAccountId != sourceAccountId) return@launch
                            if (loaded.isSuccess) {
                                selectedChatId = chatId
                                linkReturnChatId = 0L
                                selectedTopicChatId = chatId
                                selectedForumTopicId = forumTopicId
                                chatFocusMessageId = messageId
                                chatBackRouteName = AppRoute.GlobalSearch.name
                                routeName = AppRoute.Chat.name
                            } else {
                                chatFocusMessageId = 0L
                                noticeError = UiText.Res(R.string.err_app_open_chat_failed)
                            }
                        }
                    },
                    onBack = { routeName = AppRoute.Chats.name },
                    connectionState = connectionState,
                    recentChats = recentSearchChats,
                    session = globalSearchSession
                )
    }
    Box(Modifier.fillMaxSize()) {
        PlayerModalUnderlay {
            // Modal sheets and dialogs are drawn inside this window so their glass samples the screen behind them; a
            // Material sheet or Dialog window cannot read a backdrop recorded here. The provider wraps the whole
            // column, the mini player included: a bar left outside it would keep drawing above the scrim and take
            // taps while a sheet is open (#1363 m-2). The host is per account, so an account switch drops the routes
            // of the previous one instead of drawing them with the new account's state.
            val modalHost = remember(selectedAccountId) { BeyGramModalHost() }
            BeyGramModalHostProvider(host = modalHost) {
            if (tourOpen && canShowTour) {
                com.beykus.beygram.ui.components.BeyGramSheet(onDismissRequest = { tourOpen = false }) {
                    WelcomeTour(onClose = { tourOpen = false }) { action ->
                        tourOpen = false
                        when (action) {
                            is WelcomeAction.TryWallpaper -> {
                                appearanceDraft = appearance.copy(wallpaper = action.wallpaper)
                                appearanceReturnRouteName = route.name
                                routeName = AppRoute.Appearance.name
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize()) {
                val externalPlayerBar = route !in playerBarHostRoutes
                val externalPlayerBarVisible = externalPlayerBar &&
                    com.beykus.beygram.ui.screens.playback.rememberBottomPlayerBarVisible(hideWhenImeVisible = true)
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .then(
                            // When the external bottom mini-player owns the navigation-bar inset below the screen,
                            // consume it here so inner Scaffolds (MyMusic, playlists, collections) never reserve
                            // a duplicate empty strip directly above the mini-player.
                            if (externalPlayerBarVisible) {
                                Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    // One window class for the whole tree: the width and the height are read here once, so the list, the
                    // navigation and the chat chrome can never disagree about the layout they are in.
                    val windowLayout = WindowLayout(maxWidth.value, maxHeight.value)
                    val routeTwoPane = windowLayout.twoPane
                    val layoutDirection = LocalLayoutDirection.current
                    // The tab a tab switch leaves: the incoming bar and its items start their selection there. Motion off is a cut.
                    val tabTransitionMotionInstant = rememberMotionSpec(MotionToken.TabSelect).isInstant
                    val tabTransitionOrigin = if (routeMove == NavigationMove.Tab && !tabTransitionMotionInstant) {
                        routeHistory.tabTransitionOrigin?.let { root -> MainTab.entries.firstOrNull { it.route == root } }
                    } else {
                        null
                    }
                    CompositionLocalProvider(
                        LocalWindowLayout provides windowLayout,
                        LocalMainTabTransitionOrigin provides tabTransitionOrigin
                    ) {
                    // Один набор спецификаций на все переходы: длительность и easing берутся из токенов движка.
                    val pushSpec = rememberMotionSpec(MotionToken.NavigationPush)
                    val popSpec = rememberMotionSpec(MotionToken.NavigationPop)
                    val tabSpec = rememberMotionSpec(MotionToken.TabSelect)
                    // Hoisted above key(selectedAccountId, routeTwoPane) so rotation / twoPane layout switches
                    // preserve the visited root-tab state and active tab across single-pane <-> two-pane (#1117).
                    var phoneTabsVisited by rememberSaveable(selectedAccountId) { mutableStateOf(false) }
                    var lastMountedMainTabName by rememberSaveable(selectedAccountId) { mutableStateOf(MainTab.Chats.name) }
                    when {
                        !accountRegistryReady -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        accountRegistryError -> Text(
                            stringResource(R.string.secondary_accounts_registry_error),
                            modifier = Modifier.align(Alignment.Center)
                        )
                        selectedAccountId != TdAccountStorageLayout.LEGACY_ACCOUNT_ID &&
                            !accountRouteCanRender(
                                route, selectedAccountId,
                                (repositorySelection as? TdLibTelegramRepository)?.accountId
                            ) -> {
                            val recoveryIndex = accountChoice.accounts
                                .indexOfFirst { it.accountId == selectedAccountId }
                            val selectedRow = accountChoice.accounts
                                .firstOrNull { it.accountId == selectedAccountId }
                            if (recoveryGrace && selectedRow?.let { it.authorized && !it.manualStop } == true) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        CircularProgressIndicator()
                                        Text(
                                            stringResource(R.string.account_recovery_busy),
                                            color = beyGramPalette().textSecondary,
                                            modifier = Modifier.padding(top = 12.dp)
                                        )
                                    }
                                }
                            } else AccountRecoveryScreen(
                                accountTitle = accountMetadata[selectedAccountId]
                                    ?.identity?.title?.takeIf { it.isNotBlank() },
                                accountLabel = stringResource(
                                    R.string.secondary_accounts_account_label,
                                    (recoveryIndex + 2).coerceAtLeast(2)
                                ),
                                busy = recoveryBusy,
                                errorText = recoveryError?.resolve(),
                                onRetry = {
                                    if (!recoveryBusy) {
                                        val target = selectedAccountId
                                        recoveryBusy = true
                                        recoveryError = null
                                        accountSwitchScope.launch {
                                            applyAccountSelection(target).onFailure { failure ->
                                                recoveryError = UiText.Raw(
                                                    context.getString(
                                                        accountSwitcherErrorResource(
                                                            accountSwitcherErrorReason(failure)
                                                        )
                                                    )
                                                )
                                            }
                                            recoveryBusy = false
                                        }
                                    }
                                },
                                onChooseAccount = { accountSwitcherVisible = true },
                                onConfigureRoute = {
                                    accountSwitcherRouteAccountId = selectedAccountId
                                    accountSwitcherVisible = true
                                },
                                onPrimary = { chooseAccount(TdAccountStorageLayout.LEGACY_ACCOUNT_ID) }
                            )
                        }
                        // Drop outgoing content on confirmed session loss, as on an account switch.
                        // Otherwise AnimatedContent retains the old authenticated screen during the transition.
                        else -> key(selectedAccountId, routeTwoPane, primaryAccountSelected && legacyAuthState != AuthState.Ready) {
                        val baseRouteTransitionSpec = rememberRouteTransitionSpec<RouteTransitionFrame>(
                            move = routeMove,
                            push = pushSpec,
                            pop = popSpec,
                            tab = tabSpec,
                            tabDirection = routeHistory.tabDirection,
                            layoutDirection = layoutDirection,
                            resolveMove = ::routeHostTransitionMove
                        )
                        // Chat ↔ chat info replaces the slide with the pair cross-fade the shared-element flight draws
                        // above (#999), but only while that flight is engaged: a topic view or a feed starts none, and then the
                        // route keeps its slide. A flight starts before the navigation it answers, so its state is what the
                        // transition sees when it starts. The latest values are read inside the lambda, so a mid-flight
                        // interruption resolves against the current motion settings and layout.
                        val pairMotionEnabled = rememberUpdatedState(!routeTwoPane && !pushSpec.isInstant && !popSpec.isInstant)
                        val pairChatId = rememberUpdatedState(selectedChatId)
                        val pairPushSpec = rememberUpdatedState(pushSpec)
                        val pairPopSpec = rememberUpdatedState(popSpec)
                        val routeTransitionSpec: AnimatedContentTransitionScope<RouteTransitionFrame>.() -> ContentTransform =
                            remember {
                                {
                                    if (chatProfilePairFades(
                                            initial = initialState.route,
                                            target = targetState.route,
                                            motionEnabled = pairMotionEnabled.value,
                                            flightEngaged = chatProfileTransition.flightEngagedFor(pairChatId.value)
                                        )
                                    ) {
                                        chatProfilePairContentTransform(
                                            push = pairPushSpec.value,
                                            pop = pairPopSpec.value,
                                            pushwards = targetState.route == AppRoute.ChatInfo
                                        )
                                    } else baseRouteTransitionSpec()
                                }
                            }
                        val currentFrame = RouteTransitionFrame(route, routeTwoPane, musicTabInDock)
                        if (usesSharedPhoneTabs(currentFrame)) {
                            phoneTabsVisited = true
                            lastMountedMainTabName = MainTab.entries.first { it.route == route }.name
                        }
                        val lastMountedMainTab = MainTab.entries.firstOrNull { it.name == lastMountedMainTabName } ?: MainTab.Chats
                        val keepPhoneTabsMounted = (!primaryAccountSelected || legacyAuthState == AuthState.Ready) &&
                            shouldKeepPhoneTabsMounted(currentFrame, phoneTabsVisited)
                        val phoneTabsCovered = keepPhoneTabsMounted && !usesSharedPhoneTabs(currentFrame)
                        Box(Modifier.fillMaxSize()) {
                        if (keepPhoneTabsMounted) {
                            PersistentPhoneTabsBackdrop(covered = phoneTabsCovered) {
                                MainTabsHost(
                                    accountId = selectedAccountId,
                                    selected = lastMountedMainTab,
                                    visibility = tabVisibility,
                                    onSelect = selectTab,
                                    stateHolder = tabStateHolder,
                                    tabMotion = tabSpec,
                                    tabDirection = routeHistory.tabDirection
                                ) { tab ->
                                    when (tab) {
                                        MainTab.Chats -> chatsList(false, false)
                                        MainTab.Calls -> callsTabContent()
                                        MainTab.Contacts -> contactsTabContent()
                                        MainTab.Settings -> settingsTabContent()
                                        // Music shares the dock's viewport and transition; its mini-player stays in the page.
                                        MainTab.Music -> musicTabContent(false)
                                    }
                                }
                            }
                        }
                        AnimatedContent(
                            targetState = currentFrame,
                            modifier = Modifier.fillMaxSize().clipToBounds(),
                            // Phones: all dock roots share one stable chrome slot; the inner viewport owns their slide.
                            // Threads keep the chat slot; on wide screens preserve the existing list/detail slot.
                            contentKey = ::routeHostContentKey,
                            transitionSpec = routeTransitionSpec,
                            label = "routeTransition"
                        ) { frame ->
                        val screenRoute = frame.route
                        if (usesSharedPhoneTabs(frame)) {
                            // Single MainTabsHost lives in PersistentPhoneTabsBackdrop directly below this
                            // transparent slot, so returning from any non-auth route never disposes or duplicates
                            // MainTabsHost inside AnimatedContent (#1109).
                            Box(Modifier.fillMaxSize())
                        } else Box(Modifier.fillMaxSize().background(beyGramPalette().screen)) {
                        when (if (frame.twoPane && screenRoute in twoPaneSlotRoutes) AppRoute.Chats else screenRoute) {
                        AppRoute.Start -> StartScreen(
                            tdLibReadiness = tdLibReadiness,
                            authState = authState,
                            onProxySettings = { openProxy(AppRoute.Start) },
                            onStartClick = {
                                if (authState != AuthState.WaitingForPhone) repository.startAuthorization()
                                // Явно переходим на экран телефона, не дожидаясь LaunchedEffect
                                // (startAuthorization не всегда меняет authState синхронно в real impl)
                                routeName = welcomeNav.continueToPhone().name
                            }
                        )

                        AppRoute.LoginPhone -> LoginPhoneScreen(
                            authState = authState,
                            connectionState = connectionState,
                            onReconnect = repository::reconnect,
                            onProxySettings = { openProxy(AppRoute.LoginPhone) },
                            onBack = {
                                repository.resetError()
                                routeName = welcomeNav.backToStart().name
                            },
                            onContinue = { submittedPhone ->
                                phone = submittedPhone
                                repository.submitPhoneNumber(submittedPhone)
                                // Навигация произойдёт через LaunchedEffect(authState) при WaitingForCode
                            },
                            onQrLogin = repository::requestQrLogin,
                            onCancelQrLogin = repository::cancelQrLogin
                        )

                        AppRoute.LoginCode -> LoginCodeScreen(
                            phone = phone,
                            authState = authState,
                            onBack = {
                                repository.resetError()
                                routeName = AppRoute.LoginPhone.name
                            },
                            onComplete = { code ->
                                repository.submitCode(code)
                                // Навигация произойдёт через LaunchedEffect(authState) при Ready или WaitingForPassword
                            },
                            onResendCode = {
                                repository.resendCode()
                            }
                        )

                        AppRoute.LoginPassword -> {
                            val hint = (authState as? AuthState.WaitingForPassword)?.hint ?: ""
                            LoginPasswordScreen(
                                hint = hint,
                                authState = authState,
                                onBack = {
                                    repository.resetError()
                                    routeName = AppRoute.LoginPhone.name
                                },
                                onSubmit = { password ->
                                    repository.submitPassword(password)
                                    // Навигация произойдёт через LaunchedEffect(authState) при Ready
                                }
                            )
                        }

                        // Один композиционный слот для списка и открытого чата: на широком экране они
                        // стоят рядом, и переход между ними не пересоздаёт список.
                        AppRoute.Chats, AppRoute.Chat, AppRoute.MessageThread -> {
                            val layout = LocalWindowLayout.current
                            if (layout.twoPane) {
                                val design = LocalDesignSystem.current
                                val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                                val escapeFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                                BoxWithConstraints(
                                    Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                                        // A keyboard on a tablet or a ChromeOS window: Esc closes what is open on the right, like Back.
                                        if (event.key == androidx.compose.ui.input.key.Key.Escape &&
                                            event.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                                            screenRoute != AppRoute.Chats && backDispatcher != null
                                        ) {
                                            backDispatcher.onBackPressed()
                                            true
                                        } else false
                                    }
                                        // Esc must work before any field is focused: the container itself takes focus when the route changes.
                                        .focusRequester(escapeFocus)
                                        .focusable()
                                ) {
                                    LaunchedEffect(screenRoute) { runCatching { escapeFocus.requestFocus() } }
                                    ChatsTwoPaneScaffold(
                                        layout = layout,
                                        listPaneWidth = chatListPaneWidthDp(maxWidth.value, layout.heightCompact).dp,
                                        navigationRail = {
                                            // Та же навигация, что и на телефоне, но вертикальной рейкой, и она остаётся
                                            // на месте, пока открыт чат: левая часть окна не прыгает.
                                            MainTabRail(
                                                tabs = MainTab.entries.filter { tabVisibility.isVisible(it) },
                                                selected = MainTab.Chats,
                                                onSelect = selectTwoPaneTab,
                                                slim = layout.navigation == WindowNavigation.SlimRail,
                                                bottomContent = if (layout.navigation == WindowNavigation.SlimRail) {
                                                    { NowPlayingBar(hideWhenImeVisible = true, railCover = true) }
                                                } else null
                                            )
                                        },
                                        // Плеер стоит в левой колонке под списком; стеклу достаётся плавающая карточка.
                                        playerBar = {
                                            val card = design.usesGlassPanels
                                            Box(Modifier.padding(bottom = if (card) 8.dp else 0.dp)) {
                                                NowPlayingBar(hideWhenImeVisible = true, floatingDock = card)
                                            }
                                        },
                                        list = {
                                            val open = screenRoute == AppRoute.Chat || screenRoute == AppRoute.MessageThread ||
                                                screenRoute in detailPaneRoutes
                                            if (screenRoute in listPaneRoutes) {
                                                // Archive, search and a new chat open in the list pane; the right side stays as it is.
                                                when (screenRoute) {
                                                    AppRoute.Archive -> archiveRoute()
                                                    AppRoute.GlobalSearch -> globalSearchRoute()
                                                    else -> newChatRoute()
                                                }
                                            } else if (layout.navigation == WindowNavigation.BottomBarInListPane) {
                                                // Меню стиля внутри панели списка: ведёт себя как телефон, правая часть — содержимое.
                                                MainTabsScaffold(
                                                    "${selectedAccountId}:${MainTab.Chats.route.name}", MainTab.Chats,
                                                    tabVisibility, selectTwoPaneTab, tabStateHolder, contentUnderDock = true
                                                ) { chatsList(true, open) }
                                            } else {
                                                chatsList(true, open)
                                            }
                                        },
                                        detail = {
                                            // The empty pane and an open chat cross-fade under the tab-select token; with motion off it is a cut.
                                            val emptyPane = screenRoute == AppRoute.Chats || screenRoute in listPaneRoutes
                                            Crossfade(
                                                targetState = emptyPane,
                                                animationSpec = if (tabSpec.isInstant) snap() else tabSpec.animationSpec(),
                                                label = "detailPane"
                                            ) { empty ->
                                                if (empty) {
                                                    ChatsDetailPlaceholder()
                                                } else when (screenRoute) {
                                                    // Chat details, members and management take the right pane over the chat.
                                                    AppRoute.ChatInfo -> chatInfoRoute()
                                                    AppRoute.ChatMembers -> chatMembersRoute()
                                                    AppRoute.ChatManagement -> chatManagementRoute()
                                                    AppRoute.MemberProfile -> memberProfileRoute()
                                                    else -> chatRoute(true)
                                                }
                                            }
                                        }
                                    )
                                }
                            } else if (screenRoute == AppRoute.Chats) {
                                chatsTab()
                            } else {
                                chatRoute(false)
                            }
                        }

                        AppRoute.Archive -> archiveRoute()

                        AppRoute.Stories -> StoryViewerScreen(
                            repository = repository,
                            posterChatId = storyChatId,
                            initialStoryId = storyInitialId,
                            onClose = { routeName = storyReturnRouteName }
                        )

                        AppRoute.StoryPublisher -> StoryPublisherScreen(
                            repository = repository,
                            myProfile = myProfile.info,
                            accountId = selectedAccountId,
                            onBack = { routeName = storyReturnRouteName },
                            onPublished = {
                                repository.refreshActiveStories()
                                routeName = AppRoute.Chats.name
                            }
                        )

                        AppRoute.ChatInfo -> chatInfoRoute()
                        AppRoute.ChannelStatistics -> {
                            val statsChat by repository.chats.collectAsStateWithLifecycle()
                            val statsPreview = statsChat.firstOrNull { it.id == selectedChatId }
                            ChannelStatisticsScreen(
                                title = statsPreview?.title.orEmpty(),
                                headerTitle = statisticsHeaderTitleRes,
                                loadStatistics = { repository.channelStatistics(selectedChatId) },
                                loadEvents = { from, filter -> repository.channelAdminEvents(selectedChatId, from, filter) },
                                onOpenPost = { messageId ->
                                    chatFocusMessageId = messageId
                                    chatBackRouteName = AppRoute.ChannelStatistics.name
                                    routeName = AppRoute.Chat.name
                                },
                                onBack = {
                                    if (statisticsReturnRouteName == AppRoute.Chat.name) {
                                        chatBackRouteName = statisticsChatBackRouteName
                                    }
                                    routeName = statisticsReturnRouteName
                                }
                            )
                        }
                        AppRoute.ChatMembers -> chatMembersRoute()
                        AppRoute.ChatManagement -> chatManagementRoute()
                        AppRoute.MemberProfile -> memberProfileRoute()
                        AppRoute.MyProfile -> {
                            LaunchedEffect(repository) { repository.refreshMyProfile() }
                            var myShowcaseGifts by remember(selectedAccountId) {
                                mutableStateOf(emptyList<com.beykus.beygram.domain.model.ReceivedGiftItem>())
                            }
                            LaunchedEffect(selectedAccountId, myProfile.info?.id) {
                                val id = myProfile.info?.id ?: return@LaunchedEffect
                                myShowcaseGifts = loadProfileShowcaseGifts(repository, id)
                            }
                            ProfileScreen(myProfile, true, repository::observeFile, repository::downloadFile, onOpenMessageEntity = openMessageEntity,
                                onBack = { routeName = AppRoute.Chats.name }, onRefresh = repository::refreshMyProfile,
                                accountId = selectedAccountId,
                                onEdit = { routeName = AppRoute.EditProfile.name }, setPhoto = repository::setMyProfilePhoto,
                                loadProfilePhotos = repository::loadProfilePhotos, deleteMyProfilePhoto = repository::deleteMyProfilePhoto,
                    setPreviousProfilePhoto = repository::setPreviousProfilePhoto,
                                removeProfileAudio = repository::removeProfileAudio,
                                moveProfileAudioToFront = repository::moveProfileAudioToFront,
                                onNotifications = { openNotifications(AppRoute.MyProfile) },
                                hiddenTabs = MainTab.entries.filter { it != MainTab.Music && !tabVisibility.isVisible(it) },
                                onOpenTab = { tab -> openTab(tab, AppRoute.MyProfile) },
                                onOpenLinkedChannel = { channelId ->
                                    selectedChatId = channelId; chatBackRouteName = AppRoute.Chats.name; routeName = AppRoute.Chat.name
                                }, lastSeenStyle = lastSeenStyle,
                                onPremium = { openPremium(AppRoute.MyProfile) },
                                onStars = { openStars(AppRoute.MyProfile) },
                                onGifts = { profileId, self, title -> openGifts(profileId, self, title, AppRoute.MyProfile) },
                                autoDownloadFile = repository::autoDownloadFile,
                                profileGifts = myShowcaseGifts)
                        }
                        AppRoute.Premium -> PremiumScreen(
                            accountId = selectedAccountId,
                            connectionState = connectionState,
                            load = repository::premiumInfo,
                            checkGiftCode = repository::checkPremiumGiftCode,
                            applyGiftCode = repository::applyPremiumGiftCode,
                            purchaseLink = repository::premiumPaymentUrl,
                            onBack = { routeName = monetizationReturnRouteName }
                        )
                        AppRoute.Stars -> StarsScreen(
                            load = repository::starsInfo,
                            loadMore = repository::starTransactions,
                            topUp = repository::starsTopUpPayment,
                            onBack = { routeName = starsReturnRouteName }
                        )
                        AppRoute.Gifts -> if (giftsProfileId == 0L) {
                            LaunchedEffect(Unit) { routeName = AppRoute.MyProfile.name }
                        } else {
                            ProvideGiftFileAccess(GiftFileAccess(repository::observeFile, repository::downloadFile)) {
                            GiftsScreen(
                                accountId = selectedAccountId,
                                title = stringResource(
                                    if (giftsProfileSelf) R.string.gifts_title_own else R.string.gifts_title
                                ),
                                profileId = giftsProfileId,
                                profileTitle = giftsProfileTitle,
                                isSelf = giftsProfileSelf,
                                initialTab = giftsInitialTab,
                                load = { repository.giftsInfo(giftsProfileId, giftsProfileSelf) },
                                loadMoreReceived = repository::receivedGifts,
                                loadReceivedPage = { collectionId, filter, sort, offset ->
                                    repository.receivedGiftsForOwner(
                                        profileId = giftsProfileId,
                                        isSelf = giftsProfileSelf,
                                        collectionId = collectionId,
                                        filter = filter,
                                        sort = sort,
                                        offset = offset
                                    )
                                },
                                loadAuction = repository::giftAuctionQuote,
                                loadAuctionHistory = repository::giftAuctionHistory,
                                submitBid = repository::submitGiftAuctionBid,
                                loadResale = repository::resaleGifts,
                                loadUpgradeExamples = repository::giftUpgradeExamples,
                                buyResale = repository::buyResoldGift,
                                toggleGiftSaved = repository::toggleGiftSaved,
                                setPinnedGifts = repository::setPinnedGifts,
                                send = { giftId, text, isPrivate ->
                                    repository.sendGift(giftsProfileId, giftsProfileSelf, giftId, text, isPrivate)
                                },
                                loadListing = repository::giftListingQuote,
                                updateListing = repository::updateGiftListing,
                                onOpenStars = { openStars(AppRoute.Gifts) },
                                onBack = { routeName = giftsReturnRouteName }
                            )
                            }
                        }
                        AppRoute.Appearance -> ThemeSettingsScreen(
                            initialPageName = if (appearanceReturnRouteName == AppRoute.Chats.name ||
                                appearanceReturnRouteName == AppRoute.Updates.name
                            ) com.beykus.beygram.ui.screens.theme.AppearancePage.Wallpapers.name else "",
                            saved = appearance,
                            draft = appearanceDraft ?: appearance,
                            onDraftChange = { appearanceDraft = it },
                            onSave = { config -> appearanceDraft = config; onAppearanceChange(config) },
                            onBack = { appearanceDraft = null; routeName = appearanceReturnRouteName },
                            motion = motionSettings,
                            onMotionChange = { next -> motionSettingsStore.update { next } },
                            chatAnimations = chatAnimationSettings,
                            onAnimatedEmojiChange = chatAnimationStore::setAnimatedEmoji,
                            onMessageEffectsChange = chatAnimationStore::setMessageEffects
                        )
                        AppRoute.MusicSearch -> MusicSearchScreen(
                            accountId = selectedAccountId,
                            conversation = repository,
                            observeFile = repository::observeFile,
                            downloadFile = repository::downloadFile,
                            onBack = { routeName = musicSearchReturnRouteName },
                            focusOnOpen = musicSearchFocusOnOpen,
                            homeSource = musicSearchHomeSource
                        )
                        AppRoute.MyMusic -> {
                            if (musicTabInDock && !routeTwoPane) {
                                // The shared phone host renders this root so Music uses the same dock and tab slide as
                                // Chats, Calls, Contacts and Settings. The opaque screen slot stays empty here.
                                Box(Modifier.fillMaxSize())
                            } else {
                                // Wide layouts use the rail, and a hidden Music tab keeps the ordinary pushed route.
                                // Both own the mini-player's system bottom inset themselves.
                                val content: @Composable () -> Unit = { musicTabContent(true) }
                                if (musicTabInDock) {
                                    MusicRootTabsScaffold(
                                        key = "${selectedAccountId}:${MainTab.Music.route.name}",
                                        visibility = tabVisibility,
                                        onSelect = selectTab,
                                        stateHolder = tabStateHolder,
                                        content = content,
                                    )
                                } else content()
                            }
                        }
                        AppRoute.MusicSettings -> MusicSettingsScreen(
                            onBack = { routeName = musicSettingsReturnRouteName },
                            onOpenEqualizer = { routeName = AppRoute.Equalizer.name }
                        )
                        AppRoute.MusicCollection -> {
                            // Reachable only when the build has a music source; its screen draws the collection.
                            val host = ProviderMusicHosts.yandex()
                            val ref = musicCollectionStack.lines().lastOrNull { it.isNotBlank() }
                            if (host != null && ref != null) key(ref) {
                                host.CollectionScreen(
                                    ref = ref,
                                    onBack = ::closeMusicCollection,
                                    onOpenCollection = ::openMusicCollection
                                )
                            }
                        }
                        AppRoute.MusicPlaylist -> MusicPlaylistScreen(
                            accountId = selectedAccountId,
                            telegram = repository,
                            playlistId = musicPlaylistId,
                            onBack = { routeName = musicPlaylistReturnRouteName },
                            onSearch = {
                                musicSearchReturnRouteName = AppRoute.MusicPlaylist.name
                                musicSearchFocusOnOpen = false
                                musicSearchHomeSource = null
                                routeName = AppRoute.MusicSearch.name
                            }
                        )
                        AppRoute.Equalizer -> EqualizerScreen(
                            settings = equalizerSettings,
                            runtime = equalizerRuntimeState,
                            onEnabledChange = equalizerStore::setEnabled,
                            onPresetChange = equalizerStore::selectPreset,
                            onLevelsChange = { levels, persist -> equalizerStore.setCustomLevels(levels, persist) },
                            onReset = equalizerStore::reset,
                            onSaveCustom = equalizerStore::saveCustom,
                            onBack = { routeName = AppRoute.Settings.name }
                        )
                        AppRoute.EditProfile -> {
                            myProfile.info?.let { info ->
                                EditProfileScreen(info, bioLimit, onBack = { routeName = AppRoute.MyProfile.name }, save = repository::updateMyProfile)
                            } ?: LaunchedEffect(Unit) { routeName = AppRoute.MyProfile.name }
                        }
                        AppRoute.Notifications -> NotificationSettingsScreen(
                            runtime = notificationRuntime,
                            accountPreferences = notificationRuntime.preferencesForAccount(selectedAccountId),
                            accountId = selectedAccountId,
                            connectionState = connectionState,
                            onBack = { routeName = notificationsReturnRouteName },
                            onDiagnostics = { openConnectionDiagnostics(AppRoute.Notifications) },
                            onTriggers = { openTriggerWords(AppRoute.Notifications) }
                        )
                        AppRoute.TriggerWords -> TriggerWordsScreen(
                            store = TriggerWordsStore.get(context),
                            onBack = { routeName = triggerWordsReturnRouteName },
                            onOpenMentions = { routeName = AppRoute.TriggerMentions.name }
                        )
                        AppRoute.TriggerMentions -> TriggerMentionsScreen(
                            store = TriggerWordsStore.get(context),
                            onBack = { routeName = AppRoute.TriggerWords.name }
                        )
                        AppRoute.ConnectionDiagnostics -> ConnectionDiagnosticsScreen(
                            repository = repository,
                            vpnBackend = vpnBackend,
                            connectionState = connectionState,
                            onBack = { routeName = connectionDiagnosticsReturnRouteName }
                        )
                        AppRoute.Calls -> MainTabsScaffold("${selectedAccountId}:${MainTab.Calls.route.name}", MainTab.Calls, tabVisibility, selectTab, tabStateHolder, contentUnderDock = true) { callsTabContent() }
                        AppRoute.Contacts -> MainTabsScaffold("${selectedAccountId}:${MainTab.Contacts.route.name}", MainTab.Contacts, tabVisibility, selectTab, tabStateHolder, contentUnderDock = true) { contactsTabContent() }
                        AppRoute.Settings -> MainTabsScaffold("${selectedAccountId}:${MainTab.Settings.route.name}", MainTab.Settings, tabVisibility, selectTab, tabStateHolder, contentUnderDock = true) { settingsTabContent() }
                        AppRoute.AppLock -> AppLockSettingsScreen(onBack = { routeName = AppRoute.Settings.name })
                        AppRoute.Language -> LanguageScreen(translationSettings, onBack = { routeName = AppRoute.Settings.name })
                        AppRoute.AccountPicker, AppRoute.SecondaryAccounts, AppRoute.SecondaryChats ->
                            LaunchedEffect(Unit) {
                                // Old saved navigation from the experimental account
                                // screens now resolves through the shared switcher.
                                routeName = AppRoute.Chats.name
                            }
                        // Keyed on the account: another account's devices and sign-in places must never linger on screen.
                        AppRoute.Sessions -> key(selectedAccountId) {
                            ActiveSessionsScreen(
                                onBack = { routeName = AppRoute.Settings.name },
                                load = repository::activeSessions,
                                terminate = repository::terminateOtherSession,
                                terminateAll = repository::terminateAllOtherSessions,
                                confirmSession = repository::confirmSession,
                                setInactiveTtl = repository::setInactiveSessionTtl,
                                setCanAcceptCalls = repository::setSessionCanAcceptCalls,
                                setCanAcceptSecretChats = repository::setSessionCanAcceptSecretChats
                            )
                        }
                        AppRoute.AccountSecurity -> key(selectedAccountId) {
                            val securityAccountId = selectedAccountId
                            AccountSecurityScreen(
                                accountId = securityAccountId,
                                repository = repository,
                                currentPhone = myProfile.info?.phone.orEmpty(),
                                isPrimaryAccount = securityAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID,
                                deletionRunning = accountDeletion.accountId == securityAccountId &&
                                    (accountDeletion.running || accountDeletion.serverDeleted),
                                requestAccountDeletion = { password, onResult ->
                                    if (!AccountDeletionTracker.begin(securityAccountId)) {
                                        onResult(
                                            Result.failure(
                                                IllegalStateException("Account deletion is already running")
                                            )
                                        )
                                    } else {
                                        applicationScope.launch {
                                            val deletion = try {
                                                withContext(Dispatchers.IO) {
                                                    repository.deleteTelegramAccount(password)
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Throwable) {
                                                Result.failure(failure)
                                            }
                                            withContext(Dispatchers.Main) { onResult(deletion) }
                                            if (!deletion.isSuccess) {
                                                AccountDeletionTracker.finish(
                                                    securityAccountId,
                                                    serverDeleted = false
                                                )
                                                AccountDeletionTracker.clearTerminal()
                                                return@launch
                                            }
                                            if (securityAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID) {
                                                // Never erase the primary TDLib database here. TDLib rebuilds
                                                // the closed legacy client and publishes WaitPhoneNumber; the
                                                // composition effect opens the sign-in screen through Start.
                                                com.beykus.beygram.data.lyrics.AppLyricsRepository.get(context)
                                                    .clearAccountCacheOffMain(securityAccountId)
                                                AccountDeletionTracker.finish(
                                                    securityAccountId,
                                                    serverDeleted = true
                                                )
                                                return@launch
                                            }
                                            var cleanupError: UiText? = null
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    secondaryAccountController.logoutAndDelete(
                                                        securityAccountId,
                                                        serverDeleted = true
                                                    )
                                                    com.beykus.beygram.data.lyrics.AppLyricsRepository.get(context)
                                                        .clearAccountCacheOffMain(securityAccountId)
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Throwable) {
                                                cleanupError = UiText.Res(
                                                    R.string.account_security_delete_cleanup_failed
                                                )
                                            }
                                            // Account selection is applied by a composition effect
                                            // observing this tracker, so a recreated Activity can
                                            // finish the same navigation after cleanup.
                                            AccountDeletionTracker.finish(
                                                securityAccountId,
                                                serverDeleted = true,
                                                error = cleanupError
                                            )
                                        }
                                    }
                                },
                                onBack = { routeName = AppRoute.Settings.name }
                            )
                        }
                        AppRoute.NewChat -> newChatRoute()
                        AppRoute.CreateGroup -> {
                            val groupCreation by repository.groupCreation.collectAsStateWithLifecycle()
                            CreateGroupScreen(
                                loadContacts = repository::loadContacts,
                                creationState = groupCreation,
                                startGroupCreation = repository::beginGroupCreation,
                                acknowledgeGroupCreation = repository::acknowledgeGroupCreation,
                                acknowledgeUncertainGroupCreation = repository::acknowledgeUncertainGroupCreation,
                                observeFile = repository::observeFile,
                                downloadFile = repository::downloadFile,
                                onBack = {
                                    repository.acknowledgeGroupCreation()
                                    routeName = AppRoute.NewChat.name
                                },
                                onCreated = { chatId, failedInvitations ->
                                    selectedChatId = chatId
                                    linkReturnChatId = 0L
                                    chatBackRouteName = AppRoute.Chats.name
                                    routeName = AppRoute.Chat.name
                                    if (failedInvitations > 0) {
                                        noticeError = UiText.Raw(
                                            context.resources.getQuantityString(
                                                R.plurals.new_chat_partial_members, failedInvitations, failedInvitations
                                            )
                                        )
                                    }
                                }
                            )
                        }
                        AppRoute.CreateChannel -> CreateChannelScreen(
                            onBack = { routeName = AppRoute.NewChat.name },
                            create = repository::createChannel,
                            onCreated = { chatId ->
                                selectedChatId = chatId
                                linkReturnChatId = 0L
                                chatBackRouteName = AppRoute.Chats.name
                                routeName = AppRoute.Chat.name
                            }
                        )
                        AppRoute.Updates -> StableUpdatesScreen(
                            onBack = { routeName = AppRoute.Settings.name },
                            onReplayWelcome = if (canShowTour) openTour else null
                        )
                        AppRoute.Diagnostics -> DiagnosticsScreen(
                            connectionState = connectionState,
                            repository = repository,
                            onBack = { routeName = AppRoute.Settings.name },
                            onConnection = { openConnectionDiagnostics(AppRoute.Diagnostics) },
                            onReportProblem = { routeName = AppRoute.ReportProblem.name },
                            onResources = { routeName = AppRoute.Resources.name }
                        )
                        AppRoute.Resources -> ResourcesScreen(onBack = { routeName = AppRoute.Diagnostics.name })
                        AppRoute.GlobalSearch -> globalSearchRoute()
                        AppRoute.ReportProblem -> ReportProblemScreen(
                            accountId = selectedAccountId,
                            repository = repository,
                            connectionState = connectionState,
                            onBack = { routeName = AppRoute.Diagnostics.name }
                        )
                        AppRoute.VideoMessageSettings -> VideoMessageSettingsScreen(recordingSettings, repository, selectedAccountId) { routeName = AppRoute.Settings.name }
                        AppRoute.StorageSettings -> StorageSettingsScreen(
                            repository = repository,
                            accountId = selectedAccountId,
                            onBack = { routeName = AppRoute.Settings.name }
                        )
                        AppRoute.AutoDownloadSettings -> AutoDownloadSettingsScreen(
                            accountId = selectedAccountId,
                            onBack = { routeName = AppRoute.Settings.name }
                        )
                        AppRoute.SpeechSettings -> SpeechSettingsScreen(onBack = {
                            routeName = lyricsSetupReturnDestination(
                                openedFromPlayer = speechSettingsOpenedFromLyrics,
                                returnRouteName = speechSettingsReturnRouteName,
                                settingsRouteName = AppRoute.Settings.name,
                                speechSettingsRouteName = AppRoute.SpeechSettings.name,
                            ).routeName
                        })
                        AppRoute.Experiments -> ExperimentsScreen(
                            videoSettings = recordingSettings,
                            onBack = { routeName = AppRoute.Settings.name },
                            onMusicAccount = {
                                musicSignInReturnRouteName = AppRoute.Experiments.name
                                routeName = AppRoute.MusicAccountSignIn.name
                            }
                        )
                        AppRoute.MusicAccountSignIn -> {
                            // Reachable only when the build has a music source with a sign-in screen.
                            val host = ProviderSettingsHosts.yandex()
                            if (host != null) host.SignInScreen(onBack = { routeName = musicSignInReturnRouteName })
                        }
                        AppRoute.NavigationSettings -> NavigationSettingsScreen(
                            visibility = tabVisibility,
                            onVisibilityChange = onTabVisibilityChange,
                            onBack = { routeName = AppRoute.Settings.name }
                        )
                        AppRoute.LastSeenSettings -> LastSeenSettingsScreen(lastSeenStyle, onStyleChange = lastSeenSettings::setStyle, onBack = { routeName = AppRoute.Settings.name })
                        AppRoute.PrivacySettings -> key(selectedAccountId) {
                            PrivacySettingsScreen(
                                loadPrivacy = repository::loadPrivacySettings,
                                savePrivacy = repository::setPrivacySetting,
                                loadContacts = repository::loadContacts,
                                stealthActive = stealthSettings.protectionActive,
                                onStealth = { routeName = AppRoute.StealthSettings.name },
                                onBlockedSenders = { routeName = AppRoute.BlockedSenders.name },
                                onBack = { routeName = AppRoute.Settings.name }
                            )
                        }
                        AppRoute.StealthSettings -> key(selectedAccountId) {
                            val currentProfile by repository.myProfile.collectAsStateWithLifecycle()
                            val activeChats by repository.chats.collectAsStateWithLifecycle()
                            val archivedChats by repository.archivedChats.collectAsStateWithLifecycle()
                            val exceptionChats = remember(activeChats, archivedChats) { activeChats + archivedChats }
                            StealthSettingsScreen(
                                store = (repository as? TdLibTelegramRepository)?.stealthSettings,
                                accountName = currentProfile.info?.title?.takeIf { it.isNotBlank() },
                                exceptionChats = exceptionChats,
                                delayStore = (repository as? TdLibTelegramRepository)?.let { DelayedSendSettingsStore.forAccount(context, it.accountId) },
                                onServerPrivacy = { routeName = AppRoute.PrivacySettings.name },
                                onBack = { routeName = AppRoute.PrivacySettings.name }
                            )
                        }
                        AppRoute.BlockedSenders -> key(selectedAccountId) {
                            BlockedSendersScreen(
                                loadPage = repository::loadBlockedSenders,
                                setBlocked = repository::setSenderBlocked,
                                reportSpam = repository::reportSpamForUser,
                                observeFile = repository::observeFile,
                                downloadFile = repository::downloadFile,
                                onBack = { routeName = AppRoute.PrivacySettings.name }
                            )
                        }
                        AppRoute.Proxy -> if (selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                            ProxyListScreen(
                                repository = legacyRepository,
                                vpnBackend = vpnBackend,
                                onBack = { routeName = proxyReturnRouteName },
                                onAddProxy = { openProxyConnect(ProxyConnectTab.MTPROTO) },
                                onSubscriptionServers = { openProxyConnect(ProxyConnectTab.SUBSCRIPTION) }
                            )
                        else SecondaryProxySettingsScreen(
                            accountId = selectedAccountId,
                            repository = repository,
                            controller = secondaryAccountController,
                            onManage = { accountSwitcherVisible = true },
                            onBack = { routeName = proxyReturnRouteName }
                        )

                        AppRoute.ProxyConnect -> if (selectedAccountId == TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                            ProxyConnectScreen(
                                repository = legacyRepository,
                                vpnBackend = vpnBackend,
                                connectionState = legacyRepository.connectionState.collectAsStateWithLifecycle().value,
                                initialTab = ProxyConnectTab.valueOf(proxyConnectTabName),
                                onBack = { routeName = AppRoute.Proxy.name }
                            )
                        else LaunchedEffect(selectedAccountId) {
                            routeName = AppRoute.Proxy.name
                        }
                    }
                    }
                    }
                    }
                    // The shared elements fly above both route contents during a chat ↔ profile flight;
                    // pure draw-phase layers that intercept no touches (#999).
                    ChatProfileTransitionOverlay(chatProfileTransition)
                    }
                    }
                    }
                    }
                if (route !in playerBarHostRoutes) NowPlayingBar(bottomInset = true)
            }
            }
        }
        PlayerExpansionHost()
        com.beykus.beygram.ui.screens.chat.InAppVideoPipHost(selectedAccountId)
    }
    }
    AccountSwitcherSheet(
        visible = accountSwitcherVisible && !locked,
        stealthStore = stealthStoreForRepository(repository).takeIf { authState == AuthState.Ready },
        onOpenStealth = { routeName = AppRoute.StealthSettings.name },
        currentAccountId = selectedAccountId,
        legacyReady = legacyAuthState == AuthState.Ready,
        snapshot = accountChoice,
        metadata = accountMetadata,
        controller = secondaryAccountController,
        initialAddMode = accountSwitcherAddMode,
        onAddModeConsumed = { accountSwitcherAddMode = false },
        initialRouteAccountId = accountSwitcherRouteAccountId,
        onInitialRouteConsumed = { accountSwitcherRouteAccountId = null },
        onSwitch = { target -> applyAccountSelection(target) },
        onAccountReady = { accountId ->
            if (incomingShare != null && shareAccountTarget == null) {
                shareAccountTarget = accountId
            }
        },
        onAccountDeleted = { deletedAccountId ->
            if (selectedAccountId == deletedAccountId) {
                accountSwitchScope.launch {
                    applyAccountSelection(TdAccountStorageLayout.LEGACY_ACCOUNT_ID)
                        .onFailure { failure ->
                            noticeError = UiText.Raw(
                                context.getString(
                                    accountSwitcherErrorResource(
                                        accountSwitcherErrorReason(failure)
                                    )
                                )
                            )
                        }
                }
            }
        },
        onDismiss = {
            accountSwitcherVisible = false
            accountSwitcherAddMode = false
            accountSwitcherRouteAccountId = null
        }
    )
    deepLinkInvite?.takeIf { !locked && it.accountId == selectedAccountId }?.let { prompt ->
        BeyGramDialog(
            onDismissRequest = {
                if (!deepLinkBusy) {
                    deepLinkInvite = null
                    onDeepLinkHandled(prompt.token)
                }
            },
            title = stringResource(R.string.deep_link_invite_title),
            message = listOfNotNull(
                stringResource(
                    R.string.deep_link_invite_message,
                    prompt.preview.title.ifBlank { context.getString(R.string.deep_link_invite_unknown_chat) }
                ),
                if (prompt.preview.memberCount > 0) stringResource(R.string.deep_link_invite_members, prompt.preview.memberCount) else null,
                if (prompt.preview.createsJoinRequest) stringResource(R.string.deep_link_invite_request_note) else null
            ).joinToString("\n"),
            confirmText = stringResource(R.string.deep_link_invite_join),
            confirmEnabled = !deepLinkBusy,
            onConfirm = {
                if (deepLinkBusy) return@BeyGramDialog
                deepLinkBusy = true
                deepLinkScope.launch {
                    try {
                        val result = repository.joinInviteLink(prompt.url)
                        if (selectedAccountId != prompt.accountId) return@launch
                        result
                            .onSuccess { outcome ->
                                when (outcome) {
                                    is InviteJoinOutcome.Joined ->
                                        if (prompt.fromMessage) openLinkedChat(outcome.chatId)
                                        else openDeepLinkChat(outcome.chatId)
                                    InviteJoinOutcome.RequestSent ->
                                        Toast.makeText(
                                            context,
                                            R.string.deep_link_join_request_sent,
                                            Toast.LENGTH_LONG
                                        ).show()
                                }
                            }
                            .onFailure { error ->
                                noticeError = (error as? UserMessageException)?.text
                                    ?: UiText.Res(R.string.err_app_open_chat_failed)
                            }
                        if (deepLinkInvite?.token == prompt.token) deepLinkInvite = null
                        onDeepLinkHandled(prompt.token)
                    } finally {
                        deepLinkBusy = false
                    }
                }
            },
            dismissText = stringResource(R.string.common_cancel),
            dismissEnabled = !deepLinkBusy,
            onDismiss = {
                deepLinkInvite = null
                onDeepLinkHandled(prompt.token)
            }
        )
    }
    deepLinkProxy?.takeIf { !locked && it.accountId == selectedAccountId }?.let { prompt ->
        BeyGramDialog(
            onDismissRequest = {
                if (!deepLinkBusy) {
                    deepLinkProxy = null
                    onDeepLinkHandled(prompt.token)
                }
            },
            title = stringResource(R.string.deep_link_proxy_title),
            message = listOf(
                stringResource(
                    R.string.deep_link_proxy_message,
                    prompt.draft.server,
                    prompt.draft.port
                ),
                stringResource(R.string.deep_link_proxy_note)
            ).joinToString("\n"),
            confirmText = stringResource(R.string.deep_link_proxy_connect),
            confirmEnabled = !deepLinkBusy,
            onConfirm = {
                if (deepLinkBusy) return@BeyGramDialog
                deepLinkBusy = true
                deepLinkScope.launch {
                    try {
                        // Coordinate with subscription/auto-activation state just like the manual proxy screen.
                        val result = vpnBackend.selectNonSubscriptionRoute {
                            repository.addProxy(prompt.draft, enable = true)
                        }
                        if (selectedAccountId != prompt.accountId) return@launch
                        result.onFailure { error ->
                            noticeError = (error as? UserMessageException)?.text
                                ?: UiText.Res(R.string.proxy_connect_add_failed)
                        }
                        if (deepLinkProxy?.token == prompt.token) deepLinkProxy = null
                        onDeepLinkHandled(prompt.token)
                    } finally {
                        deepLinkBusy = false
                    }
                }
            },
            dismissText = stringResource(R.string.common_cancel),
            dismissEnabled = !deepLinkBusy,
            onDismiss = {
                deepLinkProxy = null
                onDeepLinkHandled(prompt.token)
            }
        )
    }
    if (!locked) noticeError?.let { error ->
        BeyGramDialog(
            onDismissRequest = { noticeError = null },
            title = stringResource(R.string.app_notice_title),
            message = error.resolve(),
            confirmText = stringResource(R.string.common_close),
            onConfirm = { noticeError = null }
        )
    }
    if (!locked) ProxyRestoreDialog(vpnBackend = vpnBackend)
    if (!locked) MarkReadConfirmationDialog(markReadConfirmation) { request ->
        markAllReadScope.launch {
            when (request) {
                is MarkReadRequest.Chat -> repository.markChatRead(request.chat.id, consent = true)
                is MarkReadRequest.All -> request.chats.forEach { repository.markChatRead(it.id, consent = true) }
            }
        }
    }
}

private data class DeepLinkInvitePrompt(
    val token: Long,
    val accountId: String,
    val url: String,
    val preview: ChatInvitePreview,
    /** An invite opened from a message returns to the conversation it was copied from. */
    val fromMessage: Boolean = false
)

private data class DeepLinkProxyPrompt(
    val token: Long,
    val accountId: String,
    val draft: TelegramProxyDraft
) {
    override fun toString(): String =
        "DeepLinkProxyPrompt(token=$token, account=$accountId, server=${draft.server}:${draft.port})"
}

/** Only the header fields are persisted; the list reload restores the rest of the topic. */
private val ForumTopicHeaderSaver = listSaver<ForumTopic?, Any?>(
    save = { topic ->
        if (topic == null) emptyList() else listOf(
            topic.id,
            topic.title,
            topic.isGeneral,
            topic.isNameImplicit,
            topic.isClosed,
            topic.canWrite,
            topic.unreadCount,
            topic.icon?.colorArgb ?: 0,
            topic.icon?.customEmojiId ?: 0L
        )
    },
    restore = { values ->
        if (values.isEmpty()) null else ForumTopic(
            id = values[0] as Long,
            title = values[1] as String,
            isGeneral = values[2] as Boolean,
            isNameImplicit = values[3] as Boolean,
            isClosed = values[4] as Boolean,
            canWrite = values[5] as Boolean,
            unreadCount = values[6] as Int,
            icon = ForumTopicIcon(
                colorArgb = values[7] as Int,
                customEmojiId = values[8] as Long
            )
        )
    }
)

/**
 * Fresh topics first, then topics already on screen that an incomplete reload has not returned yet. A complete page is
 * the server's final answer: dropping stale rows there is what makes a deleted topic disappear immediately.
 */
private fun mergeForumTopics(
    shown: com.beykus.beygram.domain.model.ForumTopicsPage?,
    fresh: com.beykus.beygram.domain.model.ForumTopicsPage
): com.beykus.beygram.domain.model.ForumTopicsPage {
    if (fresh.isComplete || shown == null || shown.topics.isEmpty()) return fresh
    val freshIds = fresh.topics.mapTo(HashSet()) { it.id }
    return fresh.copy(topics = fresh.topics + shown.topics.filter { it.id !in freshIds })
}

@Immutable
internal data class RouteTransitionFrame(
    val route: AppRoute,
    val twoPane: Boolean,
    /** Whether the optional Music tab is currently part of the bottom dock. */
    val musicTabVisible: Boolean = true
)

internal fun routeContentKey(route: AppRoute, twoPane: Boolean): AppRoute = when {
    twoPane && route in twoPaneSlotRoutes -> AppRoute.Chats
    route == AppRoute.MessageThread -> AppRoute.Chat
    else -> route
}

/** True for a bottom-dock root. Hidden Music keeps its standalone pushed route instead of the shared host. */
internal fun isTabRoot(route: AppRoute, musicTabVisible: Boolean = true): Boolean =
    route in tabRootRoutes && (route != AppRoute.MyMusic || musicTabVisible)

internal fun routeTransitionMove(
    initial: RouteTransitionFrame,
    target: RouteTransitionFrame,
    routeMove: NavigationMove
): NavigationMove = if (initial.route == target.route) NavigationMove.None else routeMove

/** Single-pane root tabs share one outer route slot; only their inner page is animated. */
internal fun usesSharedPhoneTabs(frame: RouteTransitionFrame): Boolean =
    !frame.twoPane && isTabRoot(frame.route, frame.musicTabVisible)

/** Auth routes where the main tab host must never remain mounted. */
/** Only a verified ordinary chat may change its own notification settings from its profile. */
internal fun canChangeChatProfileSound(chat: ChatPreview, info: ProfileInfo?): Boolean {
    if (chat.isSecret || chat.hasProtectedContent || chat.isSavedMessages ||
        info == null || info.isSelf || info.isBlocked || info.status == ProfilePresence.Bot ||
        info.status == ProfilePresence.DeletedAccount
    ) return false
    return when (info.kind) {
        ProfileKind.Person -> info.ownIdentityKnown && !chat.isGroup && !chat.isChannel
        ProfileKind.Group -> chat.isGroup && !chat.isChannel
        ProfileKind.Channel -> chat.isChannel
        else -> false
    }
}

private val phoneAuthRoutes = setOf(
    AppRoute.Start,
    AppRoute.LoginPhone,
    AppRoute.LoginCode,
    AppRoute.LoginPassword
)

/**
 * Keeps the single [MainTabsHost] mounted beneath non-auth single-pane routes once the user has visited a root tab,
 * avoiding costly full subcomposition on Back navigation (#1109).
 *
 * Cold deep links / pushes directly into [AppRoute.Chat] before any root tab was visited keep [phoneTabsVisited] false
 * so the tab host is not eagerly composed underneath the cold-start chat. Auth routes and two-pane layouts never mount
 * this layer.
 */
internal fun shouldKeepPhoneTabsMounted(frame: RouteTransitionFrame, phoneTabsVisited: Boolean): Boolean =
    !frame.twoPane && (isTabRoot(frame.route, frame.musicTabVisible) ||
        (phoneTabsVisited && frame.route !in phoneAuthRoutes))

/** True when the persistent single-pane [MainTabsHost] is covered by an overlay route (Chat, Profile, etc.). */
val LocalMainTabsCovered = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Hosts the persistent single-pane [MainTabsHost] beneath overlay routes and blocks TalkBack semantics,
 * hardware/keyboard focus, modal windows ([LocalMainTabsCovered]), and pointer input at [PointerEventPass.Initial]
 * whenever [covered] is true (including during partial slide or predictive Back transitions).
 */
@Composable
internal fun PersistentPhoneTabsBackdrop(
    covered: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalMainTabsCovered provides covered) {
        Box(modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = !covered }
                    .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
            ) {
                content()
            }
            if (covered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                )
            }
        }
    }
}

private object SharedPhoneTabsSlot

internal fun routeHostContentKey(frame: RouteTransitionFrame): Any =
    if (usesSharedPhoneTabs(frame)) SharedPhoneTabsSlot else routeContentKey(frame.route, frame.twoPane)

internal fun routeHostTransitionMove(
    initial: RouteTransitionFrame,
    target: RouteTransitionFrame,
    move: NavigationMove
): NavigationMove = if (routeHostContentKey(initial) == routeHostContentKey(target)) NavigationMove.None
    else routeTransitionMove(initial, target, move)

/** The routes that share the chat slot with the open chat; ChatInfo pairs with exactly these. */
private val chatProfilePairChatSlotRoutes = setOf(AppRoute.Chat, AppRoute.MessageThread)

/** The route pair that replaces the slide with the chat ↔ profile shared-element transition (#999). */
internal fun chatProfilePairRoutes(initial: AppRoute, target: AppRoute): Boolean {
    return (target == AppRoute.ChatInfo && initial in chatProfilePairChatSlotRoutes) ||
        (initial == AppRoute.ChatInfo && target in chatProfilePairChatSlotRoutes)
}

/**
 * Whether a route change runs the chat ↔ profile cross-fade instead of the slide. The fade stands in for a shared-element
 * flight, so it needs one engaged for this navigation; without it the route keeps its slide.
 */
internal fun chatProfilePairFades(initial: AppRoute, target: AppRoute, motionEnabled: Boolean, flightEngaged: Boolean): Boolean =
    motionEnabled && flightEngaged && chatProfilePairRoutes(initial, target)

/** Loads up to 2 pages of received gifts so pinned collectible gifts on page 2 are not missed (#1135). */
private suspend fun loadProfileShowcaseGifts(
    repository: TelegramRepository,
    profileId: Long
): List<com.beykus.beygram.domain.model.ReceivedGiftItem> {
    val page1 = repository.receivedGiftsForUser(profileId, "").getOrNull() ?: return emptyList()
    val pinnedCount = page1.gifts.count { it.isPinned && !it.wasRefunded && it.collectible != null }
    if (pinnedCount >= 6 || page1.nextOffset.isBlank()) return page1.gifts
    val page2 = repository.receivedGiftsForUser(profileId, page1.nextOffset).getOrNull() ?: return page1.gifts
    return com.beykus.beygram.domain.model.mergeReceivedGifts(page1.gifts, page2.gifts)
}
