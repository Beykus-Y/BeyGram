package com.beykus.beygram.ui.screens.playback

import android.os.Trace
import android.util.Log
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.R
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

private sealed interface KineticStageState {
    data object Loading : KineticStageState
    data class Ready(val scene: KineticScene) : KineticStageState
    data object Unfit : KineticStageState
}

private fun KineticStageState.label(): String = when (this) {
    KineticStageState.Loading -> "loading"
    is KineticStageState.Ready -> "ready"
    KineticStageState.Unfit -> "unfit"
}

/** Next real vocal line start after [afterIndex], skipping instrumental and blank rows. */
/** Enters the next visual phrase a little before its first word when there is a real gap. */
internal fun kineticDisplayPhraseAt(timeline: KineticPhraseTimeline, positionMs: Long): Int {
    val active = timeline.activePhraseAt(positionMs)
    val early = timeline.activePhraseAt(positionMs + KINETIC_ENTRY_LEAD_MS)
    if (early < 0 || early <= active) return active
    val phrase = timeline.phrases.getOrNull(early) ?: return active
    val previousEnd = timeline.phrases.getOrNull(early - 1)?.endMs
    if (previousEnd != null && previousEnd > positionMs) return active
    val lead = kineticEntryLeadMs(previousEnd, phrase.startMs)
    if (lead <= 0L || positionMs < phrase.startMs - lead) return active
    return early
}

/** Use the same clearance time for the held phrase and cover, without interpolating opacity in static modes. */
internal fun kineticGapDisplayAlpha(
    positionMs: Long,
    endMs: Long?,
    nextStartMs: Long?,
    motion: KineticMotionOptions,
): Float {
    if (endMs == null) return 1f
    val alpha = kineticGapAlpha(positionMs, endMs, nextStartMs)
    return when {
        alpha <= 0.01f -> 0f
        kineticBackdropAnimated(motion) -> alpha
        else -> 1f
    }
}

@Composable
internal fun BgKineticStage(
    trackKey: String,
    document: LyricsDocument,
    position: State<Long>,
    textSize: LyricsTextSize,
    modifier: Modifier = Modifier,
    motion: KineticMotionOptions = KineticMotionOptions(),
    beatSignal: KineticBeatSignal? = null,
    ambientAccent: Color? = null,
    ambientTrackKey: String? = null,
    visualSceneCoverEnabled: Boolean = false,
    artworkBitmap: Bitmap? = null,
    artworkIdentity: String? = null,
) {
    val phrases = remember(document) { KineticPhraseTimeline(document) }
    // Cinema reveals the incoming phrase at its true boundary, never before its timestamp.
    val cinema = motion.cinemaEnabled()
    val sections = remember(document) { KineticSectionDetector.analyze(document) }
    val palette = beyGramPalette()
    val tracing = BuildConfig.DEBUG && motion.diagnostics
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val worker = remember { Dispatchers.Default.limitedParallelism(1) }
    val font = when (textSize) {
        LyricsTextSize.Compact -> 24.sp
        LyricsTextSize.Normal -> 30.sp
        LyricsTextSize.Large -> 36.sp
    }
    val style = remember(font) { TextStyle(fontSize = font, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
    val gap = with(density) { 12.dp.toPx() }
    val strokeWidthPx = with(density) { (font.toPx() * 0.04f).coerceIn(1.5f, 4f) }
    val backdropAmbient = kineticSceneAmbient(trackKey, ambientTrackKey, ambientAccent)
    val backdropWash = remember(trackKey, palette.surface, backdropAmbient, palette.textPrimary, palette.accent) {
        kineticBackdropColor(palette.surface, backdropAmbient, palette.textPrimary, palette.accent)
    }
    val backdropAnimated = kineticBackdropAnimated(motion)
    val backdropAlpha = remember(trackKey) {
        Animatable(
            when {
                backdropWash == null -> 0f
                backdropAnimated -> 0f
                else -> 1f
            }
        )
    }
    LaunchedEffect(trackKey, backdropWash, backdropAnimated) {
        backdropAlpha.animateTo(
            targetValue = if (backdropWash == null) 0f else 1f,
            animationSpec = if (backdropAnimated) tween(KINETIC_BACKDROP_FADE_MS) else snap(),
        )
    }
    val backdropBrush = remember(trackKey, palette.surface, backdropWash) {
        kineticBackdropBrush(palette.surface, backdropWash)
    }
    val sceneArtwork = artworkBitmap?.takeIf {
        visualSceneCoverEnabled && artworkIdentity == trackKey
    }
    val sceneArtworkImage = remember(sceneArtwork) { sceneArtwork?.asImageBitmap() }
    val copyright = document.attribution.copyrightHolder
    val attribution = if (copyright.isNullOrBlank()) {
        stringResource(R.string.lyrics_source_attribution, document.attribution.sourceDisplayName)
    } else {
        stringResource(R.string.lyrics_copyright, copyright)
    }
    BoxWithConstraints(
        // Draw the wash behind the padded text layer: it fills the whole scene without moving any content.
        modifier.fillMaxSize()
            .drawBehind { drawKineticSceneBackdrop(backdropBrush, backdropAlpha.value) }
            .padding(horizontal = 24.dp, vertical = 28.dp)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        // Reserve once per viewport, not per phrase. No jumping when the next line is absent.
        // The optional 2.5D camera already carries its own adjacent scenes.
        val directed = motion.direction != KineticDirection.Studio
        // Long provider credits can wrap. Keep a separate one-entry measurer on the UI
        // thread; the lyric measurer belongs to the worker. Studio keeps its old geometry.
        val minCredit = with(density) { 28.dp.roundToPx() }
        val credit = if (directed) {
            val creditMeasurer = rememberTextMeasurer(cacheSize = 1)
            val creditStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
            val width = constraints.maxWidth
            remember(attribution, creditMeasurer, creditStyle, width, minCredit) {
                val measured = creditMeasurer.measure(
                    text = AnnotatedString(attribution),
                    style = creditStyle,
                    constraints = Constraints(maxWidth = width),
                )
                maxOf(minCredit, measured.size.height)
            }
        } else minCredit
        val showCaption = directed && density.fontScale <= 1.4f &&
            constraints.maxHeight - credit >= with(density) { 312.dp.roundToPx() } &&
            !(motion.followCamera && kineticBackdropAnimated(motion))
        val footer = credit + if (showCaption) with(density) { 46.dp.roundToPx() } else 0
        val viewport = IntSize(constraints.maxWidth, (constraints.maxHeight - footer).coerceAtLeast(0))
        val viewportHeightDp = with(density) { viewport.height.toDp() }
        val cinemaAllowed = cinema && density.fontScale <= 1.4f &&
            viewport.width >= with(density) { 262.dp.roundToPx() } &&
            viewport.height >= with(density) { 286.dp.roundToPx() }
        val earlyEntryEnabled = kineticMotionActive(motion) && !motion.powerSaver && !cinemaAllowed
        val index by remember(phrases, position, earlyEntryEnabled) {
            derivedStateOf {
                if (earlyEntryEnabled) {
                    kineticDisplayPhraseAt(phrases, position.value)
                } else {
                    phrases.activePhraseAt(position.value)
                }
            }
        }
        val latestStarted by remember(phrases, position) {
            derivedStateOf { phrases.latestStartedPhraseAt(position.value) }
        }
        val phrase = phrases.phrases.getOrNull(index)
        val section = sections.sectionAt(phrase?.lineIndex ?: -1)
        val layoutOwner = remember(document, trackKey, viewport, style, measurer, gap, strokeWidthPx, motion.direction) { Any() }
        val cache = remember(layoutOwner) {
            object : LinkedHashMap<Int, KineticStageState>(5, .75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, KineticStageState>?): Boolean = size > 4
            }
        }
        // Track continuous playback only while cinema is selected. Scrubs, seeks and fresh
        // documents must not resurrect an old outgoing card, even for an adjacent phrase.
        var cinemaCrossing by remember(layoutOwner, cinemaAllowed) { mutableIntStateOf(-1) }
        LaunchedEffect(layoutOwner, cinemaAllowed, position) {
            if (!cinemaAllowed) return@LaunchedEffect
            var before = position.value
            var lastStarted = phrases.latestStartedPhraseAt(before)
            snapshotFlow { position.value }.collect { at ->
                val now = phrases.latestStartedPhraseAt(at)
                if (at != before) {
                    if (!kineticCinemaContinuous(before, at)) {
                        cinemaCrossing = -1
                    } else if (now != lastStarted) {
                        val previousEnd = phrases.phrases.getOrNull(lastStarted)?.endMs
                        val start = phrases.phrases.getOrNull(now)?.startMs
                        cinemaCrossing = if (now == lastStarted + 1 &&
                            previousEnd != null && start != null &&
                            before < start && start - previousEnd in 0L..KINETIC_GAP_HOLD_MS
                        ) now else -1
                    }
                }
                before = at
                lastStarted = now
            }
        }
        val cacheVersion = remember(document, trackKey) { mutableIntStateOf(0) }
        val scratch = remember { KineticDrawScratch() }
        val worldLayout = remember(phrases, viewport, trackKey) {
            KineticWorldLayout(phrases.phrases, viewport, trackKey)
        }
        // The cache is read and written only on the composition thread; measurement alone runs on the worker.
        fun cueAt(target: Int) = phrases.phrases.getOrNull(target)
        fun measure(target: Int): KineticStageState {
            val cue = cueAt(target) ?: return KineticStageState.Unfit
            val scene = measureKineticPhraseScene(
                measurer,
                cue,
                31 * trackKey.hashCode() + target,
                viewport,
                style,
                gap,
                sections.sectionAt(cue.lineIndex),
                sections.hasRefrain,
                strokeWidthPx,
                motion.direction,
            )
            return if (scene == null) KineticStageState.Unfit else KineticStageState.Ready(scene)
        }
        // produceState restarts its producer on key changes but retains the old value.
        // Phrase indices are local to a document: never paint track A's phrase 0 for track B.
        // Snapshot the request on the UI thread. A seek may change the derived index while
        // text is measured; never publish an old layout under a newer phrase's cache key.
        val requestedIndex = index
        val stageState by key(layoutOwner) {
            produceState<KineticStageState>(
                initialValue = cache[requestedIndex] ?: KineticStageState.Loading,
                requestedIndex,
                layoutOwner,
            ) {
                if (cueAt(requestedIndex) == null || viewport.width <= 0 || viewport.height <= 0) {
                    value = KineticStageState.Unfit
                    return@produceState
                }
                value = cache[requestedIndex] ?: withContext(worker) { measure(requestedIndex) }
                    .also { cache[requestedIndex] = it }
                val next = requestedIndex + 1
                if (!cache.containsKey(next) && cueAt(next) != null) {
                    cache[next] = withContext(worker) { measure(next) }
                    cacheVersion.intValue++
                }
            }
        }
        val current = (stageState as? KineticStageState.Ready)?.scene?.takeIf { it.index == index }
        // Remembers which phrase was really on screen. This rejects a stale cached scene after a seek
        // and tells a real line change apart from a jump over an instrumental line.
        val lastShownIndex = remember(layoutOwner) { mutableIntStateOf(-1) }
        var lastShownScene by remember(layoutOwner) { mutableStateOf<KineticScene?>(null) }
        val lineStart = phrase?.startMs ?: current?.glyphs?.firstOrNull()?.cue?.startMs
        val lineDuration = phrase?.let { (it.endMs - it.startMs).coerceAtLeast(1L) } ?: 3_000L
        // The outgoing scene is captured once per boundary. If the incoming scene is still measuring,
        // render its plain fallback immediately; when ready it uses the remaining original window.
        val previous = remember(index, layoutOwner) {
            if (index <= 0) {
                null
            } else {
                // Keep the last actually displayed scene while the incoming layout is prepared.
                // The playback clock still limits the handoff; a late result cannot restart it.
                val previousAtChange = lastShownScene?.takeIf { it.index == index - 1 }
                val previousEnd = previousAtChange?.let { scene ->
                    phrases.phrases.getOrNull(scene.index)?.endMs
                        ?: scene.glyphs.maxOfOrNull { it.cue.endMs ?: Long.MIN_VALUE }
                }?.takeIf { it != Long.MIN_VALUE }
                val currentStart = phrases.phrases.getOrNull(index)?.startMs
                val gap = if (previousEnd != null && currentStart != null) {
                    currentStart - previousEnd
                } else {
                    0L
                }
                val continuous = lastShownIndex.intValue == index - 1
                if (previousAtChange != null && continuous &&
                    !kineticGapSuppressesTransition(gap)
                ) {
                    previousAtChange
                } else {
                    null
                }
            }
        }
        // A shared word travels from its old position only when the lines are not mostly the same.
        val carryPairs = remember(current, previous) {
            if (current != null && previous != null) kineticCarryPairs(current, previous) else null
        }
        val carryPreviousIndices = remember(carryPairs, previous) {
            val previousScene = previous
            if (previousScene == null || carryPairs == null) {
                null
            } else {
                carryPairs.mapNotNull { oldGlyph ->
                    if (oldGlyph == null) {
                        null
                    } else {
                        previousScene.glyphs.indexOfFirst { it === oldGlyph }.takeIf { it >= 0 }
                    }
                }.toSet().takeIf { it.isNotEmpty() }
            }
        }
        val carryWorldOffsets = remember(current, previous, index, worldLayout, carryPairs) {
            val currentScene = current
            val previousScene = previous
            if (currentScene != null && previousScene != null && carryPairs != null) {
                val currentPlacement = worldLayout.placements.getOrNull(currentScene.index)
                val previousPlacement = worldLayout.placements.getOrNull(previousScene.index)
                if (currentPlacement != null && previousPlacement != null) {
                    carryPairs.mapIndexed { glyphIndex, oldGlyph ->
                        if (oldGlyph == null || glyphIndex >= currentScene.glyphs.size) {
                            null
                        } else {
                            val newGlyph = currentScene.glyphs[glyphIndex]
                            Offset(
                                (previousPlacement.x - currentPlacement.x) + (oldGlyph.center.x - newGlyph.center.x),
                                (previousPlacement.y - currentPlacement.y) + (oldGlyph.center.y - newGlyph.center.y),
                            )
                        }
                    }
                } else {
                    null
                }
            } else {
                null
            }
        }
        // During an inter-line gap the previous phrase is held on screen until the next montage.
        // A real pause fades it out; after that it is never brought back as an outgoing scene.
        val gapIndex = if (index < 0) latestStarted else -1
        val gapScene = if (gapIndex >= 0) {
            (cache[gapIndex] as? KineticStageState.Ready)?.scene
                ?: lastShownScene?.takeIf { it.index == gapIndex }
        } else {
            null
        }
        val gapEnd = gapScene?.let { scene ->
            phrases.phrases.getOrNull(scene.index)?.endMs
                ?: scene.glyphs.maxOfOrNull { it.cue.endMs ?: Long.MIN_VALUE }
        }?.takeIf { it != Long.MIN_VALUE }
        val gapNextStart = remember(phrases, gapIndex) {
            if (gapIndex >= 0) phrases.phrases.getOrNull(gapIndex + 1)?.startMs else null
        }
        // The boolean only flips when the held phrase clears, while alpha is read in the draw
        // phase from the same playback position. This keeps a long gap from recomposing per frame.
        val showGap by remember(gapScene, gapEnd, gapNextStart, motion, position) {
            derivedStateOf {
                gapScene != null &&
                    kineticGapDisplayAlpha(position.value, gapEnd, gapNextStart, motion) > 0f
            }
        }
        val sceneCoverReveal by remember(sceneArtworkImage, current, showGap, gapEnd, gapNextStart, position) {
            derivedStateOf {
                sceneArtworkImage != null && current == null && !showGap && gapEnd != null &&
                    kineticSceneCoverRevealVisible(
                        positionMs = position.value,
                        previousEndMs = gapEnd,
                        nextStartMs = gapNextStart,
                        outgoingCleared = true,
                    )
            }
        }
        val sceneCoverAlpha by animateFloatAsState(
            targetValue = if (sceneCoverReveal) 1f else 0f,
            animationSpec = if (sceneCoverReveal && kineticBackdropAnimated(motion)) {
                tween(KINETIC_BACKDROP_FADE_MS)
            } else {
                snap()
            },
            label = "kineticSceneCover",
        )
        SideEffect {
            when {
                current != null -> {
                    lastShownIndex.intValue = index
                    lastShownScene = current
                }
                showGap && gapScene != null -> {
                    lastShownIndex.intValue = gapScene.index
                    lastShownScene = gapScene
                }
                index < 0 && !showGap -> {
                    lastShownIndex.intValue = -1
                    lastShownScene = null
                }
            }
        }
        val displayedScene = current ?: gapScene?.takeIf { showGap }
        val displayedText = when {
            current != null -> phrase?.text
            showGap && gapScene != null -> phrases.phrases.getOrNull(gapScene.index)?.text
            else -> null
        }?.takeUnless { it.isBlank() }
        val contentWidth = listOfNotNull(current, previous).maxOfOrNull { scene ->
            val left = scene.glyphs.minOfOrNull { it.origin.x } ?: 0f
            val right = scene.glyphs.maxOfOrNull { it.origin.x + it.layout.size.width } ?: 0f
            right - left
        } ?: 0f
        val effectiveTransition = current?.style?.transition?.let {
            kineticEffectiveTransition(it, contentWidth, viewport.width)
        } ?: KineticTransition.Crossfade
        val transitionEnabled = current != null && previous != null &&
            kineticMotionActive(motion) && !motion.powerSaver && lineStart != null
        val entryLeadMs = if (index >= 0 && lineStart != null) {
            kineticEntryLeadMs(phrases.phrases.getOrNull(index - 1)?.endMs, lineStart)
        } else {
            0L
        }
        val transitionStart = lineStart?.minus(entryLeadMs)
        val transitionDuration = when {
            entryLeadMs > 0L -> entryLeadMs
            directed -> minOf(kineticTransitionDurationMs(lineDuration), 240L)
            else -> kineticTransitionDurationMs(lineDuration)
        }
        // Observe the prefetch completion even when the first lookup missed. A safe call
        // inside takeIf alone cannot subscribe to updates when there is no scene yet.
        val nextScene = if (directed) {
            remember(layoutOwner, index, cacheVersion.intValue) {
                (cache[index + 1] as? KineticStageState.Ready)?.scene?.takeIf { it.index == index + 1 }
            }
        } else {
            (cache[index + 1] as? KineticStageState.Ready)?.scene
                ?.takeIf { it.index == index + 1 && cacheVersion.intValue >= 0 }
        }
        val nextVisible by remember(phrases, index, nextScene, position) {
            derivedStateOf {
                val nextStart = phrases.phrases.getOrNull(index + 1)?.startMs
                nextScene != null && nextStart != null && nextStart - position.value < 2_500L
            }
        }
        val worldMode = motion.followCamera && kineticMotionActive(motion) && !motion.powerSaver &&
            current != null && phrase != null && viewport.width > 0 && viewport.height > 0 &&
            worldLayout.placements.getOrNull(index) != null
        val sceneMotion = remember(motion) { motion.copy(followCamera = false) }
        val cameraDistancePx = with(density) { 18.dp.toPx() }
        val cameraPoseState: State<KineticCameraPose?> = remember(
            index,
            current,
            previous,
            phrase,
            worldLayout,
            cameraDistancePx,
            transitionEnabled,
            transitionStart,
            transitionDuration,
            motion,
            beatSignal,
            viewport,
            position,
        ) {
            val center = Offset(viewport.width / 2f, viewport.height / 2f)
            val slot = worldLayout.placements.getOrNull(index)
            // Measure once per layout, never during the playback-clock update.
            val frame = if (directed && motion.followCamera && current?.sourceWords == true &&
                slot != null && kineticCinematicComposition(current.composition)
            ) {
                var x = 0f
                var y = 0f
                for (glyph in current.glyphs) {
                    x = maxOf(x, center.x - glyph.origin.x, glyph.origin.x + glyph.layout.size.width - center.x)
                    y = maxOf(y, center.y - glyph.origin.y, glyph.origin.y + glyph.layout.size.height - center.y)
                }
                KineticPhraseFrame(center, Offset(x, y) * slot.scale)
            } else null
            derivedStateOf {
                val scene = current ?: return@derivedStateOf null
                val currentPhrase = phrase ?: return@derivedStateOf null
                val placement = worldLayout.placements.getOrNull(index) ?: return@derivedStateOf null
                val at = position.value
                val lineProgress = ((at - currentPhrase.startMs) /
                    (currentPhrase.endMs - currentPhrase.startMs).coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                val followWords = motion.direction.canFollowWords(scene.sourceWords) &&
                    kineticCinematicComposition(scene.composition)
                val focus = if (followWords) kineticFocus(scene.glyphs, at, center) else center
                val requestedZoom = if (followWords) {
                    val activeGlyph = scene.glyphs.lastOrNull { glyph ->
                        glyph.cue.startMs?.let { at >= it } == true
                    } ?: scene.glyphs.firstOrNull()
                    val zoom = activeGlyph?.let {
                        kineticFocusZoom(
                            it.layout.size.width.toFloat(),
                            it.layout.size.height.toFloat(),
                            viewport,
                            ceiling = 1.30f,
                        )
                    } ?: 1f
                    zoom + 0.02f * (beatSignal?.pulseAt(at) ?: 0f)
                } else 1f
                val targetZoom = frame?.zoom(requestedZoom) ?: requestedZoom
                val energetic = motion.style == LyricsMotionStyle.Dynamic || beatSignal?.fast == true
                val reveal = kineticRevealEased(lineProgress)
                val progress = if (transitionEnabled && transitionStart != null) {
                    kineticTransitionProgress(at, transitionStart, transitionDuration)
                } else {
                    1f
                }
                val previousPlacement = previous?.let { worldLayout.placements.getOrNull(it.index) }
                kineticWorldCameraPose(
                    current = placement,
                    previous = previousPlacement,
                    focus = frame?.focus(focus, targetZoom) ?: focus,
                    viewport = viewport,
                    transitionProgress = progress,
                    transitionActive = transitionEnabled && previousPlacement != null,
                    targetZoom = targetZoom,
                    focusStrength = if (followWords) kineticFocusStrength(scene.composition, energetic) else 0f,
                    reveal = reveal,
                )
            }
        }
        if (tracing) {
            LaunchedEffect(document, index, section, stageState, transitionEnabled) {
                val scene = (stageState as? KineticStageState.Ready)?.scene
                Log.d(
                    "BgKinetic",
                    "cue source=${document.attribution.sourceId} mode=${document.syncMode} section=$section " +
                        "refrainConfidence=${sections.confidence} line=${phrase?.lineIndex ?: -1} phrase=$index state=${stageState.label()} " +
                        "wholeLine=${scene?.wholeLine} glyphs=${scene?.glyphs?.size} seed=${scene?.seed} " +
                        "layout=${scene?.layoutNote ?: "none"} typeface=${scene?.style?.main?.typeface} " +
                        "accentTypeface=${scene?.style?.accent?.typeface} outline=${scene?.style?.outlineWords} " +
                        "transition=$effectiveTransition enabled=$transitionEnabled duration=$transitionDuration lead=$entryLeadMs " +
                        "viewport=${viewport.width}x${viewport.height} motion=${motion} positionMs=${position.value}",
                )
            }
        }
        val cinemaPhrase = displayedScene?.let { phrases.phrases.getOrNull(it.index) }
        val showPlainFallback = phrase != null && !worldMode && (displayedScene == null || displayedText == null)
        if (showCaption && current != null && phrase != null && nextVisible) {
            val upcoming = phrases.phrases.getOrNull(index + 1)
            if (upcoming != null && kineticPreviewAllowed(phrase, upcoming)) {
                Text(
                    text = upcoming.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = viewportHeightDp)
                        .fillMaxWidth().height(40.dp).clipToBounds()
                        .testTag("bg-kinetic-upcoming").clearAndSetSemantics { },
                )
            }
        }
        if (!showPlainFallback) {
            Text(
                text = attribution,
                color = palette.textSecondary,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        if (cinemaAllowed && displayedScene != null && displayedText != null && cinemaPhrase != null) {
            val place = worldLayout.placements.getOrNull(displayedScene.index)
            val comingFrom = worldLayout.placements.getOrNull(displayedScene.index - 1)
            val side = if (place != null && comingFrom != null && place.x != comingFrom.x) {
                if (place.x < comingFrom.x) -1f else 1f
            } else if (displayedScene.index % 2 == 0) 1f else -1f
            val lastLine = phrases.phrases.getOrNull(displayedScene.index - 1)?.lineIndex
            val sectionChanged = lastLine != null &&
                sections.sectionAt(cinemaPhrase.lineIndex) != sections.sectionAt(lastLine)
            val move = kineticCinemaMove(sectionChanged, displayedScene.index % 2 != 0)
            Box(
                Modifier.fillMaxWidth().height(viewportHeightDp).align(Alignment.TopCenter).clipToBounds()
                    .testTag("bg-kinetic-canvas").semantics { text = AnnotatedString(displayedText) },
            ) {
                KineticCinemaShot(
                    scene = displayedScene,
                    outgoing = previous.takeIf {
                        current != null && transitionEnabled && cinemaCrossing == displayedScene.index
                    },
                    outgoingEndMs = phrases.phrases.getOrNull(displayedScene.index - 1)?.endMs,
                    phraseStartMs = cinemaPhrase.startMs,
                    phraseDuration = (cinemaPhrase.endMs - cinemaPhrase.startMs).coerceAtLeast(1L),
                    move = move,
                    side = side,
                    viewport = viewport,
                    position = position,
                    options = sceneMotion,
                    beatSignal = beatSignal,
                    foreground = palette.textPrimary,
                    accent = palette.accent,
                    inGap = current == null,
                    gapEnd = gapEnd,
                    gapNextStart = gapNextStart,
                )
            }
        } else if (worldMode && current != null && phrase != null) {
            val currentScene = current
            val currentPlacement = worldLayout.placements.getOrNull(index)
            if (currentPlacement != null) {
                Box(
                    Modifier.fillMaxWidth().height(viewportHeightDp).align(Alignment.TopCenter).clipToBounds()
                        .testTag("bg-kinetic-canvas")
                        .semantics { text = AnnotatedString(displayedText ?: phrase.text) },
                ) {
                    KineticWorldBackground(
                        camera = cameraPoseState,
                        position = position,
                        beatSignal = beatSignal,
                        accent = palette.accent,
                        foreground = palette.textPrimary,
                    )
                    previous?.let { scene ->
                        val placement = worldLayout.placements.getOrNull(scene.index)
                        if (placement != null) {
                            key("previous-${scene.index}") {
                                KineticWorldSceneLayer(
                                    scene = scene,
                                    placement = placement,
                                    camera = cameraPoseState,
                                    position = position,
                                    motion = sceneMotion,
                                    beatSignal = beatSignal,
                                    foreground = palette.textPrimary,
                                    accent = palette.textPrimary,
                                    layerAlpha = 0.45f,
                                    accentEnabled = false,
                                    entryTransition = null,
                                    transitionStart = null,
                                    transitionDuration = transitionDuration,
                                    transitionEnabled = false,
                                    carryPairs = null,
                                    carryOffsets = null,
                                    skipCarryKeys = null,
                                    skipCarryIndices = carryPreviousIndices,
                                    cameraDistancePx = cameraDistancePx,
                                    tracing = tracing,
                                    fadeStartMs = phrase.startMs,
                                )
                            }
                        }
                    }
                    if (nextVisible) nextScene?.let { scene ->
                        val placement = worldLayout.placements.getOrNull(scene.index)
                        if (placement != null) {
                            key("next-${scene.index}") {
                                KineticWorldSceneLayer(
                                    scene = scene,
                                    placement = placement,
                                    camera = cameraPoseState,
                                    position = position,
                                    motion = sceneMotion,
                                    beatSignal = beatSignal,
                                    foreground = palette.textPrimary,
                                    accent = palette.textPrimary,
                                    layerAlpha = 0.26f,
                                    accentEnabled = false,
                                    entryTransition = null,
                                    transitionStart = null,
                                    transitionDuration = transitionDuration,
                                    transitionEnabled = false,
                                    carryPairs = null,
                                    carryOffsets = null,
                                    skipCarryKeys = null,
                                    skipCarryIndices = null,
                                    cameraDistancePx = cameraDistancePx,
                                    tracing = tracing,
                                )
                            }
                        }
                    }
                    key("current-${currentScene.index}") {
                        KineticWorldSceneLayer(
                            scene = currentScene,
                            placement = currentPlacement,
                            camera = cameraPoseState,
                            position = position,
                            motion = sceneMotion,
                            beatSignal = beatSignal,
                            foreground = palette.textPrimary,
                            accent = palette.accent,
                            layerAlpha = 1f,
                            accentEnabled = true,
                            entryTransition = null,
                            transitionStart = transitionStart,
                            transitionDuration = transitionDuration,
                            transitionEnabled = transitionEnabled,
                            carryPairs = carryPairs,
                            carryOffsets = carryWorldOffsets,
                            skipCarryKeys = null,
                            skipCarryIndices = null,
                            cameraDistancePx = cameraDistancePx,
                            tracing = tracing,
                        )
                    }
                }
            }
        } else if (displayedScene != null && displayedText != null) {
            Canvas(
                Modifier.fillMaxWidth().height(viewportHeightDp).align(Alignment.TopCenter).clipToBounds()
                    .testTag("bg-kinetic-canvas")
                    .semantics { text = AnnotatedString(displayedText) },
            ) {
                if (tracing) Trace.beginSection("BG Kinetic draw")
                try {
                    val at = position.value
                    if (current == null && gapScene != null) {
                        // Between phrases the last prepared scene holds its final pose and fades
                        // only for a real pause with motion enabled; otherwise its opacity stays fixed.
                        drawKineticScene(
                            scene = gapScene,
                            atMs = at,
                            motion = sceneMotion,
                            beatSignal = beatSignal,
                            foreground = palette.textPrimary,
                            accent = palette.textPrimary,
                            globalAlpha = kineticGapDisplayAlpha(at, gapEnd, gapNextStart, sceneMotion),
                            accentEnabled = false,
                            scratch = scratch,
                        )
                    } else if (current != null) {
                        val progress = if (transitionEnabled) {
                            kineticTransitionProgress(at, transitionStart!!, transitionDuration)
                        } else {
                            1f
                        }
                        val outgoing = if (transitionEnabled && progress < 1f) {
                            outgoingTransform(effectiveTransition, progress, viewport)
                        } else {
                            KineticSceneTransform(Offset.Zero, 1f, 0f)
                        }
                        val incoming = if (transitionEnabled) {
                            incomingTransform(effectiveTransition, progress, viewport)
                        } else {
                            KineticSceneTransform(Offset.Zero, 1f, 0f)
                        }
                        if (previous != null && transitionEnabled && progress < 1f) {
                            drawKineticScene(
                                scene = previous,
                                atMs = at,
                                motion = motion,
                                beatSignal = beatSignal,
                                foreground = palette.textPrimary,
                                accent = palette.textPrimary,
                                globalAlpha = 1f - progress,
                                accentEnabled = false,
                                extra = outgoing,
                                entryTransition = effectiveTransition,
                                entryProgress = progress,
                                entryExiting = true,
                                skipCarryIndices = carryPreviousIndices,
                                scratch = scratch,
                            )
                        }
                        drawKineticScene(
                            scene = current,
                            atMs = at,
                            motion = motion,
                            beatSignal = beatSignal,
                            foreground = palette.textPrimary,
                            accent = palette.accent,
                            globalAlpha = incomingAlpha(progress, previous != null),
                            accentEnabled = true,
                            extra = incoming,
                            entryTransition = effectiveTransition,
                            entryProgress = progress,
                            carryPairs = carryPairs,
                            carryProgress = progress,
                            scratch = scratch,
                        )
                    }
                } finally {
                    if (tracing) Trace.endSection()
                }
            }
        } else if (phrase != null) {
            // The scene may be loading or genuinely too tall (e.g. RTL at a large font scale).
            // Measure the attribution before the weighted scroll region: its wrapped, scaled
            // text can be taller than the fixed reserve of the unchanged animated canvas.
            key(trackKey, document, index) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()
                            .testTag("bg-kinetic-fallback-viewport"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = phrase.text,
                            style = style,
                            color = palette.textPrimary,
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        )
                    }
                    Text(text = attribution, color = palette.textSecondary, fontSize = 12.sp)
                }
            }
        }
        if (sceneArtworkImage != null && sceneCoverAlpha > 0.001f) {
            val coverShape = RoundedCornerShape(18.dp)
            Image(
                bitmap = sceneArtworkImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(112.dp)
                    .clip(coverShape)
                    .border(1.dp, palette.surface.copy(alpha = 0.76f), coverShape)
                    .graphicsLayer { alpha = sceneCoverAlpha }
                    .testTag("bg-kinetic-visual-scene-cover"),
            )
        }
    }
}











private const val KINETIC_BACKDROP_FADE_MS = 420

/**
 * A static cover wash for the whole scene: it reaches the scene edges and fades into the surface. It contains no drift,
 * parallax or beat motion, so Calm and reduced motion show exactly the same gradient, and reducing motion only skips the
 * colour fade. It is resolved per track, so a new record starts from the theme surface and never borrows the previous
 * track's palette.
 */
internal fun kineticBackdropBrush(surface: Color, wash: Color?): Brush? = wash?.let {
    Brush.verticalGradient(
        0.0f to it,
        0.72f to surface,
        1.0f to surface,
    )
}

internal fun DrawScope.drawKineticSceneBackdrop(brush: Brush?, alpha: Float) {
    if (alpha > 0.001f && brush != null) {
        drawRect(brush = brush, alpha = alpha)
    }
}

@Composable
private fun KineticWorldBackground(
    camera: State<KineticCameraPose?>,
    position: State<Long>,
    beatSignal: KineticBeatSignal?,
    accent: Color,
    foreground: Color,
) {
    Canvas(Modifier.fillMaxSize()) {
        val pose = camera.value ?: return@Canvas
        val at = position.value
        val pulse = (beatSignal?.pulseAt(at) ?: 0f).coerceIn(0f, 1f)
        val minSide = minOf(size.width, size.height)
        val parallaxX = (pose.x * 0.055f) % size.width.coerceAtLeast(1f)
        val parallaxY = (pose.y * 0.045f) % size.height.coerceAtLeast(1f)
        val drift = (at / 1_000f)
        for (index in 0..1) {
            val x = if (index == 0) {
                (size.width * 0.28f - parallaxX + size.width) % size.width
            } else {
                (size.width * 0.78f - parallaxX * 0.7f + size.width) % size.width
            }
            val y = if (index == 0) {
                (size.height * 0.34f - parallaxY + size.height) % size.height
            } else {
                (size.height * 0.72f - parallaxY * 0.8f + size.height) % size.height
            }
            val radiusFactor = if (index == 0) 0.48f else 0.38f
            val phase = drift * (0.07f + index * 0.02f)
            val cx = x + sin(phase) * minSide * 0.04f
            val cy = y + cos(phase * 1.3f) * minSide * 0.03f
            val baseRadius = minSide * radiusFactor
            val color = if (index == 0) accent else foreground
            for (ring in 6 downTo 1) {
                val fraction = ring / 6f
                drawCircle(
                    color = color.copy(alpha = (0.0015f + 0.0012f * pulse) * (7f - ring)),
                    radius = baseRadius * fraction,
                    center = Offset(cx, cy),
                )
            }
        }
    }
}

@Composable
private fun KineticWorldSceneLayer(
    scene: KineticScene,
    placement: KineticWorldPlacement,
    camera: State<KineticCameraPose?>,
    position: State<Long>,
    motion: KineticMotionOptions,
    beatSignal: KineticBeatSignal?,
    foreground: Color,
    accent: Color,
    layerAlpha: Float,
    accentEnabled: Boolean,
    entryTransition: KineticTransition?,
    transitionStart: Long?,
    transitionDuration: Long,
    transitionEnabled: Boolean,
    carryPairs: List<KineticGlyphs?>?,
    carryOffsets: List<Offset?>?,
    skipCarryKeys: Set<String>?,
    skipCarryIndices: Set<Int>?,
    cameraDistancePx: Float,
    tracing: Boolean,
    fadeStartMs: Long? = null,
    fadeDurationMs: Long = 600L,
) {
    val scratch = remember { KineticDrawScratch() }
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            val pose = camera.value
            if (pose == null) {
                alpha = 0f
            } else {
                translationX = (placement.x - pose.x) * pose.zoom
                translationY = (placement.y - pose.y) * pose.zoom
                scaleX = placement.scale * pose.zoom
                scaleY = placement.scale * pose.zoom
                rotationZ = placement.rotation - pose.roll
                rotationY = kineticSafeYaw(placement.yaw - pose.yaw, reducedMotion = false)
                rotationX = (placement.pitch - pose.pitch).coerceIn(-30f, 30f)
                val fade = if (fadeStartMs != null) {
                    1f - ((position.value - fadeStartMs) / fadeDurationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    1f
                }
                alpha = layerAlpha * (0.15f + 0.85f * fade)
                cameraDistance = cameraDistancePx
            }
        },
    ) {
        if (tracing) Trace.beginSection("BG Kinetic world layer")
        try {
            val at = position.value
            val progress = if (transitionEnabled && transitionStart != null) {
                kineticTransitionProgress(at, transitionStart, transitionDuration)
            } else {
                1f
            }
            drawKineticScene(
                scene = scene,
                atMs = at,
                motion = motion,
                beatSignal = beatSignal,
                foreground = foreground,
                accent = accent,
                globalAlpha = 1f,
                accentEnabled = accentEnabled,
                entryTransition = entryTransition,
                entryProgress = progress,
                carryPairs = carryPairs,
                carryOffsets = carryOffsets,
                carryProgress = progress,
                skipCarryKeys = skipCarryKeys,
                skipCarryIndices = skipCarryIndices,
                scratch = scratch,
            )
        } finally {
            if (tracing) Trace.endSection()
        }
    }
}




