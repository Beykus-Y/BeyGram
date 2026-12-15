package com.beykus.beygram.ui.screens.playback

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.R
import com.beykus.beygram.data.lyrics.AppLyricsRepository
import com.beykus.beygram.data.lyrics.LyricsSettingsStore
import com.beykus.beygram.data.lyrics.LyricsSourceSettings
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.data.music.provider.YANDEX_TRACK_KEY_PREFIX
import com.beykus.beygram.data.yandex.YandexConfig
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsAudioUsePolicy
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.LyricsTimeline
import com.beykus.beygram.domain.lyrics.LyricsUnavailableReasonV2
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.domain.lyrics.lyricsAudioUsePolicy
import com.beykus.beygram.domain.lyrics.SyncedLyrics
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.media.bgbeat.BgBeatAnalysis
import com.beykus.beygram.media.bgbeat.BgBeatManager
import com.beykus.beygram.media.bgbeat.BgBeatUiState
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.localCopyReady
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.rememberBeyGramSheetState
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.fadeEnter
import com.beykus.beygram.ui.motion.fadeExit
import com.beykus.beygram.ui.motion.rememberMotionInstant
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.motion.scrollToItemRespectingMotion
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.domain.lyrics.LyricLine as TimedLyricLine

internal val LocalOpenSpeechSettings = staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalOpenSpeechExperiments = staticCompositionLocalOf<(() -> Unit)?> { null }

internal data class LyricsSheetTrackScope(
    val accountId: String,
    val playbackKey: String,
    val occurrenceId: String,
)

internal data class BoundLyricsStyleSheet(
    val track: LyricsSheetTrackScope,
    val selectedLine: String?,
)

internal data class LyricsAudioDownloadStatus(
    val downloading: Boolean = false,
    /** Null is deliberately indeterminate: the source cannot confirm a complete-file byte count. */
    val progressFraction: Float? = null,
    /** Set only after the current source confirms completion and publishes its readable final file. */
    val completedLocalPath: String? = null,
)

/** The speech path may use a confirmed final file even while the player retains its growing reader. */
internal fun lyricsSpeechTrack(
    item: PlaybackItem,
    identity: TrackIdentity,
    download: LyricsAudioDownloadStatus,
): TrackIdentity {
    val localPath = (if (item.growing != null) download.completedLocalPath else identity.localFilePath)
        ?.takeIf(::localCopyReady)
    return if (localPath == identity.localFilePath) identity else identity.copy(localFilePath = localPath)
}

@Composable
internal fun rememberLyricsAudioDownloadState(item: PlaybackItem): State<LyricsAudioDownloadStatus> {
    val source = item.growing
    fun snapshot(): LyricsAudioDownloadStatus {
        if (source == null) return LyricsAudioDownloadStatus()
        if (runCatching { source.isComplete() }.getOrDefault(false)) {
            val path = runCatching { source.completedPath() }.getOrNull()
                ?.takeUnless { it.endsWith(".temp") }
                ?.takeIf(::localCopyReady)
            return LyricsAudioDownloadStatus(completedLocalPath = path)
        }
        val downloading = runCatching { source.isDownloading() }.getOrDefault(false)
        if (!downloading) return LyricsAudioDownloadStatus()
        val progress = runCatching { source.downloadProgress?.invoke() }.getOrNull()
            ?.takeIf { it.isFinite() && it in 0f..1f }
        return LyricsAudioDownloadStatus(downloading = true, progressFraction = progress)
    }
    // produceState alone restarts its producer but otherwise retains the old value across keys.
    // Replace both state and producer so the next occurrence never observes another track's final path.
    return key(item.accountId, item.key, item.occurrenceId, item.fileId, source) {
        produceState(initialValue = remember { snapshot() }) {
            if (source == null) return@produceState
            while (true) {
                val status = snapshot()
                value = status
                if (status.completedLocalPath != null) break
                delay(500)
            }
        }
    }
}

/** What the lyrics view shows for one track. Failures are mapped to reasons, never to raw provider text. */
internal sealed interface YandexLyricsState {
    object Loading : YandexLyricsState
    data class Ready(val lyrics: ProviderLyrics) : YandexLyricsState
    data class Unavailable(val reason: LyricsUnavailableReason) : YandexLyricsState
}

internal enum class LyricsUnavailableReason { NoText, NotSignedIn, Failed }

internal enum class LyricLinePhase { Past, Active, Upcoming }

internal fun lyricLinePhase(index: Int, activeIndex: Int): LyricLinePhase = when {
    activeIndex < 0 -> LyricLinePhase.Upcoming
    index < activeIndex -> LyricLinePhase.Past
    index == activeIndex -> LyricLinePhase.Active
    else -> LyricLinePhase.Upcoming
}

/**
 * Switch for the lyrics button of Yandex tracks. On when this build has the lyrics signing key (SIGN_KEY secret);
 * without the key the button stays hidden.
 */
internal val YANDEX_LYRICS_ENABLED: Boolean get() = YandexConfig.lyricsSigningAvailable

/**
 * Loads lyrics for [trackId] and resets immediately to [YandexLyricsState.Loading] whenever [trackId] changes,
 * so rapid track switching can never show stale lyrics from the previous track.
 */
@Composable
internal fun rememberLyricsState(
    trackId: String,
    retryNonce: Int = 0,
    fetch: suspend (String) -> YandexLyricsState
): YandexLyricsState {
    var state by remember(trackId) { mutableStateOf<YandexLyricsState>(YandexLyricsState.Loading) }
    LaunchedEffect(trackId, retryNonce) {
        state = YandexLyricsState.Loading
        state = fetch(trackId)
    }
    return state
}

@Composable
internal fun rememberYandexLyrics(trackId: String, retryNonce: Int = 0): YandexLyricsState {
    val context = LocalContext.current
    val provider = remember(context) { MusicProviders.yandex(context) }
    return rememberLyricsState(trackId = trackId, retryNonce = retryNonce) { id ->
        if (provider == null) {
            YandexLyricsState.Unavailable(LyricsUnavailableReason.NotSignedIn)
        } else {
            when (val result = provider.lyrics(id)) {
                is ProviderResult.Success -> {
                    val lyrics = result.value
                    if (lyrics.isSynced || !lyrics.plainText.isNullOrBlank()) {
                        YandexLyricsState.Ready(lyrics)
                    } else {
                        YandexLyricsState.Unavailable(LyricsUnavailableReason.NoText)
                    }
                }
                is ProviderResult.Failure -> YandexLyricsState.Unavailable(result.failure.toLyricsReason())
            }
        }
    }
}

private fun MusicProviderFailure.toLyricsReason(): LyricsUnavailableReason = when (this) {
    MusicProviderFailure.NotSignedIn, MusicProviderFailure.SessionExpired -> LyricsUnavailableReason.NotSignedIn
    MusicProviderFailure.NotFound -> LyricsUnavailableReason.NoText
    else -> LyricsUnavailableReason.Failed
}

/**
 * Full-height lyrics panel inside the player overlay (parallel to Queue). Uses the player's own cover-adapted
 * palette ([beyGramPalette]) for guaranteed contrast, smooth frame-interpolated playhead tracking, tap-to-seek,
 * interactive bottom timeline, manual scroll pause with a return pill, long-press style/copy sheet, and retry.
 */
@Composable
internal fun LyricsPanel(
    player: MusicPlayerUi,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    fetchLyrics: (suspend (String) -> YandexLyricsState)? = null,
    positionMsOverride: State<Long>? = null,
    onSeekToMs: ((Long) -> Unit)? = null,
    showTimeline: Boolean = positionMsOverride == null,
    ambientAccent: Color? = null,
    ambientTrackKey: String? = null
) {
    val context = LocalContext.current
    val styleConfig = rememberLyricsStyleConfig()
    val isYandexTrack = player.item.key.startsWith(YANDEX_TRACK_KEY_PREFIX)
    val trackId = remember(player.item.key) { player.item.key.removePrefix(YANDEX_TRACK_KEY_PREFIX) }
    val providerCover = rememberProviderCover(ProviderTracks.byKey(player.item.key)?.coverUrl)
    val artworkPath = player.item.artworkPath?.takeIf { it.isNotBlank() } ?: providerCover
    val audioPath = player.item.path.takeIf { it.isNotBlank() }
    var retryNonce by remember(player.item.key) { mutableIntStateOf(0) }
    val sheetTrackScope = remember(player.item.accountId, player.item.key, player.item.occurrenceId) {
        LyricsSheetTrackScope(player.item.accountId, player.item.key, player.item.occurrenceId)
    }
    var styleSheetRequest by remember { mutableStateOf<BoundLyricsStyleSheet?>(null) }
    val activeStyleSheet = styleSheetRequest?.takeIf { it.track == sheetTrackScope }
    val currentSheetTrackScope by rememberUpdatedState(sheetTrackScope)
    LaunchedEffect(sheetTrackScope) {
        if (styleSheetRequest?.track != sheetTrackScope) styleSheetRequest = null
    }

    val fallbackDurationMs = player.item.durationSeconds.coerceAtLeast(0) * 1000L

    val seekHandler: (Long) -> Unit = onSeekToMs ?: { targetMs ->
        val duration = PlaybackEngine.state.value.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
        if (duration > 0L) {
            val fraction = (targetMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            PlaybackEngine.seekTo(fraction, fallbackDurationMs = fallbackDurationMs)
        }
    }

    val sourceSettingsFlow = remember(context) { LyricsSettingsStore.flow(context) }
    val sourceSettings by sourceSettingsFlow.collectAsStateWithLifecycle()
    val originChat = if (fetchLyrics == null) rememberOriginChat(player.item.origin) else null
    val trackIdentity = remember(player.item, originChat?.hasProtectedContent, fallbackDurationMs) {
        TrackIdentity.fromPlaybackItem(
            item = player.item,
            protectedChat = originChat?.hasProtectedContent,
            durationOverrideMs = fallbackDurationMs,
        )
    }
    val audioDownload by rememberLyricsAudioDownloadState(player.item)
    // File readiness is tied to track/transfer changes, not position updates or progress ticks.
    val speechTrack = remember(player.item, trackIdentity, audioDownload.completedLocalPath) {
        lyricsSpeechTrack(player.item, trackIdentity, audioDownload)
    }
    val audioUsePolicy = remember(speechTrack) {
        lyricsAudioUsePolicy(track = speechTrack, hasLocalAudio = speechTrack.localFilePath != null)
    }
    val currentCanExportLine by rememberUpdatedState(audioUsePolicy.canExportDisplayedLyrics)

    val legacyState: YandexLyricsState? = if (fetchLyrics != null) {
        rememberLyricsState(trackId = player.item.key, retryNonce = retryNonce, fetch = fetchLyrics)
    } else {
        null
    }

    var v2State by remember(trackIdentity, sourceSettings) { mutableStateOf<LyricsLoadState>(LyricsLoadState.Loading) }
    if (fetchLyrics == null) {
        LaunchedEffect(trackIdentity, sourceSettings, retryNonce) {
            v2State = LyricsLoadState.Loading
            AppLyricsRepository.get(context)
                .observeLyrics(trackIdentity, sourceSettings, forceRefresh = retryNonce > 0)
                .collect { v2State = it }
        }
    }

    val kinetic = styleConfig.kineticAvailable && styleConfig.kineticSelected
    val reducedMotion by rememberMotionInstant(MotionToken.MicroFeedback)
    val motion = styleConfig.kinetic.copy(
        style = styleConfig.motion,
        reducedMotion = styleConfig.kinetic.reducedMotion || reducedMotion,
    )
    val visualSceneArtworkRequest = artworkRequestKey(artworkPath, audioPath)
    var loadedVisualSceneArtwork by remember(visualSceneArtworkRequest, player.item.occurrenceId) {
        mutableStateOf(
            cachedArtworkForRequestAndTrack(visualSceneArtworkRequest, player.item.occurrenceId),
        )
    }
    val visualSceneArtwork = if (styleConfig.kineticAvailable && styleConfig.kineticSelected &&
        styleConfig.visualSceneCoverEnabled
    ) {
        loadedVisualSceneArtwork
            ?: cachedArtworkForRequestAndTrack(visualSceneArtworkRequest, player.item.occurrenceId)
    } else {
        null
    }
    val onVisualSceneArtworkReady: (String, String?, android.graphics.Bitmap) -> Unit = { requestKey, trackKey, bitmap ->
        if (requestKey == visualSceneArtworkRequest && trackKey == player.item.occurrenceId &&
            cachedArtworkForRequestAndTrack(requestKey, trackKey) === bitmap
        ) {
            loadedVisualSceneArtwork = bitmap
        }
    }
    val speechLyrics = if (fetchLyrics == null) {
        rememberKineticSpeech(
            speechTrack,
            v2State,
            player.intentPlaying,
            hasLocalAudio = speechTrack.localFilePath != null,
        )
    } else null
    val speechDocument = speechLyrics?.state?.let { state -> state.document.takeUnless { state.showOriginal } }
    val visibleLyrics = speechDocument?.let { LyricsLoadState.Ready(it) } ?: v2State
    val ready = visibleLyrics as? LyricsLoadState.Ready
    val needsPosition = legacyState is YandexLyricsState.Ready || (ready != null && ready.document.syncMode != LyricsSyncMode.Plain)
    val lyricsPosition = positionMsOverride ?: if (needsPosition) {
        rememberLyricsPosition(player, targetFps = if (kinetic) motion.frameRate else 60)
    } else {
        remember { mutableLongStateOf(-1L) }
    }
    val backFocus = remember { FocusRequester() }
    val ioScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { backFocus.requestFocus() } }

    Column(modifier.fillMaxSize()) {
        LyricsHeader(
            player = player,
            providerCover = providerCover,
            onArtworkReady = onVisualSceneArtworkReady,
            onBack = onBack,
            onOpenStyle = {
                styleSheetRequest = BoundLyricsStyleSheet(sheetTrackScope, null)
            },
            backFocus = backFocus
        )
        KaraokeVocalSwitch(
            trackKey = player.item.key,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            compact = true,
        )
        speechLyrics?.let { KineticSpeechControls(it) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (legacyState != null) {
                LyricsContent(
                    trackKey = player.item.key,
                    state = legacyState,
                    positionMs = lyricsPosition,
                    playing = player.playing,
                    style = styleConfig,
                    onSeekToMs = seekHandler,
                    onLongPressLine = { lineText ->
                        styleSheetRequest = BoundLyricsStyleSheet(sheetTrackScope, lineText)
                    },
                    onRetry = {
                        if (isYandexTrack) {
                            MusicProviders.yandex(context)?.invalidateLyrics(trackId)
                        }
                        retryNonce += 1
                    }
                )
            } else {
                LyricsContentV2(
                    trackKey = player.item.key,
                    accountId = player.item.accountId,
                    motion = motion,
                    state = visibleLyrics,
                    positionMs = lyricsPosition,
                    playing = player.playing,
                    style = styleConfig,
                    ambientAccent = ambientAccent,
                    ambientTrackKey = ambientTrackKey,
                    visualSceneArtwork = visualSceneArtwork,
                    visualSceneArtworkIdentity = player.item.key,
                    onSeekToMs = seekHandler,
                    onLongPressLine = { lineText ->
                        styleSheetRequest = BoundLyricsStyleSheet(sheetTrackScope, lineText)
                    },
                    onEnableExternal = {
                        LyricsSettingsStore.setExternalLookupEnabled(context, true)
                    },
                    localPolicyNotice = audioUsePolicy.takeIf {
                        v2State is LyricsLoadState.Unavailable &&
                            (v2State as LyricsLoadState.Unavailable).reason == LyricsUnavailableReasonV2.NoText
                    },
                    noTextSpeech = speechLyrics,
                    audioDownload = audioDownload,
                    onOpenSpeechSettings = LocalOpenSpeechSettings.current,
                    onOpenSpeechExperiments = LocalOpenSpeechExperiments.current,
                    onRetry = {
                        if (isYandexTrack) {
                            MusicProviders.yandex(context)?.invalidateLyrics(trackId)
                        }
                        retryNonce += 1
                    }
                )
            }
        }
        if (showTimeline) {
            PlayerSeekSection(
                player = player,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
            )
        }
        LyricsTransportBar(player = player)
    }

    if (activeStyleSheet != null) {
        LyricsStyleSheet(
            config = styleConfig,
            sourceSettings = sourceSettings,
            selectedLine = activeStyleSheet.selectedLine,
            onUpdate = { transform -> LyricsStyleStore.update(context, transform) },
            onToggleExternal = {
                LyricsSettingsStore.setExternalLookupEnabled(context, !sourceSettings.externalLookupEnabled)
            },
            onClearCache = {
                ioScope.launch {
                    AppLyricsRepository.get(context).clearCacheOffMain()
                    Toast.makeText(context, R.string.lyrics_cache_cleared, Toast.LENGTH_SHORT).show()
                }
            },
            canCopyLine = activeStyleSheet.selectedLine != null && audioUsePolicy.canExportDisplayedLyrics,
            onCopyLine = { text ->
                val request = styleSheetRequest
                if (request == null || request.track != currentSheetTrackScope || request.selectedLine != text ||
                    !currentCanExportLine
                ) return@LyricsStyleSheet
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("lyric", text))
                Toast.makeText(context, R.string.lyrics_copied, Toast.LENGTH_SHORT).show()
                styleSheetRequest = null
            },
            onDismiss = {
                if (styleSheetRequest == activeStyleSheet) styleSheetRequest = null
            }
        )
    }
}

@Composable
internal fun LyricsHeader(
    player: MusicPlayerUi,
    providerCover: String?,
    onArtworkReady: (String, String?, android.graphics.Bitmap) -> Unit,
    onBack: () -> Unit,
    onOpenStyle: () -> Unit,
    backFocus: FocusRequester
) {
    val palette = beyGramPalette()
    val haptic = LocalHapticFeedback.current
    val swipeThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    val title = player.item.musicTitle().ifBlank { stringResource(R.string.media_kind_audio) }
    val artist = player.item.musicArtist()

    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.focusRequester(backFocus)
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.queue_back_to_player),
                tint = palette.textSecondary
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(styledShape(12.dp))
                .pointerInput(player.item.key, player.canNext, player.canPrevious) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragCancel = { total = 0f },
                        onDragEnd = {
                            val dx = total
                            total = 0f
                            when {
                                dx <= -swipeThresholdPx && player.canNext -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    PlaybackEngine.next()
                                }
                                dx >= swipeThresholdPx && player.canPrevious -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    PlaybackEngine.previous()
                                }
                            }
                        },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            total += amount
                        }
                    )
                }
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(
                artworkPath = player.item.artworkPath?.takeIf { it.isNotBlank() } ?: providerCover,
                audioPath = player.item.path.takeIf { it.isNotBlank() },
                modifier = Modifier.size(36.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 18.dp,
                cornerRadius = 8.dp,
                border = palette.divider.copy(alpha = 0.5f),
                holdPrevious = true,
                trackKey = player.item.occurrenceId,
                visualScope = player.item.origin?.accountId ?: "local",
                onArtworkReady = onArtworkReady,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (artist.isNotBlank()) {
                    Text(
                        text = artist,
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        IconButton(
            onClick = onOpenStyle,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.lyrics_style_title),
                tint = palette.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun LyricsTransportBar(player: MusicPlayerUi) {
    val palette = beyGramPalette()
    val playIcon = when {
        player.failed || player.ended -> Icons.Rounded.Replay
        player.playing || player.intentPlaying -> Icons.Rounded.Pause
        else -> Icons.Rounded.PlayArrow
    }
    val playLabel = when {
        player.failed -> stringResource(R.string.player_retry)
        player.ended -> stringResource(R.string.player_replay)
        player.playing || player.intentPlaying -> stringResource(R.string.common_pause)
        else -> stringResource(R.string.common_play)
    }
    val playState = when {
        player.intentPlaying && player.buffering -> stringResource(R.string.player_buffering)
        player.playing -> stringResource(R.string.a11y_state_playing)
        else -> stringResource(R.string.a11y_state_paused)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { PlaybackEngine.previous() },
            enabled = player.canPrevious,
            modifier = Modifier.size(48.dp).alpha(if (player.canPrevious) 1f else 0.35f)
        ) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.player_previous),
                tint = palette.textPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(palette.accent)
                .clickable(role = Role.Button) { PlaybackEngine.togglePlayPause() }
                .semantics {
                    contentDescription = playLabel
                    stateDescription = playState
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(playIcon, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(28.dp))
        }
        IconButton(
            onClick = { PlaybackEngine.next() },
            enabled = player.canNext,
            modifier = Modifier.size(48.dp).alpha(if (player.canNext) 1f else 0.35f)
        ) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                tint = palette.textPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
internal fun LyricsContent(
    trackKey: String,
    state: YandexLyricsState,
    positionMs: State<Long>,
    playing: Boolean,
    style: LyricsStyleConfig = LyricsStyleConfig(),
    onSeekToMs: (Long) -> Unit,
    onLongPressLine: (String) -> Unit = {},
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = beyGramPalette()
    when (state) {
        YandexLyricsState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = palette.accent)
        }
        is YandexLyricsState.Unavailable -> Box(
            modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(state.reason.messageRes()),
                    color = palette.textSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )
                if (state.reason == LyricsUnavailableReason.Failed) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onRetry) {
                        Text(
                            text = stringResource(R.string.player_retry),
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        is YandexLyricsState.Ready -> ReadyLyrics(
            trackKey = trackKey,
            lyrics = state.lyrics,
            positionMs = positionMs,
            playing = playing,
            style = style,
            onSeekToMs = onSeekToMs,
            onLongPressLine = onLongPressLine,
            modifier = modifier
        )
    }
}

private fun LyricsUnavailableReason.messageRes(): Int = when (this) {
    LyricsUnavailableReason.NoText -> R.string.lyrics_none_for_track
    LyricsUnavailableReason.NotSignedIn -> R.string.lyrics_need_sign_in
    LyricsUnavailableReason.Failed -> R.string.lyrics_failed
}

@Composable
internal fun LyricsContentV2(
    trackKey: String,
    accountId: String,
    motion: KineticMotionOptions,
    state: LyricsLoadState,
    positionMs: State<Long>,
    playing: Boolean,
    style: LyricsStyleConfig,
    ambientAccent: Color? = null,
    ambientTrackKey: String? = null,
    onSeekToMs: (Long) -> Unit,
    onLongPressLine: (String) -> Unit,
    onEnableExternal: () -> Unit,
    localPolicyNotice: LyricsAudioUsePolicy? = null,
    noTextSpeech: KineticSpeechActions? = null,
    audioDownload: LyricsAudioDownloadStatus = LyricsAudioDownloadStatus(),
    visualSceneArtwork: android.graphics.Bitmap? = null,
    visualSceneArtworkIdentity: String? = null,
    onOpenSpeechSettings: (() -> Unit)? = null,
    onOpenSpeechExperiments: (() -> Unit)? = null,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = beyGramPalette()
    when (state) {
        LyricsLoadState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = palette.accent)
        }
        is LyricsLoadState.Unavailable -> if (state.reason == LyricsUnavailableReasonV2.NoText && localPolicyNotice != null) {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LyricsNoTextWithPolicy(
                    policy = localPolicyNotice,
                    actions = noTextSpeech,
                    audioDownload = audioDownload,
                    onOpenSpeechSettings = onOpenSpeechSettings,
                    onOpenSpeechExperiments = onOpenSpeechExperiments,
                )
            }
        } else Box(
            modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val msgRes = when (state.reason) {
                    LyricsUnavailableReasonV2.NoText -> R.string.lyrics_none_for_track
                    LyricsUnavailableReasonV2.NotSignedIn -> R.string.lyrics_need_sign_in
                    LyricsUnavailableReasonV2.ExternalLookupDisabled -> R.string.lyrics_external_disabled
                    LyricsUnavailableReasonV2.RestrictedPrivacy -> R.string.lyrics_restricted_privacy
                    LyricsUnavailableReasonV2.Failed -> R.string.lyrics_failed
                }
                Text(
                    text = stringResource(msgRes),
                    color = palette.textSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )
                if (state.reason == LyricsUnavailableReasonV2.ExternalLookupDisabled) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onEnableExternal) {
                        Text(
                            text = stringResource(R.string.lyrics_enable_external),
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else if (state.reason == LyricsUnavailableReasonV2.Failed) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onRetry) {
                        Text(
                            text = stringResource(R.string.player_retry),
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        is LyricsLoadState.Ready -> {
            if (style.kineticAvailable && style.kineticSelected && state.document.syncMode != LyricsSyncMode.Plain) {
                val beat = if (motion.reactToMusic && !motion.reducedMotion && !motion.powerSaver) {
                    val context = LocalContext.current
                    val manager = remember(context) { BgBeatManager.getInstance(context) }
                    val beatState by manager.uiState.collectAsStateWithLifecycle()
                    val data = (beatState as? BgBeatUiState.Ready)
                        ?.takeIf { it.itemKey == trackKey && it.accountId == accountId }
                    val analysis = data?.analysis
                    val prepared by produceState<Pair<BgBeatAnalysis, KineticBeatSignal>?>(null, analysis) {
                        value = analysis?.let { source ->
                            withContext(Dispatchers.Default) { source to KineticBeatSignal(source) }
                        }
                    }
                    prepared?.takeIf { it.first === analysis }?.second
                } else {
                    null
                }
                BgKineticStage(
                    trackKey = trackKey,
                    document = state.document,
                    position = positionMs,
                    textSize = style.size,
                    modifier = modifier,
                    motion = motion,
                    beatSignal = beat,
                    ambientAccent = ambientAccent,
                    ambientTrackKey = ambientTrackKey,
                    visualSceneCoverEnabled = style.visualSceneCoverEnabled,
                    artworkBitmap = visualSceneArtwork,
                    artworkIdentity = visualSceneArtworkIdentity,
                )
            } else {
                ReadyLyricsV2(
                    trackKey = trackKey,
                    document = state.document,
                    positionMs = positionMs,
                    playing = playing,
                    style = style,
                    onSeekToMs = onSeekToMs,
                    onLongPressLine = onLongPressLine,
                    modifier = modifier
                )
            }
        }
    }
}

@Composable
private fun ReadyLyricsV2(
    trackKey: String,
    document: LyricsDocument,
    positionMs: State<Long>,
    playing: Boolean,
    style: LyricsStyleConfig,
    onSeekToMs: (Long) -> Unit,
    onLongPressLine: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = beyGramPalette()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val isTimed = remember(document) {
        document.syncMode != LyricsSyncMode.Plain && document.lines.any { it.startMs != null }
    }
    val hasIntroPause = remember(document, isTimed) {
        isTimed && (document.lines.firstOrNull()?.startMs ?: 0L) >= 2_500L
    }
    val timeline = remember(document) { LyricsTimeline(document) }
    val latest by remember(document, positionMs) {
        derivedStateOf { document.activeLineIndex(positionMs.value) }
    }
    val active by remember(timeline, positionMs) {
        derivedStateOf { timeline.activeLineAt(positionMs.value, latest) }
    }
    val listMotionInstant = rememberMotionInstant(MotionToken.ListReorder)
    val microMotion = rememberMotionSpec(MotionToken.MicroFeedback)
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var userDetached by remember(trackKey) { mutableStateOf(false) }

    LaunchedEffect(dragged) {
        if (dragged) userDetached = true
    }

    LaunchedEffect(trackKey) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(active, userDetached) {
        if (!userDetached && active >= 0) {
            val targetItem = active + if (hasIntroPause) 1 else 0
            val viewport = listState.layoutInfo.viewportSize.height
            listState.scrollToItemRespectingMotion(targetItem, -(viewport / 3), motionInstant = listMotionInstant)
        }
    }

    val topFade = remember(palette.surface) {
        Brush.verticalGradient(listOf(palette.surface, Color.Transparent))
    }
    val bottomFade = remember(palette.surface) {
        Brush.verticalGradient(listOf(Color.Transparent, palette.surface))
    }
    val plainParagraphs = remember(document.plainText, document.lines, isTimed) {
        if (isTimed) {
            emptyList()
        } else {
            val raw = document.plainText?.takeIf { it.isNotBlank() }
            if (raw != null) {
                raw.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotEmpty() }
            } else {
                document.lines.map { it.text.trim() }.filter { it.isNotEmpty() }
            }
        }
    }
    val itemSpacing = when (style.visual) {
        LyricsVisualStyle.Reading -> 10.dp
        LyricsVisualStyle.Focus -> 20.dp
        LyricsVisualStyle.Editorial -> 16.dp
    }
    val plainFontSize = when (style.size) {
        LyricsTextSize.Compact -> 17.sp
        LyricsTextSize.Normal -> 20.sp
        LyricsTextSize.Large -> 23.sp
    }
    val plainLineHeight = when (style.size) {
        LyricsTextSize.Compact -> 25.sp
        LyricsTextSize.Normal -> 29.sp
        LyricsTextSize.Large -> 33.sp
    }
    val textAlign = if (style.alignment == LyricsAlignment.Center) TextAlign.Center else TextAlign.Start
    val holder = document.attribution.copyrightHolder
    val sourceName = document.attribution.sourceDisplayName

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            if (!isTimed && plainParagraphs.isEmpty() && document.isInstrumentalTrack) {
                item(key = "instrumental-track") {
                    InstrumentalDotsRow(
                        active = playing,
                        playing = playing,
                        centered = style.alignment == LyricsAlignment.Center,
                        reducedMotion = microMotion.isInstant || style.motion == LyricsMotionStyle.Calm
                    )
                }
            } else if (!isTimed) {
                itemsIndexed(plainParagraphs) { _, block ->
                    @OptIn(ExperimentalFoundationApi::class)
                    Text(
                        text = block,
                        color = palette.textPrimary,
                        fontSize = plainFontSize,
                        lineHeight = plainLineHeight,
                        fontWeight = FontWeight.Medium,
                        textAlign = textAlign,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(styledShape(10.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressLine(block)
                                }
                            )
                            .padding(vertical = 2.dp)
                    )
                }
            } else {
                if (hasIntroPause) {
                    item(key = "intro-pause") {
                        InstrumentalDotsRow(
                            active = latest == -1,
                            playing = playing,
                            centered = style.alignment == LyricsAlignment.Center,
                            reducedMotion = microMotion.isInstant || style.motion == LyricsMotionStyle.Calm
                        )
                    }
                }
                itemsIndexed(
                    items = document.lines,
                    key = { index, line -> "$index:${line.startMs ?: -1L}" }
                ) { index, line ->
                    val phase = when {
                        index == active -> LyricLinePhase.Active
                        index <= latest -> LyricLinePhase.Past
                        else -> LyricLinePhase.Upcoming
                    }
                    val lineStartMs = line.startMs ?: 0L
                    if (line.isInstrumental || line.text.isEmpty()) {
                        InstrumentalDotsRow(
                            active = phase == LyricLinePhase.Active,
                            playing = playing,
                            centered = style.alignment == LyricsAlignment.Center,
                            reducedMotion = microMotion.isInstant || style.motion == LyricsMotionStyle.Calm
                        )
                    } else {
                        LyricRow(
                            text = line.text,
                            phase = phase,
                            style = style,
                            richLine = line,
                            positionMs = positionMs,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                userDetached = false
                                onSeekToMs(lineStartMs)
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressLine(line.text)
                            }
                        )
                    }
                }
            }
            if (!holder.isNullOrBlank() || document.attribution.sourceId != LyricsSourceId.YandexMusic) {
                item(key = "attribution") {
                    Spacer(Modifier.height(12.dp))
                    val footerText = if (!holder.isNullOrBlank()) {
                        stringResource(R.string.lyrics_copyright, holder)
                    } else {
                        stringResource(R.string.lyrics_source_attribution, sourceName)
                    }
                    Text(
                        text = footerText,
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = textAlign,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(topFade)
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(34.dp)
                .background(bottomFade)
        )

        AnimatedVisibility(
            visible = isTimed && userDetached && active >= 0,
            enter = microMotion.fadeEnter(),
            exit = microMotion.fadeExit(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        ) {
            Surface(
                color = palette.accent,
                contentColor = palette.onAccent,
                shape = RoundedCornerShape(50),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button) { userDetached = false }
            ) {
                Text(
                    text = stringResource(R.string.lyrics_return_to_current),
                    color = palette.onAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun ReadyLyrics(
    trackKey: String,
    lyrics: ProviderLyrics,
    positionMs: State<Long>,
    playing: Boolean,
    style: LyricsStyleConfig,
    onSeekToMs: (Long) -> Unit,
    onLongPressLine: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = beyGramPalette()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val timed = remember(lyrics) {
        SyncedLyrics(lyrics.lines.map { TimedLyricLine(startMs = it.timeMs, text = it.text) })
    }
    val hasIntroPause = remember(timed) {
        !timed.isEmpty && timed.lines.first().startMs >= 2_500L
    }
    // Reads the smooth playhead inside derivedStateOf, so the list recomposes only when the active line changes.
    val active by remember(timed) {
        derivedStateOf { if (timed.isEmpty) -1 else timed.activeIndex(positionMs.value) }
    }
    val listMotionInstant = rememberMotionInstant(MotionToken.ListReorder)
    val microMotion = rememberMotionSpec(MotionToken.MicroFeedback)
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var userDetached by remember(trackKey) { mutableStateOf(false) }

    LaunchedEffect(dragged) {
        if (dragged) userDetached = true
    }

    LaunchedEffect(trackKey) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(active, userDetached) {
        if (!userDetached && active >= 0) {
            val targetItem = active + if (hasIntroPause) 1 else 0
            val viewport = listState.layoutInfo.viewportSize.height
            listState.scrollToItemRespectingMotion(targetItem, -(viewport / 3), motionInstant = listMotionInstant)
        }
    }

    val topFade = remember(palette.surface) {
        Brush.verticalGradient(listOf(palette.surface, Color.Transparent))
    }
    val bottomFade = remember(palette.surface) {
        Brush.verticalGradient(listOf(Color.Transparent, palette.surface))
    }
    val plainParagraphs = remember(lyrics.plainText) {
        lyrics.plainText.orEmpty()
            .split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    val itemSpacing = when (style.visual) {
        LyricsVisualStyle.Reading -> 10.dp
        LyricsVisualStyle.Focus -> 20.dp
        LyricsVisualStyle.Editorial -> 16.dp
    }
    val plainFontSize = when (style.size) {
        LyricsTextSize.Compact -> 17.sp
        LyricsTextSize.Normal -> 20.sp
        LyricsTextSize.Large -> 23.sp
    }
    val plainLineHeight = when (style.size) {
        LyricsTextSize.Compact -> 25.sp
        LyricsTextSize.Normal -> 29.sp
        LyricsTextSize.Large -> 33.sp
    }
    val textAlign = if (style.alignment == LyricsAlignment.Center) TextAlign.Center else TextAlign.Start
    val holder = lyrics.copyrightHolder

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            if (timed.isEmpty) {
                itemsIndexed(plainParagraphs) { _, block ->
                    @OptIn(ExperimentalFoundationApi::class)
                    Text(
                        text = block,
                        color = palette.textPrimary,
                        fontSize = plainFontSize,
                        lineHeight = plainLineHeight,
                        fontWeight = FontWeight.Medium,
                        textAlign = textAlign,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(styledShape(10.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressLine(block)
                                }
                            )
                            .padding(vertical = 2.dp)
                    )
                }
            } else {
                if (hasIntroPause) {
                    item(key = "intro-pause") {
                        InstrumentalDotsRow(
                            active = active == -1,
                            playing = playing,
                            centered = style.alignment == LyricsAlignment.Center,
                            reducedMotion = microMotion.isInstant || style.motion == LyricsMotionStyle.Calm
                        )
                    }
                }
                itemsIndexed(
                    items = timed.lines,
                    key = { index, line -> "$index:${line.startMs}" }
                ) { index, line ->
                    val phase = lyricLinePhase(index, active)
                    if (line.text.isEmpty()) {
                        InstrumentalDotsRow(
                            active = phase == LyricLinePhase.Active,
                            playing = playing,
                            centered = style.alignment == LyricsAlignment.Center,
                            reducedMotion = microMotion.isInstant || style.motion == LyricsMotionStyle.Calm
                        )
                    } else {
                        LyricRow(
                            text = line.text,
                            phase = phase,
                            style = style,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                userDetached = false
                                onSeekToMs(line.startMs)
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressLine(line.text)
                            }
                        )
                    }
                }
            }
            if (!holder.isNullOrBlank()) {
                item(key = "copyright") {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.lyrics_copyright, holder),
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = textAlign,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Lightweight edge gradients (no offscreen buffer or blur) so scrolling text dissolves cleanly.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(topFade)
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(34.dp)
                .background(bottomFade)
        )

        AnimatedVisibility(
            visible = !timed.isEmpty && userDetached && active >= 0,
            enter = microMotion.fadeEnter(),
            exit = microMotion.fadeExit(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        ) {
            Surface(
                color = palette.accent,
                contentColor = palette.onAccent,
                shape = RoundedCornerShape(50),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button) { userDetached = false }
            ) {
                Text(
                    text = stringResource(R.string.lyrics_return_to_current),
                    color = palette.onAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricRow(
    text: String,
    phase: LyricLinePhase,
    style: LyricsStyleConfig,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    richLine: RichLyricLine? = null,
    positionMs: State<Long>? = null
) {
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    val reduced = motion.isInstant || style.motion == LyricsMotionStyle.Calm
    val seekLabel = stringResource(R.string.lyrics_seek_a11y, text)
    val optionsLabel = stringResource(R.string.lyrics_line_options_a11y)
    val density = LocalDensity.current

    val isActive = phase == LyricLinePhase.Active
    val targetAlpha = when (style.visual) {
        LyricsVisualStyle.Editorial -> when (phase) {
            LyricLinePhase.Active -> 1f
            LyricLinePhase.Upcoming -> 0.54f
            LyricLinePhase.Past -> 0.28f
        }
        LyricsVisualStyle.Focus -> when (phase) {
            LyricLinePhase.Active -> 1f
            LyricLinePhase.Upcoming -> 0.34f
            LyricLinePhase.Past -> 0.18f
        }
        LyricsVisualStyle.Reading -> when (phase) {
            LyricLinePhase.Active -> 1f
            LyricLinePhase.Upcoming -> 0.72f
            LyricLinePhase.Past -> 0.44f
        }
    }
    val targetScale = when {
        reduced || !isActive -> 1f
        style.motion == LyricsMotionStyle.Dynamic -> 1.06f
        else -> 1.035f
    }
    val targetLiftPx = if (!reduced && isActive && style.motion == LyricsMotionStyle.Dynamic) {
        with(density) { (-2).dp.toPx() }
    } else {
        0f
    }

    val floatSpec = if (!reduced && style.motion == LyricsMotionStyle.Dynamic) {
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
    } else {
        motion.animationSpec<Float>()
    }

    val alpha by animateFloatAsState(targetValue = targetAlpha, animationSpec = motion.animationSpec(), label = "lyricAlpha")
    val scale by animateFloatAsState(targetValue = targetScale, animationSpec = floatSpec, label = "lyricScale")
    val liftPx by animateFloatAsState(targetValue = targetLiftPx, animationSpec = floatSpec, label = "lyricLift")

    val targetHighlightBg = if (isActive && style.visual == LyricsVisualStyle.Focus) {
        palette.accentSoft.copy(alpha = 0.28f)
    } else {
        Color.Transparent
    }
    val highlightBg by animateColorAsState(
        targetValue = targetHighlightBg,
        animationSpec = motion.animationSpec(),
        label = "lyricHighlightBg"
    )
    val accentBarAlpha by animateFloatAsState(
        targetValue = if (isActive && (style.visual == LyricsVisualStyle.Focus || style.motion == LyricsMotionStyle.Dynamic)) 1f else 0f,
        animationSpec = motion.animationSpec(),
        label = "lyricAccentBar"
    )

    val fontSize = when (style.size) {
        LyricsTextSize.Compact -> 19.sp
        LyricsTextSize.Normal -> 22.sp
        LyricsTextSize.Large -> 26.sp
    }
    val lineHeight = when (style.size) {
        LyricsTextSize.Compact -> 26.sp
        LyricsTextSize.Normal -> 30.sp
        LyricsTextSize.Large -> 35.sp
    }
    val fontWeight = when (style.visual) {
        LyricsVisualStyle.Reading -> FontWeight.SemiBold
        else -> FontWeight.Bold
    }
    val centered = style.alignment == LyricsAlignment.Center
    val origin = if (centered) TransformOrigin(0.5f, 0.5f) else TransformOrigin(0f, 0.5f)

    // Layout metrics stay constant across phases; emphasis is applied in graphicsLayer so the list never jumps.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(styledShape(12.dp))
            .background(highlightBg)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = seekLabel,
                onLongClickLabel = optionsLabel,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(
                horizontal = if (style.visual == LyricsVisualStyle.Focus) 10.dp else 2.dp,
                vertical = if (style.visual == LyricsVisualStyle.Focus) 6.dp else 4.dp
            )
            .graphicsLayer {
                this.alpha = alpha
                this.scaleX = scale
                this.scaleY = scale
                this.translationY = liftPx
                this.transformOrigin = origin
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!centered && (style.visual == LyricsVisualStyle.Focus || style.motion == LyricsMotionStyle.Dynamic)) {
            Box(
                Modifier
                    .padding(end = 10.dp)
                    .size(width = 3.dp, height = 22.dp)
                    .graphicsLayer { this.alpha = accentBarAlpha }
                    .clip(RoundedCornerShape(50))
                    .background(palette.accent)
            )
        }
        val words = richLine?.words.orEmpty()
        // Word emphasis is timing information, not decoration: reduced motion and Calm keep it.
        if (isActive && words.isNotEmpty() && positionMs != null) {
            val activeWord by remember(words, positionMs) {
                derivedStateOf { activeWordIndex(words, positionMs.value) }
            }
            val dimColor = palette.textPrimary.copy(alpha = 0.55f)
            val accentColor = palette.accent
            val annotated = remember(text, words, activeWord, accentColor, dimColor) {
                buildAnnotatedString {
                    var cursor = 0
                    for ((index, w) in words.withIndex()) {
                        if (w.startCharIndex > cursor) {
                            withStyle(SpanStyle(color = dimColor)) {
                                append(text.substring(cursor, w.startCharIndex))
                            }
                        }
                        val wordColor = if (index == activeWord) accentColor else dimColor
                        withStyle(SpanStyle(color = wordColor)) {
                            append(text.substring(w.startCharIndex, w.endCharIndexExclusive))
                        }
                        cursor = w.endCharIndexExclusive
                    }
                    if (cursor < text.length) {
                        withStyle(SpanStyle(color = dimColor)) {
                            append(text.substring(cursor))
                        }
                    }
                }
            }
            Text(
                text = annotated,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
                letterSpacing = (-0.25).sp,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = text,
                color = palette.textPrimary,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
                letterSpacing = (-0.25).sp,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun InstrumentalDotsRow(
    active: Boolean,
    playing: Boolean,
    centered: Boolean,
    reducedMotion: Boolean
) {
    val palette = beyGramPalette()
    val label = stringResource(R.string.lyrics_instrumental_a11y)
    val pulse = if (active && playing && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "instrumentalPulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "instrumentalPhase"
        ).value
    } else {
        -1f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { dot ->
            val dotAlpha = when {
                !active -> 0.22f
                pulse < 0f -> 0.75f
                else -> {
                    val dist = kotlin.math.abs(pulse - dot)
                    (1f - (dist * 0.45f)).coerceIn(0.35f, 1f)
                }
            }
            Box(
                Modifier
                    .size(8.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .clip(CircleShape)
                    .background(palette.textPrimary)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsStyleSheet(
    config: LyricsStyleConfig,
    sourceSettings: LyricsSourceSettings,
    selectedLine: String?,
    onUpdate: ((LyricsStyleConfig) -> LyricsStyleConfig) -> Unit,
    onToggleExternal: () -> Unit,
    onClearCache: () -> Unit,
    canCopyLine: Boolean,
    onCopyLine: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = beyGramPalette()
    val sheetState = rememberBeyGramSheetState(skipPartiallyExpanded = true)
    BeyGramSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        scrollableContent = false,
        containerColor = palette.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            if (!selectedLine.isNullOrBlank()) {
                Text(
                    text = selectedLine,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
                if (canCopyLine) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clip(styledShape(12.dp))
                            .background(palette.accentSoft)
                            .clickable(role = Role.Button) { onCopyLine(selectedLine) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = palette.accentInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.lyrics_copy_line),
                            color = palette.accentInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.bg_speech_lyrics_restricted_export),
                        color = palette.warningText,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = palette.divider)
                Spacer(Modifier.height(14.dp))
            }

            Text(
                text = stringResource(R.string.lyrics_style_title),
                color = palette.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )

            LyricsOptionSection(stringResource(R.string.lyrics_style_section)) {
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_style_editorial),
                    selected = config.visual == LyricsVisualStyle.Editorial,
                    onClick = { onUpdate { it.copy(visual = LyricsVisualStyle.Editorial) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_style_focus),
                    selected = config.visual == LyricsVisualStyle.Focus,
                    onClick = { onUpdate { it.copy(visual = LyricsVisualStyle.Focus) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_style_reading),
                    selected = config.visual == LyricsVisualStyle.Reading,
                    onClick = { onUpdate { it.copy(visual = LyricsVisualStyle.Reading) } }
                )
            }

            if (config.kineticAvailable) {
                LyricsOptionSection(stringResource(R.string.bg_kinetic_title)) {
                    LyricsStyleChip(
                        text = stringResource(R.string.bg_kinetic_standard),
                        selected = !config.kineticSelected,
                        onClick = { onUpdate { it.copy(kineticSelected = false) } }
                    )
                    LyricsStyleChip(
                        text = stringResource(R.string.bg_kinetic_title),
                        selected = config.kineticSelected,
                        onClick = { onUpdate { it.copy(kineticSelected = true) } }
                    )
                }
            }

            if (config.kineticAvailable && config.kineticSelected) {
                val options = config.kinetic
                KineticDirectionPicker(options.direction) { direction ->
                    onUpdate { it.copy(kinetic = it.kinetic.copy(direction = direction)) }
                }
                LyricsOptionSection(stringResource(R.string.bg_kinetic_title)) {
                    LyricsStyleChip(stringResource(R.string.bg_kinetic_camera), options.followCamera) {
                        onUpdate { it.copy(kinetic = options.copy(followCamera = !options.followCamera)) }
                    }
                    if (options.followCamera) {
                        LyricsStyleChip(stringResource(R.string.kinetic_cinema_camera), options.cinemaCamera) {
                            onUpdate { it.copy(kinetic = it.kinetic.copy(cinemaCamera = !it.kinetic.cinemaCamera)) }
                        }
                    }
                    LyricsStyleChip(stringResource(R.string.bg_kinetic_music), options.reactToMusic) {
                        onUpdate { it.copy(kinetic = options.copy(reactToMusic = !options.reactToMusic)) }
                    }
                    LyricsStyleChip(stringResource(R.string.bg_kinetic_reduce_motion), options.reducedMotion) {
                        onUpdate { it.copy(kinetic = options.copy(reducedMotion = !options.reducedMotion)) }
                    }
                    LyricsStyleChip(stringResource(R.string.bg_kinetic_power_saver), options.powerSaver) {
                        onUpdate { it.copy(kinetic = options.copy(powerSaver = !options.powerSaver)) }
                    }
                    LyricsStyleChip(
                        stringResource(R.string.bg_kinetic_visual_scene_cover),
                        config.visualSceneCoverEnabled,
                    ) {
                        onUpdate { it.copy(visualSceneCoverEnabled = !it.visualSceneCoverEnabled) }
                    }
                    if (BuildConfig.DEBUG) {
                        LyricsStyleChip(stringResource(R.string.bg_kinetic_diagnostics), options.diagnostics) {
                            onUpdate { it.copy(kinetic = options.copy(diagnostics = !options.diagnostics)) }
                        }
                    }
                }
                LyricsOptionSection(stringResource(R.string.bg_kinetic_frame_rate)) {
                    for (fps in listOf(30, 60)) {
                        LyricsStyleChip(stringResource(R.string.bg_kinetic_fps, fps), options.targetFps == fps) {
                            onUpdate { it.copy(kinetic = options.copy(targetFps = fps, powerSaver = false)) }
                        }
                    }
                }
            }

            LyricsOptionSection(stringResource(R.string.lyrics_motion_section)) {
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_motion_smooth),
                    selected = config.motion == LyricsMotionStyle.Smooth,
                    onClick = { onUpdate { it.copy(motion = LyricsMotionStyle.Smooth) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_motion_dynamic),
                    selected = config.motion == LyricsMotionStyle.Dynamic,
                    onClick = { onUpdate { it.copy(motion = LyricsMotionStyle.Dynamic) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_motion_calm),
                    selected = config.motion == LyricsMotionStyle.Calm,
                    onClick = { onUpdate { it.copy(motion = LyricsMotionStyle.Calm) } }
                )
            }

            LyricsOptionSection(stringResource(R.string.lyrics_size_section)) {
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_size_compact),
                    selected = config.size == LyricsTextSize.Compact,
                    onClick = { onUpdate { it.copy(size = LyricsTextSize.Compact) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_size_normal),
                    selected = config.size == LyricsTextSize.Normal,
                    onClick = { onUpdate { it.copy(size = LyricsTextSize.Normal) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_size_large),
                    selected = config.size == LyricsTextSize.Large,
                    onClick = { onUpdate { it.copy(size = LyricsTextSize.Large) } }
                )
            }

            LyricsOptionSection(stringResource(R.string.lyrics_align_section)) {
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_align_start),
                    selected = config.alignment == LyricsAlignment.Start,
                    onClick = { onUpdate { it.copy(alignment = LyricsAlignment.Start) } }
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_align_center),
                    selected = config.alignment == LyricsAlignment.Center,
                    onClick = { onUpdate { it.copy(alignment = LyricsAlignment.Center) } }
                )
            }

            LyricsOptionSection(stringResource(R.string.lyrics_sources_section)) {
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_external_lrclib_toggle),
                    selected = sourceSettings.externalLookupEnabled,
                    onClick = onToggleExternal
                )
                LyricsStyleChip(
                    text = stringResource(R.string.lyrics_clear_cache),
                    selected = false,
                    onClick = onClearCache
                )
            }
        }
    }
}

@Composable
private fun LyricsOptionSection(title: String, content: @Composable () -> Unit) {
    val palette = beyGramPalette()
    Text(
        text = title,
        color = palette.textSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
internal fun KineticDirectionPicker(current: KineticDirection, onSelect: (KineticDirection) -> Unit) {
    LyricsOptionSection(stringResource(R.string.kinetic_direction)) {
        KineticDirection.entries.forEach { direction ->
            val label = when (direction) {
                KineticDirection.Studio -> R.string.kinetic_direction_studio
                KineticDirection.Ink -> R.string.kinetic_direction_ink
                KineticDirection.Pulse -> R.string.kinetic_direction_pulse
            }
            // Let the picker preview each direction without running a second animation loop.
            val face = when (direction) {
                KineticDirection.Studio -> KineticSceneStyle.Default.main
                KineticDirection.Ink -> kineticArtStyle(direction, 0, KineticSection.Verse).accent
                KineticDirection.Pulse -> kineticArtStyle(direction, 0, KineticSection.Verse).main
            }
            LyricsStyleChip(stringResource(label), direction == current, face) { onSelect(direction) }
        }
    }
}

@Composable
private fun LyricsStyleChip(
    text: String,
    selected: Boolean,
    sample: KineticTypeSpec? = null,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val shape = styledShape(22.dp)
    Box(
        Modifier
            .heightIn(min = if (sample != null) 48.dp else 44.dp)
            .clip(shape)
            .background(if (selected) palette.accent else Color.Transparent, shape)
            .border(1.dp, if (selected) palette.accent else palette.divider, shape)
            .then(
                if (sample == null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) palette.onAccent else palette.textPrimary,
            fontSize = 13.sp,
            fontFamily = sample?.family,
            fontStyle = sample?.fontStyle,
            fontWeight = sample?.weight ?: if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
