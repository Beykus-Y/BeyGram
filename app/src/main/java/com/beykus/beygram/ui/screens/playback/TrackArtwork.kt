package com.beykus.beygram.ui.screens.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.RandomAccessFile
import java.io.IOException
import android.util.LruCache
import androidx.compose.animation.Crossfade
import com.beykus.beygram.data.music.id3.Id3v2FrameIndexCache
import com.beykus.beygram.data.music.id3.Id3v2FramePosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import com.beykus.beygram.data.music.provider.ProviderCovers
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_COVER_SIZE = MAX_DECODED_COVER_SIDE / 2
private const val MAX_EMBEDDED_BYTES = 8 * 1024 * 1024
internal const val ARTWORK_FADE_MS = 220

/** Small LRU avoids repeatedly decoding artwork for rows and the shared player. */
private object ArtworkCache {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    @Synchronized fun get(key: String): Bitmap? = cache.get(key)
    private val misses = object : LinkedHashMap<String, Boolean>(160, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 160
    }
    @Synchronized fun contains(key: String): Boolean = cache.get(key) != null || misses.containsKey(key)
    @Synchronized fun put(key: String, image: Bitmap?) {
        if (image != null) { cache.put(key, image); misses.remove(key) }
        else misses[key] = true
    }
}

/**
 * Covers that were on screen recently, bounded by bytes. Keyed by the request a surface makes (both paths) so a cover
 * that is already decoded is drawn on the first frame, and by the track occurrence so a cover survives the handoff
 * between two surfaces of the same track — swipe preview → current card, mini player → full player.
 */
internal object ArtworkPeek {
    // A decoded cover weighs up to 4 MiB, so the old fixed 4 MiB / 8 MiB caches held one / two covers: warming the
    // previous track evicted the next one before the swipe reached it. The budget follows the heap and keeps at least
    // current + both neighbours.
    private val budget = artworkPeekBudget(Runtime.getRuntime().maxMemory())
    private val cache = WeightedLru<Bitmap>(budget, ARTWORK_PEEK_MIN_ENTRIES) { it.allocationByteCount.toLong() }
    private val tracks = WeightedLru<Bitmap>(budget, ARTWORK_PEEK_MIN_ENTRIES) { it.allocationByteCount.toLong() }
    fun get(key: String): Bitmap? = cache.get(key)
    fun getTrack(trackKey: String): Bitmap? = tracks.get(trackKey)
    fun put(key: String, bitmap: Bitmap, trackKey: String? = null) {
        cache.put(key, bitmap)
        if (trackKey != null) tracks.put(trackKey, bitmap)
    }

    /** Records [bitmap] as the cover on screen for [trackKey], unless it already is. */
    fun showing(trackKey: String, bitmap: Bitmap) {
        if (tracks.get(trackKey) !== bitmap) tracks.put(trackKey, bitmap)
    }
}

/** Returns only a bitmap already displayed for both this exact request and playback occurrence. Never decodes or fetches. */
internal fun cachedArtworkForRequestAndTrack(requestKey: String?, trackKey: String?): Bitmap? {
    if (requestKey.isNullOrBlank() || requestKey == "|" || trackKey.isNullOrBlank()) return null
    val requestBitmap = ArtworkPeek.get(requestKey) ?: return null
    return requestBitmap.takeIf { ArtworkPeek.getTrack(trackKey) === it }
}

/** Both sources belong to the key: a miss for the cover alone must not hide an audio file that arrives later. */
internal fun artworkCacheKey(artFile: File?, audioFile: File?): String? {
    if (artFile == null && audioFile == null) return null
    return listOf(artFile, audioFile).joinToString("|") { file ->
        file?.let {
            // A provider cover's name is its content identity. Its mtime only drives disk LRU, so a warm hit keeps the
            // same decode key while replacement bytes publish a different name and therefore a different key.
            val providerIdentity = ProviderCovers.artworkCacheIdentity(it)
            if (providerIdentity != null) "${it.absolutePath}:${it.length()}:$providerIdentity"
            else "${it.absolutePath}:${it.length()}:${it.lastModified()}"
        } ?: "-"
    }
}

/** The request a surface makes, before any file is stat'ed. Stable for one pair of paths. */
internal fun artworkRequestKey(artworkPath: String?, audioPath: String?): String =
    "${artworkPath.orEmpty()}|${audioPath.orEmpty()}"

private fun BitmapFactory.Options.finishSampling(): BitmapFactory.Options {
    var sample = 1
    while (outWidth / sample > MAX_COVER_SIZE * 2 || outHeight / sample > MAX_COVER_SIZE * 2) {
        sample *= 2
    }
    return BitmapFactory.Options().apply { inSampleSize = sample }
}

private fun decodeCoverFile(path: String): Bitmap? {
    val file = File(path)
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    return BitmapFactory.decodeFile(path, bounds.finishSampling())
}

/** Read a bounded APIC frame from ID3v2 MP3 without asking MediaMetadataRetriever
 * to allocate arbitrarily large embeddedPicture bytes. Other formats rely on TDLib art. */
private fun embeddedCover(path: String): Bitmap? {
    val file = File(path)
    if (!file.isFile) return null
    return RandomAccessFile(file, "r").use { input ->
        if (input.length() < 20) return null
        // A shared index has already located APIC for the same file version. Reuse is allowed only after the index
        // has been checked against this exact open handle. If anything is uncertain, reset and run the old reader.
        val indexed = Id3v2FrameIndexCache.indexFor(input, file)
        if (indexed != null) {
            val frame = indexed.first("APIC") ?: return null
            try {
                // A verified body that does not decode is the legacy result, not a reason to allocate it twice.
                return readEmbeddedCover(input, frame)
            } catch (_: IOException) {
                // The input changed or failed after validation; recover via the legacy reader.
            }
        }
        // A miss or an uncertain indexed read always restarts the legacy reader from the file header.
        input.seek(0L)

        val header = ByteArray(10)
        input.readFully(header)
        if (header[0].toInt() != 73 || header[1].toInt() != 68 || header[2].toInt() != 51) return null
        val version = header[3].toInt() and 255
        if (version !in 3..4 || header[5].toInt() and 0x80 != 0) return null
        fun syncsafe(data: ByteArray, offset: Int): Long {
            var value = 0L
            for (i in 0 until 4) {
                val part = data[offset + i].toInt() and 255
                if (part >= 128) return -1L
                value = (value shl 7) or part.toLong()
            }
            return value
        }
        fun bigEndian(data: ByteArray, offset: Int): Long {
            var v = 0L
            for (i in 0 until 4) v = (v shl 8) or (data[offset + i].toInt() and 255).toLong()
            return v
        }
        val total = syncsafe(header, 6)
        if (total <= 0L || total > 32L * 1024 * 1024) return null
        val end = minOf(input.length(), total + 10L)
        // Skip extended headers instead of misparsing a position as a frame header.
        if ((header[5].toInt() and 0x40) != 0) return null
        val frameHeader = ByteArray(10)
        while (input.filePointer + 10L <= end) {
            input.readFully(frameHeader)
            val name = String(frameHeader, 0, 4, Charsets.US_ASCII)
            if (!name.all { it.isLetterOrDigit() }) return null
            val size = if (version == 4) syncsafe(frameHeader, 4) else bigEndian(frameHeader, 4)
            if (size <= 0L || input.filePointer + size > end) return null
            if (name == "APIC") {
                if (size > MAX_EMBEDDED_BYTES || size < 8) return null
                val bytes = ByteArray(size.toInt())
                input.readFully(bytes)
                return decodeApicFrame(bytes)
            }
            input.seek(input.filePointer + size)
        }
        null
    }
}

private fun readEmbeddedCover(input: RandomAccessFile, frame: Id3v2FramePosition): Bitmap? {
    if (frame.size > MAX_EMBEDDED_BYTES || frame.size < 8) return null
    val bytes = ByteArray(frame.size)
    input.seek(frame.offset)
    input.readFully(bytes)
    return decodeApicFrame(bytes)
}

private fun decodeApicFrame(bytes: ByteArray): Bitmap? {
    val encoding = bytes[0].toInt() and 255
    if (encoding !in 0..3) return null
    var pos = 1
    // MIME string, followed by picture type, description and the image data.
    while (pos < bytes.size && bytes[pos].toInt() != 0) pos++
    if (pos + 2 >= bytes.size) return null
    pos += 2
    val unit = if (encoding == 1 || encoding == 2) 2 else 1
    while (pos + unit <= bytes.size) {
        val endOfDescription = if (unit == 1) bytes[pos].toInt() == 0
            else bytes[pos].toInt() == 0 && bytes[pos + 1].toInt() == 0
        pos += unit
        if (endOfDescription) break
    }
    if (pos >= bytes.size) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, pos, bytes.size - pos, bounds)
    if (bounds.outWidth !in 1..20000 || bounds.outHeight !in 1..20000) return null
    return BitmapFactory.decodeByteArray(bytes, pos, bytes.size - pos, bounds.finishSampling())
}

/**
 * The decoded cover of a track, from the shared cache when it is there. This is blocking file I/O: call it off the
 * main thread. The player's colour reads the same bitmap, so a cover is decoded once.
 */
internal fun loadTrackArtwork(artworkPath: String?, audioPath: String?): Bitmap? {
    val artFile = artworkPath?.let(::File)?.takeIf { it.isFile }
    val audioFile = audioPath?.let(::File)?.takeIf { it.isFile }
    // mtime/size ensures a just-downloaded TDLib thumbnail invalidates a miss.
    val key = artworkCacheKey(artFile, audioFile)
    if (key != null && ArtworkCache.contains(key)) return ArtworkCache.get(key)
    val decoded = runCatching {
        artFile?.absolutePath?.let(::decodeCoverFile)
            ?: audioFile?.absolutePath?.let(::embeddedCover)
    }.getOrNull()
    if (key != null) ArtworkCache.put(key, decoded)
    return decoded
}

/** A decoded cover and the request it answers. A bitmap that belongs to another request is never drawn as that one. */
internal data class ArtworkImage(val source: String, val bitmap: Bitmap?)

/**
 * The cover a surface shows while its request changes: the requested resource and the displayed one are separate, so a
 * track switch holds the previous cover until the target is ready instead of crossfading through the placeholder.
 *
 * [held] is a plain field, written while the composition that produced the image runs; it is not snapshot state because
 * the composition already restarts on the next request or on the new image.
 */
@Stable
internal class TrackArtworkState {
    var held: Bitmap? = null

    /** What a fresh request may show immediately: a cover already decoded for these paths, or for this track. */
    fun cached(request: String, trackKey: String?): Bitmap? =
        ArtworkPeek.get(request) ?: trackKey?.let(ArtworkPeek::getTrack)

    /** The image to draw: the target result, a cached cover, or — for one visual identity — the previous cover. */
    fun visible(image: ArtworkImage, request: String, cached: Bitmap?, holdPrevious: Boolean): Bitmap? = when {
        image.source == request -> image.bitmap
        cached != null -> cached
        holdPrevious -> held
        else -> null
    }
}

/**
 * TDLib cover first, then embedded file artwork; missing/corrupt art uses the theme-friendly fallback.
 *
 * [trackKey] names the occurrence the cover belongs to, so the cover already shown for this track is reused when another
 * surface starts drawing it (swipe preview → current card, mini player → full player).
 *
 * [holdPrevious] is for a surface that shows one track at a time: the cover of the previous track stays while the next
 * one decodes, so a switch is one crossfade instead of a fade through the placeholder. Lists keep it off, because a
 * recycled row must never show another row's cover.
 *
 * [visualScope] identifies the owner of the held cover (for example the account of the queue). A new value drops the
 * held image at once, so a cover of another account or another visual context can never be shown as this one.
 */
@Composable
internal fun TrackArtwork(
    artworkPath: String?,
    audioPath: String?,
    modifier: Modifier,
    background: Color,
    tint: Color,
    symbolSize: Dp = 22.dp,
    cornerRadius: Dp = 9.dp,
    border: Color? = null,
    trackKey: String? = null,
    holdPrevious: Boolean = false,
    visualScope: Any? = null,
    onArtworkReady: ((requestKey: String, trackKey: String?, bitmap: Bitmap) -> Unit)? = null,
) {
    val displayKey = artworkRequestKey(artworkPath, audioPath)
    val state = remember(visualScope) { TrackArtworkState() }
    val cached = remember(displayKey, trackKey) { state.cached(displayKey, trackKey) }
    // A cover drawn from the request cache is published for the occurrence at once, so the next surface of this track
    // (preview → commit → current card) finds it even when this surface leaves before its own decode finishes.
    if (cached != null && trackKey != null) SideEffect { ArtworkPeek.showing(trackKey, cached) }
    val image by produceState<ArtworkImage>(
        initialValue = ArtworkImage(displayKey, cached),
        key1 = artworkPath,
        key2 = audioPath
    ) {
        // The state keeps the previous value across a key change, so the resolved source is the only proof of readiness.
        val decoded = withContext(Dispatchers.IO) { ArtworkImage(displayKey, loadTrackArtwork(artworkPath, audioPath)) }
        value = decoded
        decoded.bitmap?.let { ArtworkPeek.put(displayKey, it, trackKey) }
    }
    // Record the ready cover of the request that owns this composition, so the next request can hold it.
    val readyBitmap = image.bitmap
    if (image.source == displayKey && readyBitmap != null) state.held = readyBitmap
    if (image.source == displayKey && readyBitmap != null) {
        SideEffect { onArtworkReady?.invoke(displayKey, trackKey, readyBitmap) }
    }
    val visible = state.visible(image, displayKey, cached, holdPrevious)
    val mediaMotion = rememberMotionSpec(MotionToken.MediaExpand)
    val shape = RoundedCornerShape(cornerRadius)
    val gradientEnd = lerp(background, tint, 0.14f)
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(background, gradientEnd)))
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = visible,
            animationSpec = mediaMotion.animationSpec(),
            label = "trackArtwork"
        ) { bitmap ->
            if (bitmap != null) {
                Image(
                    bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    val radius = size.minDimension * 0.42f
                    drawCircle(
                        color = tint.copy(alpha = 0.07f),
                        radius = radius,
                        center = Offset(size.width * 0.72f, size.height * 0.28f)
                    )
                    drawCircle(
                        color = tint.copy(alpha = 0.05f),
                        radius = radius * 0.8f,
                        center = Offset(size.width * 0.28f, size.height * 0.78f)
                    )
                }
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = tint, modifier = Modifier.size(symbolSize))
            }
        }
    }
}

/** One cover to warm: the occurrence it belongs to and the two sources the surface will ask for. */
internal data class ArtworkRequest(val trackKey: String, val artworkPath: String?, val audioPath: String?)

/**
 * Decodes the covers of the tracks that come next in the real play order, so a swipe or an automatic transition starts
 * with the target cover instead of a placeholder. Requests are serialised and the newest one owns the work: the result
 * of an older request is discarded, and the shared bounded caches are the only place a prefetched cover lives.
 */
internal object ArtworkPreloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var generation = 0

    /**
     * Starts (or restarts) the prefetch for [requests], nearest first. A newer request — the next track changed, the queue
     * was replaced — cancels the previous work, and only the newest request may publish a cover.
     */
    fun preload(requests: List<ArtworkRequest>) {
        val work = requests.filter { it.artworkPath != null || it.audioPath != null }
        val token = synchronized(this) { ++generation }
        if (work.isEmpty()) return
        scope.launch {
            for (request in work) {
                if (synchronized(this@ArtworkPreloader) { token != generation }) return@launch
                val key = artworkRequestKey(request.artworkPath, request.audioPath)
                if (ArtworkPeek.get(key) != null) continue
                val bitmap = loadTrackArtwork(request.artworkPath, request.audioPath) ?: continue
                // The last request wins: a cover decoded for a track the reader has already left is thrown away.
                if (synchronized(this@ArtworkPreloader) { token != generation }) return@launch
                ArtworkPeek.put(key, bitmap, request.trackKey)
            }
        }
    }
}
