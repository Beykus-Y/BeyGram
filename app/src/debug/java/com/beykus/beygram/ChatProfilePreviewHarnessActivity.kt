package com.beykus.beygram

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMembersPage
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessageSearchPage
import com.beykus.beygram.domain.model.ProfileAudio
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfileMember
import com.beykus.beygram.domain.model.ProfileMemberRole
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.domain.model.SharedCounts
import com.beykus.beygram.domain.model.SharedMediaKind
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.accessibility.rememberSystemReducedMotion
import com.beykus.beygram.ui.components.ChatAvatar
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.motion.ChatProfileBackOrchestration
import com.beykus.beygram.ui.motion.ChatProfileFlightVisuals
import com.beykus.beygram.ui.motion.ChatProfilePushOrchestration
import com.beykus.beygram.ui.motion.ChatProfileTransitionOverlay
import com.beykus.beygram.ui.motion.ChatProfileWindowFingerprint
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionPreset
import com.beykus.beygram.ui.motion.MotionSettings
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberChatProfileTransitionController
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.chat.ChatTopBar
import com.beykus.beygram.ui.screens.chat.chatPresenceLine
import com.beykus.beygram.ui.screens.profile.ChatMembersScreen
import com.beykus.beygram.ui.screens.profile.ChatProfileFrame
import com.beykus.beygram.ui.screens.profile.LocalHorizonMusicLegacyComparison
import com.beykus.beygram.ui.screens.profile.ProfileScreen
import com.beykus.beygram.ui.screens.profile.profileAudioPlaybackKey
import com.beykus.beygram.ui.screens.profile.profileCoverAudiblePlayback
import com.beykus.beygram.ui.screens.profile.profileCoverMayObserveAudio
import com.beykus.beygram.ui.text.resolve
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.resolveTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import java.io.File
import java.util.Locale
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Debug-only, offline sample routes using the real headers, transition controller and profile/member screens. */
class ChatProfilePreviewHarnessActivity : ComponentActivity() {
    private var musicFixtureAccount: String? = null
    private var musicFixtureOwnerId: Long? = null
    private var musicFixtureMarker: String? = null

    override fun attachBaseContext(newBase: Context) {
        // This Activity verifies the product's Russian strings without changing device/user settings.
        super.attachBaseContext(newBase.createConfigurationContext(Configuration(newBase.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("ru-RU"))
        }))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = when (intent.getStringExtra("mode")) {
            "Dark" -> ThemeMode.Dark
            "Amoled" -> ThemeMode.Amoled
            else -> ThemeMode.Light
        }
        val fixture = intent.getStringExtra("kind").orEmpty()
        val kind = when (fixture) {
            "group", "hidden", "protected", "unknown", "revoked" -> ProfileKind.Group
            "channel", "protected-channel", "unknown-channel" -> ProfileKind.Channel
            else -> ProfileKind.Person
        }
        val coverProof = intent.getStringExtra("coverProof")
        // No real account, protected source, path, or injectable playback identity in this isolated fixture.
        if (coverProof != null) require(fixture == "user" && coverProof in coverProofModes)
        val musicMode = intent.getStringExtra("musicProof")
        if (musicMode != null) {
            require(coverProof == null && musicMode in musicProofModes && fixture in musicFixtureKinds)
            val syntheticAccount = if (musicMode == "foreign-account") MUSIC_FOREIGN_ACCOUNT else MUSIC_ACCOUNT
            val owner = if (musicMode == "no-track" || musicMode == "foreign-account") null else when (fixture) {
                "user" -> 203L
                "saved", "self" -> 204L
                else -> null
            }
            val marker = "$syntheticAccount|$musicMode|$fixture"
            val current = PlaybackEngine.currentAccountId
            val item = PlaybackEngine.state.value.item
            val fresh = current == null && item == null
            val restored = current == syntheticAccount && savedInstanceState?.getString(MUSIC_SAVED_OWNER) == marker &&
                (item == null || ownsFixtureItem(item, owner))
            check(fresh || restored) { "Start the offline music fixture in a fresh process" }
            musicFixtureAccount = syntheticAccount
            musicFixtureOwnerId = owner
            musicFixtureMarker = marker
            if (fresh) PlaybackEngine.setActiveAccount(syntheticAccount)
            Log.i("BGProfileMusicFixture", "session=${if (restored) "restored" else "fresh"} mode=$musicMode fixture=$fixture")
        }
        val own = fixture == "self" // Settings -> own profile, with no chat to return to.
        val saved = fixture == "saved" // ChatInfo -> self peer, not the Settings route.
        val isUnknown = fixture == "unknown" || fixture == "unknown-user" || fixture == "unknown-channel"
        val canList = kind != ProfileKind.Person && fixture != "hidden" && !isUnknown
        val newHero = intent.getBooleanExtra("horizon", false)
        val isProtected: Boolean? = when {
            fixture == "protected" || fixture == "protected-user" || fixture == "protected-channel" -> true
            isUnknown -> null
            else -> false
        }
        val withAttachments = !own && intent.getBooleanExtra("attachments", false)
        if (withAttachments && isProtected == false) createOfflinePhoto()
        val music = musicMode?.let {
            createOfflineMusic(
                mode = it,
                canUseFiles = kind == ProfileKind.Person && isProtected == false && it != "foreign-account",
            )
        }
        val actionProof = intent.getBooleanExtra("actionsProof", false)
        val longAbout = intent.getBooleanExtra("longAbout", false)
        val secretRouteProof = intent.getBooleanExtra("secretRouteProof", false)
        require(!(longAbout || secretRouteProof) || (
            actionProof && newHero && fixture == "user" && isProtected == false && musicMode == "compact"
        )) { "Extended profile evidence requires the authorized offline sample peer" }
        if (longAbout || secretRouteProof) {
            Log.i("BGProfileActionFixture", "extended offline sample longAbout=$longAbout secretRouteProof=$secretRouteProof")
        }
        val requestedStyle = intent.getStringExtra("style")
        require(!actionProof || music != null) { "Profile style proof uses only local offline fixtures" }
        require(requestedStyle == null || actionProof)
        val style = requestedStyle?.let { name -> DesignStyle.entries.single { it.name == name } } ?: DesignStyle.Default
        val localeTag = intent.getStringExtra("locale")?.takeIf { it in demoLocales } ?: "ru-RU"
        val appearance = AppearanceConfig(mode = mode, designStyle = style)
        if (actionProof) Log.i("BGProfileActionFixture", "style=${style.name} brightness=${mode.name}")
        val bar = if (mode == ThemeMode.Light) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
        setContent {
            val current = LocalConfiguration.current
            val localized = remember(current, localeTag) {
                val activity = this@ChatProfilePreviewHarnessActivity
                val locale = Locale.forLanguageTag(localeTag)
                val config = Configuration(current).apply { setLocale(locale) }
                val regional = activity.createConfigurationContext(config)
                // Locale resources come from the configuration context, but owner lookup still reaches the real Activity.
                object : ContextWrapper(activity) {
                    override fun getResources(): Resources = regional.resources
                    override fun getAssets(): AssetManager = regional.assets
                }.also { wrapped ->
                    check(wrapped.baseContext === activity && wrapped.theme === activity.theme)
                    check(wrapped.resources.configuration.locales[0] == locale)
                    Log.i("BGProfileFixture", "localized Activity context and theme verified: $localeTag")
                }
            }
            val playbackAccount = if (music == null) LocalPlaybackAccountId.current
            else if (music.mode == "foreign-account") MUSIC_FOREIGN_ACCOUNT else MUSIC_ACCOUNT
            val reduced = if (music == null) LocalSystemReducedMotion.current else rememberSystemReducedMotion()
            CompositionLocalProvider(
                LocalContext provides localized, LocalConfiguration provides localized.resources.configuration,
                LocalPlaybackAccountId provides playbackAccount, LocalSystemReducedMotion provides reduced,
                LocalHorizonMusicLegacyComparison provides (music?.mode == "legacy"),
            ) {
                if (music != null) ObserveMusicEngine(music.mode, reduced)
                val design = rememberDesign(appearance)
                if (actionProof) {
                    val fontScale = LocalDensity.current.fontScale
                    LaunchedEffect(design.style, mode, fontScale) {
                        Log.i("BGProfileActionFixture", "resolved=${design.style.name} brightness=${mode.name} fontScale=$fontScale")
                    }
                }
                BeyGramTheme(
                    darkTheme = mode != ThemeMode.Light,
                    tokens = resolveTokens(appearance, systemDark = false),
                    design = design,
                ) {
                    Surface(Modifier.fillMaxSize()) {
                        if (coverProof == null) {
                            Demo(kind, canList, withAttachments, own, saved, newHero, isProtected,
                                revokeInMembers = fixture == "revoked", music = music, actionProof = actionProof,
                                longAbout = longAbout, secretRouteProof = secretRouteProof)
                        } else {
                            CoverPlaybackDemo(coverProof)
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    private fun Demo(
        kind: ProfileKind, initialCanList: Boolean, withAttachments: Boolean, own: Boolean, saved: Boolean, newHero: Boolean,
        isProtected: Boolean?, revokeInMembers: Boolean, music: MusicProof?, actionProof: Boolean,
        longAbout: Boolean, secretRouteProof: Boolean,
    ) {
        var canList by rememberSaveable(kind, initialCanList) { mutableStateOf(initialCanList) }
        val counts = if (withAttachments && isProtected != null) SharedCounts(1, 1, 1, 0, 0) else null
        val peer = remember(kind, canList, withAttachments, own, saved, counts, music, longAbout) {
            when (kind) {
                ProfileKind.Group -> ProfileInfo(201L, "Команда «Маяк»", kind, memberCount = 42, canListMembers = canList,
                    bio = "Обсуждаем дизайн, релизы и идеи для следующей недели.",
                    memberPreview = if (withAttachments && canList) demoMembers else emptyList(),
                    sharedCounts = counts, isVerified = withAttachments)
                ProfileKind.Channel -> ProfileInfo(202L, "Новости Маяка", kind, memberCount = 120, canListMembers = canList,
                    username = "lighthouse_sample", bio = "Обновления, анонсы и короткие заметки о разработке.",
                    inviteLink = "https://example.invalid/lighthouse-invite", sharedCounts = counts)
                else -> if (own || saved) ProfileInfo(204L, if (saved) "Избранное" else "Мой профиль", kind,
                    firstName = "Лена", username = "my_lighthouse_sample", status = ProfilePresence.Online,
                    bio = "Личный профиль для проверки навигации.", ownIdentityKnown = true, isSelf = true, sharedCounts = counts)
                else ProfileInfo(203L, "Лена Волкова", kind, firstName = "Лена", username = "lena_sample",
                    status = ProfilePresence.Online,
                    bio = if (longAbout) LONG_SAMPLE_ABOUT else "Дизайн и короткие записки о путешествиях.",
                    ownIdentityKnown = true,
                    phone = "+1 202 555 0146", commonGroupCount = 5, sharedCounts = counts)
            }.let { info -> if (music == null) info else info.copy(profileAudios = music.tracks) }
        }
        val chat = remember(peer) {
            ChatPreview(peer.id, peer.title, peer.initials, UiText.Raw("Успею до обеда."), "10:28", 0, 0xff7560ce,
                isGroup = kind == ProfileKind.Group, isChannel = kind == ProfileKind.Channel)
        }
        var route by rememberSaveable(peer.id) { mutableStateOf(if (own) "profile" else "chat") }
        var returnedMessageId by rememberSaveable(peer.id) { mutableStateOf(0L) }
        val authorizeMute = actionProof && !own && !saved && isProtected == false
        var liveChatMuted by rememberSaveable(peer.id) { mutableStateOf(false) }
        LaunchedEffect(route) {
            if (revokeInMembers && route == "members" && canList) {
                delay(5000)
                canList = false
                Log.i("BGProfileFixture", "members authorization revoked")
            }
        }
        val controller = rememberChatProfileTransitionController("offline-profile-sample")
        val window = LocalWindowInfo.current.containerSize
        val density = LocalDensity.current.density
        val fingerprint by rememberUpdatedState(ChatProfileWindowFingerprint(window.width, window.height, density))
        val push by rememberUpdatedState(rememberMotionSpec(MotionToken.NavigationPush))
        val pop by rememberUpdatedState(rememberMotionSpec(MotionToken.NavigationPop))
        val context = LocalContext.current
        val visuals = remember(chat, context) {
            ChatProfileFlightVisuals(
                avatar = { size -> ChatAvatar(chat, size, { file }, {}) },
                chatTitle = chat.title,
                chatStatus = chatPresenceLine(chat, peer, LastSeenStyle.Relative, System.currentTimeMillis()).resolve(context),
                avatarSize = 112.dp,
            )
        }
        val source = remember(controller, chat) {
            controller.chatHeaderSource(chat.id, ChatProfilePushOrchestration(
                visuals = { visuals }, fingerprint = { fingerprint }, pushSpec = { push }, popSpec = { pop },
                navigate = { route = "profile" },
            ))
        }
        val target = remember(controller, chat) {
            controller.profileTarget(chat.id, ChatProfileBackOrchestration(
                visuals = { visuals }, fingerprint = { fingerprint }, popSpec = { pop }, navigate = { route = "chat" },
            ))
        }
        val profileRoot = Modifier.fillMaxSize().then(
            if (music == null) Modifier else Modifier.semantics { testTagsAsResourceId = true },
        )
        Box(profileRoot) {
            when (route) {
                "profile" -> ProfileScreen(
                    state = ProfileState(peer), isOwnProfile = own,
                    observeFile = { id ->
                        check(isProtected == false || id !in demoFileIds) { "A restricted fixture attachment was observed" }
                        if (music != null && id in musicFileIds) {
                            check(music.canUseFiles) { "A denied fixture tried to observe profile audio" }
                            music.files.getValue(id)
                        } else observeOfflineFile(id)
                    },
                    downloadFile = { id ->
                        check(isProtected == false) { "A restricted fixture attachment was downloaded" }
                        check(music == null || id !in musicFileIds) { "Generated offline profile audio must never be downloaded" }
                        Log.i("BGProfileFixture", "download file=$id discovered by explicit action")
                    },
                    onBack = { if (own) finish() else route = "chat" }, onRefresh = {}, onEdit = {},
                    setPhoto = { error("Synthetic profile never uploads media") },
                    lastSeenStyle = LastSeenStyle.Relative, accountId = if (music == null) "offline-profile-sample" else MUSIC_ACCOUNT,
                    onMembers = { if (canList) route = "members" },
                    // Supply (but never execute) the foreign-peer callbacks for the self-at-chat negative control.
                    onSetBlocked = { error("Offline fixture never blocks a user") },
                    onReportSpam = { error("Offline fixture never reports a user") },
                    onSendGift = { profileId, _ ->
                        if (!actionProof || own || saved || isProtected != false || kind != ProfileKind.Person) {
                            error("Offline fixture rejected the gift route")
                        }
                        check(profileId == peer.id)
                        Log.i("BGProfileActionFixture", "gift chooser route peer=$profileId; no send or transaction")
                    },
                    // Intent-gated simulation of the real confirmation/dispatch only: never calls any service.
                    startSecretChat = { requestedPeerId ->
                        check(secretRouteProof && actionProof && newHero && !own && !saved)
                        check(isProtected == false && kind == ProfileKind.Person && music?.mode == "compact")
                        check(peer.id == 203L && requestedPeerId == peer.id)
                        Log.i("BGProfileActionFixture", "secret confirmed peer=$requestedPeerId; offline synthetic result")
                        Result.success(SAMPLE_SECRET_ROUTE)
                    },
                    onSecretChatOpened = { routeId ->
                        check(secretRouteProof && peer.id == 203L && routeId == SAMPLE_SECRET_ROUTE)
                        Log.i("BGProfileActionFixture", "secret delivered route=$routeId; no Telegram chat created")
                    },
                    sharedMessages = if (withAttachments) { kind, anchor, newer ->
                        check(isProtected != null) { "Unknown capability attempted a shared message request" }
                        loadOfflineAttachments(peer.id, kind, anchor, newer, restricted = isProtected != false)
                    } else null,
                    autoDownloadFile = {
                        check(isProtected == false) { "A restricted attachment attempted automatic download" }
                    },
                    messageRights = { id ->
                        check(isProtected == false) { "A restricted attachment queried viewer rights" }
                        Log.i("BGProfileFixture", "ordinary viewer rights id=$id")
                        null // The fixture never authorizes forwarding or export.
                    },
                    onContentOpened = { id ->
                        check(isProtected == false) { "A restricted attachment was opened inline" }
                        Log.i("BGProfileFixture", "ordinary inline content opened id=$id")
                    },
                    onOpenMessage = { messageId, topicId ->
                        returnedMessageId = messageId
                        Log.i("BGProfileFixture", "canonical chat=${peer.id} message=$messageId topic=$topicId")
                        route = "chat"
                    },
                    profileTransition = target.takeUnless { own }, showChatReturnAction = !own,
                    protectedContent = isProtected, chatHorizonEnabled = newHero,
                    chatMuted = liveChatMuted.takeIf { authorizeMute },
                    onToggleChatMute = if (authorizeMute) ({
                        liveChatMuted = !liveChatMuted
                        Log.i("BGProfileActionFixture", "mute route peer=${peer.id} muted=$liveChatMuted")
                    }) else null,
                )
                "members" -> ChatMembersScreen(
                    loadPage = { offset, _ ->
                        Log.i("BGProfileFixture", "members offset=$offset allowed=$canList")
                        check(canList)
                        Result.success(if (withAttachments) ChatMembersPage(demoMembers.size, demoMembers.drop(offset), demoMembers.size - offset)
                            else if (offset == 0) ChatMembersPage(3, emptyList(), 2) else ChatMembersPage(3, listOf(laterMember), 1))
                    },
                    observeFile = { file }, downloadFile = {}, onOpenUser = {}, onBack = { route = "profile" },
                    canListMembers = canList,
                )
                else -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    ChatTopBar(chat, peer, LastSeenStyle.Relative, onBack = ::finish, onInfo = source::open,
                        onSearch = {}, observeFile = { file }, downloadFile = {}, profileTransition = source)
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                    ) {
                        listOf("Привет! Смотрела план?", "Да, только что дочитала.", "Успею до обеда.").forEachIndexed { index, text ->
                            Surface(
                                modifier = Modifier.align(if (index == 0) Alignment.End else Alignment.Start),
                                shape = MaterialTheme.shapes.large,
                                color = if (index == 0) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                            ) { Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
                        }
                    }
                    if (returnedMessageId != 0L) Text("Сообщение ${returnedMessageId}",
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                    else Text("Сообщение", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
            ChatProfileTransitionOverlay(controller)
        }
    }

    /**
     * Runs the same cover renderer and exact-key projection as production, with a private local
     * flow of immutable playback snapshots. No engine singleton, media file, audio, or account.
     * The ordinary harness retains the real host navigation; this entry point isolates the cover.
     */
    @Composable
    private fun CoverPlaybackDemo(scenario: String) {
        val syntheticState = remember(scenario) { MutableStateFlow(coverSnapshot(scenario)) }
        val loadedFiles = if (scenario == "no-track") emptyList() else listOf(COVER_FILE)
        val projection = remember(scenario, syntheticState) {
            val eligible = profileCoverMayObserveAudio(true, COVER_ACCOUNT, COVER_ACCOUNT, COVER_OWNER, loadedFiles)
            if (!eligible) null
            else profileCoverAudiblePlayback(syntheticState, COVER_ACCOUNT, COVER_OWNER, loadedFiles)
                .onStart { Log.i("BGProfileCoverFixture", "observe start scenario=$scenario") }
                .onEach { Log.i("BGProfileCoverFixture", "projection audible=$it scenario=$scenario") }
                .onCompletion { Log.i("BGProfileCoverFixture", "observe stop scenario=$scenario") }
        }
        val reduced = rememberSystemReducedMotion()
        val motion = remember(scenario) {
            if (scenario == "motion-off") MotionSettings(preset = MotionPreset.Off) else MotionSettings()
        }
        val peer = remember {
            ChatPreview(COVER_OWNER, "Лена Волкова", "ЛВ", UiText.Raw(""), "", 0, 0xff7560ce)
        }
        LaunchedEffect(scenario, reduced) {
            Log.i("BGProfileCoverFixture", "scenario=$scenario systemReducedMotion=$reduced localOnly=true")
        }
        CompositionLocalProvider(LocalSystemReducedMotion provides reduced, LocalMotionSettings provides motion) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                ChatProfileFrame(
                    avatar = { size -> ChatAvatar(peer, size, { file }, {}) },
                    title = { Text("Лена Волкова", style = MaterialTheme.typography.headlineSmall) },
                    status = { Text("в сети", style = MaterialTheme.typography.bodyMedium) },
                    badges = null,
                    primaryAction = { TextButton(onClick = {}) { Text("Перейти в чат") } },
                    profileAudioPlayback = projection,
                    coverMotionPermitted = { scenario != "covered" },
                )
                // Stable label/geometry makes before/after screenshots comparable. This control does not start audio.
                TextButton(
                    onClick = {
                        if (scenario == "playing") {
                            val previous = syntheticState.value
                            syntheticState.value = previous.copy(playing = !previous.playing, intentPlaying = !previous.playing)
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).height(48.dp),
                ) { Text("Тест: пауза / продолжить") }
            }
        }
    }

    private fun coverSnapshot(scenario: String): PlaybackState {
        val account = if (scenario == "other-account") "offline-other-account" else COVER_ACCOUNT
        val owner = if (scenario == "other-owner") COVER_OWNER + 1L else COVER_OWNER
        val audioId = if (scenario == "other-file") COVER_FILE + 1 else COVER_FILE
        return PlaybackState(
            item = PlaybackItem(
                key = profileAudioPlaybackKey(account, owner, audioId),
                kind = MediaKind.Audio, path = "", title = "Синтетический трек", durationSeconds = 60,
                accountId = account, fileId = audioId,
            ),
            playing = scenario != "paused" && scenario != "buffering",
            intentPlaying = scenario != "paused",
            started = scenario != "buffering",
        )
    }

    private data class MusicProof(
        val mode: String,
        val canUseFiles: Boolean,
        val tracks: List<ProfileAudio>,
        val files: Map<Int, MutableStateFlow<MediaFileState>>,
    )

    @Composable
    private fun ObserveMusicEngine(mode: String, reduced: Boolean) {
        LaunchedEffect(mode, reduced) {
            Log.i("BGProfileMusicFixture", "offline mode=$mode systemReducedMotion=$reduced")
        }
        LaunchedEffect(mode) {
            // Observe production playback only: the real player is started solely by the fixture user's tap.
            PlaybackEngine.state.map { current ->
                val item = current.item
                check(item == null || ownsFixtureItem(item, musicFixtureOwnerId)) {
                    "Unexpected playback owner in the isolated fixture"
                }
                "file=${item?.fileId ?: 0} playing=${current.playing} started=${current.started} " +
                    "progressed=${current.positionMs >= 240L} queue=${current.queue.mapNotNull { it.fileId }} failed=${current.failed}"
            }.distinctUntilChanged().collect { report -> Log.i("BGProfileMusicFixture", report) }
        }
    }

    private fun ownsFixtureItem(item: PlaybackItem, ownerId: Long?): Boolean {
        val fileId = item.fileId ?: return false
        return ownerId != null && item.accountId == MUSIC_ACCOUNT && fileId in musicFileIds &&
            item.key == profileAudioPlaybackKey(MUSIC_ACCOUNT, ownerId, fileId)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (ownsFixturePlaybackLifecycle()) {
            val item = PlaybackEngine.state.value.item
            if (item == null || ownsFixtureItem(item, musicFixtureOwnerId)) {
                outState.putString(MUSIC_SAVED_OWNER, musicFixtureMarker)
            }
        }
        super.onSaveInstanceState(outState)
    }

    private fun ownsFixturePlaybackLifecycle(): Boolean =
        musicFixtureAccount?.let { it == PlaybackEngine.currentAccountId } == true

    override fun onResume() {
        super.onResume()
        if (ownsFixturePlaybackLifecycle()) PlaybackEngine.setForeground(true)
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (ownsFixturePlaybackLifecycle()) PlaybackEngine.setTopResumedActivity(isTopResumedActivity)
    }

    override fun onPause() {
        if (ownsFixturePlaybackLifecycle()) {
            PlaybackEngine.setTopResumedActivity(false)
            PlaybackEngine.setForeground(false)
        }
        super.onPause()
    }

    override fun onDestroy() {
        val item = if (ownsFixturePlaybackLifecycle()) PlaybackEngine.state.value.item else null
        if (!isChangingConfigurations && item != null && ownsFixtureItem(item, musicFixtureOwnerId)) {
            PlaybackEngine.stop()
        }
        super.onDestroy()
    }

    private fun createOfflineMusic(mode: String, canUseFiles: Boolean): MusicProof {
        if (mode == "no-track") return MusicProof(mode, canUseFiles, emptyList(), emptyMap())
        val titles = listOf("Огни маяка над ночным морем — длинная версия", "Последний свет на берегу")
        val artists = listOf("Полярная станция и ансамбль северных ветров", "Полярная станция")
        val rows = musicFileIds.sorted().mapIndexed { index, id ->
            val file = File(cacheDir, "profile-qa-$id.wav")
            // Negative fixtures still carry upstream track labels, so a product permission error is observable.
            if (canUseFiles) writeFixtureTone(file, if (index == 0) 220.0 else 293.66)
            ProfileAudio(id, titles[index], artists[index], file.name, MUSIC_SECONDS, "audio/wav",
                if (canUseFiles) file.length() else 0L) to file
        }
        val states = if (!canUseFiles) emptyMap() else rows.associate { (audio, file) ->
            audio.fileId to MutableStateFlow(MediaFileState(audio.fileId, size = file.length(),
                localPath = file.absolutePath, downloadedBytes = file.length()))
        }
        return MusicProof(mode, canUseFiles, rows.map { it.first }, states)
    }

    private fun writeFixtureTone(file: File, frequency: Double) {
        val sampleRate = 16_000
        val frames = sampleRate * MUSIC_SECONDS
        val bytes = 44 + frames * 2
        // A recreation must never truncate the exact private sample the real player is still reading.
        if (file.isFile && file.length() == bytes.toLong()) return
        val buf = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(s: String) { buf.put(s.toByteArray(Charsets.US_ASCII)) }
        tag("RIFF"); buf.putInt(36 + frames * 2); tag("WAVE"); tag("fmt "); buf.putInt(16)
        buf.putShort(1.toShort()); buf.putShort(1.toShort()); buf.putInt(sampleRate); buf.putInt(sampleRate * 2)
        buf.putShort(2.toShort()); buf.putShort(16.toShort()); tag("data"); buf.putInt(frames * 2)
        repeat(frames) { i ->
            val t = i.toDouble() / sampleRate
            val edge = minOf(t * 8.0, (MUSIC_SECONDS - t) * 8.0, 1.0)
            val tone = (sin(2.0 * PI * frequency * t) + 0.18 * sin(4.0 * PI * frequency * t)) * 1000.0 * edge
            buf.putShort(tone.toInt().toShort())
        }
        check(!buf.hasRemaining())
        file.writeBytes(buf.array())
    }

    private fun observeOfflineFile(id: Int) = if (id == PHOTO_ID) photo else file

    private suspend fun loadOfflineAttachments(
        chatId: Long, kind: SharedMediaKind, anchor: Long, newer: Boolean, restricted: Boolean,
    ): Result<MessageSearchPage> {
        Log.i("BGProfileFixture", "attachment kind=$kind anchor=$anchor newer=$newer")
        val message = when (kind) {
            SharedMediaKind.Media -> ChatMessage(401L, chatId, if (restricted) "" else "Макет маяка", "10:24", false,
                senderName = if (restricted) "" else "Анна", forumTopicId = 51L,
                media = MessageMedia(MediaKind.Photo, PHOTO_ID, thumbnailFileId = PHOTO_ID, width = 600, height = 440))
            SharedMediaKind.Files -> ChatMessage(402L, chatId, "", "10:26", false,
                senderName = if (restricted) "" else "Максим", forumTopicId = 52L,
                media = MessageMedia(MediaKind.Document, 502, fileName = if (restricted) "" else "План Маяка.pdf", mimeType = "application/pdf"))
            SharedMediaKind.Links -> ChatMessage(403L, chatId, if (restricted) "" else "https://example.invalid/lighthouse", "10:28", false,
                senderName = if (restricted) "" else "Маша", forumTopicId = 53L)
            else -> null
        }
        return Result.success(MessageSearchPage(listOfNotNull(message.takeIf { anchor == 0L && !newer }), 0L))
    }

    /** A real local JPEG consumed by the production grid and viewer; not a photograph or a live attachment. */
    private fun createOfflinePhoto() {
        val target = File(cacheDir, "profile-fixture-lighthouse.jpg")
        val bitmap = Bitmap.createBitmap(600, 440, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(color: Int) { paint.color = color }
        canvas.drawColor(Color.rgb(247, 207, 150))
        fill(Color.rgb(255, 239, 190))
        canvas.drawCircle(440f, 146f, 55f, paint)
        fill(Color.rgb(106, 133, 159))
        canvas.drawRect(0f, 256f, 600f, 440f, paint)
        fill(Color.rgb(35, 64, 77))
        canvas.drawPath(Path().apply {
            moveTo(0f, 347f); lineTo(123f, 282f); lineTo(289f, 270f)
            lineTo(350f, 343f); lineTo(600f, 400f); lineTo(600f, 440f); lineTo(0f, 440f); close()
        }, paint)
        fill(Color.rgb(245, 232, 222))
        canvas.drawPath(Path().apply {
            moveTo(168f, 282f); lineTo(188f, 123f); lineTo(236f, 123f); lineTo(251f, 282f); close()
        }, paint)
        fill(Color.rgb(188, 72, 70))
        canvas.drawRect(182f, 172f, 241f, 196f, paint)
        canvas.drawPath(Path().apply { moveTo(177f, 122f); lineTo(212f, 87f); lineTo(248f, 122f); close() }, paint)
        fill(Color.rgb(255, 194, 87))
        canvas.drawRect(196f, 130f, 229f, 153f, paint)
        target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 91, it)) }
        bitmap.recycle()
        photo.value = MediaFileState(PHOTO_ID, size = target.length(), localPath = target.absolutePath, downloadedBytes = target.length())
    }

    private val file = MutableStateFlow(MediaFileState(0))
    private val photo = MutableStateFlow(MediaFileState(PHOTO_ID))
    private val laterMember = ProfileMember(305L, "Маша Смирнова", ProfileMemberRole.Member, false, false, "", null, 0xff7560ce)
    private val demoMembers = listOf(
        laterMember.copy(userId = 301L, name = "Анна Орлова", role = ProfileMemberRole.Owner, online = true),
        laterMember.copy(userId = 302L, name = "Максим Петров", role = ProfileMemberRole.Admin, tag = "Модератор"),
        laterMember,
        laterMember.copy(userId = 306L, name = "Саша", online = false),
    )

    private companion object {
        const val LONG_SAMPLE_ABOUT = "Дизайн и короткие записки о путешествиях. По выходным рисую карты " +
            "горных маршрутов, собираю фотографии маяков и записываю звуки у моря. " +
            "Тихие тропы и маленькие музеи нравятся больше туристических площадей. " +
            "В этом вымышленном профиле все сведения принадлежат только тестовой записи. " +
            "В конце истории снова зажигается маяк."
        const val SAMPLE_SECRET_ROUTE = 9_030L
        const val PHOTO_ID = 501
        const val MUSIC_ACCOUNT = "offline-profile-music"
        const val MUSIC_FOREIGN_ACCOUNT = "offline-profile-music-other"
        const val MUSIC_SECONDS = 32
        const val MUSIC_SAVED_OWNER = "offline-music-fixture.saved-owner"
        val musicFileIds = setOf(701, 702)
        val musicProofModes = setOf("compact", "legacy", "no-track", "foreign-account")
        val musicFixtureKinds = setOf("user", "saved", "self", "group", "channel", "protected-user", "unknown-user")
        const val COVER_ACCOUNT = "offline-profile-sample"
        const val COVER_OWNER = 203L
        const val COVER_FILE = 603
        val coverProofModes = setOf(
            "playing", "paused", "buffering", "other-owner", "other-account", "other-file", "no-track", "covered", "motion-off",
        )
        val demoFileIds = setOf(PHOTO_ID, 502)
        val demoLocales = setOf("ru-RU", "en-US", "de-DE", "es-ES", "fr-FR")
    }
}
