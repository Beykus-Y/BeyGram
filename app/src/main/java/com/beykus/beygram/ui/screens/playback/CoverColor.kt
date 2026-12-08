package com.beykus.beygram.ui.screens.playback

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.beykus.beygram.ui.accessibility.systemReducedMotion
import com.beykus.beygram.ui.theme.BeyGramTokens
import com.beykus.beygram.ui.theme.LocalBeyGramTokens
import com.beykus.beygram.ui.theme.MinAccentContrast
import com.beykus.beygram.ui.theme.MinTextContrast
import com.beykus.beygram.ui.theme.contrastRatio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File

/** Largest share of the cover colour mixed into the mini player. */
internal const val MINI_COVER_TINT = 0.30f

/** Largest share of the cover colour mixed into the full player sheet. */
internal const val FULL_COVER_TINT = 0.40f

private const val SAMPLE_SIZE = 32
private const val BUCKET_LEVELS = 16
private const val BUCKETS = BUCKET_LEVELS * BUCKET_LEVELS * BUCKET_LEVELS
private const val TINT_STEP = 0.02f
private const val CACHED_COVER_COLORS = 256

/**
 * The colour that stands for a cover: the bucket of colourful pixels with the most weight, where a pixel counts more
 * the more saturated it is, so a vivid subject beats a large grey background. Returns an opaque ARGB value, or null
 * when no pixel carries colour (transparent, near-black, near-white or empty art).
 */
internal fun dominantCoverColor(argb: IntArray): Int? {
    val population = IntArray(BUCKETS)
    val sumR = IntArray(BUCKETS)
    val sumG = IntArray(BUCKETS)
    val sumB = IntArray(BUCKETS)
    var usable = 0
    for (pixel in argb) {
        if ((pixel ushr 24) < 128) continue
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        // Near-black and near-white pixels are frames, shadows and highlights; they say little about the colour.
        if (maxOf(r, maxOf(g, b)) < 20 || minOf(r, minOf(g, b)) > 235) continue
        val bucket = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
        population[bucket]++
        sumR[bucket] += r
        sumG[bucket] += g
        sumB[bucket] += b
        usable++
    }
    if (usable == 0) return null
    var best = -1
    var bestScore = -1f
    for (bucket in 0 until BUCKETS) {
        val count = population[bucket]
        if (count == 0) continue
        val r = sumR[bucket] / count
        val g = sumG[bucket] / count
        val b = sumB[bucket] / count
        val high = maxOf(r, maxOf(g, b))
        val low = minOf(r, minOf(g, b))
        val saturation = if (high == 0) 0f else (high - low).toFloat() / high
        val score = count * (0.08f + saturation * saturation)
        if (score > bestScore) {
            best = bucket
            bestScore = score
        }
    }
    val count = population[best]
    return (0xFF shl 24) or
        ((sumR[best] / count) shl 16) or
        ((sumG[best] / count) shl 8) or
        (sumB[best] / count)
}

/** Black or white, whichever reads better on [background]. One of the two always reaches [MinTextContrast]. */
internal fun readableInk(background: Color): Color =
    if (contrastRatio(Color.Black, background) >= contrastRatio(Color.White, background)) Color.Black else Color.White

/** Colours of a player surface after a cover tint: the surface itself, its primary text and its muted text. */
internal data class CoverSurface(val surface: Color, val text: Color, val muted: Color)

/**
 * Mixes [source] into [base], as far as the theme still holds its contrast. The accent keeps the contrast it had on
 * [base] (up to 3:1), and the tint shrinks until it does. Theme text stays when it still reads on the mixed colour;
 * otherwise black or white takes over. Nothing is ever made less readable than the theme had it on [base].
 */
internal fun coverSurface(
    base: Color,
    source: Color,
    text: Color,
    muted: Color,
    accent: Color,
    maxAmount: Float
): CoverSurface {
    val accentFloor = minOf(MinAccentContrast, contrastRatio(accent, base))
    var amount = maxAmount.coerceIn(0f, 1f)
    while (amount > 0f && contrastRatio(accent, lerp(base, source, amount)) < accentFloor) {
        amount = (amount - TINT_STEP).coerceAtLeast(0f)
    }
    val surface = lerp(base, source, amount)
    val (textOnSurface, mutedOnSurface) = coverInkOn(surface, base, text, muted)
    return CoverSurface(surface, textOnSurface, mutedOnSurface)
}

/**
 * Text colours that read on [surface] the way the theme read on [base]. Used both for the target of a cover change and
 * for every frame of the animated surface, so a crossfade never shows text over a background it was not chosen for.
 */
internal fun coverInkOn(surface: Color, base: Color, text: Color, muted: Color): Pair<Color, Color> {
    val textOnSurface =
        if (contrastRatio(text, surface) >= minOf(MinTextContrast, contrastRatio(text, base))) text
        else readableInk(surface)
    val mutedOnSurface =
        if (contrastRatio(muted, surface) >= minOf(MinTextContrast, contrastRatio(muted, base))) muted
        else textOnSurface
    return textOnSurface to mutedOnSurface
}

/** Tokens for a player whose surface follows its cover, the surface colour, and a soft precomputed ambient tint. */
internal data class CoverTokens(
    val tokens: BeyGramTokens,
    val surface: Color,
    /** Animated ambient tint used by the player chrome; it may still be leaving the previous track's colour. */
    val ambientAccent: Color = surface,
    /** The visual key (track key) whose cover produced [ambientAccent] and [ambientTarget]. */
    val ambientKey: String? = null,
    /** Unanimated target belonging to [ambientKey]; safe for surfaces that must not show another track's palette. */
    val ambientTarget: Color = ambientAccent
)

/**
 * Soft top-of-sheet ambient colour derived from the precomputed cover colour. Keeps the gradient lightweight
 * (no realtime blur) and subtly richer than the flat tinted surface without compromising readability.
 */
internal fun coverAmbientColor(surface: Color, source: Color?, maxAmount: Float = 0.28f): Color {
    if (source == null || source == surface) return surface
    return lerp(surface, source, maxAmount.coerceIn(0f, 1f))
}

/** Largest share of the precomputed cover ambient mixed into the kinetic scene wash. */
internal const val KINETIC_BACKDROP_TINT = 0.50f

/**
 * The light wash behind the kinetic scene, or null when a track has no resolved cover palette and the scene must stay
 * on the plain theme surface. [ambient] is already a subtle cover/surface mix; it is mixed further only while both the
 * scene text and the accent keep the contrast they had on [surface]. No bitmap is decoded here.
 */
internal fun kineticBackdropColor(surface: Color, ambient: Color?, text: Color, accent: Color): Color? {
    if (ambient == null || ambient == surface) return null
    val textFloor = minOf(MinTextContrast, contrastRatio(text, surface))
    val accentFloor = minOf(MinAccentContrast, contrastRatio(accent, surface))
    var amount = KINETIC_BACKDROP_TINT
    while (amount > 0f) {
        val candidate = lerp(surface, ambient, amount)
        if (contrastRatio(text, candidate) >= textFloor - 0.01f &&
            contrastRatio(accent, candidate) >= accentFloor - 0.01f
        ) {
            return candidate
        }
        amount = (amount - TINT_STEP).coerceAtLeast(0f)
    }
    return null
}

/** An ambient colour is safe for [trackKey] only when it was resolved for that same track. */
internal fun kineticSceneAmbient(trackKey: String, ambientKey: String?, ambient: Color?): Color? =
    ambient.takeIf { ambientKey == trackKey }

/**
 * Tokens of a player tinted by the cover of [artworkPath] and [audioPath]. A track without a cover takes the theme
 * accent instead. The requested cover and the displayed one are separate: while the next cover is still decoding, the
 * surface keeps the colour of the cover that is on screen, so a track switch never flashes the bare theme in between.
 * With [enabled] false the tokens stay the theme's.
 *
 * [visualScope] owns the held colour — another account or another queue must not tint a player with it.
 * [visualKey] identifies the record the colour belongs to, so a surface that must never borrow a previous track's
 * palette (the kinetic scene) can tell a held colour from the current one.
 */
@Composable
internal fun rememberCoverTokens(
    artworkPath: String?,
    audioPath: String?,
    enabled: Boolean,
    maxAmount: Float,
    base: Color? = null,
    visualScope: Any? = null,
    visualKey: String? = null
): CoverTokens {
    val tokens = LocalBeyGramTokens.current
    val surfaceBase = base ?: tokens.surface
    val key = "${artworkPath.orEmpty()}|${audioPath.orEmpty()}|$enabled"
    val held = remember(visualScope) { CoverTintState() }
    val known = remember(key) { CoverTintIndex.get(key) }
    val lookup by produceState(initialValue = CoverLookup("", null), key1 = key) {
        val color = if (enabled) trackCoverColor(artworkPath, audioPath) else null
        CoverTintIndex.put(key, color)
        value = CoverLookup(key, color)
    }
    val resolved = resolveCoverTint(
        enabled = enabled,
        requestKey = key,
        resolvedKey = lookup.key,
        resolvedColor = lookup.color,
        known = known,
        heldColor = held.color,
        heldReady = held.ready,
        visualKey = visualKey,
        heldKey = held.key
    )
    // A resolved request (even a track without a cover) becomes the held surface; until then the previous one stays.
    if (resolved.ready && (lookup.key == key || known != null)) {
        held.color = resolved.color
        held.ready = true
        held.key = resolved.key
    }
    val ready = resolved.ready
    val target = remember(ready, resolved.color, surfaceBase, tokens, maxAmount) {
        if (ready) {
            coverSurface(surfaceBase, resolved.color ?: tokens.accent, tokens.text, tokens.muted, tokens.accent, maxAmount)
        } else {
            CoverSurface(surfaceBase, tokens.text, tokens.muted)
        }
    }
    val mediaMotion = rememberMotionSpec(MotionToken.MediaExpand)
    val surface by animateColorAsState(
        targetValue = target.surface,
        animationSpec = mediaMotion.animationSpec(),
        label = "coverSurface"
    )
    val ambientTarget = remember(ready, target.surface, resolved.color, tokens.accent) {
        if (ready) coverAmbientColor(target.surface, resolved.color ?: tokens.accent) else target.surface
    }
    val ambient by animateColorAsState(
        targetValue = ambientTarget,
        animationSpec = mediaMotion.animationSpec(),
        label = "coverAmbient"
    )
    // The text follows the surface actually on screen, frame by frame: the colour is never chosen for the surface the
    // animation is heading to. It switches at most once per transition, where both candidates read equally well.
    val ink = remember(surface, surfaceBase, target.text, target.muted) {
        coverInkOn(surface, surfaceBase, target.text, target.muted)
    }
    return remember(tokens, surface, ambient, ink, resolved.key, ambientTarget) {
        CoverTokens(
            tokens = tokens.copy(bg = surface, surface = surface, text = ink.first, muted = ink.second),
            surface = surface,
            ambientAccent = ambient,
            ambientKey = resolved.key,
            ambientTarget = ambientTarget
        )
    }
}

private data class CoverLookup(val key: String, val color: Color?)

/**
 * What a player surface tints with while [requestKey] resolves, whether that colour belongs to the request, and which
 * [visualKey] produced it. A held colour keeps its previous key so another surface cannot claim it as its own.
 */
internal data class CoverTintResolution(val color: Color?, val ready: Boolean, val key: String? = null)

/**
 * The colour a surface should show. A resolved answer for another request is stale and never becomes this one's tint:
 * the surface keeps exactly what is on screen (a cover tint or the accent of a cover-less track) until the target
 * resolves. Only a surface that has not shown anything yet starts from the plain theme.
 */
internal fun resolveCoverTint(
    enabled: Boolean,
    requestKey: String,
    resolvedKey: String,
    resolvedColor: Color?,
    known: CoverTint?,
    heldColor: Color?,
    heldReady: Boolean,
    visualKey: String? = null,
    heldKey: String? = null
): CoverTintResolution = when {
    !enabled -> CoverTintResolution(null, false)
    resolvedKey == requestKey -> CoverTintResolution(resolvedColor, true, visualKey)
    known != null -> CoverTintResolution(known.color, true, visualKey)
    heldReady -> CoverTintResolution(heldColor, true, heldKey)
    else -> CoverTintResolution(null, false)
}

/**
 * The last colour a player surface showed. A plain field: the composition already restarts on the resolved lookup, and
 * the value is read while the next cover decodes.
 */
@Stable
private class CoverTintState {
    var color: Color? = null
    var ready: Boolean = false
    var key: String? = null
}

/**
 * Colours already resolved for a request key (both paths plus [enabled]). Reading one lets a surface that comes back —
 * previous track, reopen of the player — start tinted instead of fading from the theme. Bounded like the other caches.
 */
internal class CoverTint(val color: Color?)

private object CoverTintIndex {
    private val cache = LruCache<String, CoverTint>(CACHED_COVER_COLORS)

    @Synchronized fun get(key: String): CoverTint? = cache.get(key)
    @Synchronized fun put(key: String, color: Color?) {
        cache.put(key, CoverTint(color))
    }
}

/**
 * One cover-colour calculation per already compatible [artworkCacheKey] while it runs. A caller that arrives for the
 * same key joins the running work instead of decoding and sampling the cover again; a caller that leaves only stops
 * waiting, and the work is cancelled when the last waiter leaves. An entry holds only the running coroutine and its
 * waiter count; the shared structure stores no request paths, track data or bitmaps.
 */
internal class CoverColorFlights(private val scope: CoroutineScope) {
    private class Entry(val result: Deferred<Color?>) {
        var waiters = 0
    }

    private val flights = mutableMapOf<String, Entry>()

    suspend fun await(key: String, resolve: suspend () -> Color?): Color? {
        val entry = synchronized(flights) {
            flights.getOrPut(key) { Entry(scope.async(start = CoroutineStart.LAZY) { resolve() }) }
                .also { it.waiters++ }
        }
        try {
            return entry.result.await()
        } finally {
            synchronized(flights) {
                if (--entry.waiters == 0) {
                    flights.remove(key)
                    entry.result.cancel()
                }
            }
        }
    }
}

private val coverColorFlights = CoverColorFlights(CoroutineScope(SupervisorJob() + Dispatchers.IO))

/**
 * The colour of a track's cover, or null when it has none. The file is decoded on IO and sampled on the default
 * dispatcher, so the main thread only reads the result. Colours are cached per cover file; concurrent callers for the
 * same cover share one calculation instead of decoding and sampling it twice.
 */
internal suspend fun trackCoverColor(artworkPath: String?, audioPath: String?): Color? = withContext(Dispatchers.IO) {
    val artFile = artworkPath?.let(::File)?.takeIf { it.isFile }
    val audioFile = audioPath?.let(::File)?.takeIf { it.isFile }
    val key = artworkCacheKey(artFile, audioFile) ?: return@withContext null
    CoverColorCache.get(key)?.let { return@withContext it.color }
    coverColorFlights.await(key) {
        // The previous waiter may have completed between the cache read above and joining the flight.
        val cached = CoverColorCache.get(key)
        if (cached != null) {
            cached.color
        } else {
            val bitmap = loadTrackArtwork(artworkPath, audioPath)
            val color = bitmap?.let { withContext(Dispatchers.Default) { sampleCoverColor(it) } }
            CoverColorCache.put(key, CachedCoverColor(color))
            color
        }
    }
}

private fun sampleCoverColor(bitmap: Bitmap): Color? {
    val small = Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
    return try {
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        small.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        dominantCoverColor(pixels)?.let { Color(it) }
    } finally {
        // The scaled copy is ours to free; the decoded cover is shared with the artwork cache and must stay alive.
        if (small !== bitmap) small.recycle()
    }
}

private class CachedCoverColor(val color: Color?)

/** Colour per cover file, so a track played again does not decode or sample its art again. */
private object CoverColorCache {
    private val cache = LruCache<String, CachedCoverColor>(CACHED_COVER_COLORS)
    @Synchronized fun get(key: String): CachedCoverColor? = cache.get(key)
    @Synchronized fun put(key: String, value: CachedCoverColor) {
        cache.put(key, value)
    }
}
