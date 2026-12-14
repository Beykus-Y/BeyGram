package com.beykus.beygram.ui.screens.chat

import android.content.Context
import android.content.res.Configuration
import com.beykus.beygram.ui.accessibility.rememberHasMousePointer
import com.beykus.beygram.ui.accessibility.systemReducedMotion
import com.beykus.beygram.ui.accessibility.rememberTouchExplorationEnabled
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.content.ClipData
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.LruCache
import android.webkit.MimeTypeMap
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.beykus.beygram.ui.motion.fadeEnter
import com.beykus.beygram.ui.motion.fadeExit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import com.beykus.beygram.ui.screens.bgmusic.BgMusicChatDocument
import com.beykus.beygram.ui.screens.bgmusic.isBgMusicDocument
import com.beykus.beygram.diagnostics.StructuredEventLog
import com.beykus.beygram.diagnostics.report.EventKind
import com.beykus.beygram.playback.UserRangeCoordinator
import com.beykus.beygram.playback.canPlayProgressively
import com.beykus.beygram.playback.isPermanentProgressiveRejection
import com.beykus.beygram.playback.readableBytesAt
import com.beykus.beygram.playback.VideoPlaybackMetrics
import com.beykus.beygram.playback.VideoStartBufferSettings
import com.beykus.beygram.playback.ProgressiveAttemptDiagnostics
import com.beykus.beygram.playback.loadControlOrNull
import com.beykus.beygram.playback.nextProgressiveAttemptNumber
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.Job
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.beykus.beygram.R
import com.beykus.beygram.BeyGramApplication
import com.beykus.beygram.data.media.AutoDownloadNetworkStatus
import com.beykus.beygram.data.media.AutoDownloadRuntime
import com.beykus.beygram.data.media.Mp4StreamingProbe
import com.beykus.beygram.data.media.Mp4StreamingReason
import com.beykus.beygram.data.settings.AutoDownloadSettingsStore
import com.beykus.beygram.domain.model.AutoDownloadRequest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.SpeechRecognitionFailure
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.GrowingPlaybackSource
import com.beykus.beygram.playback.canPlayAudioProgressively
import com.beykus.beygram.playback.growingAudioSource
import com.beykus.beygram.playback.isDirectProgressiveAudio
import com.beykus.beygram.playback.isMp4AudioMime
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.playback.messagePlaybackOrigin
import com.beykus.beygram.playback.playbackItem
import com.beykus.beygram.playback.playbackKey
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberAutoplayEligible
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.motion.rememberMotionInstant
import com.beykus.beygram.ui.motion.scrollToPageRespectingMotion
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import com.beykus.beygram.ui.components.TrafficUsageBadge
import com.beykus.beygram.ui.screens.playback.NowPlayingControls
import com.beykus.beygram.ui.screens.playback.ViewerNowPlayingColors
import com.beykus.beygram.ui.screens.playback.MusicPlaybackStatus
import com.beykus.beygram.ui.screens.playback.MusicPlayerLauncher
import com.beykus.beygram.ui.screens.playback.MUSIC_CARD_ARTWORK_DP
import com.beykus.beygram.ui.screens.playback.musicCardStatus
import com.beykus.beygram.ui.screens.playback.rememberMusicCardPlayback
import com.beykus.beygram.ui.screens.playback.rememberPlaybackFraction
import com.beykus.beygram.ui.text.resolve
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

internal fun MediaKind.label(context: Context): String = when (this) {
    MediaKind.Photo -> context.getString(R.string.media_kind_photo)
    MediaKind.Video -> context.getString(R.string.media_kind_video)
    MediaKind.Animation -> context.getString(R.string.media_kind_animation)
    MediaKind.Sticker -> context.getString(R.string.media_kind_sticker)
    MediaKind.Audio -> context.getString(R.string.media_kind_audio)
    MediaKind.Document -> context.getString(R.string.media_kind_file)
    MediaKind.Voice -> context.getString(R.string.media_kind_voice)
    MediaKind.VideoNote -> context.getString(R.string.media_kind_video_note)
}

@Composable internal fun formatMediaSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> stringResource(R.string.media_size_mb, bytes / 1048576.0)
    bytes > 0 -> stringResource(R.string.media_size_kb, (bytes / 1024).coerceAtLeast(1))
    else -> ""
}

internal fun duration(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

/** The visual state of the music bubble button, animated when the transport changes. */
private enum class MusicCardPlayVisual { Play, Pause, Replay, Download, Loading }

/** Status line under the track title. Only this line reads the download counter, so the card does not recompose per tick. */
@Composable
private fun MusicCardStatusLine(status: MusicPlaybackStatus, raw: State<MediaFileState>) {
    val palette = beyGramPalette()
    val progress = if (status == MusicPlaybackStatus.Downloading) raw.value.downloadProgress else 0f
    val text = musicCardStatusText(status, progress) ?: return
    Text(
        text,
        color = when (status) {
            MusicPlaybackStatus.Failed, MusicPlaybackStatus.Unavailable -> palette.danger
            MusicPlaybackStatus.Playing -> palette.accentInk
            else -> palette.textSecondary
        },
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/** Actual played fraction in the bubble; a leaf so the card does not read the 250 ms state stream itself. */
@Composable
private fun MusicCardProgress() {
    val fraction = rememberPlaybackFraction()
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp).height(2.dp),
        color = beyGramPalette().accent,
        trackColor = Color.Transparent
    )
}

@Composable
private fun musicCardStatusText(status: MusicPlaybackStatus, downloadProgress: Float): String? = when (status) {
    MusicPlaybackStatus.Downloading -> if (downloadProgress > 0f) {
        stringResource(R.string.music_card_downloading, (downloadProgress * 100f).roundToInt())
    } else {
        stringResource(R.string.music_card_downloading_unknown)
    }
    MusicPlaybackStatus.Buffering -> stringResource(R.string.music_card_buffering)
    MusicPlaybackStatus.Playing -> stringResource(R.string.music_card_playing)
    MusicPlaybackStatus.Paused -> stringResource(R.string.music_card_paused)
    MusicPlaybackStatus.Ended -> stringResource(R.string.music_card_ended)
    MusicPlaybackStatus.Failed -> stringResource(R.string.music_card_failed)
    MusicPlaybackStatus.NotDownloaded -> stringResource(R.string.music_card_not_downloaded)
    MusicPlaybackStatus.Unavailable -> stringResource(R.string.music_card_unavailable)
    MusicPlaybackStatus.Ready -> null
}

/** Longest-side decode limit for bubble and album images; larger decodes are the viewer's and skip the cache. */
internal const val BUBBLE_MAX_DECODE_DIMENSION = 1536

/**
 * Byte-budget LRU of decoded bubble images, so re-entering composition (scrolling, returning to the chat)
 * does not decode the file again. Viewer decodes above [MAX_CACHED_DIMENSION] bypass it.
 */
private object DecodedImageCache {
    const val MAX_CACHED_DIMENSION = BUBBLE_MAX_DECODE_DIMENSION
    private val cache = object : LruCache<Any, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: Any, value: Bitmap): Int = value.allocationByteCount
    }

    fun get(key: Any): Bitmap? = cache.get(key)

    fun put(key: Any, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

/** Минипревью TDLib ~40x40: кэш по числу записей, а не по байтам. Ключ — hashCode данных, при коллизии сверяем байты. */
private object MinithumbnailCache {
    private val cache = LruCache<Int, Pair<ByteArray, ImageBitmap>>(128)

    fun get(data: ByteArray): ImageBitmap? = cache.get(data.contentHashCode())?.takeIf { it.first.contentEquals(data) }?.second

    fun put(data: ByteArray, bitmap: ImageBitmap) {
        cache.put(data.contentHashCode(), data to bitmap)
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val MediaDecodeDispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(4)
private val albumThumbnailFlights = AlbumThumbnailDecodeFlights<AlbumThumbnailKey, Bitmap?>(
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + MediaDecodeDispatcher)
)

private suspend fun sharedAlbumBitmap(path: String, source: AlbumThumbnailSource, dimension: Int): Bitmap? {
    val file = File(path)
    fun versionKey(): AlbumThumbnailKey? = runCatching {
        val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
        if (!attrs.isRegularFile || attrs.size() <= 0) null
        else AlbumThumbnailKey(source, path, attrs.size(), attrs.lastModifiedTime(), dimension)
    }.getOrNull()
    val key = versionKey() ?: return null
    return albumThumbnailFlights.await(key) {
        DecodedImageCache.get(key) ?: runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), imageSizeListener(dimension))
        }.getOrNull()?.takeIf { versionKey() == key }?.also { DecodedImageCache.put(key, it) }
    }
}

private fun imageSizeListener(maxDimension: Int) = ImageDecoder.OnHeaderDecodedListener { decoder, info, _ ->
    val longest = maxOf(info.size.width, info.size.height)
    if (longest > maxDimension) decoder.setTargetSize(
        (info.size.width.toLong() * maxDimension / longest).toInt().coerceAtLeast(1),
        (info.size.height.toLong() * maxDimension / longest).toInt().coerceAtLeast(1)
    )
}

/**
 * Decode still artwork normally. Telegram GIFs are often MP4 animations: their thumbnails can be
 * missing, stale or non-image files. Only animation/video callers opt in to a bounded frame fallback.
 */
@Composable
internal fun LocalMediaImage(
    path: String,
    modifier: Modifier = Modifier,
    fit: Boolean = false,
    maxDimension: Int = 1024,
    contentDescriptionText: String? = null,
    allowVideoFrame: Boolean = false,
    fallbackVideoPath: String? = null,
    fallbackMinithumbnail: ByteArray? = null,
    /** False decodes only the first frame, so an animated image never starts an AnimatedImageDrawable. */
    animate: Boolean = true,
    cacheDecodedBitmap: Boolean = true,
    /** Eligible stills share one bounded decode; every caller still receives its own drawable. */
    sharedAlbumImage: AlbumThumbnailSource? = null,
    /** Optional caller-specific placeholder after a terminal decode failure, instead of the generic image error. */
    failurePlaceholder: (@Composable () -> Unit)? = null,
    /** Shown until the first decode, and under the drawable while it fades in. Null keeps the spinner. */
    placeholder: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    // A still frame has its own cache key, so it can never be taken for the animated drawable.
    val cacheKey = "$path#$maxDimension#$allowVideoFrame#$fallbackVideoPath" + (if (animate) "" else "#still")
    var failed by remember(cacheKey) { mutableStateOf(false) }
    val withinBudget = maxDimension <= DecodedImageCache.MAX_CACHED_DIMENSION
    val share = sharedAlbumImage?.takeIf { cacheDecodedBitmap && withinBudget && !animate && !allowVideoFrame }
    val cacheable = cacheDecodedBitmap && withinBudget && share == null
    val cached = remember(cacheKey) { if (cacheable) DecodedImageCache.get(cacheKey)?.let { BitmapDrawable(context.resources, it) } else null }
    val loaded by produceState<Drawable?>(cached, cacheKey, share, cacheable) {
        if (share != null) {
            val bitmap = withContext(MediaDecodeDispatcher) { sharedAlbumBitmap(path, share, maxDimension) }
            failed = bitmap == null
            value = bitmap?.let { BitmapDrawable(context.resources, it) }
            return@produceState
        }
        if (cached != null) { failed = false; value = cached; return@produceState }
        val result = withContext(MediaDecodeDispatcher) {
            val still = runCatching {
                val source = ImageDecoder.createSource(File(path))
                val sizeListener = imageSizeListener(maxDimension)
                if (animate) ImageDecoder.decodeDrawable(source, sizeListener)
                else BitmapDrawable(context.resources, ImageDecoder.decodeBitmap(source, sizeListener))
            }.getOrNull()
            still ?: if (allowVideoFrame) {
                listOfNotNull(path, fallbackVideoPath).distinct().firstNotNullOfOrNull { candidate ->
                    decodeVideoPosterFrame(candidate, maxDimension)
                }?.let { BitmapDrawable(context.resources, it) }
            } else null
        }
        failed = result == null
        if (cacheable && result is BitmapDrawable) DecodedImageCache.put(cacheKey, result.bitmap)
        value = result
    }
    // The drawable on screen stays until its replacement, the animated or still version of the same file, is decoded, so the
    // tile never goes blank in between. A tile that is reused for another file starts empty.
    val held = remember(path) { mutableStateOf<Drawable?>(null) }
    SideEffect { loaded?.let { held.value = it } }
    val drawable = loaded ?: held.value
    // An animated drawable runs only while it is shown as animated; leaving that state stops it at once.
    DisposableEffect(drawable, animate) {
        val animated = drawable as? AnimatedImageDrawable
        if (animate) animated?.start()
        onDispose { animated?.stop() }
    }
    // Fade in over the placeholder only when it is shown and nothing is cached or already on screen. A drawable kept on screen
    // while a new path decodes starts at full alpha, so it does not fade again; only an empty tile starts at 0.
    val fadeSpec = rememberMotionSpec(MotionToken.MicroFeedback)
    val reveal = remember(path) { Animatable(if (cached != null || placeholder == null || drawable != null) 1f else 0f) }
    // Keyed on the Animatable too, so a new path restarts the check; the seeded value above decides whether anything fades.
    LaunchedEffect(reveal, drawable != null) {
        if (drawable != null && reveal.value < 1f) {
            if (fadeSpec.isInstant) reveal.snapTo(1f) else reveal.animateTo(1f, fadeSpec.animationSpec())
        }
    }
    val fading by remember(reveal) { derivedStateOf { reveal.value < 1f } }
    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        if (placeholder != null && (drawable == null && !failed || drawable != null && fading)) placeholder()
        if (drawable is BitmapDrawable) {
            val bitmap = remember(drawable) { drawable.bitmap.asImageBitmap() }
            Image(
                bitmap = bitmap,
                contentDescription = contentDescriptionText,
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }
            )
        } else if (drawable != null) AndroidView(
            factory = { ImageView(it).apply { contentDescription = contentDescriptionText } },
            update = { view ->
                view.contentDescription = contentDescriptionText
                view.scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
                if (view.drawable !== drawable) view.setImageDrawable(drawable)
            }, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }
        )
        when {
            drawable != null -> Unit
            failed && allowVideoFrame && fallbackMinithumbnail != null ->
                MinithumbnailImage(fallbackMinithumbnail, Modifier.fillMaxSize())
            failed && allowVideoFrame ->
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.media_image_read_failed),
                    tint = Color.LightGray, modifier = Modifier.size(32.dp))
            failed && failurePlaceholder != null -> failurePlaceholder()
            failed -> Text(stringResource(R.string.media_image_read_failed), color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            placeholder == null -> CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            else -> Unit
        }
    }
}

/** MediaMetadataRetriever is only used after still-image decoding fails, never for each visible photo. */
private fun decodeVideoPosterFrame(
    path: String,
    maxDimension: Int,
    allowFullSizeFallback: Boolean = true,
): Bitmap? = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(path)
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: maxDimension
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: maxDimension
        val (frameWidth, frameHeight) = fitVideoPosterSize(width, height, maxDimension)
        retriever.getScaledFrameAtTime(
            0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, frameWidth, frameHeight
        ) ?: if (allowFullSizeFallback) retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) else null
    } finally {
        retriever.release()
    }
}.getOrNull()

/** One uncached, size-bounded frame from an own finalized recording while its export is pending. */
internal suspend fun decodePendingVideoNotePoster(path: String): ImageBitmap? =
    withContext(MediaDecodeDispatcher) {
        decodeVideoPosterFrame(path, maxDimension = 256, allowFullSizeFallback = false)?.asImageBitmap()
    }

/** Минипревью TDLib: крошечный JPEG, растянутый на весь кадр, поэтому выглядит размытым. Декодирование идёт вне UI-потока, результат кэшируется. */
@Composable
internal fun MinithumbnailImage(data: ByteArray, modifier: Modifier = Modifier, cacheDecodedBitmap: Boolean = true) {
    val cached = remember(data, cacheDecodedBitmap) { if (cacheDecodedBitmap) MinithumbnailCache.get(data) else null }
    val bitmap by produceState(cached, data, cacheDecodedBitmap) {
        // Переиспользованная строка не должна показывать минипревью предыдущего сообщения, пока идёт декодирование.
        value = cached
        if (cached != null) return@produceState
        val decoded = withContext(Dispatchers.Default) { runCatching { BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap() }.getOrNull() }
        if (cacheDecodedBitmap && decoded != null) MinithumbnailCache.put(data, decoded)
        value = decoded
    }
    bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier) }
}

/**
 * The ~40 px TDLib minithumbnail is shown as a soft low-frequency placeholder, not as stretched pixels.
 * Blur is a no-op below API 31.
 */
@Composable
internal fun SoftMinithumbnail(data: ByteArray, modifier: Modifier = Modifier, cacheDecodedBitmap: Boolean = true) {
    MinithumbnailImage(data, modifier.blur(12.dp, BlurredEdgeTreatment.Rectangle), cacheDecodedBitmap)
}

/** Soft minithumbnail as a [LocalMediaImage] placeholder slot, or null when there is no minithumbnail. */
internal fun softMinithumbnailSlot(data: ByteArray?, cacheDecodedBitmap: Boolean = true): (@Composable () -> Unit)? {
    if (data == null) return null
    val slot: @Composable () -> Unit = { SoftMinithumbnail(data, Modifier.fillMaxSize(), cacheDecodedBitmap) }
    return slot
}

/**
 * Longest-side decode size that covers a center-cropped box of [boxWidthPx]x[boxHeightPx] for a [mediaWidth]x[mediaHeight] source, in 256 px steps.
 */
internal fun bubbleDecodeDimension(mediaWidth: Int, mediaHeight: Int, boxWidthPx: Float, boxHeightPx: Float, fit: Boolean = false): Int {
    if (mediaWidth <= 0 || mediaHeight <= 0 || boxWidthPx <= 0f || boxHeightPx <= 0f) return 1024
    val widthScale = boxWidthPx / mediaWidth
    val heightScale = boxHeightPx / mediaHeight
    val scale = if (fit) minOf(widthScale, heightScale) else maxOf(widthScale, heightScale)
    val needed = kotlin.math.ceil(maxOf(mediaWidth, mediaHeight) * scale).toInt()
    return (((needed + 255) / 256) * 256).coerceIn(512, BUBBLE_MAX_DECODE_DIMENSION)
}

/** What the bubble shows before the full file: the downloaded preview at its own resolution, else the soft minithumbnail. */
@Composable
private fun MediaThumbnailLayer(
    media: MessageMedia,
    thumbnailPath: String?,
    modifier: Modifier,
    fit: Boolean = false,
    sharedImage: AlbumThumbnailSource? = null
) {
    val minithumbnail = media.minithumbnail
    when {
        thumbnailPath != null -> LocalMediaImage(
            thumbnailPath, modifier, fit = fit,
            allowVideoFrame = media.kind == MediaKind.Animation || media.kind == MediaKind.Video,
            fallbackMinithumbnail = minithumbnail,
            animate = false,
            sharedAlbumImage = sharedImage,
            placeholder = softMinithumbnailSlot(minithumbnail)
        )
        minithumbnail != null -> SoftMinithumbnail(minithumbnail, modifier)
    }
}

/** Кнопка загрузки поверх заглушки; пока файл грузится, вместо стрелки крутится индикатор. */
@Composable
private fun DownloadBadge(downloading: Boolean, contentDescription: String, onClick: () -> Unit) {
    val loadingLabel = stringResource(R.string.a11y_state_loading)
    Box(
        Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape)
            .clickable(enabled = !downloading, role = Role.Button, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                if (downloading) stateDescription = loadingLabel
            },
        contentAlignment = Alignment.Center
    ) {
        if (downloading) CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}

/** Строка, которая ждёт загрузки после нажатия на музыку или голосовое. Ждёт только последнее нажатое, и начинает играть только её строка, даже если такой же файл стоит в другом сообщении. */
internal val pendingPlaybackRow = mutableStateOf<Any?>(null)

/**
 * Repository-backed automatic download for shared UI. Provided once at the app root so every viewer
 * fallback routes automatic requests through the account's repository and keeps them cancellable.
 */
internal val LocalAutoDownloadFile = compositionLocalOf<((AutoDownloadRequest) -> Unit)?> { null }

private data class AudioPlaybackSource(val path: String, val growing: GrowingPlaybackSource?)

/**
 * Chooses a completed path or a growing prefix. Direct audio formats are accepted immediately;
 * MP4/M4A must be probed off the composition thread and only a positive result is retained.
 */
@Composable
private fun rememberAudioPlaybackSource(
    media: MessageMedia,
    readFile: () -> MediaFileState,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit
): AudioPlaybackSource? {
    if (media.kind != MediaKind.Audio && media.kind != MediaKind.Voice) return null
    // Read after the kind check: the progressive path needs the byte counters, other kinds must not subscribe to them.
    val file = readFile()
    file.localPath?.let { return AudioPlaybackSource(it, null) }
    val path = file.downloadPath ?: return null
    if (file.size <= 0L || file.downloadedPrefixBytes <= 0L) return null

    val build: (String) -> AudioPlaybackSource? = { selected ->
        growingAudioSource(
            state = file,
            fileId = media.fileId,
            mimeType = media.mimeType,
            observeFile = observeFile,
            onNeedMore = { downloadFile(media.fileId) },
            assumeSupported = true
        )?.let { AudioPlaybackSource(selected, it) }
    }
    if (isDirectProgressiveAudio(media.mimeType)) return build(path)
    if (!isMp4AudioMime(media.mimeType)) return null

    var probedPath by remember(media.fileId, path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, file.size, file.downloadedPrefixBytes) {
        if (probedPath != null) return@LaunchedEffect
        val streamable = withContext(Dispatchers.IO) {
            runCatching {
                canPlayAudioProgressively(media.mimeType, path, file.downloadedPrefixBytes)
            }.getOrDefault(false)
        }
        if (streamable) probedPath = path
    }
    val selected = probedPath ?: return null
    return build(selected)
}

/** Track keys whose cover is still being awaited. Process-wide, so repeated taps share one observer per track. */
private val artworkWaits: MutableSet<String> = ConcurrentHashMap.newKeySet()

@Composable
internal fun MediaPreview(
    media: MessageMedia,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onOpen: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onPlayed: () -> Unit = {},
    origin: PlaybackOrigin? = null,
    transcriptionRequestPending: Boolean = false,
    transcriptionRequestError: SpeechRecognitionFailure? = null,
    transcriptionRated: Boolean = false,
    onTranscribe: (() -> Unit)? = null,
    onRateTranscription: ((Boolean) -> Unit)? = null,
    speechRecognitionUi: SpeechRecognitionUi = SpeechRecognitionUi(),
    /** A per-message view-once attachment: conceal it until the viewer is opened, even outside secret chats. */
    viewOnce: Boolean = false,
    /** Repository-backed automatic download; when absent the same local policy gates [downloadFile]. */
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    /**
     * Opens the sticker's set. Without it a sticker tap does nothing: a sticker must never fall back to the generic
     * media viewer, which has no sticker actions of its own.
     */
    onStickerOpen: (() -> Unit)? = null,
    /** The chat may supply an ordered, lazily paged music queue instead of a standalone track. */
    onMusicPlay: ((PlaybackItem, Long?) -> Unit)? = null,
    /**
     * A play request from outside the row, for example a tap on the caption of a shared track. Each tap is a new
     * instance, so the same timecode can be requested twice. Its start position is in milliseconds.
     */
    externalPlay: AudioPlayRequest? = null,
    /** Selection mode is on: a tap on the bubble selects the message instead of opening it. */
    selectionActive: Boolean = false,
    mediaSize: DpSize? = null,
    localSpeech: LocalSpeechUi? = null,
    /** True only for an ordinary saveable single photo; protected content keeps its own decode. */
    allowSharedStillPhoto: Boolean = false,
) {
    // The bubble reads [file] and [thumb] without byte counters; progress is read only in deferred lambdas through the handles.
    val thumbId = media.thumbnailFileId ?: media.fileId
    val fileHandle = rememberMediaFile(media.fileId, observeFile)
    val file by fileHandle.content
    val thumbHandle = rememberMediaFile(thumbId, observeFile)
    val thumb by thumbHandle.content
    var revealed by remember(media.fileId) { mutableStateOf(!media.hasSpoiler) }
    val palette = beyGramPalette()
    val context = LocalContext.current
    val accountId = LocalPlaybackAccountId.current
    val localAutoDownload = LocalAutoDownloadFile.current
    val policySettings by remember(context, accountId) {
        AutoDownloadSettingsStore.getInstance(context.applicationContext, accountId).settings
    }.collectAsStateWithLifecycle()
    val policyNetwork by AutoDownloadNetworkStatus.network.collectAsStateWithLifecycle()
    LaunchedEffect(context) { AutoDownloadNetworkStatus.ensureStarted(context) }
    val autoDownload: (AutoDownloadRequest) -> Unit = autoDownloadFile ?: localAutoDownload ?: remember(context, downloadFile, accountId) {
        { request: AutoDownloadRequest ->
            AutoDownloadRuntime.request(context, request, downloadFile, accountId)
            Unit
        }
    }
    val isVisual = media.kind.isSingleVisualMedia()
    // A GIF in the bubble animates only after it has been on screen for the autoplay dwell time; until then its first frame shows.
    val autoplay = rememberAutoplayEligible(enabled = media.mimeType == "image/gif")
    // Секретное вложение в ленте не грузим и не показываем до открытия: превью иначе видно раньше просмотрщика.
    val concealed = media.isSecret || viewOnce
    val imageFile = if (concealed) null else if (media.mimeType.startsWith("image/")) file.localPath ?: thumb.localPath else if (thumbId != media.fileId) thumb.localPath else null
    // Telegram animations with no usable static thumbnail still have a video frame to display.
    val posterFile = imageFile ?: if (!concealed && media.kind == MediaKind.Animation) file.localPath else null
    // Reuse #1690's bounded flights for an ordinary still photo: equal account/file/version/size
    // requests share one immutable decode, including the thumbnail layer and repeated rows.
    val sharedFileSource = chatSinglePhotoSource(
        allowSharedStillPhoto, accountId, media.fileId, file.localPath, file, media, viewOnce
    )
    val sharedThumbSource = chatSinglePhotoSource(
        allowSharedStillPhoto, accountId, thumbId, thumb.localPath, thumb, media, viewOnce
    )
    val sharedPosterSource = when {
        posterFile == null -> null
        posterFile == file.localPath -> sharedFileSource
        posterFile == thumb.localPath -> sharedThumbSource
        else -> null
    }
    LaunchedEffect(thumbId, revealed, thumb.size, file.size, concealed, media.isSecret, media.isSecretChat, media.hasSpoiler, policySettings, policyNetwork) {
        if (concealed || media.isSecretChat) return@LaunchedEffect
        fun request(id: Int, kind: MediaKind, size: Long) = autoDownload(
            AutoDownloadRequest(
                fileId = id,
                kind = kind,
                sizeBytes = size,
                isSecret = media.isSecret,
                isSecretChat = media.isSecretChat,
                hasSpoiler = media.hasSpoiler && !revealed
            )
        )
        if (revealed && isVisual) {
            // The preview is a small photo of its own; the original photo follows the photo limit.
            if (thumbId != media.fileId) request(thumbId, MediaKind.Photo, thumb.size)
            if (media.mimeType.startsWith("image/")) request(media.fileId, MediaKind.Photo, file.size)
        }
        if (media.kind == MediaKind.Audio) {
            if (thumbId != media.fileId) request(thumbId, MediaKind.Photo, thumb.size)
            request(media.fileId, MediaKind.Audio, file.size)
        }
    }
    LaunchedEffect(media.fileId, thumb.localPath, accountId, origin) {
        if (media.kind == MediaKind.Audio && thumbId != media.fileId) {
            thumb.localPath?.let { PlaybackEngine.updateArtwork(media.playbackKey(accountId, origin), it) }
        }
    }
    // Музыка играет в общем плеере. Тап запускает файл или ставит на паузу; если файл ещё не загружен, сначала грузит его.
    val audioTitle = media.kind.label(context)
    val audioSource = rememberAudioPlaybackSource(media, { fileHandle.raw.value }, observeFile, downloadFile)
    val audioPath = audioSource?.path
    val partialGrowing = audioSource?.growing
    // Голосовое ждёт загрузки в своём пузыре, поэтому здесь ожидание относится только к музыке.
    val row = remember(media.fileId) { Any() }
    val waitingForAudio = media.kind == MediaKind.Audio && pendingPlaybackRow.value === row
    // The start asked for while the file is still downloading; the last tap wins, a plain row tap clears it.
    var pendingStartMs by remember(media.fileId) { mutableStateOf<Long?>(null) }
    fun playAudio(startMs: Long? = null) {
        pendingStartMs = startMs
        if (media.kind == MediaKind.Audio && thumbId != media.fileId && thumb.localPath == null && !media.isSecret) {
            // One wait per track: taps while the cover downloads must not stack observers. The process-scoped
            // observer keeps the player cover updated after this row leaves the composition.
            val key = media.playbackKey(accountId, origin)
            if (artworkWaits.add(key)) {
                (context.applicationContext as BeyGramApplication).applicationScope.launch {
                    try {
                        val downloaded = withTimeoutOrNull(90_000L) {
                            observeFile(thumbId).first { it.localPath != null }.localPath
                        }
                        downloaded?.let { PlaybackEngine.updateArtwork(key, it) }
                    } finally {
                        artworkWaits.remove(key)
                    }
                }
            }
            downloadFile(thumbId)
        }
        if (audioPath == null) { pendingPlaybackRow.value = row; downloadFile(media.fileId) }
        else {
            val item = media.playbackItem(audioPath, audioTitle, origin,
                artworkPath = if (thumbId != media.fileId) thumb.localPath else null, growing = partialGrowing, accountId = accountId, viewOnce = viewOnce)
            if (onMusicPlay != null && !item.systemPrivate) onMusicPlay(item, startMs) else startAudio(context, item, startMs)
            pendingStartMs = null
        }
    }
    LaunchedEffect(externalPlay) { externalPlay?.let { playAudio(it.startMs) } }
    // Нажатие до окончания загрузки запоминается: как только файл готов, он начинает играть. Ждёт только последнее нажатое.
    LaunchedEffect(audioPath, waitingForAudio) {
        if (waitingForAudio && audioPath != null) {
            pendingPlaybackRow.value = null
            val item = media.playbackItem(audioPath, audioTitle, origin,
                artworkPath = if (thumbId != media.fileId) thumb.localPath else null, growing = partialGrowing, accountId = accountId, viewOnce = viewOnce)
            val startMs = pendingStartMs
            pendingStartMs = null
            if (onMusicPlay != null && !item.systemPrivate) onMusicPlay(item, startMs) else startAudio(context, item, startMs)
        }
    }
    DisposableEffect(row) {
        onDispose { if (pendingPlaybackRow.value === row) pendingPlaybackRow.value = null }
    }
    if (media.kind == MediaKind.Voice) {
        VoiceBubble(media, file, downloadFile, onPlayed, onLongPress, origin,
            transcriptionRequestPending = transcriptionRequestPending,
            transcriptionRequestError = transcriptionRequestError,
            transcriptionRated = transcriptionRated,
            onTranscribe = onTranscribe,
            onRateTranscription = onRateTranscription,
            speechRecognitionUi = speechRecognitionUi,
            growing = partialGrowing, viewOnce = viewOnce, localSpeech = localSpeech)
        return
    }
    if (media.kind == MediaKind.VideoNote) {
        VideoNoteBubble(media, observeFile, downloadFile, onPlayed, onLongPress, origin = origin,
            transcriptionRequestPending = transcriptionRequestPending,
            transcriptionRequestError = transcriptionRequestError,
            transcriptionRated = transcriptionRated,
            onTranscribe = onTranscribe,
            onRateTranscription = onRateTranscription,
            speechRecognitionUi = speechRecognitionUi,
            autoDownloadFile = autoDownload, viewOnce = viewOnce, localSpeech = localSpeech)
        return
    }
    if (media.kind == MediaKind.Sticker) {
        StickerPreview(
            media, file, thumb, downloadFile,
            onOpen = onStickerOpen ?: {},
            onLongPress = onLongPress,
            autoDownloadFile = autoDownload,
            mediaSize = mediaSize
        )
        return
    }
    if (isVisual) {
        val ratio = if (media.width > 0 && media.height > 0) media.width.toFloat() / media.height else 1.5f
        val mediaLabel = media.kind.label(context)
        val openLabel = stringResource(R.string.a11y_media_open, mediaLabel)
        val downloadLabel = stringResource(R.string.a11y_media_download, mediaLabel)
        val spoilerLabel = stringResource(R.string.media_spoiler_hint)
        val reduced = systemReducedMotion()
        val longPressLabel = stringResource(R.string.a11y_message_actions)
        val viewOnceLabel = stringResource(R.string.media_view_once_label)
        val viewOnceHint = stringResource(R.string.media_view_once_hint, mediaLabel)
        // Full file not here yet: the downloaded preview is shown at its own resolution until it arrives, with the download button on top.
        val awaitingFile = revealed && !concealed && file.localPath == null
        val previewSize = mediaSize ?: DpSize(244.dp, (244 / ratio).coerceIn(120f, 280f).dp)
        val fit = mediaSize != null
        val density = LocalDensity.current
        // Decode size for the full image: covers the crop box, so bubbles never decode 1024 px for a small box.
        val decodeDimension = remember(media.width, media.height, previewSize, density.density, fit, media.kind, media.mimeType) {
            val cover = with(density) { bubbleDecodeDimension(media.width, media.height, previewSize.width.toPx(), previewSize.height.toPx(), fit) }
            // Animated drawables are not cached and hold every frame at this size, so they keep the old 1024 limit.
            if (media.mimeType == "image/gif" || media.kind == MediaKind.Animation) minOf(cover, 1024) else cover
        }
        Box(
            Modifier.size(previewSize)
                .background(palette.disabled)
                .combinedClickable(
                    onClickLabel = if (viewOnce) viewOnceLabel else if (revealed) openLabel else spoilerLabel,
                    onLongClickLabel = longPressLabel,
                    onClick = { if (viewOnce || revealed) onOpen() else revealed = true },
                    onLongClick = onLongPress
                ).then(autoplay.modifier),
            contentAlignment = Alignment.Center
        ) {
            if (viewOnce) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Text(
                        viewOnceHint,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            } else if (awaitingFile) {
                MediaThumbnailLayer(
                    media, thumb.localPath, Modifier.fillMaxSize(), fit = fit, sharedImage = sharedThumbSource
                )
            } else if (revealed && posterFile != null) LocalMediaImage(
                posterFile, Modifier.fillMaxSize(),
                maxDimension = decodeDimension,
                fit = fit,
                allowVideoFrame = media.kind == MediaKind.Animation || media.kind == MediaKind.Video,
                fallbackVideoPath = if (posterFile != file.localPath) file.localPath else null,
                fallbackMinithumbnail = media.minithumbnail,
                animate = autoplay.eligible.value,
                sharedAlbumImage = sharedPosterSource,
                // Without a preview or minithumbnail there is nothing to hold, so the spinner stays.
                placeholder = if (posterFile != thumb.localPath && (thumb.localPath != null || media.minithumbnail != null)) {
                    val layer: @Composable () -> Unit = {
                        MediaThumbnailLayer(
                            media, thumb.localPath, Modifier.fillMaxSize(), fit = fit, sharedImage = sharedThumbSource
                        )
                    }
                    layer
                } else softMinithumbnailSlot(media.minithumbnail)
            )
            if (!viewOnce) {
                AnimatedVisibility(
                    visible = !revealed,
                    enter = EnterTransition.None,
                    exit = if (reduced) ExitTransition.None else fadeOut(tween(180)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    SafeSpoilerOverlay(seed = media.fileId, modifier = Modifier.fillMaxSize())
                }
                if (revealed) {
                    if (awaitingFile) DownloadBadge(downloading = file.isDownloading, contentDescription = downloadLabel, onClick = { downloadFile(media.fileId) })
                    else if (posterFile == null || media.kind == MediaKind.Video || media.kind == MediaKind.Animation || media.mimeType.startsWith("video/")) {
                        val isVideo = media.kind == MediaKind.Video || media.kind == MediaKind.Animation || media.mimeType.startsWith("video/")
                        Icon(if (isVideo) Icons.Rounded.PlayArrow else Icons.Rounded.Download, contentDescription = null, tint = Color.White,
                            modifier = Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(10.dp))
                    }
                }
                if (revealed && (media.kind != MediaKind.Photo || !fit)) Text(
                    media.kind.label(context) + if (media.durationSeconds > 0) " · ${duration(media.durationSeconds)}" else "",
                    color = Color.White, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).background(Color.Black.copy(alpha = 0.5f), styledShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
            if (file.isDownloading || file.isUploading) LinearProgressIndicator(
                progress = { fileHandle.raw.value.transferProgress() },
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)
            )
        }
    } else if (media.kind == MediaKind.Audio) {
        val playbackKey = remember(media.fileId, accountId, origin) { media.playbackKey(accountId, origin) }
        val card = rememberMusicCardPlayback(playbackKey)
        val status = musicCardStatus(
            playback = card,
            isDownloading = file.isDownloading,
            waitingForDownload = waitingForAudio,
            hasPlayableSource = audioPath != null,
            downloadFailed = file.error != null
        )
        val title = media.title.ifBlank { media.fileName.ifBlank { stringResource(R.string.media_kind_audio) } }
        val artist = media.performer.trim()
        val cover = if (thumbId != media.fileId) thumb.localPath else null
        val meta = listOfNotNull(
            duration(media.durationSeconds).takeIf { media.durationSeconds > 0 },
            formatMediaSize(file.size).takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        val playLabel = when {
            status == MusicPlaybackStatus.Downloading || status == MusicPlaybackStatus.NotDownloaded ->
                stringResource(R.string.music_card_play_download)
            status == MusicPlaybackStatus.Unavailable -> stringResource(R.string.music_card_play_download)
            status == MusicPlaybackStatus.Failed -> stringResource(R.string.player_retry)
            status == MusicPlaybackStatus.Ended -> stringResource(R.string.player_replay)
            card.playing || card.intentPlaying -> stringResource(R.string.common_pause)
            else -> stringResource(R.string.common_play)
        }
        val openLabel = stringResource(R.string.player_mini_open)
        val longPressLabel = stringResource(R.string.a11y_message_actions)
        val playSpec = rememberMotionSpec(MotionToken.MicroFeedback)
        Row(
            Modifier.widthIn(max = 280.dp).fillMaxWidth().clip(styledShape(12.dp))
                .combinedClickable(
                    onClickLabel = if (card.isCurrent) openLabel else playLabel,
                    onLongClickLabel = longPressLabel,
                    onClick = { if (card.isCurrent) MusicPlayerLauncher.open() else playAudio() },
                    onLongClick = onLongPress
                )
                .padding(top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(
                artworkPath = cover,
                audioPath = audioPath,
                modifier = Modifier.size(MUSIC_CARD_ARTWORK_DP.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                cornerRadius = 10.dp,
                border = palette.divider.copy(alpha = 0.55f)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    artist.ifBlank { meta },
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (artist.isNotBlank() && meta.isNotBlank()) {
                        Text(meta, color = palette.textSecondary, fontSize = 11.sp, maxLines = 1)
                    }
                    // musicCardStatusText is null only for Ready.
                    if (status != MusicPlaybackStatus.Ready) {
                        if (artist.isNotBlank() && meta.isNotBlank()) {
                            Text(" · ", color = palette.textSecondary, fontSize = 11.sp)
                        }
                        MusicCardStatusLine(status, fileHandle.raw)
                    }
                }
                if (file.isDownloading || file.isUploading) {
                    LinearProgressIndicator(
                        progress = { fileHandle.raw.value.transferProgress() },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    )
                } else if (card.isCurrent) {
                    MusicCardProgress()
                }
            }
            IconButton(
                onClick = { playAudio() },
                modifier = Modifier.size(48.dp).semantics { contentDescription = playLabel }
            ) {
                val visual = when {
                    status == MusicPlaybackStatus.Downloading -> MusicCardPlayVisual.Loading
                    status == MusicPlaybackStatus.Buffering -> MusicCardPlayVisual.Pause
                    status == MusicPlaybackStatus.NotDownloaded -> MusicCardPlayVisual.Download
                    status == MusicPlaybackStatus.Failed || status == MusicPlaybackStatus.Ended -> MusicCardPlayVisual.Replay
                    status == MusicPlaybackStatus.Unavailable -> MusicCardPlayVisual.Download
                    card.playing || card.intentPlaying -> MusicCardPlayVisual.Pause
                    else -> MusicCardPlayVisual.Play
                }
                Crossfade(
                    targetState = visual,
                    animationSpec = playSpec.animationSpec(),
                    label = "musicCardButton"
                ) { shown ->
                    when (shown) {
                        MusicCardPlayVisual.Loading -> CircularProgressIndicator(
                            Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent
                        )
                        MusicCardPlayVisual.Download -> Icon(
                            Icons.Rounded.Download,
                            null,
                            tint = palette.accentInk
                        )
                        MusicCardPlayVisual.Replay -> Icon(
                            Icons.Rounded.Replay,
                            null,
                            tint = palette.accentInk
                        )
                        MusicCardPlayVisual.Pause -> Icon(
                            Icons.Rounded.Pause,
                            null,
                            tint = palette.accentInk
                        )
                        MusicCardPlayVisual.Play -> Icon(
                            Icons.Rounded.PlayArrow,
                            null,
                            tint = palette.accentInk
                        )
                    }
                }
                if (status == MusicPlaybackStatus.Buffering && card.intentPlaying) {
                    CircularProgressIndicator(
                        Modifier.size(32.dp),
                        strokeWidth = 1.5.dp,
                        color = palette.accent.copy(alpha = 0.5f)
                    )
                }
            }
            IconButton(onClick = onOpen, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.media_more_actions), tint = palette.textSecondary)
            }
        }
    } else if (isBgMusicDocument(media)) {
        BgMusicChatDocument(
            media = media,
            file = fileHandle.raw.value,
            downloadFile = downloadFile,
            selectionActive = selectionActive,
            onOpen = onOpen,
            onLongPress = onLongPress,
            fallback = { DocumentRow(media, fileHandle, onOpen, onLongPress) },
        )
    } else {
        DocumentRow(media, fileHandle, onOpen, onLongPress)
    }
}

/** A file in the chat bubble: its name, size and download progress. The row is opened through [onOpen]. */
@Composable
private fun DocumentRow(media: MessageMedia, fileHandle: MediaFileHandle, onOpen: () -> Unit, onLongPress: (() -> Unit)?) {
    val file by fileHandle.content
    val context = LocalContext.current
    val palette = beyGramPalette()
    val mediaLabel = media.kind.label(context)
    val openLabel = stringResource(R.string.a11y_media_open, mediaLabel)
    val longPressLabel = stringResource(R.string.a11y_message_actions)
    Row(Modifier.widthIn(max = 244.dp).fillMaxWidth().clip(styledShape(12.dp))
        .combinedClickable(onClickLabel = openLabel, onLongClickLabel = longPressLabel, onClick = onOpen, onLongClick = onLongPress)
        .padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.InsertDriveFile, contentDescription = null, tint = palette.accentInk,
            modifier = Modifier.size(44.dp).background(palette.accentSoft, CircleShape).padding(10.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(media.fileName.ifBlank { stringResource(R.string.media_kind_file) }, color = palette.textPrimary, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(formatMediaSize(file.size) + if (media.durationSeconds > 0) " · " + duration(media.durationSeconds) else "",
                color = palette.textSecondary, fontSize = 13.sp)
            if (file.isDownloading || file.isUploading) LinearProgressIndicator(
                progress = { fileHandle.raw.value.transferProgress() },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}

/** Действия над сообщением чата в просмотрщике; не передаётся, если вложение открыто не из чата. */
internal class MediaViewerActions(
    val canForward: Boolean, val canEdit: Boolean, val canDelete: Boolean,
    val onForward: () -> Unit, val onEdit: () -> Unit, val onDelete: () -> Unit
)

/** Вложение в листаемом просмотрщике; [messageId] нужен для отметки «просмотрено» и действий над сообщением.
 * [chatId] keeps the same account/chat/message playback identity when an audio/voice item is opened from its bubble. */
internal data class MediaViewerItem(
    val messageId: Long,
    val media: MessageMedia,
    val viewOnce: Boolean = false,
    val chatId: Long? = null,
    val caption: String = "",
    /** Enabled only for ordinary incoming photos in a non-expiring, unprotected chat. */
    val livePhotoAllowed: Boolean = false
)

private val noLivePhotoFileState = MutableStateFlow(MediaFileState(0)).asStateFlow()

/** Фото и видео листаются вместе, и счётчик «N из M» считает их тоже вместе. */
internal val viewerSwipeKinds = setOf(MediaKind.Photo, MediaKind.Video)

/**
 * [pages] листаются слева направо, от самого раннего; [selectedId] — вложение, которое показано сейчас.
 * [canExport] разрешает сохранить файл и передать его наружу; Telegram запрещает это в защищённых чатах.
 * [confirmExport] заново проверяет право на сообщение перед каждым действием с файлом: кнопки могут показывать прошлый ответ.
 * Без него проверки нет, так открывается фото профиля, которое не относится к сообщению.
 * [onShowInChat] не передаётся, если просмотр открыт не из чата.
 */
@Composable
internal fun MediaViewer(
    pages: List<MediaViewerItem>, selectedId: Long, onSelect: (Long) -> Unit,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, onViewed: (Long) -> Unit, onClose: () -> Unit,
    title: String? = null, subtitle: String? = null, canExport: Boolean = true, confirmExport: suspend (Long) -> Boolean = { true },
    actions: MediaViewerActions? = null, onShowInChat: ((Long) -> Unit)? = null,
    extraFooter: (@Composable () -> Unit)? = null,
    /** For profile galleries prefetch only thumbnails of adjacent pages, not full originals. */
    fullFileOnlyWhenActive: Boolean = false,
    /** Repository-backed automatic download; when absent the same local policy gates [downloadFile]. */
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    /** Screen bounds of the tapped thumbnail. When set, the page grows out of it and returns there on close. */
    originBounds: Rect? = null,
    /** Keep the entire viewer window protected, even when every page is ordinary media. */
    forceSecure: Boolean = false,
    /** Range-aware playback: verifies bytes per position and points TDLib's window at what the player reads. */
    playbackCoordinator: UserRangeCoordinator? = null
) {
    // The source can shrink asynchronously while LazyLayout still holds indices from the previous frame.
    // Keep the count, keys and content aligned to the same immutable snapshot for this composition.
    val currentPages = pages.toList()
    if (currentPages.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val pageIds = currentPages.map { it.messageId }
    val selectedIndex = mediaViewerSelectedIndex(pageIds, selectedId)
    val shown = currentPages[selectedIndex]
    // A spoiler page stays hidden until the user reveals that page; swiping to a neighbour does not reveal it.
    var revealedSpoilers by remember { mutableStateOf(emptySet<Long>()) }
    val pagerState = rememberPagerState(initialPage = selectedIndex) { currentPages.size }
    // Pager keys already preserve media identity across gallery page inserts/reorders.
    // Never scroll on pageIds changes: currentPage can advance during a drag while
    // selectedId still describes settledPage, and forcing it back cancels the gesture.
    LaunchedEffect(pageIds) {
        if (selectedId !in pageIds) {
            val survivingId = pageIds.getOrNull(pagerState.settledPage) ?: pageIds.first()
            onSelect(survivingId)
        }
    }
    // Only an actual selection change (e.g. opening a different thumbnail) may
    // correct the page. Do not override an active user gesture.
    LaunchedEffect(selectedId) {
        val target = mediaViewerSelectedIndex(pageIds, selectedId)
        if (mediaViewerShouldScrollToSelection(pagerState.isScrollInProgress, pagerState.settledPage, target)) {
            pagerState.scrollToPage(target)
        }
    }
    // Changes to pageIds are *not* user selection events: older media may prepend
    // pages while the pager is still restoring its anchor by stable item key.
    // Publish a new selection only after an actual scrolling session ends.
    var wasScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.isScrollInProgress) {
        if (pagerState.isScrollInProgress) {
            wasScrolling = true
        } else if (wasScrolling) {
            wasScrolling = false
            val settled = pageIds.getOrNull(pagerState.settledPage)
            if (settled != null && settled != selectedId && selectedId in pageIds) onSelect(settled)
        }
    }
    val safeSettledPage = pagerState.settledPage.coerceIn(0, currentPages.lastIndex)
    // The secure flag must correspond to the actually visible media, not to a stale position.
    val settledMedia = currentPages[safeSettledPage].media
    val settledViewOnce = currentPages[safeSettledPage].viewOnce
    val shownFile by remember(shown.media.fileId) { observeFile(shown.media.fileId) }.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val accountId = LocalPlaybackAccountId.current
    val localAutoDownload = LocalAutoDownloadFile.current
    val autoDownload: (AutoDownloadRequest) -> Unit = autoDownloadFile ?: localAutoDownload ?: remember(context, downloadFile, accountId) {
        { request: AutoDownloadRequest ->
            AutoDownloadRuntime.request(context, request, downloadFile, accountId)
            Unit
        }
    }
    val scope = rememberCoroutineScope()
    var externalError by remember { mutableStateOf<String?>(null) }
    var fileNotice by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    // Панель возвращается при каждом переходе: иначе после скрытия на фото нельзя вернуть действия на видео или файле.
    LaunchedEffect(pagerState.settledPage) { controlsVisible = true }
    val touchExploration = rememberTouchExplorationEnabled()
    // Restoring chrome when TalkBack is toggled on after auto-hide ensures assistive arrows/zoom are immediately reachable.
    LaunchedEffect(touchExploration) { if (touchExploration) controlsVisible = true }
    val hasMousePointer = rememberHasMousePointer()
    val configuration = LocalConfiguration.current
    val hasNonTouchNavigation = hasMousePointer ||
        configuration.keyboard != Configuration.KEYBOARD_NOKEYS ||
        configuration.navigation == Configuration.NAVIGATION_DPAD ||
        configuration.navigation == Configuration.NAVIGATION_TRACKBALL ||
        configuration.navigation == Configuration.NAVIGATION_WHEEL
    val showAssistiveControls = MediaViewerPolicy.shouldShowNavigationControls(
        touchExploration = touchExploration,
        smallestScreenWidthDp = configuration.smallestScreenWidthDp,
        hasNonTouchNavigation = hasNonTouchNavigation
    )
    val isStillImage = shown.media.mimeType.startsWith("image/") && shown.media.kind != MediaKind.Sticker
    // A spoiler that is still hidden cannot be shared, saved or opened in another app, even when its file is already on disk.
    val shownHidden = shown.media.hasSpoiler && !shown.media.isSecret && shown.messageId !in revealedSpoilers
    val exportPath = if (canExport && !shown.media.isSecret && !shown.viewOnce && !shownHidden) shownFile.localPath else null
    // Use a conflated channel instead of Compose state so continuous pinch/pan gestures reset the idle
    // timer without recomposing MediaViewer on every pointer frame.
    val interactionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(
        pagerState.settledPage,
        controlsVisible,
        menuOpen,
        touchExploration,
        shownHidden,
        shownFile.localPath != null,
        isStillImage
    ) {
        if (!MediaViewerPolicy.shouldAutoHideControls(
                isStillImage = isStillImage,
                controlsVisible = controlsVisible,
                menuOpen = menuOpen,
                touchExploration = touchExploration,
                spoilerHidden = shownHidden,
                fileReady = shownFile.localPath != null
            )
        ) {
            return@LaunchedEffect
        }
        interactionChannel.trySend(Unit)
        interactionChannel.receiveAsFlow().collectLatest {
            delay(3600L)
            controlsVisible = false
        }
    }
    // Кнопки могут показывать право, пришедшее для соседнего вложения, поэтому каждое действие сверяет право заново.
    fun exportIfAllowed(messageId: Long, action: suspend () -> String?) {
        scope.launch { fileNotice = if (confirmExport(messageId)) action() else context.getString(R.string.media_export_denied) }
    }
    fun openExternal(item: MediaViewerItem, path: String) {
        scope.launch {
            if (!confirmExport(item.messageId)) { externalError = context.getString(R.string.media_export_denied); return@launch }
            externalError = openExternalMedia(context, path, item.media.mimeType)
            if (externalError == null) onViewed(item.messageId)
        }
    }
    // Open and close both fade. The page grows from the tapped thumbnail when its bounds are known, otherwise from 96%
    // at full intensity. The close waits for the exit before it
    // calls onClose, so the dialog leaves the tree only after it has animated out. Off and reduced motion start shown.
    val viewerSpec = rememberMotionSpec(MotionToken.MediaExpand)
    val chromeSpec = viewerSpec
    val chromeMotionInstant = rememberMotionInstant(MotionToken.MediaExpand)
    val palette = beyGramPalette()
    var viewerShown by remember { mutableStateOf(viewerSpec.isInstant) }
    var viewerClosing by remember { mutableStateOf(false) }
    // Read only inside graphicsLayer so continuous vertical drags never recompose MediaViewer.
    val dismissFractionState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(pagerState.settledPage) { dismissFractionState.floatValue = 0f }
    LaunchedEffect(Unit) { viewerShown = true }
    val viewerProgress by animateFloatAsState(if (viewerShown) 1f else 0f, viewerSpec.animationSpec<Float>(), label = "mediaViewerProgress")
    fun requestClose() {
        if (viewerClosing) return
        viewerClosing = true
        viewerShown = false
        scope.launch {
            delay(viewerSpec.durationMillis.toLong())
            onClose()
        }
    }
    val hasPrimaryBottomActions = (actions != null && actions.canForward) || exportPath != null
    val shownCaption = if (!shownHidden) shown.caption.trim() else ""
    val reserveNonStillFooter = !isStillImage && (actions != null || canExport)
    val density = LocalDensity.current
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var bottomOverlayHeightPx by remember { mutableIntStateOf(0) }
    val zoomControlsBottomPadding = if (isStillImage && controlsVisible && bottomOverlayHeightPx > 0) {
        with(density) { bottomOverlayHeightPx.toDp() } + 12.dp
    } else 16.dp
    val hasOverflowActions = (actions != null && (actions.canEdit || actions.canDelete)) || exportPath != null || onShowInChat != null
    val captionScroll = key(shown.messageId) { rememberScrollState() }
    LaunchedEffect(captionScroll.isScrollInProgress) {
        while (captionScroll.isScrollInProgress) {
            interactionChannel.trySend(Unit)
            delay(500L)
        }
    }
    val captionBox: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxWidth()
                .background(if (isStillImage) Color(0xB3070B10) else Color(0xCC070B10))
                .heightIn(max = 120.dp)
                .verticalScroll(captionScroll)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = shownCaption,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 19.sp
            )
        }
    }
    val bottomChromeContent: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .background(if (isStillImage) Color(0xB3070B10) else Color.Transparent)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (exportPath != null) ViewerAction(stringResource(R.string.common_save), Icons.Rounded.Download, Color.White) {
                exportIfAllowed(shown.messageId) { withContext(Dispatchers.IO) { saveToDevice(context, exportPath, shown.media) } }
            }
            if (exportPath != null) ViewerAction(stringResource(R.string.common_share), Icons.Rounded.Share, Color.White) {
                exportIfAllowed(shown.messageId) { shareMedia(context, exportPath, shown.media.mimeType) }
            }
            if (actions != null && actions.canForward) ViewerAction(stringResource(R.string.media_action_forward), Icons.AutoMirrored.Rounded.Forward, Color.White, onClick = actions.onForward)
        }
    }
    Dialog(onDismissRequest = ::requestClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = if (MediaViewerPolicy.secureWhileShowing(settledMedia, settledViewOnce, forceSecure)) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        // Верхняя панель и нижние действия на фото лежат поверх страницы: тап по картинке или idle их прячет, крестик закрытия остаётся доступным.
        // На видео/аудио нижние действия стоят под страницей, чтобы не перекрывать полосу перемотки плеера.
        val pageSize = LocalWindowInfo.current.containerSize
        var mediaBounds by remember { mutableStateOf<Rect?>(null) }
        var viewportBounds by remember { mutableStateOf<Rect?>(null) }
        // Read in the draw phase, so backdrop, media, and chrome animate per frame without recomposing.
        Box(Modifier.fillMaxSize().onGloballyPositioned { viewportBounds = it.mediaScreenBounds() }) {
            // Separate backdrop so interactive vertical swipe fades the background without distorting the opening transform.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = viewerProgress * mediaViewerDismissBackdropAlpha(dismissFractionState.floatValue) }
                    .background(Color(0xFF070B10))
            )
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onGloballyPositioned { coords -> mediaBounds = coords.mediaScreenBounds() }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val transform = mediaViewerTransform(
                                    origin = originBounds,
                                    pageWidth = pageSize.width.toFloat(),
                                    pageHeight = pageSize.height.toFloat(),
                                    travel = (1f - viewerProgress) * viewerSpec.intensity,
                                    target = mediaBounds,
                                    viewport = viewportBounds
                                )
                                alpha = viewerProgress
                                scaleX = transform.scale
                                scaleY = transform.scale
                                translationX = transform.offsetX
                                translationY = transform.offsetY
                                val cornerPx = transform.cornerRadiusDp.dp.toPx()
                                if (cornerPx > 0.5f) {
                                    clip = true
                                    shape = RoundedCornerShape(cornerPx)
                                } else {
                                    clip = false
                                }
                            },
                        key = { index -> mediaViewerPageKey(pageIds, index) }
                    ) { page ->
                        // Compose may request an index belonging to the preceding page count during an update.
                        // Never index the backing list until this page exists in our current snapshot.
                        currentPages.getOrNull(page)?.let { item ->
                            MediaViewerPage(item, observeFile, downloadFile, autoDownload, playbackCoordinator, canExport = canExport, active = page == safeSettledPage,
                                fullFileOnlyWhenActive = fullFileOnlyWhenActive, forceSecure = forceSecure,
                                revealed = item.messageId in revealedSpoilers, onReveal = { revealedSpoilers += item.messageId },
                                onOpenFile = { path -> openExternal(item, path) }, onViewed = onViewed,
                                onDismiss = ::requestClose, onToggleControls = { controlsVisible = !controlsVisible },
                                onDismissProgress = { fraction -> if (page == safeSettledPage && !viewerClosing) dismissFractionState.floatValue = fraction },
                                showZoomControls = showAssistiveControls && controlsVisible && page == safeSettledPage,
                                zoomControlsBottomPadding = zoomControlsBottomPadding,
                                onUserInteraction = { interactionChannel.trySend(Unit) })
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .onSizeChanged { topBarHeightPx = it.height }
                            .graphicsLayer { alpha = viewerProgress * (1f - dismissFractionState.floatValue * 2f).coerceIn(0f, 1f) }
                            .background(if (controlsVisible) Color(0xB3070B10) else Color.Transparent)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = ::requestClose,
                            modifier = if (!controlsVisible) Modifier.background(Color(0x66070B10), CircleShape) else Modifier
                        ) { Icon(Icons.Rounded.Close, stringResource(R.string.common_close), tint = Color.White) }
                        if (controlsVisible) {
                            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Text(title ?: shown.media.fileName.ifBlank { shown.media.kind.label(context) }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val counter = if (currentPages.size > 1) "${safeSettledPage + 1} / ${currentPages.size}" else null
                                val subtitleLine = listOfNotNull(counter, subtitle?.takeIf { it.isNotBlank() }).joinToString(" · ")
                                if (subtitleLine.isNotEmpty()) {
                                    Text(subtitleLine, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                // Read-only traffic line for the selected file. Secret, view-once and hidden-spoiler
                                // pages keep their existing presentation and never show download details.
                                if (shownFile.isDownloading && !shown.media.isSecret && !shown.media.isSecretChat && !shown.viewOnce && !shownHidden) {
                                    TrafficUsageBadge(
                                        accountId = accountId,
                                        fileId = shown.media.fileId,
                                        downloadedBytes = shownFile.downloadedBytes,
                                        totalBytes = shownFile.size,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                            if (hasOverflowActions) Box {
                                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.media_more_actions), tint = Color.White) }
                                BeyGramPopover(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (actions != null && actions.canEdit) BeyGramPopoverItem(
                                        text = stringResource(R.string.common_edit),
                                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                        onClick = { menuOpen = false; actions.onEdit() }
                                    )
                                    if (exportPath != null) BeyGramPopoverItem(
                                        text = stringResource(R.string.media_open_in_other_app),
                                        onClick = { menuOpen = false; openExternal(shown, exportPath) }
                                    )
                                    if (onShowInChat != null) BeyGramPopoverItem(
                                        text = stringResource(R.string.media_show_in_chat),
                                        onClick = { menuOpen = false; onShowInChat(shown.messageId) }
                                    )
                                    if (actions != null && actions.canDelete) BeyGramPopoverItem(
                                        text = stringResource(R.string.common_delete),
                                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = palette.danger) },
                                        danger = true,
                                        onClick = { menuOpen = false; actions.onDelete() }
                                    )
                                }
                            }
                        } else Spacer(Modifier.weight(1f))
                    }
                    // Кнопки листания показываются для TalkBack, клавиатуры/мыши и планшетов; на сенсорном телефоне фото остаётся свободным от стрелок.
                    if (showAssistiveControls && controlsVisible && currentPages.size > 1) {
                        IconButton(
                            onClick = { scope.launch { pagerState.scrollToPageRespectingMotion(safeSettledPage - 1, motionInstant = chromeMotionInstant) } },
                            enabled = safeSettledPage > 0,
                            modifier = Modifier.align(Alignment.CenterStart).padding(8.dp).graphicsLayer { alpha = viewerProgress * (1f - dismissFractionState.floatValue * 2f).coerceIn(0f, 1f) }.background(Color(0x80070B10), CircleShape)
                        ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.media_previous), tint = Color.White.copy(alpha = if (safeSettledPage > 0) 1f else 0.3f)) }
                        IconButton(
                            onClick = { scope.launch { pagerState.scrollToPageRespectingMotion(safeSettledPage + 1, motionInstant = chromeMotionInstant) } },
                            enabled = safeSettledPage < currentPages.lastIndex,
                            modifier = Modifier.align(Alignment.CenterEnd).padding(8.dp).graphicsLayer { alpha = viewerProgress * (1f - dismissFractionState.floatValue * 2f).coerceIn(0f, 1f) }.background(Color(0x80070B10), CircleShape)
                        ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.media_next), tint = Color.White.copy(alpha = if (safeSettledPage < currentPages.lastIndex) 1f else 0.3f)) }
                    }
                    if (!isStillImage && shownCaption.isNotEmpty()) {
                        // Video/audio player controls occupy the bottom of the frame, so place non-still captions under the top bar.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = controlsVisible,
                            enter = chromeSpec.fadeEnter(),
                            exit = chromeSpec.fadeExit(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = with(density) { topBarHeightPx.toDp() })
                                .graphicsLayer { alpha = viewerProgress * (1f - dismissFractionState.floatValue * 2f).coerceIn(0f, 1f) }
                        ) {
                            captionBox()
                        }
                    }
                    if (isStillImage && (hasPrimaryBottomActions || shownCaption.isNotEmpty())) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = controlsVisible,
                            enter = chromeSpec.fadeEnter(),
                            exit = chromeSpec.fadeExit(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .graphicsLayer { alpha = viewerProgress * (1f - dismissFractionState.floatValue * 2f).coerceIn(0f, 1f) }
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { bottomOverlayHeightPx = it.height }
                            ) {
                                if (shownCaption.isNotEmpty()) captionBox()
                                if (hasPrimaryBottomActions) bottomChromeContent()
                            }
                        }
                    } else {
                        bottomOverlayHeightPx = 0
                    }
                }
                if (reserveNonStillFooter || externalError != null || fileNotice != null || extraFooter != null) {
                    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = viewerProgress }) {
                        if (reserveNonStillFooter) {
                            if (controlsVisible) Box(Modifier.graphicsLayer { alpha = (1f - dismissFractionState.floatValue * 2f).coerceIn(0f, 1f) }) { bottomChromeContent() }
                            else Box(Modifier.fillMaxWidth().heightIn(min = 64.dp))
                        }
                        externalError?.let { Text(it, color = Color(0xFFFFBE9D), modifier = Modifier.padding(16.dp).errorAnnouncement()) }
                        fileNotice?.let { Text(it, color = Color.LightGray, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).errorAnnouncement()) }
                        extraFooter?.invoke()
                    }
                }
            }
        }
    }
}

/** Одна страница просмотрщика. [active] — страница, которую сейчас видно целиком: только её видео и аудио играют, только она отмечается просмотренной и только на ней открывается секретное вложение. */
@Composable
private fun MediaViewerPage(
    item: MediaViewerItem, observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit,
    autoDownloadFile: (AutoDownloadRequest) -> Unit,
    playbackCoordinator: UserRangeCoordinator?,
    canExport: Boolean, active: Boolean, fullFileOnlyWhenActive: Boolean, forceSecure: Boolean, revealed: Boolean, onReveal: () -> Unit, onOpenFile: (String) -> Unit, onViewed: (Long) -> Unit,
    onDismiss: () -> Unit, onToggleControls: () -> Unit, onDismissProgress: (Float) -> Unit, showZoomControls: Boolean, zoomControlsBottomPadding: Dp, onUserInteraction: () -> Unit
) {
    val media = item.media
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduced = systemReducedMotion()
    val accountId = LocalPlaybackAccountId.current
    val policySettings by remember(context, accountId) {
        AutoDownloadSettingsStore.getInstance(context.applicationContext, accountId).settings
    }.collectAsStateWithLifecycle()
    val policyNetwork by AutoDownloadNetworkStatus.network.collectAsStateWithLifecycle()
    LaunchedEffect(context) { AutoDownloadNetworkStatus.ensureStarted(context) }
    val file by remember(media.fileId) { observeFile(media.fileId) }.collectAsStateWithLifecycle()
    val tgs = media.mimeType == "application/x-tgsticker"
    val previewId = media.thumbnailFileId
    // Миниатюра показывается вместо оригинала, пока тот грузится.
    val thumbId = previewId ?: media.fileId
    val thumb by remember(thumbId) { observeFile(thumbId) }.collectAsStateWithLifecycle()
    val pipAccountId = accountId.takeIf {
        MediaViewerPolicy.canOpenPip(media, item.viewOnce, forceSecure)
    }
    val exportable = canExport && !media.isSecret
    // Спойлер не грузится и не показывается, пока пользователь не раскроет именно эту страницу.
    val spoilerHidden = media.hasSpoiler && !media.isSecret && !revealed
    // Соседняя секретная страница при свайпе не грузится и ничего не показывает, даже если файл уже на диске.
    val concealed = MediaViewerPolicy.concealed(media, active) || (item.viewOnce && !active) || spoilerHidden
    val livePhotoId = media.livePhotoVideoFileId.takeIf {
        MediaViewerPolicy.canOfferLivePhoto(item, active, forceSecure, spoilerHidden)
    }
    val livePhotoFlow = remember(livePhotoId, accountId) { livePhotoId?.let(observeFile) ?: noLivePhotoFileState }
    val livePhotoState by livePhotoFlow.collectAsStateWithLifecycle()
    var livePhotoPlaying by remember(livePhotoId, accountId) { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) livePhotoPlaying = false }
    val livePhotoPath = livePhotoState.localPath
    val currentOnViewed by rememberUpdatedState(onViewed)
    // A spoiler page counts as opened only once the user reveals it, even when its file is already on disk.
    LaunchedEffect(media.fileId, file.localPath, active, spoilerHidden) {
        if (active && !spoilerHidden && file.localPath != null && media.mimeType.startsWith("image/")) currentOnViewed(item.messageId)
    }
    LaunchedEffect(media.fileId, concealed, active, fullFileOnlyWhenActive, thumb.size, file.size, media.isSecret, media.isSecretChat, media.hasSpoiler, policySettings, policyNetwork) {
        if (concealed) return@LaunchedEffect
        fun request(id: Int, kind: MediaKind, size: Long) = autoDownloadFile(
            AutoDownloadRequest(
                fileId = id,
                kind = kind,
                sizeBytes = size,
                isSecret = media.isSecret,
                isSecretChat = media.isSecretChat,
                hasSpoiler = spoilerHidden
            )
        )
        // The profile gallery downloads adjacent previews; the full file waits for an active page.
        if (tgs || media.mimeType.startsWith("image/") || media.mimeType.startsWith("video/") || media.kind == MediaKind.Audio) {
            previewId?.let { request(it, MediaKind.Photo, thumb.size) }
        }
        // The page the user opened is an explicit request, so only neighbouring pages go through the auto-download policy.
        if (active) downloadFile(media.fileId)
        else if (!fullFileOnlyWhenActive) request(media.fileId, media.kind, file.size)
    }
    // A fast-start MP4 can be played from the contiguous prefix that TDLib has already written.
    // The sender-provided supportsStreaming flag is only a hint; the local probe proves the index
    // position and codecs. If the index is at the end or the container is not proven streamable,
    // we keep the complete-file fallback and show the thumbnail/progress instead.
    val partialPath = file.downloadPath
    var progressiveUnlocked by remember(media.fileId) { mutableStateOf(false) }
    var progressivePath by remember(media.fileId) { mutableStateOf<String?>(null) }
    var progressiveRejected by remember(media.fileId, partialPath) { mutableStateOf(false) }
    // Диагностика одного открытия страницы (Issue #1174). Пишется при уходе со страницы, даже если воспроизведение не началось.
    val diagnostics = remember(media.fileId) {
        ProgressiveAttemptDiagnostics(nextProgressiveAttemptNumber(), senderSupportsStreaming = media.supportsStreaming)
    }
    LaunchedEffect(partialPath != null, file.downloadedPrefixBytes, file.size, file.downloadOffset, file.isDownloading, file.localPath != null) {
        diagnostics.snapshot(
            partialPath != null, file.downloadedPrefixBytes, file.size, file.downloadOffset, file.isDownloading, completed = file.localPath != null
        )
    }
    DisposableEffect(diagnostics) {
        onDispose {
            if (media.mimeType.startsWith("video/") && diagnostics.hasAttempt()) runCatching {
                diagnostics.finish()?.let { attrs ->
                    StructuredEventLog.shared.record(kind = EventKind.PERFORMANCE, code = "video_progressive_attempt", attrs = attrs)
                }
            }
        }
    }
    LaunchedEffect(media.fileId, partialPath, file.downloadedPrefixBytes, file.localPath, progressiveRejected) {
        if (progressiveUnlocked || progressiveRejected) return@LaunchedEffect
        if (file.localPath != null || partialPath == null || file.size <= 0L || file.downloadedPrefixBytes <= 0L) return@LaunchedEffect
        diagnostics.probeStarted()
        val probe = try {
            withContext(Dispatchers.IO) {
                val info = runCatching { Mp4StreamingProbe.inspect(File(partialPath), file.downloadedPrefixBytes) }.getOrNull()
                info to Mp4StreamingProbe.topLayout(File(partialPath), file.downloadedPrefixBytes)
            }
        } catch (cancelled: Throwable) {
            // Новый прирост префикса отменил пробу: повторные отмены видны в записи как probe=cancelled.
            diagnostics.probeCancelled()
            throw cancelled
        }
        val info = probe.first
        val reason = info?.reason
        diagnostics.probeFinished(reason?.name ?: "none", probe.second)
        when {
            // A fast-start file starts from the prefix; a file with the index at the end is opened through the
            // range-aware source, and Media3's own extractor fetches that index by seeking to the end.
            canPlayProgressively(info, rangesAvailable = playbackCoordinator != null) -> {
                progressivePath = partialPath
                progressiveUnlocked = true
                diagnostics.unlocked()
            }
            isPermanentProgressiveRejection(info, rangesAvailable = playbackCoordinator != null) -> {
                progressiveRejected = true
                diagnostics.rejected(reason?.name.orEmpty())
            }
        }
    }
    val unlockedPath = progressivePath
    // The player may keep an earlier source instance, so the lambda reads the latest page state.
    val activeNow by rememberUpdatedState(active)
    val ranges = playbackCoordinator
    // Leaving the page (or switching to another video) releases the single TDLib window; a stale request must not keep
    // a download alive for a screen nobody looks at. The page takes a token: a loader thread that was already inside
    // Media3 when this screen closed arrives with an older token and cannot request a window for it (#1195).
    val pageOwner = remember(media.fileId, ranges) { ranges?.owner(media.fileId) }
    DisposableEffect(media.fileId, ranges, pageOwner) {
        onDispose { ranges?.reset(media.fileId, pageOwner) }
    }
    val progressive = if (progressiveUnlocked && unlockedPath != null) {
        ProgressiveVideoSource(
            fileId = media.fileId,
            path = unlockedPath,
            totalSize = file.size,
            completed = { observeFile(media.fileId).value.localPath != null },
            downloading = { observeFile(media.fileId).value.isDownloading },
            // With range support the answer is asked for the exact position the player wants to read: TDLib reports
            // availability per offset, and a sparse file must never be read outside that answer. The old prefix value
            // stays only as a fallback for repositories that cannot answer the question.
            readableAt = { position ->
                if (ranges != null) {
                    // The read must never outlive the data source's own stall deadline: a single TDLib request may take
                    // much longer than a frame budget, so it is bounded here and a timeout is reported as "no bytes
                    // yet", which keeps the existing wait/abort logic in charge.
                    runCatching {
                        runBlocking { withTimeoutOrNull(RANGE_QUERY_TIMEOUT_MS) { ranges.readableFrom(media.fileId, position) } }
                    }.getOrNull() ?: 0L
                } else {
                    (observeFile(media.fileId).value.downloadedPrefixBytes - position).coerceAtLeast(0L)
                }
            },
            // The opened page is user-initiated and keeps downloading on any network. A neighbouring
            // page that the player prepares in the background stays under the auto-download policy.
            onNeedMore = { position ->
                if (ranges != null) {
                    // The coordinator keeps the single TDLib window at the playback position and applies the
                    // user/background priority rules, retries and backoff.
                    scope.launch {
                        runCatching {
                            ranges.ensureReadable(media.fileId, position, RANGE_READ_AHEAD_BYTES, activeNow, owner = pageOwner)
                        }
                    }
                } else if (activeNow) downloadFile(media.fileId)
                else autoDownloadFile(
                    AutoDownloadRequest(
                        fileId = media.fileId,
                        kind = media.kind,
                        sizeBytes = observeFile(media.fileId).value.size,
                        isSecret = media.isSecret,
                        isSecretChat = media.isSecretChat,
                        hasSpoiler = spoilerHidden
                    )
                )
            },
            diagnostics = diagnostics
        )
    } else null
    val audioSource = rememberAudioPlaybackSource(media, { file }, observeFile, downloadFile)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val path = file.localPath
        // Keep the already playing progressive source when TDLib completes the same file path.
        // If TDLib reports a different final path, the normal completed-file source is used.
        val streamSource = progressive?.takeIf { path == null || it.path == path }
        val audioPath = audioSource?.path
        val growingAudio = audioSource?.growing
        when {
            // A viewer page must stay opaque until explicitly revealed; nothing of the real media is drawn here.
            spoilerHidden -> Unit
            concealed -> Unit
            livePhotoPlaying && livePhotoPath != null -> LocalVideo(
                livePhotoPath, loop = true, active = active,
                onStarted = { currentOnViewed(item.messageId) }
            )
            tgs -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val preview: @Composable () -> Unit = {
                    if (previewId != null) {
                        val previewFile by remember(previewId) { observeFile(previewId) }.collectAsStateWithLifecycle()
                        previewFile.localPath?.let { LocalMediaImage(it, Modifier.size(240.dp), fit = true) }
                    }
                }
                if (path != null) {
                    // Если TGS не открылся, показываем превью и подпись, а не пустое место.
                    TgsSticker(path, Modifier.size(240.dp), playing = active) {
                        preview()
                        Text(stringResource(R.string.media_animated_sticker_failed), color = Color.LightGray, modifier = Modifier.padding(16.dp))
                    }
                } else {
                    preview()
                    if (file.isDownloading) CircularProgressIndicator()
                    Text(file.error?.resolve() ?: stringResource(R.string.media_animated_sticker_preview), color = Color.LightGray, modifier = Modifier.padding(16.dp))
                    if (!file.isDownloading) TextButton(onClick = { downloadFile(media.fileId) }) { Text(stringResource(R.string.common_download)) }
                }
            }
            media.kind == MediaKind.VideoNote && path != null -> VideoNotePreview(
                path = path,
                posterPath = thumb.localPath,
                modifier = Modifier.fillMaxSize(),
                item = media.playbackItem(
                    path,
                    media.kind.label(context),
                    origin = messagePlaybackOrigin(item.chatId, item.messageId, accountId),
                    accountId = accountId,
                    viewOnce = item.viewOnce,
                ).let { if (forceSecure) it.copy(secret = true) else it },
                active = active,
                onStarted = { currentOnViewed(item.messageId) },
            )
            streamSource != null -> LocalVideo(
                streamSource.path, loop = media.kind == MediaKind.Animation, active = active,
                onStarted = { currentOnViewed(item.messageId) }, progressive = streamSource,
                onManualDownload = { downloadFile(media.fileId) },
                pipAccountId = pipAccountId.takeIf { path != null },
                onOpenPipDismiss = onDismiss
            )
            path == null && media.mimeType.startsWith("image/") -> PhotoPreview(file, thumb.localPath) { downloadFile(media.fileId) }
            path == null && media.mimeType.startsWith("video/") && thumb.localPath != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize()
            ) {
                LocalMediaImage(
                    thumb.localPath!!, Modifier.weight(1f).fillMaxWidth(), fit = true,
                    allowVideoFrame = media.kind == MediaKind.Animation || media.kind == MediaKind.Video,
                    fallbackMinithumbnail = media.minithumbnail
                )
                Text(file.error?.resolve() ?: stringResource(R.string.media_download_progress, formatMediaSize(file.downloadedBytes), formatMediaSize(file.size)),
                    color = Color.LightGray, modifier = Modifier.padding(8.dp))
                if (file.isDownloading) LinearProgressIndicator(Modifier.fillMaxWidth())
                else TextButton(onClick = { downloadFile(media.fileId) }) { Text(stringResource(R.string.common_download)) }
            }
            (media.kind == MediaKind.Audio || media.kind == MediaKind.Voice) && audioPath != null ->
                AudioInPlayer(
                    if (forceSecure && media.kind == MediaKind.Voice) media.copy(isSecret = true) else media,
                    audioPath,
                    if (previewId != null) thumb.localPath else null,
                    active,
                    growingAudio,
                    accountId,
                    item.viewOnce,
                    messagePlaybackOrigin(item.chatId, item.messageId, accountId)
                ) { currentOnViewed(item.messageId) }
            path == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                if (file.isDownloading) CircularProgressIndicator()
                Text(file.error?.resolve() ?: stringResource(R.string.media_download_progress, formatMediaSize(file.downloadedBytes), formatMediaSize(file.size)), color = Color.LightGray, modifier = Modifier.padding(16.dp))
                if (!file.isDownloading) TextButton(onClick = { downloadFile(media.fileId) }) { Text(stringResource(R.string.common_download)) }
            }
            media.mimeType.startsWith("image/") -> ZoomableImage(path, onDismiss, onToggleControls, onDismissProgress = onDismissProgress,
                showZoomControls = showZoomControls, zoomControlsBottomPadding = zoomControlsBottomPadding, onUserInteraction = onUserInteraction,
                contentDescription = media.kind.label(context))
            media.kind == MediaKind.Video || media.kind == MediaKind.Animation || media.mimeType.startsWith("video/") ->
                LocalVideo(
                    path, media.kind == MediaKind.Animation, active,
                    onStarted = { currentOnViewed(item.messageId) },
                    pipAccountId = pipAccountId, onOpenPipDismiss = onDismiss
                )
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatMediaSize(file.size), color = Color.LightGray)
                if (exportable) TextButton(onClick = { onOpenFile(path) }) { Text(stringResource(R.string.media_open_file)) }
            }
        }
        if (livePhotoId != null && active) {
            val livePhotoLabel = when {
                livePhotoState.isDownloading -> R.string.media_live_photo_loading
                livePhotoState.error != null -> R.string.media_live_photo_retry
                livePhotoPlaying && livePhotoPath != null -> R.string.media_live_photo_pause
                else -> R.string.media_live_photo_play
            }
            FilledTonalButton(
                onClick = {
                    if (livePhotoPath != null) livePhotoPlaying = !livePhotoPlaying
                    else {
                        livePhotoPlaying = true
                        downloadFile(livePhotoId)
                    }
                },
                enabled = !livePhotoState.isDownloading || livePhotoPath != null,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp)
            ) {
                if (livePhotoState.isDownloading) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = if (livePhotoPlaying && livePhotoPath != null) Icons.Rounded.Pause else if (livePhotoState.error != null) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(stringResource(livePhotoLabel))
            }
        }
        // The mask sits on top of the page and fades out on reveal, so the revealed content shows through without a black gap.
        // While it fades, the click is disabled so gestures reach the revealed page.
        AnimatedVisibility(
            visible = spoilerHidden,
            enter = EnterTransition.None,
            exit = if (reduced) ExitTransition.None else fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                Modifier.fillMaxSize()
                    .clickable(enabled = spoilerHidden, role = Role.Button, onClick = onReveal)
                    .semantics { contentDescription = context.getString(R.string.media_spoiler_hint) },
                contentAlignment = Alignment.Center
            ) {
                SpoilerFitFrame(media.width, media.height) {
                    SafeSpoilerOverlay(seed = media.fileId, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** Places [content] at the media's aspect ratio inside the available space. Uses only metadata, never decodes the image. */
@Composable
private fun SpoilerFitFrame(width: Int, height: Int, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val (fitW, fitH) = spoilerFitSize(maxWidth.value, maxHeight.value, width, height)
        Box(Modifier.size(fitW.dp, fitH.dp)) { content() }
    }
}

/** Фото до полной загрузки: миниатюра остаётся на экране, а поверх неё прогресс, ошибка и кнопка повтора. */
@Composable
private fun PhotoPreview(file: MediaFileState, thumbnailPath: String?, onDownload: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (thumbnailPath != null) LocalMediaImage(thumbnailPath, Modifier.fillMaxSize(), fit = true)
        Column(
            Modifier.align(Alignment.Center).padding(24.dp).background(Color.Black.copy(alpha = 0.5f), styledShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(file.error?.resolve() ?: stringResource(R.string.media_download_progress, formatMediaSize(file.downloadedBytes), formatMediaSize(file.size)), color = Color.White)
            if (!file.isDownloading) TextButton(onClick = onDownload) { Text(stringResource(R.string.common_download)) }
        }
        if (file.isDownloading) LinearProgressIndicator(progress = { file.downloadProgress }, modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter))
    }
}

@Composable
private fun ViewerAction(label: String, icon: ImageVector, tint: Color = Color.White, onClick: () -> Unit) {
    Column(Modifier.heightIn(min = 48.dp).clip(styledShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = tint, fontSize = 12.sp)
    }
}

@Composable
private fun ZoomableImage(
    path: String,
    onDismiss: () -> Unit,
    onToggleControls: () -> Unit,
    onDismissProgress: (Float) -> Unit,
    showZoomControls: Boolean,
    zoomControlsBottomPadding: Dp,
    onUserInteraction: () -> Unit,
    contentDescription: String?
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val motionSpec = rememberMotionSpec(MotionToken.MediaExpand)
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    var zoomJob by remember(path) { mutableStateOf<Job?>(null) }
    // Вертикальная протяжка вверх или вниз при масштабе 1 двигает картинку за пальцем синхронно без очереди корутин.
    var dismissOffsetY by remember(path) { mutableFloatStateOf(0f) }
    var dismissReturnJob by remember(path) { mutableStateOf<Job?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnToggleControls by rememberUpdatedState(onToggleControls)
    val currentOnDismissProgress by rememberUpdatedState(onDismissProgress)
    val currentOnUserInteraction by rememberUpdatedState(onUserInteraction)
    val transform = rememberTransformableState { zoom, pan, _ ->
        zoomJob?.cancel()
        zoomJob = null
        currentOnUserInteraction()
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = clampImageOffset(offset + pan, scale, size)
    }
    val dismissDrag = rememberDraggableState { delta ->
        if (scale <= 1.01f) {
            dismissReturnJob?.cancel()
            dismissReturnJob = null
            currentOnUserInteraction()
            dismissOffsetY += delta
            currentOnDismissProgress(mediaViewerDismissFraction(dismissOffsetY, size.height.toFloat()))
        }
    }
    // Масштаб, ушедший выше 1 посреди протяжки, отменяет её: сдвиг не должен остаться после возврата к масштабу 1.
    LaunchedEffect(scale > 1.01f) {
        if (scale > 1.01f && (dismissOffsetY != 0f || dismissReturnJob != null)) {
            dismissReturnJob?.cancel()
            dismissReturnJob = null
            dismissOffsetY = 0f
            currentOnDismissProgress(0f)
        }
    }
    fun animateZoomTo(targetScale: Float, focalPoint: Offset?) {
        val nextScale = targetScale.coerceIn(1f, 5f)
        val startScale = scale
        val startOffset = offset
        val center = Offset(size.width / 2f, size.height / 2f)
        zoomJob?.cancel()
        if (motionSpec.isInstant) {
            zoomJob = null
            val rawOffset = if (focalPoint != null) {
                offsetAroundPoint(focalPoint, center, startOffset, startScale, nextScale)
            } else {
                offsetAroundCenter(startOffset, startScale, nextScale, size)
            }
            scale = nextScale
            offset = clampImageOffset(rawOffset, nextScale, size)
            return
        }
        zoomJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) { progress, _ ->
                val interpolatedScale = startScale + (nextScale - startScale) * progress
                val rawOffset = if (focalPoint != null) {
                    offsetAroundPoint(focalPoint, center, startOffset, startScale, interpolatedScale)
                } else {
                    offsetAroundCenter(startOffset, startScale, interpolatedScale, size)
                }
                scale = interpolatedScale
                offset = clampImageOffset(rawOffset, interpolatedScale, size)
            }
            zoomJob = null
        }
    }
    // Кнопки масштаба меняют его вокруг центра, как и жест. Нужны тем, кому неудобно сводить два пальца.
    fun zoomTo(target: Float) {
        currentOnUserInteraction()
        animateZoomTo(target, focalPoint = null)
    }
    val velocityThresholdPx = remember(density) { with(density) { 800.dp.toPx() } }
    val minFlingTravelPx = remember(density) { with(density) { 24.dp.toPx() } }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }.transformable(transform, canPan = { scale > 1.01f })
            .draggable(state = dismissDrag, orientation = Orientation.Vertical, enabled = scale <= 1.01f, onDragStopped = { velocity ->
                if (shouldDismissMediaViewer(dismissOffsetY, velocity, size.height.toFloat(), velocityThresholdPx, minFlingTravelPx)) {
                    currentOnDismiss()
                } else if (motionSpec.isInstant) {
                    dismissReturnJob?.cancel()
                    dismissReturnJob = null
                    dismissOffsetY = 0f
                    currentOnDismissProgress(0f)
                } else {
                    dismissReturnJob?.cancel()
                    val startOffset = dismissOffsetY
                    dismissReturnJob = scope.launch {
                        animate(
                            initialValue = startOffset,
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { value, _ ->
                            dismissOffsetY = value
                            currentOnDismissProgress(mediaViewerDismissFraction(value, size.height.toFloat()))
                        }
                        dismissReturnJob = null
                    }
                }
            })
            .pointerInput(path) {
                detectTapGestures(
                    onTap = { currentOnToggleControls() },
                    // Двойной тап плавно приближает к точке касания, поэтому место под пальцем не уезжает. Второй тап возвращает масштаб 1.
                    onDoubleTap = { point ->
                        currentOnUserInteraction()
                        val target = if (scale > 1.01f) 1f else 2.5f
                        animateZoomTo(target, focalPoint = point)
                    }
                )
            }
        ) {
            LocalMediaImage(
                path,
                Modifier.fillMaxSize().graphicsLayer {
                    val dragScale = if (scale <= 1.01f) {
                        mediaViewerDismissScale(mediaViewerDismissFraction(dismissOffsetY, size.height.toFloat()))
                    } else 1f
                    scaleX = scale * dragScale
                    scaleY = scale * dragScale
                    translationX = offset.x
                    translationY = offset.y + dismissOffsetY
                },
                fit = true,
                maxDimension = 4096,
                contentDescriptionText = contentDescription
            )
        }
        // Кнопки стоят поверх картинки, а не внутри её жестов: тап по кнопке не должен переключать панели или сдвигать фото.
        // Внизу по центру, чтобы на низком окне не наезжать на кнопки листания у краёв.
        if (showZoomControls) Row(
            Modifier.align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = zoomControlsBottomPadding)
                .background(Color(0x80070B10), styledShape(24.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { zoomTo(scale / 1.5f) }, enabled = scale > 1f) {
                Icon(Icons.Rounded.Remove, stringResource(R.string.media_zoom_out), tint = Color.White.copy(alpha = if (scale > 1f) 1f else 0.3f))
            }
            IconButton(onClick = { zoomTo(scale * 1.5f) }, enabled = scale < 5f) {
                Icon(Icons.Rounded.Add, stringResource(R.string.media_zoom_in), tint = Color.White.copy(alpha = if (scale < 5f) 1f else 0.3f))
            }
        }
    }
}

/** Смещение, при котором точка [point] остаётся под пальцем, когда масштаб меняется с [from] на [to]. Координаты от центра картинки. */
internal fun offsetAroundPoint(point: Offset, center: Offset, offset: Offset, from: Float, to: Float): Offset {
    val relative = point - center
    return relative - (relative - offset) * (to / from)
}

/** Смещение при смене масштаба с [from] на [to] вокруг центра картинки: точка в центре остаётся на месте, пустой край не открывается. */
internal fun offsetAroundCenter(offset: Offset, from: Float, to: Float, size: IntSize): Offset =
    clampImageOffset(offset * (to / from), to, size)

/** Смещение, которое не открывает пустой край картинки при масштабе [scale]. */
internal fun clampImageOffset(offset: Offset, scale: Float, size: IntSize): Offset {
    val maxX = size.width * (scale - 1) / 2
    val maxY = size.height * (scale - 1) / 2
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

private const val VIDEO_PROGRESS_INTERVAL_MS = 250L

/** How far ahead of the read position a playback window is requested. */
private const val RANGE_READ_AHEAD_BYTES = 2L * 1024 * 1024

/** Upper bound for one availability query; the data source's own stall deadline stays authoritative. */
private const val RANGE_QUERY_TIMEOUT_MS = 2_000L

/** A partially downloaded fast-start video: [path] grows while TDLib downloads the rest. */
private data class ProgressiveVideoSource(
    val fileId: Int,
    val path: String,
    val totalSize: Long,
    val completed: () -> Boolean,
    val downloading: () -> Boolean,
    /**
     * Bytes TDLib confirms are readable starting exactly at the given position. When the repository can answer
     * per offset (range-aware playback), this is the only source of truth; bytes outside the answer are never read.
     */
    val readableAt: (Long) -> Long,
    /** Asks for more data at the position the player is about to read. */
    val onNeedMore: (Long) -> Unit,
    /** Диагностика попытки (Issue #1174); пусто, если источник не нужен для записи. */
    val diagnostics: ProgressiveAttemptDiagnostics? = null
)

/**
 * Reads a growing TDLib file. The extractor sees the declared total length, and [read] waits for
 * TDLib to append the next bytes instead of treating the current end of the file as the end of the
 * stream. A stall (paused download, network loss) becomes a normal playback error after a timeout so
 * the player never blocks a thread forever.
 */
@OptIn(UnstableApi::class)
internal class ProgressiveFileDataSource(
    private val filePath: String,
    private val totalSize: Long,
    private val isComplete: () -> Boolean,
    private val isDownloading: () -> Boolean,
    private val readableAt: (Long) -> Long,
    private val onNeedMore: (Long) -> Unit,
    private val onBytesRead: (Int) -> Unit = {},
    private val diagnostics: ProgressiveAttemptDiagnostics? = null
) : DataSource {
    private var file: RandomAccessFile? = null
    private var position = 0L
    private var uri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun open(dataSpec: DataSpec): Long {
        close()
        val opened = RandomAccessFile(filePath, "r")
        opened.seek(dataSpec.position)
        file = opened
        position = dataSpec.position
        uri = dataSpec.uri
        // After completion the file is authoritative; before completion TDLib's declared size is.
        val length = if (isComplete()) opened.length() else totalSize
        val remaining = (length - position).coerceAtLeast(0L)
        return if (dataSpec.length == C.LENGTH_UNSET.toLong()) remaining
        else minOf(remaining, dataSpec.length)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val opened = file ?: return C.RESULT_END_OF_INPUT
        val startedAt = SystemClock.elapsedRealtime()
        var requestedAt = 0L
        var waited = false
        while (true) {
            // TDLib documents that an incomplete file may contain unavailable/garbage regions. Completion makes
            // the local file authoritative; before that only the range confirmed for this exact position may be
            // read. A sparse file can contain holes, so file.length() and downloadedSize are never proof.
            val available = readableBytesAt(
                position = position,
                fileLength = opened.length(),
                complete = isComplete(),
                confirmedFromPosition = if (isComplete()) 0L else readableAt(position),
            )
            if (available > 0L) {
                val toRead = minOf(available, length.toLong()).toInt()
                val read = opened.read(buffer, offset, toRead)
                if (read > 0) {
                    position += read
                    onBytesRead(read)
                    diagnostics?.onRead(read)
                    return read
                }
            }
            if (isComplete()) return C.RESULT_END_OF_INPUT
            if (!waited) {
                waited = true
                diagnostics?.onWait()
            }
            val now = SystemClock.elapsedRealtime()
            if (!isDownloading() && now - startedAt >= NO_TRANSFER_TIMEOUT_MS) {
                diagnostics?.onStall("no_transfer")
                throw IOException("Automatic video download was cancelled")
            }
            if (now - requestedAt >= REQUEST_INTERVAL_MS) {
                requestedAt = now
                diagnostics?.onNeedMore()
                onNeedMore(position)
            }
            if (now - startedAt >= STALL_TIMEOUT_MS) {
                diagnostics?.onStall("timeout")
                throw IOException("Timed out waiting for the next video chunk")
            }
            try {
                Thread.sleep(POLL_INTERVAL_MS)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Interrupted while waiting for video", interrupted)
            }
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        runCatching { file?.close() }
        file = null
    }

    private companion object {
        const val POLL_INTERVAL_MS = 50L
        const val REQUEST_INTERVAL_MS = 1_000L
        const val NO_TRANSFER_TIMEOUT_MS = 10_000L
        const val STALL_TIMEOUT_MS = 45_000L
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun LocalVideo(
    path: String,
    loop: Boolean,
    active: Boolean,
    onStarted: () -> Unit,
    progressive: ProgressiveVideoSource? = null,
    onManualDownload: (() -> Unit)? = null,
    pipAccountId: String? = null,
    onOpenPipDismiss: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnStarted by rememberUpdatedState(onStarted)
    val currentActive by rememberUpdatedState(active)
    val brightnessWindow = (context as? android.app.Activity)?.window
    val originalBrightness = remember(brightnessWindow, active) { mutableStateOf<Float?>(null) }
    DisposableEffect(brightnessWindow, active) {
        onDispose {
            val brightness = originalBrightness.value
            if (brightnessWindow != null && brightness != null) {
                brightnessWindow.attributes = brightnessWindow.attributes.apply { screenBrightness = brightness }
            }
        }
    }
    val sourceKey = progressive?.fileId ?: -1
    // Стартовый буфер: по умолчанию не задан (Media3), выбирается только в диагностическом режиме (Issue #1121).
    val startBuffer = remember(context) { VideoStartBufferSettings.load(context) }
    val metrics = remember(path, loop, sourceKey) { VideoPlaybackMetrics() }
    val diagnostics = progressive?.diagnostics
    val player = remember(path, loop, sourceKey) {
        val builder = ExoPlayer.Builder(context.applicationContext)
            // Звук видео забирает фокус у внешних плееров. У анимации звука нет, поэтому фокус ей не нужен.
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), /* handleAudioFocus = */ !loop)
            .setHandleAudioBecomingNoisy(true)
        // Диагностический буфер действует только на растущий файл TDLib: там streaming-значения LoadControl
        // совпадают с дефолтами, меняется лишь стартовый буфер. Полностью скачанный файл остаётся на LoadControl Media3.
        if (progressive != null) startBuffer.loadControlOrNull()?.let { builder.setLoadControl(it) }
        builder.build()
    }
    var video by remember(path, loop, sourceKey) { mutableStateOf(VideoPlayerState()) }
    // Просмотр отмечается, когда файл начинает играть после нажатия или открытия. Возврат из буферизации отметку не повторяет.
    var startRequested by remember(path, loop) { mutableStateOf(false) }
    var boost2x by remember(player) { mutableStateOf(false) }
    val gestureScope = rememberCoroutineScope()
    val haptic by rememberUpdatedState(androidx.compose.ui.platform.LocalHapticFeedback.current)
    val hold = remember(player, gestureScope, lifecycle) {
        VideoSpeedHold(
            scope = gestureScope,
            canBoost = { currentActive && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) },
            onBoost = { enabled ->
                boost2x = enabled
                if (enabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                player.setPlaybackSpeed(if (enabled) 2.0f else 1.0f)
            },
        )
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                metrics.onPlayingChanged(isPlaying)
                if (isPlaying) diagnostics?.onPlaying()
                video = video.copy(playing = isPlaying)
                if (isPlaying && startRequested) {
                    startRequested = false
                    currentOnStarted()
                }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                metrics.onPlaybackState(playbackState, player.playWhenReady)
                diagnostics?.onMediaState(playbackState)
                video = video.afterPlaybackState(playbackState)
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                metrics.onPlayWhenReadyChanged(playWhenReady)
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) metrics.onSeekApplied(player.playbackState == Player.STATE_READY)
            }
            override fun onPlayerError(error: PlaybackException) {
                metrics.onFailed()
                diagnostics?.onPlayerError(error.errorCodeName)
                video = video.afterFailure()
            }
        }
        player.addListener(listener)
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        val growth = progressive
        if (growth == null) {
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
        } else {
            val factory = object : DataSource.Factory {
                override fun createDataSource(): DataSource {
                    growth.diagnostics?.sourceCreated()
                    return ProgressiveFileDataSource(
                        filePath = growth.path,
                        totalSize = growth.totalSize,
                        isComplete = growth.completed,
                        isDownloading = growth.downloading,
                        readableAt = growth.readableAt,
                        onNeedMore = growth.onNeedMore,
                        onBytesRead = metrics::onBytesRead,
                        diagnostics = growth.diagnostics
                    )
                }
            }
            player.setMediaSource(
                ProgressiveMediaSource.Factory(factory)
                    .createMediaSource(MediaItem.fromUri("beygram-progressive://${growth.fileId}"))
            )
        }
        player.prepare()
        onDispose {
            hold.stop()
            player.removeListener(listener)
            // Сводка замеров уходит один раз на просмотр. В ней нет имени файла и содержимого.
            if (!loop && metrics.hasPlayed()) runCatching {
                val size = progressive?.totalSize ?: File(path).length()
                StructuredEventLog.shared.record(
                    kind = EventKind.PERFORMANCE,
                    code = "video_playback_summary",
                    attrs = metrics.summary(startBuffer, size, streaming = progressive != null)
                )
            }
            player.release()
        }
    }
    fun play() {
        metrics.onPlayRequested()
        if (video.ended) player.seekToDefaultPosition()
        // Пока файл уже играет, отметку не ставим: иначе следующий возврат из буферизации снова её отправит.
        if (!player.isPlaying) startRequested = true
        player.play()
    }
    DisposableEffect(player, lifecycle, hold) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                hold.stop()
                player.pause()
            }
            // Анимация без панели управления играет сама, пока страница на экране: после возврата в приложение она продолжает.
            // Возврат не ставит отметку снова: первый запуск её уже поставил.
            if (event == Lifecycle.Event.ON_START && loop && currentActive) player.play()
        }
        lifecycle.addObserver(observer)
        onDispose {
            hold.stop()
            lifecycle.removeObserver(observer)
        }
    }
    fun seek(fraction: Float) {
        val target = seekPositionMs(fraction, video.durationMs) ?: return
        metrics.onSeek()
        player.seekTo(target)
        video = video.copy(positionMs = target)
    }
    // Играет только текущая страница; соседнее видео, которое увели свайпом, ставим на паузу.
    // Звук видео не идёт поверх музыки из общего плеера: когда видео становится активным, музыка на паузе.
    val interruptionOwner = remember { Any() }
    DisposableEffect(interruptionOwner) { onDispose { PlaybackEngine.endInterruption(interruptionOwner) } }
    LaunchedEffect(active, player) {
        if (active) {
            // Анимация без звука музыку не прерывает. Когда просмотр закрывается, музыка продолжается сама.
            if (!loop) PlaybackEngine.beginInterruption(interruptionOwner)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) play()
        } else {
            hold.stop()
            PlaybackEngine.endInterruption(interruptionOwner)
            player.pause()
        }
    }
    // Пока видео играет, ползунок и время обновляются. На паузе хватает одного обновления. Анимации ползунка не нужны.
    if (!loop) LaunchedEffect(player, video.playing, video.buffering) {
        do {
            video = video.copy(positionMs = player.currentPosition, durationMs = player.duration.coerceAtLeast(0L))
            if (video.playing) delay(VIDEO_PROGRESS_INTERVAL_MS)
        } while (video.playing)
    }
    if (video.failed) Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(24.dp)
    ) {
        Text(stringResource(R.string.media_video_unsupported), color = Color.LightGray)
        if (progressive != null && onManualDownload != null) {
            TextButton(onClick = {
                onManualDownload()
                video = VideoPlayerState()
                startRequested = true
                metrics.onRetry()
                player.prepare()
                player.play()
            }) { Text(stringResource(R.string.common_retry)) }
        }
    }
    else Box(Modifier.fillMaxSize()) {
        var gestureHud by remember(path) { mutableStateOf<String?>(null) }
        val brightnessLabel = stringResource(R.string.viewer_brightness)
        val volumeLabel = stringResource(R.string.viewer_volume)
        val speed2xLabel = stringResource(R.string.viewer_speed_2x)
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    setUseController(false)
                    setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                }
            },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!loop) {
                        Modifier
                            .pointerInput(hold, active) {
                                if (!active) return@pointerInput
                                detectTapGestures(
                                    onPress = {
                                        val press = hold.start()
                                        try {
                                            tryAwaitRelease()
                                        } finally {
                                            hold.release(press)
                                        }
                                    }
                                )
                            }
                            .pointerInput(context, path, active) {
                                if (!active) return@pointerInput
                                val audioManager = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                                val maxVol = (audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
                                var mode = 0 // -1 = brightness, 1 = volume
                                var startLevel = 0.5f
                                var totalDy = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { start ->
                                        totalDy = 0f
                                        val fracX = start.x / size.width.toFloat().coerceAtLeast(1f)
                                        mode = when {
                                            fracX < 0.35f -> -1
                                            fracX > 0.65f -> 1
                                            else -> 0
                                        }
                                        if (mode == -1) {
                                            val cur = brightnessWindow?.attributes?.screenBrightness ?: 0.5f
                                            startLevel = if (cur in 0f..1f) cur else 0.5f
                                        } else if (mode == 1 && audioManager != null) {
                                            startLevel = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / maxVol
                                        }
                                    },
                                    onDragEnd = { gestureHud = null; mode = 0 },
                                    onDragCancel = { gestureHud = null; mode = 0 },
                                    onVerticalDrag = { change, dragAmount ->
                                        if (mode == 0) return@detectVerticalDragGestures
                                        change.consume()
                                        totalDy -= dragAmount
                                        val range = (size.height * 0.55f).coerceAtLeast(1f)
                                        val next = (startLevel + totalDy / range).coerceIn(0.05f, 1f)
                                        val pct = (next * 100f).toInt().coerceIn(0, 100)
                                        if (mode == -1) {
                                            if (brightnessWindow != null) {
                                                val attrs = brightnessWindow.attributes
                                                if (originalBrightness.value == null) {
                                                    originalBrightness.value = attrs.screenBrightness
                                                }
                                                attrs.screenBrightness = next
                                                brightnessWindow.attributes = attrs
                                            }
                                            gestureHud = "$brightnessLabel $pct%"
                                        } else if (mode == 1 && audioManager != null) {
                                            val targetVol = (next * maxVol).toInt().coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetVol, 0)
                                            gestureHud = "$volumeLabel $pct%"
                                        }
                                    }
                                )
                            }
                    } else Modifier
                )
        )
        if (boost2x) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(speed2xLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        gestureHud?.let { hud ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(hud, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (video.buffering) CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color.White)
        // Анимация играет по кругу без панели управления; обычное видео получает кнопку, ползунок и PiP.
        if (!loop) VideoControls(
            state = video,
            onAction = { action -> if (action == VideoAction.Pause) player.pause() else play() },
            onSeek = ::seek,
            onOpenPip = if (active && pipAccountId != null) {
                {
                    if (InAppVideoPip.open(path, player.currentPosition, pipAccountId)) {
                        player.pause()
                        onOpenPipDismiss()
                    }
                }
            } else null,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/** Кнопка и ползунок поверх видео. Ползунок работает, только когда известна длина: перематывать без неё некуда. */
@Composable
private fun VideoControls(
    state: VideoPlayerState,
    onAction: (VideoAction) -> Unit,
    onSeek: (Float) -> Unit,
    onOpenPip: (() -> Unit)? = null,
    modifier: Modifier
) {
    val action = state.primaryAction()
    // Позиция во время перетаскивания живёт в ползунке, а перемотка уходит один раз, когда палец отпущен.
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    Row(
        modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).navigationBarsPadding().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onAction(action) }) {
            Icon(
                imageVector = when (action) {
                    VideoAction.Play -> Icons.Rounded.PlayArrow
                    VideoAction.Pause -> Icons.Rounded.Pause
                    VideoAction.Replay -> Icons.Rounded.Replay
                },
                contentDescription = stringResource(if (action == VideoAction.Pause) R.string.common_pause else R.string.common_play),
                tint = Color.White
            )
        }
        Slider(
            value = dragFraction ?: state.fraction(),
            onValueChange = { dragFraction = it },
            onValueChangeFinished = {
                dragFraction?.let(onSeek)
                dragFraction = null
            },
            enabled = state.durationMs > 0L,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
        )
        // Пока палец двигает ползунок, время показывает ту же позицию, что и ползунок.
        val shownMs = dragFraction?.let { seekPositionMs(it, state.durationMs) } ?: state.positionMs
        Text(
            "${duration((shownMs / 1000).toInt())} / ${duration((state.durationMs / 1000).toInt())}",
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 8.dp)
        )
        if (onOpenPip != null) {
            IconButton(onClick = onOpenPip) {
                Icon(
                    Icons.Rounded.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.viewer_pip_open),
                    tint = Color.White
                )
            }
        }
    }
}

/** Звук в просмотрщике идёт через общий плеер. Открытие ничего не запускает, поэтому текущий трек не прерывается. */
@Composable
private fun AudioInPlayer(
    media: MessageMedia,
    path: String,
    artworkPath: String?,
    active: Boolean,
    growing: GrowingPlaybackSource?,
    accountId: String,
    viewOnce: Boolean,
    origin: PlaybackOrigin?,
    onViewed: () -> Unit
) {
    val context = LocalContext.current
    val item = media.playbackItem(
        path,
        media.kind.label(context),
        origin = origin,
        artworkPath = artworkPath,
        growing = growing,
        accountId = accountId,
        viewOnce = viewOnce
    )
    val speech = item.kind == MediaKind.Voice
    val state by (if (speech) PlaybackEngine.speechState else PlaybackEngine.state).collectAsStateWithLifecycle()
    DisposableEffect(item.key, active) {
        onDispose {
            if (speech && active && item.systemPrivate) PlaybackEngine.stopPrivateSpeech(item.key)
        }
    }
    val currentOnViewed by rememberUpdatedState(onViewed)
    var consumed by remember(item.key) { mutableStateOf(false) }
    // Файл отмечается просмотренным, когда начинает играть: открытие просмотрщика само по себе ничего не запускает.
    val playingHere = state.item?.key == item.key && state.playing
    val startedHere = state.item?.key == item.key && state.started
    LaunchedEffect(playingHere, startedHere, active) {
        if (active && playingHere && startedHere && !consumed) {
            if (item.viewOnce) consumed = true
            currentOnViewed()
        }
    }
    // Пока файл не играет в общем плеере, его перемотка и скорость относятся к другому файлу, поэтому выключены.
    val current = state.item?.key == item.key
    NowPlayingControls(
        state = if (current) state else PlaybackState(item = item),
        item = item,
        colors = ViewerNowPlayingColors,
        enabled = current,
        onPlayPause = { if (active && (!consumed || current)) startAudio(context, item) }
    )
}

/** Музыка из чата и просмотрщика идёт через общий плеер. Новый файл заменяет текущий, в том числе кружок в ленте. */
private fun startAudio(context: Context, item: PlaybackItem, startMs: Long? = null) {
    PlaybackEngine.toggle(context, item, startPositionMs = startMs)
}

/** A request to play a track from a chat bubble outside its row; [startMs] null means from the start. */
internal class AudioPlayRequest(val startMs: Long?)

internal fun openExternalMedia(context: Context, path: String, mime: String): String? = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
}.exceptionOrNull()?.let { context.getString(R.string.media_no_app_for_format) }

/** Передаёт файл через системное меню «Поделиться». Возвращает текст ошибки или null. */
private fun shareMedia(context: Context, path: String, mime: String): String? = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
    val send = Intent(Intent.ACTION_SEND).setType(mime.ifBlank { "*/*" }).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.exceptionOrNull()?.let { context.getString(R.string.media_share_failed) }

/** Копирует файл в галерею (фото и видео) или в «Загрузки» через MediaStore; без разрешения на хранилище на API 29+. */
private fun saveToDevice(context: Context, path: String, media: MessageMedia): String = runCatching {
    val resolver = context.contentResolver
    val mimeMap = MimeTypeMap.getSingleton()
    val export = resolveExportFileMetadata(
        media.fileName, media.mimeType, media.kind.label(context),
        mimeMap::getExtensionFromMimeType, mimeMap::getMimeTypeFromExtension,
        readExportSignature(File(path))
    )
    val image = export.mimeType.startsWith("image/")
    val video = export.mimeType.startsWith("video/")
    val (collection, folder) = when {
        image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
        video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
        else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS
    }
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, export.displayName)
        put(MediaStore.MediaColumns.MIME_TYPE, export.mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/BeyGram")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, values) ?: error("MediaStore did not create a record")
    try {
        val output = resolver.openOutputStream(uri) ?: error("MediaStore did not open an output stream")
        output.use { stream -> File(path).inputStream().use { input -> input.copyTo(stream) } }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    } catch (failure: Exception) {
        resolver.delete(uri, null, null)
        throw failure
    }
    if (image || video) context.getString(R.string.media_saved_gallery) else context.getString(R.string.media_saved_downloads)
}.getOrElse { context.getString(R.string.media_save_failed) }
