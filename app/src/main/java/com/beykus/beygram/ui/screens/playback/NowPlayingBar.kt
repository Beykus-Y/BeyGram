package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.ui.design.panelFill
import com.beykus.beygram.ui.design.PanelFloor
import com.beykus.beygram.ui.design.signatureChrome
import com.beykus.beygram.ui.design.HairlineEdge
import com.beykus.beygram.ui.design.GlassPanel
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.togetherWith
import com.beykus.beygram.ui.design.styledShape
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.composed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.rememberBeyGramSheetState
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.media.bgwave.BgWaveHub
import com.beykus.beygram.media.bgwave.BgWavePhase
import com.beykus.beygram.media.bgwave.BgWaveRole
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PLAYBACK_SPEED_OPTIONS
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.playback.playbackSpeedFor
import com.beykus.beygram.playback.speedLabel
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.components.navigationBarColor
import com.beykus.beygram.ui.components.navigationSpecFor
import com.beykus.beygram.ui.design.TopBarVariant
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.fadeEnter
import com.beykus.beygram.ui.motion.fadeExit
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.chat.duration
import com.beykus.beygram.ui.theme.LocalBeyGramTokens
import kotlinx.coroutines.flow.collect
import kotlin.math.abs
import kotlin.math.roundToInt

/** Цвета управления плеером: на светлом листе приложения и на тёмном фоне просмотрщика. */
internal class NowPlayingColors(
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color
)

internal val ViewerNowPlayingColors = NowPlayingColors(
    primary = Color.White,
    secondary = Color(0xFFA39C95),
    accent = Color(0xFFCFC4FF),
    accentSoft = Color(0x33FFFFFF),
    onAccent = Color(0xFF1E1B2E)
)

/**
 * Opens the equalizer from the full player. The app root provides this once the Equalizer route exists; the
 * optional [NowPlayingBar] parameter stays available as an explicit override for previews/tests.
 */
val LocalOpenEqualizer = compositionLocalOf<(() -> Unit)?> { null }

/** Optional music search destination provided by the root navigation host. */
val LocalOpenMusicSearch = compositionLocalOf<(() -> Unit)?> { null }

/** Optional music library destination provided by the root navigation host. */
val LocalOpenMyMusic = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Мини-плеер 2.0: одна компактная полоса над нижним меню или composer. Слева artwork, отдельные Title/Artist,
 * затем Next (только если он реально доступен), Play/Pause и Close/Stop. Тап по основной части открывает полный
 * плеер, а кнопка Play — нет. Позиция читается отдельным листом и не перерисовывает всю полосу.
 *
 * [bottomInset] = true нужен на экранах без собственного нижнего меню или composer: тогда полоса сама держится
 * выше системной навигации и клавиатуры. В чате composer уже применяет IME inset, поэтому полоса не дублирует его.
 */
/**
 * Whether an external bottom [NowPlayingBar] is currently occupying the bottom inset (mini-player, undo bar or
 * live wave listener). Isolated from the 250 ms position stream so hosts can consume the bottom navigation-bar
 * inset without recomposing on playback ticks.
 */
@Composable
internal fun rememberBottomPlayerBarVisible(hideWhenImeVisible: Boolean = true): Boolean {
    val mini = rememberMiniPlayerUi()?.takeUnless { it.isVideoNote }
    val speech by PlaybackEngine.speechState.collectAsStateWithLifecycle()
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val undoAvailable by PlaybackEngine.undoClose.collectAsStateWithLifecycle()
    val wave by BgWaveHub.controller.state.collectAsStateWithLifecycle()
    val waveListening = wave?.role == BgWaveRole.Listener && wave?.phase == BgWavePhase.Live
    return resolveNowPlayingBarSlot(
        hasItem = mini != null || speech.visibleSpeech(),
        undoAvailable = undoAvailable,
        hideWhenImeVisible = hideWhenImeVisible,
        keyboardVisible = keyboardVisible,
        waveListening = waveListening
    ) != NowPlayingBarSlot.Hidden
}

@Composable
fun NowPlayingBar(
    bottomInset: Boolean = false,
    hideWhenImeVisible: Boolean = bottomInset,
    onOpenEqualizer: (() -> Unit)? = null,
    /** True above the floating navigation capsule: the bar takes the capsule's margins, corners and material. */
    floatingDock: Boolean = false,
    /** True at the foot of the slim rail of a short window: a round cover with a progress ring replaces the bar. */
    railCover: Boolean = false,
    /** Compact vertical density used inside an open chat so the bar yields more space to messages. */
    compact: Boolean = false
) {
    val mini = rememberMiniPlayerUi()?.takeUnless { it.isVideoNote }
    // Root and tab bars yield their space to the keyboard; the chat-integrated bar
    // keeps its own composer layout. Playback and the full-player sheet stay alive.
    val speech by PlaybackEngine.speechState.collectAsStateWithLifecycle()
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val undoAvailable by PlaybackEngine.undoClose.collectAsStateWithLifecycle()
    // A listener in a live wave gets this bar when no track is playing; a track in the player always wins the slot.
    val wave by BgWaveHub.controller.state.collectAsStateWithLifecycle()
    val waveListening = wave?.role == BgWaveRole.Listener && wave?.phase == BgWavePhase.Live
    NowPlayingBarHost(
        mini = mini,
        speech = speech,
        keyboardVisible = keyboardVisible,
        undoAvailable = undoAvailable,
        waveListening = waveListening,
        bottomInset = bottomInset,
        hideWhenImeVisible = hideWhenImeVisible,
        onOpenEqualizer = onOpenEqualizer,
        floatingDock = floatingDock,
        railCover = railCover,
        compact = compact
    )
}

@Composable
internal fun NowPlayingBarHost(
    mini: MiniPlayerUi?,
    keyboardVisible: Boolean,
    undoAvailable: Boolean = false,
    waveListening: Boolean = false,
    bottomInset: Boolean = false,
    hideWhenImeVisible: Boolean = bottomInset,
    onOpenEqualizer: (() -> Unit)? = null,
    floatingDock: Boolean = false,
    railCover: Boolean = false,
    compact: Boolean = false,
    speech: PlaybackState = PlaybackState(),
) {
    val openMyMusic = LocalOpenMyMusic.current
    val hiddenForIme = hideWhenImeVisible && keyboardVisible
    var lastMini by remember { mutableStateOf(mini) }
    SideEffect { if (mini != null) lastMini = mini }
    var fullPlayerOpen by rememberSaveable { mutableStateOf(false) }
    val enterSpec = rememberMotionSpec(MotionToken.SheetEnter)
    val exitSpec = rememberMotionSpec(MotionToken.SheetExit)

    LaunchedEffect(Unit) {
        // Music opens in PlayerExpansionHost; only voice and video notes open the sheet from here.
        MusicPlayerLauncher.openRequests.collect {
            val item = PlaybackEngine.state.value.item
            if (item != null && !item.isMusic) fullPlayerOpen = true
        }
    }
    LaunchedEffect(mini == null) {
        if (mini == null) fullPlayerOpen = false
    }
    // Music hands the open to the full player, starting from the bar that was tapped.
    fun openFromBar(bar: MiniPlayerUi, anchorId: Long?) {
        if (bar.isMusic) {
            PlayerExpansion.open(anchorId)
        } else {
            fullPlayerOpen = true
        }
    }

    val showSpeech = speech.visibleSpeech() && (mini?.isMusic != true || speech.intentPlaying)
    if (railCover && !showSpeech) {
        // The slim rail spends no height on a bar: a tap pauses or resumes, a long press opens the full player.
        val shown = mini ?: lastMini
        val railInstant = hiddenForIme || enterSpec.isInstant || exitSpec.isInstant
        AnimatedVisibility(
            visible = mini != null && shouldShowMiniPlayer(true, hideWhenImeVisible, keyboardVisible),
            enter = if (railInstant) EnterTransition.None else enterSpec.fadeEnter(),
            exit = if (railInstant) ExitTransition.None else exitSpec.fadeExit()
        ) {
            if (shown != null) RailMiniPlayerCover(shown, onOpen = { anchorId -> openFromBar(shown, anchorId) })
        }
    } else {
        val slot = resolveNowPlayingBarSlot(
            hasItem = mini != null || speech.visibleSpeech(),
            undoAvailable = undoAvailable,
            hideWhenImeVisible = hideWhenImeVisible,
            keyboardVisible = keyboardVisible,
            waveListening = waveListening
        )
        AnimatedContent(
            targetState = slot,
            transitionSpec = {
                val instant = hiddenForIme || enterSpec.isInstant || exitSpec.isInstant
                when {
                    instant -> (EnterTransition.None togetherWith ExitTransition.None)
                        .using(SizeTransform(clip = true) { _, _ -> snap() })
                    initialState != NowPlayingBarSlot.Hidden && targetState != NowPlayingBarSlot.Hidden ->
                        // Mini-player <-> Undo swaps in place with a synchronized fade and size transform,
                        // never stacking two panels vertically or sliding one out while the other snaps in.
                        (enterSpec.fadeEnter() togetherWith exitSpec.fadeExit())
                            .using(SizeTransform(clip = true) { _, _ -> enterSpec.animationSpec() })
                    targetState == NowPlayingBarSlot.Hidden ->
                        (EnterTransition.None togetherWith
                            (exitSpec.fadeExit() + slideOutVertically(exitSpec.animationSpec()) { (it / 2 * exitSpec.intensity).roundToInt() }))
                            .using(SizeTransform(clip = true) { _, _ -> exitSpec.animationSpec() })
                    else ->
                        ((enterSpec.fadeEnter() + slideInVertically(enterSpec.animationSpec()) { (it / 2 * enterSpec.intensity).roundToInt() })
                            togetherWith ExitTransition.None)
                            .using(SizeTransform(clip = true) { _, _ -> enterSpec.animationSpec() })
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = "nowPlayingBarSlot"
        ) { activeSlot ->
            when (activeSlot) {
                NowPlayingBarSlot.Hidden -> Box(Modifier.fillMaxWidth())
                NowPlayingBarSlot.MiniPlayer -> {
                    val shown = mini ?: lastMini
                    if (showSpeech) {
                        val musicState by PlaybackEngine.state.collectAsStateWithLifecycle()
                        SpeechTransportBar(
                            music = musicState.takeIf { mini?.isMusic == true },
                            speech = speech,
                            bottomInset = bottomInset,
                            floatingDock = floatingDock,
                            compact = compact,
                            onOpenMusic = PlayerExpansion::open,
                            onToggleMusic = PlaybackEngine::togglePlayPauseFromUi,
                            onToggleSpeech = { key -> PlaybackEngine.toggleSpeech(key) },
                            onOpenSpeech = PlaybackEngine::requestShowInChat,
                            onCloseSpeech = PlaybackEngine::stopSpeech,
                            onCloseMusic = PlaybackEngine::close,
                        )
                    } else if (mini == null && waveListening) {
                        WaveListenerBar(bottomInset = bottomInset, floatingDock = floatingDock, compact = compact)
                    } else if (shown != null) {
                        MiniPlayerBar(
                            ui = shown,
                            bottomInset = bottomInset,
                            floatingDock = floatingDock,
                            compact = compact,
                            onOpen = { anchorId -> openFromBar(shown, anchorId) },
                            // A long press is a shortcut to the library for people who never found it in the menus.
                            onLongOpen = if (shown.isMusic) openMyMusic else null
                        )
                    } else {
                        Box(Modifier.fillMaxWidth())
                    }
                }
                NowPlayingBarSlot.UndoClose -> UndoCloseBar(
                    bottomInset = bottomInset,
                    floatingDock = floatingDock,
                    compact = compact
                )
            }
        }
    }

    // Music is shown by PlayerExpansionHost; this sheet is for voice and video notes only.
    if (fullPlayerOpen && mini?.isMusic != true) {
        VoiceNowPlayingSheet(onDismiss = { fullPlayerOpen = false })
    }
}

private fun PlaybackState.visibleSpeech(): Boolean = item?.systemPrivate == false && !ended && !failed

@Composable
internal fun SpeechTransportBar(
    music: PlaybackState?,
    speech: PlaybackState,
    bottomInset: Boolean,
    floatingDock: Boolean,
    compact: Boolean,
    onOpenMusic: (Long) -> Unit,
    onToggleMusic: () -> Unit,
    onToggleSpeech: (String) -> Unit,
    onOpenSpeech: (com.beykus.beygram.playback.PlaybackOrigin) -> Unit,
    onCloseSpeech: (String) -> Unit,
    onCloseMusic: (() -> Unit)? = null,
) {
    val item = speech.item ?: return
    val palette = beyGramPalette()
    val videoNote = item.kind == MediaKind.VideoNote
    val speechTitle = stringResource(
        if (videoNote) R.string.miniplayer_section_video_note else R.string.miniplayer_section_voice
    )
    val speechToggleLabel = stringResource(when {
        videoNote && speech.intentPlaying -> R.string.miniplayer_pause_video_note
        videoNote -> R.string.miniplayer_play_video_note
        speech.intentPlaying -> R.string.miniplayer_pause_voice
        else -> R.string.miniplayer_play_voice
    })
    val content: @Composable () -> Unit = {
        Row(
            modifier = miniPlayerChromeModifier(bottomInset, floatingDock).heightIn(min = if (compact) 48.dp else 54.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (music != null) {
                val anchor = rememberMiniPlayerAnchor()
                LaneTransport(
                    title = music.item?.musicTitle().orEmpty(),
                    subtitle = music.item?.performer.orEmpty(),
                    progress = music.fraction,
                    playing = music.intentPlaying,
                    toggleLabel = stringResource(
                        if (music.intentPlaying) R.string.miniplayer_pause_music else R.string.miniplayer_play_music
                    ),
                    onToggle = onToggleMusic,
                    onOpen = { onOpenMusic(anchor.id) },
                    modifier = Modifier.weight(1f).onGloballyPositioned {
                        anchor.container = it
                        anchor.seq = PlayerExpansion.nextSeq()
                    },
                    artwork = music.item?.takeUnless { it.systemPrivate },
                    gestures = Modifier.miniPlayerGestures(
                        anchorId = anchor.id,
                        onPrevious = { PlaybackEngine.previous() },
                        onNext = { PlaybackEngine.next() },
                    ),
                    onClose = onCloseMusic,
                    closeLabel = stringResource(R.string.miniplayer_stop_music),
                )
                Spacer(Modifier.width(1.dp).height(30.dp).background(palette.divider))
            }
            val origin = item.origin?.takeUnless { item.systemPrivate }
            LaneTransport(
                title = speechTitle,
                subtitle = duration((speech.positionMs / 1000).toInt()) + " / " +
                    duration(totalSeconds(speech)),
                progress = speech.fraction,
                playing = speech.intentPlaying,
                toggleLabel = speechToggleLabel,
                onToggle = { onToggleSpeech(item.key) },
                onClose = { onCloseSpeech(item.key) },
                closeLabel = stringResource(
                    if (videoNote) R.string.miniplayer_stop_video_note else R.string.miniplayer_stop_voice
                ),
                onOpen = origin?.let { { onOpenSpeech(it) } },
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (floatingDock) MiniDockCard(content) else content()
}

@Composable
private fun LaneTransport(
    title: String,
    subtitle: String,
    progress: Float,
    playing: Boolean,
    toggleLabel: String,
    onToggle: () -> Unit,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    artwork: PlaybackItem? = null,
    gestures: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    closeLabel: String = "",
) {
    val palette = beyGramPalette()
    BoxWithConstraints(modifier) {
        val showArtwork = maxWidth >= 180.dp && LocalDensity.current.fontScale <= 1.3f
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (artwork != null && showArtwork) {
                    TrackArtwork(
                        artworkPath = artwork.artworkPath,
                        audioPath = artwork.path,
                        modifier = Modifier.padding(start = 6.dp).size(28.dp),
                        background = palette.accentSoft,
                        tint = palette.accentInk,
                        symbolSize = 16.dp,
                        // The bar shows one track: the next cover replaces the previous one in a single crossfade.
                        holdPrevious = true,
                        trackKey = artwork.key,
                        visualScope = artwork.origin?.accountId ?: "local"
                    )
                }
                Column(
                    Modifier.weight(1f)
                        .then(gestures)
                        .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
                        .padding(start = 10.dp),
                ) {
                    Text(title, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, fontSize = 11.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = onToggle, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = toggleLabel,
                        tint = palette.textPrimary,
                    )
                }
                if (onClose != null) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, closeLabel, tint = palette.textSecondary)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(palette.divider)) {
                Box(Modifier.fillMaxWidth(progress).height(2.dp).background(palette.textPrimary))
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(ui: MiniPlayerUi, bottomInset: Boolean, floatingDock: Boolean, compact: Boolean, onOpen: (Long?) -> Unit, onLongOpen: (() -> Unit)? = null) {
    val anchor = rememberMiniPlayerAnchor()
    // Music takes its tint from the cover, or from the theme accent without one. Voice and circles keep the theme.
    val cover = rememberCoverTokens(
        artworkPath = ui.artworkPath,
        audioPath = ui.audioPath,
        enabled = ui.isMusic,
        maxAmount = MINI_COVER_TINT,
        visualScope = ui.origin?.accountId ?: "local"
    )
    // Signature keeps the chrome on the canvas: the cover tint reaches only the artwork and the progress line, so the
    // player never becomes the loudest element on the screen. Other styles tint the whole bar, as before.
    val inkOnly = LocalDesignSystem.current.components.topBar == TopBarVariant.Signature
    val chromeTokens = if (inkOnly) LocalBeyGramTokens.current else cover.tokens
    val artworkTokens = if (inkOnly) cover.tokens else null
    CompositionLocalProvider(LocalBeyGramTokens provides chromeTokens) {
        if (floatingDock) {
            // The fade wraps the whole card, glass and shadow included.
            Box(Modifier.graphicsLayer { alpha = PlayerExpansion.miniChromeAlpha(anchor.id) }) {
                MiniDockCard(bottomInset = bottomInset) {
                    MiniPlayerBarContent(ui, bottomInset = false, floatingDock = true, compact = compact, anchor = anchor, onOpen = { onOpen(anchor.id) }, onLongOpen = onLongOpen, artworkTokens = artworkTokens)
                }
            }
        } else {
            MiniPlayerBarContent(ui, bottomInset, floatingDock = false, compact = compact, anchor = anchor, onOpen = { onOpen(anchor.id) }, onLongOpen = onLongOpen, artworkTokens = artworkTokens)
        }
    }
}

/** Runs [content] under the cover tint when [tokens] is set, and under the surrounding tokens otherwise. */
@Composable
private fun WithCoverTint(tokens: com.beykus.beygram.ui.theme.BeyGramTokens?, content: @Composable () -> Unit) {
    if (tokens == null) content() else CompositionLocalProvider(LocalBeyGramTokens provides tokens) { content() }
}

/**
 * The mini-player over a floating navigation capsule. It takes the capsule's side margins, corner radius, shadow and
 * material, so the two read as one dock. A pinned bar keeps its full-width strip instead.
 */
@Composable
private fun MiniDockCard(content: @Composable () -> Unit) = MiniDockCard(bottomInset = false, content = content)

@Composable
private fun MiniDockCard(bottomInset: Boolean, content: @Composable () -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val spec = remember(design) { navigationSpecFor(design) }
    val glass = design.surfaces.glass
    val shape = RoundedCornerShape(spec.dockRadius)
    val tint = navigationBarColor(design, palette.surface, palette.screen)
    val outer = Modifier
        .fillMaxWidth()
        .then(if (bottomInset) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier)
        .padding(horizontal = spec.horizontalMargin)
    if (glass != null) {
        GlassPanel(
            design = design,
            tint = tint,
            rim = palette.textSecondary,
            // Gaps in the sampled content show the screen colour, never the sharp content under the card.
            backdropBase = palette.screen,
            shape = shape,
            modifier = outer.shadow(glass.shadowElevation, shape)
        ) {
            Box(Modifier.fillMaxWidth().background(palette.accent.copy(alpha = 0.06f))) {
                content()
            }
        }
    } else {
        Box(
            outer.shadow(spec.elevation, shape).clip(shape).background(tint)
                .then(if (spec.hairline) Modifier.border(1.dp, palette.divider, shape) else Modifier)
        ) {
            content()
        }
    }
}

@Composable
private fun miniPlayerChromeModifier(bottomInset: Boolean, floatingDock: Boolean): Modifier {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    return Modifier
        .fillMaxWidth()
        .then(
            if (floatingDock || com.beykus.beygram.ui.screens.chat.LocalChatChromeOnGlass.current) Modifier else when (design.components.topBar) {
                TopBarVariant.Elevated -> Modifier.shadow(design.surfaces.barElevation).background(palette.surface)
                TopBarVariant.Glass -> Modifier.background(design.surfaces.panelFill(palette.surface, PanelFloor.Player))
                TopBarVariant.Signature -> Modifier.signatureChrome(palette.screen, palette.divider, HairlineEdge.Top)
                TopBarVariant.Flat -> Modifier.background(palette.surface)
            }
        )
        .then(
            if (bottomInset) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            else Modifier
        )
}

@Composable
private fun MiniPlayerBarContent(
    ui: MiniPlayerUi,
    bottomInset: Boolean,
    floatingDock: Boolean,
    compact: Boolean,
    anchor: MiniPlayerAnchor,
    onOpen: () -> Unit,
    onLongOpen: (() -> Unit)? = null,
    artworkTokens: com.beykus.beygram.ui.theme.BeyGramTokens? = null
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val openLabel = stringResource(R.string.player_mini_open)
    val textSpec = rememberMotionSpec(MotionToken.BannerChange)
    val playSpec = rememberMotionSpec(MotionToken.MicroFeedback)
    val subtitle = miniSubtitle(ui)
    val density = LocalDensity.current
    val localTextStyle = LocalTextStyle.current
    val chromeColor = miniPlayerChromeColor(floatingDock)
    val containerRadiusPx = if (floatingDock) with(density) { navigationSpecFor(design).dockRadius.toPx() } else 0f
    SideEffect {
        anchor.containerColor = chromeColor
        anchor.containerRadiusPx = containerRadiusPx
    }
    // Above a rounded dock the top edge is clipped by the corners, so the track is inset by the radius to stay visible.
    val progressInset = if (floatingDock) navigationSpecFor(design).dockRadius else 0.dp
    val rowMinHeight = if (compact) 48.dp else 56.dp
    val artworkSize = if (compact) 32.dp else 42.dp
    val artworkRadius = if (compact) 8.dp else 10.dp
    val artworkSymbol = if (compact) 16.dp else 20.dp
    val titleSize = if (compact) 13.sp else 14.sp
    val subtitleSize = if (compact) 11.sp else 12.sp
    val iconModifier = if (compact) Modifier.size(20.dp) else Modifier.size(22.dp)
    val buttonModifier = Modifier.size(width = 44.dp, height = 48.dp)
    // The pinned bar fades as one layer here; the floating card fades in its wrapper instead, so the alpha is applied once.
    val containerModifier = miniPlayerChromeModifier(bottomInset = bottomInset, floatingDock = floatingDock)
        .onGloballyPositioned {
            anchor.container = it
            anchor.seq = PlayerExpansion.nextSeq()
        }
        .then(if (floatingDock) Modifier else Modifier.graphicsLayer { alpha = PlayerExpansion.miniChromeAlpha(anchor.id) })
    Column(containerModifier) {
        // On a pinned bar the track is the top edge. In a floating capsule it runs along the bottom instead, so it does
        // not compete with the glass rim on the top edge and is not cut by the rounded corners.
        if (!floatingDock) WithCoverTint(artworkTokens) { MiniPlayerProgress(anchor = anchor) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = rowMinHeight).padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = if (compact) 44.dp else 48.dp)
                    .clip(styledShape(if (compact) 10.dp else 12.dp))
                    .miniPlayerGestures(
                        anchorId = anchor.id,
                        onPrevious = { PlaybackEngine.previous() },
                        onNext = { PlaybackEngine.next() }
                    )
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = openLabel,
                        onLongClickLabel = onLongOpen?.let { stringResource(R.string.player_mini_open_library) },
                        onLongClick = onLongOpen,
                        onClick = onOpen
                    )
                    .padding(start = 2.dp, end = if (compact) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WithCoverTint(artworkTokens) {
                    val artPalette = beyGramPalette()
                    val artworkRadiusPx = with(density) { artworkRadius.toPx() }
                    SideEffect {
                        anchor.artworkBackground = artPalette.accentSoft
                        anchor.artworkTint = artPalette.accentInk
                        anchor.artworkBorder = artPalette.divider.copy(alpha = 0.55f)
                        anchor.artworkRadiusPx = artworkRadiusPx
                    }
                    TrackArtwork(
                        artworkPath = ui.artworkPath,
                        audioPath = ui.audioPath,
                        modifier = Modifier
                            .size(artworkSize)
                            .onGloballyPositioned { anchor.artwork = it }
                            .miniShared(anchor.id, FlightRole.Artwork),
                        background = artPalette.accentSoft,
                        tint = artPalette.accentInk,
                        symbolSize = artworkSymbol,
                        cornerRadius = artworkRadius,
                        border = artPalette.divider.copy(alpha = 0.55f),
                        holdPrevious = true,
                        trackKey = ui.key,
                        visualScope = ui.origin?.accountId ?: "local"
                    )
                }
                Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
                Column(Modifier.weight(1f)) {
                    val target = MiniPlayerText(ui.title, subtitle)
                    Crossfade(
                        targetState = target,
                        animationSpec = textSpec.animationSpec(),
                        label = "miniPlayerText"
                    ) { text ->
                        // Only the target text registers for the flight, never the outgoing copy of the crossfade.
                        val isTarget = text == target
                        Column {
                            if (isTarget) SideEffect {
                                anchor.titleText = text.title
                                anchor.titleStyle = localTextStyle.merge(
                                    TextStyle(color = palette.textPrimary, fontSize = titleSize, fontWeight = FontWeight.SemiBold)
                                )
                                anchor.subtitleText = text.subtitle
                                anchor.subtitleStyle = localTextStyle.merge(
                                    TextStyle(color = if (ui.failed) palette.danger else palette.textSecondary, fontSize = subtitleSize)
                                )
                            }
                            Text(
                                text.title,
                                color = palette.textPrimary,
                                fontSize = titleSize,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .onGloballyPositioned { if (isTarget) anchor.title = it }
                                    .miniShared(anchor.id, FlightRole.Title)
                            )
                            Row(
                                Modifier
                                    .onGloballyPositioned { if (isTarget) anchor.subtitle = it }
                                    .miniShared(anchor.id, FlightRole.Artist),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text.subtitle,
                                    color = if (ui.failed) palette.danger else palette.textSecondary,
                                    fontSize = subtitleSize,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (ui.failed) {
                                    Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = palette.danger,
                                        modifier = Modifier.padding(start = 4.dp).size(13.dp)
                                    )
                                } else if (ui.intentPlaying && ui.buffering) {
                                    CircularProgressIndicator(
                                        Modifier.padding(start = 6.dp).size(12.dp),
                                        strokeWidth = 1.5.dp,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (ui.canNext) {
                IconButton(onClick = { PlaybackEngine.next() }, modifier = buttonModifier) {
                    Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next), tint = palette.textSecondary, modifier = iconModifier)
                }
            }
            val playIcon = when {
                ui.failed || ui.ended -> Icons.Rounded.Replay
                ui.playing || ui.intentPlaying -> Icons.Rounded.Pause
                else -> Icons.Rounded.PlayArrow
            }
            val playLabel = when {
                ui.failed -> stringResource(R.string.player_retry)
                ui.ended -> stringResource(R.string.player_replay)
                ui.playing || ui.intentPlaying -> stringResource(R.string.common_pause)
                else -> stringResource(R.string.common_play)
            }
            val playIconPx = with(density) { (if (compact) 20.dp else 24.dp).toPx() }
            SideEffect {
                anchor.playTint = palette.accentInk
                anchor.playIconPx = playIconPx
            }
            IconButton(
                onClick = { PlaybackEngine.togglePlayPauseFromUi() },
                modifier = buttonModifier.semantics { contentDescription = playLabel }
            ) {
                Box(
                    Modifier
                        .onGloballyPositioned { anchor.play = it }
                        .miniShared(anchor.id, FlightRole.Play),
                    contentAlignment = Alignment.Center
                ) {
                    Crossfade(
                        targetState = playIcon,
                        animationSpec = playSpec.animationSpec(),
                        label = "miniPlayPause"
                    ) { icon ->
                        Icon(icon, null, tint = palette.accentInk, modifier = iconModifier)
                    }
                    if (ui.intentPlaying && ui.buffering) {
                        CircularProgressIndicator(
                            Modifier.size(if (compact) 22.dp else 26.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent.copy(alpha = 0.55f)
                        )
                    }
                }
            }
            // Close is always there, also while music plays; a slip is cheap because «Вернуть» brings the queue back.
            IconButton(onClick = { PlaybackEngine.close() }, modifier = buttonModifier) {
                Icon(Icons.Rounded.Close, stringResource(R.string.player_stop), tint = palette.textSecondary, modifier = iconModifier)
            }
        }
        if (floatingDock) WithCoverTint(artworkTokens) {
            MiniPlayerProgress(
                Modifier.padding(horizontal = progressInset).padding(bottom = 2.dp).clip(CircleShape),
                anchor = anchor
            )
        }
    }
}

/** Round 40 dp cover with a progress ring for the slim navigation rail: tap = play/pause, long press = full player. */
@Composable
private fun RailMiniPlayerCover(ui: MiniPlayerUi, onOpen: (Long?) -> Unit) {
    val cover = rememberCoverTokens(
        artworkPath = ui.artworkPath,
        audioPath = ui.audioPath,
        enabled = ui.isMusic,
        maxAmount = MINI_COVER_TINT,
        visualScope = ui.origin?.accountId ?: "local"
    )
    val playing = ui.playing || ui.intentPlaying
    val label = stringResource(if (playing) R.string.common_pause else R.string.common_play)
    val openLabel = stringResource(R.string.player_mini_open)
    val position = rememberPlaybackPositionUi()
    val anchor = rememberMiniPlayerAnchor()
    val density = LocalDensity.current
    CompositionLocalProvider(LocalBeyGramTokens provides cover.tokens) {
        val palette = beyGramPalette()
        SideEffect {
            anchor.containerColor = Color.Transparent
            anchor.containerRadiusPx = with(density) { 24.dp.toPx() }
            anchor.artworkBackground = palette.accentSoft
            anchor.artworkTint = palette.accentInk
            anchor.artworkBorder = palette.divider.copy(alpha = 0.55f)
            anchor.artworkRadiusPx = with(density) { 18.dp.toPx() }
        }
        Box(
            Modifier
                .size(48.dp)
                .onGloballyPositioned {
                    anchor.container = it
                    anchor.seq = PlayerExpansion.nextSeq()
                }
                .graphicsLayer { alpha = PlayerExpansion.miniChromeAlpha(anchor.id) }
                .clip(CircleShape)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onLongClickLabel = openLabel,
                    onLongClick = { onOpen(anchor.id) },
                    onClick = { PlaybackEngine.togglePlayPauseFromUi() }
                ),
            contentAlignment = Alignment.Center
        ) {
            TrackArtwork(
                artworkPath = ui.artworkPath,
                audioPath = ui.audioPath,
                modifier = Modifier
                    .size(36.dp)
                    .onGloballyPositioned { anchor.artwork = it }
                    .miniShared(anchor.id, FlightRole.Artwork),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 18.dp,
                cornerRadius = 18.dp,
                border = palette.divider.copy(alpha = 0.55f),
                holdPrevious = true,
                trackKey = ui.key,
                visualScope = ui.origin?.accountId ?: "local"
            )
            Canvas(Modifier.size(44.dp)) {
                val stroke = 2.dp.toPx()
                val inset = stroke / 2f
                val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                drawArc(palette.divider, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                if (position.fraction > 0f) {
                    drawArc(
                        palette.accent, -90f, 360f * position.fraction.coerceIn(0f, 1f), false, topLeft, arcSize,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round)
                    )
                }
            }
            if (!playing) {
                Icon(Icons.Rounded.PlayArrow, null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Shown for a few seconds after the mini-player was closed: the queue and the place are still there to bring back. */
@Composable
private fun UndoCloseBar(bottomInset: Boolean, floatingDock: Boolean, compact: Boolean) {
    val palette = beyGramPalette()
    val context = androidx.compose.ui.platform.LocalContext.current
    val minHeight = if (compact) 48.dp else 56.dp
    val row: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .padding(start = 18.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.player_closed),
                color = palette.textPrimary,
                fontSize = if (compact) 13.sp else 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { PlaybackEngine.undoClose(context) }) {
                Text(
                    stringResource(R.string.player_closed_undo),
                    color = palette.accent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
    // The same card and chrome treatment as the mini-player and the dock, so closing does not swap it for a mismatched strip.
    if (floatingDock) {
        Column(
            Modifier.then(
                if (bottomInset) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier
            )
        ) {
            MiniDockCard(row)
        }
    } else {
        Box(miniPlayerChromeModifier(bottomInset = bottomInset, floatingDock = false)) { row() }
    }
}

@Composable
private fun WaveListenerBar(bottomInset: Boolean, floatingDock: Boolean, compact: Boolean) {
    val palette = beyGramPalette()
    val scope = rememberCoroutineScope()
    val minHeight = if (compact) 48.dp else 56.dp
    val summary = stringResource(R.string.bgwave_mini_a11y, stringResource(R.string.bgwave_status_live))
    val row: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .padding(start = 18.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) {
                    contentDescription = summary
                    liveRegion = LiveRegionMode.Polite
                }
            ) {
                Text(
                    stringResource(R.string.bgwave_mini_title),
                    color = palette.textPrimary,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(R.string.bgwave_status_live),
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = { scope.launch { BgWaveHub.stop() } }) {
                Text(
                    stringResource(R.string.bgwave_action_stop),
                    color = palette.accent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
    if (floatingDock) {
        Column(
            Modifier.then(
                if (bottomInset) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier
            )
        ) {
            MiniDockCard(row)
        }
    } else {
        Box(miniPlayerChromeModifier(bottomInset = bottomInset, floatingDock = false)) { row() }
    }
}

@Composable
private fun miniSubtitle(ui: MiniPlayerUi): String {
    if (ui.failed) return stringResource(musicPlaybackFailureLabel(ui.soundCloudFailure))
    if (!ui.isMusic) return duration(ui.durationSeconds)
    if (ui.artist.isNotBlank()) return ui.artist
    if (ui.album.isNotBlank()) return ui.album
    if (ui.durationSeconds > 0) return duration(ui.durationSeconds)
    return stringResource(R.string.media_kind_audio)
}

private data class MiniPlayerText(val title: String, val subtitle: String)

/** Real playback progress, not buffering. Buffered data is a faint underlay so the two are distinguishable. */
@Composable
private fun MiniPlayerProgress(modifier: Modifier = Modifier, anchor: MiniPlayerAnchor? = null) {
    val palette = beyGramPalette()
    val position = rememberPlaybackPositionUi()
    if (anchor != null) {
        SideEffect {
            anchor.progressTrack = palette.divider
            anchor.progressAccent = palette.accent
        }
    }
    val registered = if (anchor == null) {
        Modifier
    } else {
        Modifier
            .onGloballyPositioned { anchor.progress = it }
            .miniShared(anchor.id, FlightRole.Progress)
    }
    Canvas(modifier.fillMaxWidth().height(2.dp).then(registered)) {
        drawLine(palette.divider, start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f), end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f), strokeWidth = size.height, cap = StrokeCap.Butt)
        if (position.bufferedFraction > 0f) {
            drawLine(
                palette.accent.copy(alpha = 0.22f),
                start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                end = androidx.compose.ui.geometry.Offset(size.width * position.bufferedFraction, size.height / 2f),
                strokeWidth = size.height,
                cap = StrokeCap.Butt
            )
        }
        if (position.fraction > 0f) {
            drawLine(
                palette.accent,
                start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                end = androidx.compose.ui.geometry.Offset(size.width * position.fraction, size.height / 2f),
                strokeWidth = size.height,
                cap = StrokeCap.Butt
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceNowPlayingSheet(onDismiss: () -> Unit) {
    val state by PlaybackEngine.state.collectAsStateWithLifecycle()
    val palette = beyGramPalette()
    val item = state.item ?: return
    BeyGramSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBeyGramSheetState(skipPartiallyExpanded = true),
        // The controls scroll on their own, so the sheet must not add a second scroll around them.
        scrollableContent = false
    ) {
        NowPlayingControls(
            state = state,
            item = item,
            colors = NowPlayingColors(palette.textPrimary, palette.textSecondary, palette.accent, palette.accentSoft, palette.onAccent),
            enabled = true,
            onPlayPause = { PlaybackEngine.togglePlayPauseFromUi() },
            modifier = Modifier.nestedScroll(SheetOverscrollGuard)
        )
        Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.Center) {
            item.origin?.let { origin ->
                TextButton(onClick = { onDismiss(); PlaybackEngine.requestShowInChat(origin) }) {
                    Text(stringResource(R.string.media_show_in_chat), color = palette.accent)
                }
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = palette.textSecondary)
            }
        }
    }
}

/**
 * Управление файлом: название, перемотка, пауза и скорость. Используется и в полном плеере, и в просмотрщике.
 * [enabled] = false, когда файл не играет в общем плеере: перемотка и скорость относятся к другому файлу, поэтому выключены.
 */
@Composable
internal fun NowPlayingControls(
    state: PlaybackState,
    item: PlaybackItem,
    colors: NowPlayingColors,
    enabled: Boolean,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TrackArtwork(
            artworkPath = item.artworkPath,
            audioPath = item.path.takeIf { item.kind == MediaKind.Audio },
            modifier = Modifier.size(144.dp),
            background = colors.accentSoft, tint = colors.accent, symbolSize = 56.dp,
            cornerRadius = 16.dp,
            holdPrevious = true,
            trackKey = item.occurrenceId,
            visualScope = item.origin?.accountId ?: "local"
        )
        Spacer(Modifier.height(16.dp))
        Text(item.title, color = colors.primary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (state.failed) Text(stringResource(R.string.media_audio_play_failed), color = colors.secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        // The seek is sent when the finger is lifted: a seek on every movement made each step of a drag reopen the stream.
        var dragFraction by remember { mutableStateOf<Float?>(null) }
        val totalMs = if (state.durationMs > 0L) state.durationMs else item.durationSeconds * 1000L
        Slider(
            value = dragFraction ?: state.fraction,
            onValueChange = { dragFraction = it },
            onValueChangeFinished = {
                dragFraction?.let {
                    if (item.kind == MediaKind.Voice || item.kind == MediaKind.VideoNote) {
                        PlaybackEngine.seekSpeech(item.key, (it * totalMs).toLong())
                    } else {
                        PlaybackEngine.seekTo(it, fallbackDurationMs = item.durationSeconds * 1000L)
                    }
                }
                dragFraction = null
            },
            enabled = enabled && (state.durationMs > 0L || item.durationSeconds > 0),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shownSeconds = dragFraction?.let { (it * totalMs / 1000).toInt() } ?: (state.positionMs / 1000).toInt()
            Text(duration(shownSeconds), color = colors.secondary, fontSize = 12.sp)
            Text(duration(totalSeconds(state)), color = colors.secondary, fontSize = 12.sp)
        }
        Box(
            Modifier.padding(top = 12.dp).size(64.dp).clip(CircleShape).background(colors.accent)
                .clickable(onClick = onPlayPause),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (state.playing || state.intentPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (state.playing || state.intentPlaying) R.string.common_pause else R.string.common_play),
                tint = colors.onAccent,
                modifier = Modifier.size(36.dp)
            )
        }
        Text(stringResource(R.string.player_speed), color = colors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp))
        val selectedSpeed = playbackSpeedFor(item.kind, state.musicSpeed, state.voiceSpeed)
        // BG Mix has no playback speed, so the chips stay off while it plays music instead of changing only the saved value.
        val speedEnabled = enabled && !(state.bgMixActive && item.kind == MediaKind.Audio)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp).alpha(if (speedEnabled) 1f else 0.4f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PLAYBACK_SPEED_OPTIONS.forEach { speed ->
                SpeedChip(
                    speed = speed,
                    selected = selectedSpeed == speed,
                    enabled = speedEnabled,
                    colors = colors,
                    onSelect = {
                        if (item.kind == MediaKind.Audio) PlaybackEngine.setMusicSpeed(speed) else PlaybackEngine.setVoiceSpeed(speed)
                    }
                )
            }
        }
    }
}

/** Полная длина в секундах: из плеера, если он её знает, иначе из сообщения. */
private fun totalSeconds(state: PlaybackState): Int =
    if (state.durationMs > 0) (state.durationMs / 1000).toInt() else state.item?.durationSeconds ?: 0

@Composable
private fun SpeedChip(speed: Float, selected: Boolean, enabled: Boolean, colors: NowPlayingColors, onSelect: () -> Unit) {
    Text(
        stringResource(R.string.player_speed_option, speedLabel(speed)),
        color = if (selected) colors.onAccent else colors.primary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(styledShape(16.dp))
            .background(if (selected) colors.accent else colors.accentSoft)
            .clickable(enabled = enabled, onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

/** Chrome colour of the mini bar, so the flight container starts in the colour the bar actually paints. */
@Composable
private fun miniPlayerChromeColor(floatingDock: Boolean): Color {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    if (floatingDock) return navigationBarColor(design, palette.surface, palette.screen)
    if (com.beykus.beygram.ui.screens.chat.LocalChatChromeOnGlass.current) return Color.Transparent
    return when (design.components.topBar) {
        TopBarVariant.Elevated, TopBarVariant.Flat -> palette.surface
        TopBarVariant.Glass -> design.surfaces.panelFill(palette.surface, PanelFloor.Player)
        TopBarVariant.Signature -> palette.screen
    }
}

/** One anchor per bar. It registers with the controller while the bar is composed. */
@Composable
private fun rememberMiniPlayerAnchor(): MiniPlayerAnchor {
    val anchor = remember { MiniPlayerAnchor(PlayerExpansion.newAnchorId()) }
    DisposableEffect(anchor) {
        PlayerExpansion.register(anchor)
        onDispose { PlayerExpansion.unregister(anchor.id) }
    }
    return anchor
}

/** Hides this bar's copy of a shared element while its flight is drawn above the player. Alpha only, so layout is kept. */
private fun Modifier.miniShared(id: Long, role: FlightRole): Modifier = graphicsLayer {
    alpha = if (PlayerExpansion.miniSharedHidden(id, role)) 0f else 1f
}

/**
 * Taps and swipes on the bar. A sideways swipe changes the track as before; a vertical one moves the full player with
 * the finger. A vertical swipe in the wrong direction is not consumed, so it reaches the screen below.
 */
private fun Modifier.miniPlayerGestures(anchorId: Long, onPrevious: () -> Unit, onNext: () -> Unit): Modifier = composed {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val microSpec = rememberMotionSpec(MotionToken.MicroFeedback)
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    var dragOffsetX by remember(anchorId) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val visualOffsetX by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (microSpec.isInstant) 0f else dragOffsetX,
        animationSpec = microSpec.animationSpec(),
        label = "miniSwipeOffset"
    )
    this
        .graphicsLayer { translationX = visualOffsetX }
        .pointerInput(anchorId) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var vertical: Boolean? = null
            var overSlop = Offset.Zero
            val drag = awaitTouchSlopOrCancellation(down.id) { change, over ->
                val offset = change.position - down.position
                val isVertical = abs(offset.y) > abs(offset.x)
                if (isVertical && !PlayerExpansion.canExpandBy(anchorId, offset.y)) return@awaitTouchSlopOrCancellation
                vertical = isVertical
                overSlop = over
                change.consume()
            } ?: return@awaitEachGesture
            if (vertical != true) {
                var total = overSlop.x
                val maxShift = threshold * 0.45f
                dragOffsetX = (total * 0.4f).coerceIn(-maxShift, maxShift)
                val completed = try {
                    horizontalDrag(drag.id) { change ->
                        total += change.position.x - change.previousPosition.x
                        dragOffsetX = (total * 0.4f).coerceIn(-maxShift, maxShift)
                        change.consume()
                    }
                } finally {
                    dragOffsetX = 0f
                }
                if (completed) {
                    when {
                        total <= -threshold -> {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                            onNext()
                        }
                        total >= threshold -> {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                            onPrevious()
                        }
                    }
                }
            } else {
                if (!PlayerExpansion.beginDrag(PlayerDragOrigin.Mini, anchorId)) return@awaitEachGesture
                val tracker = VelocityTracker()
                tracker.addPosition(drag.uptimeMillis, drag.position)
                PlayerExpansion.dragBy(overSlop.y)
                var ended = false
                try {
                    verticalDrag(drag.id) { change ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        PlayerExpansion.dragBy(change.position.y - change.previousPosition.y)
                        change.consume()
                    }
                    PlayerExpansion.endDrag(tracker.calculateVelocity().y)
                    ended = true
                } finally {
                    // A cancelled drag still settles, so the player never stays half open.
                    if (!ended) PlayerExpansion.endDrag(0f)
                }
            }
        }
    }
}
