package com.beykus.beygram.ui.screens.playback

import android.os.Trace
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.R
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsTimeline
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
private fun nextKineticVocalStart(document: LyricsDocument, afterIndex: Int): Long? {
    for (index in afterIndex + 1 until document.lines.size) {
        val line = document.lines[index]
        if (line.startMs != null && !line.isInstrumental && line.text.isNotBlank()) return line.startMs
    }
    return null
}

/** Enters the next line a little before its first word when there is a real gap to do it in. */
internal fun kineticDisplayLineAt(
    document: LyricsDocument,
    timeline: LyricsTimeline,
    positionMs: Long,
): Int {
    val active = timeline.activeLineAt(positionMs)
    val early = timeline.activeLineAt(positionMs + KINETIC_ENTRY_LEAD_MS)
    if (early < 0 || early <= active) return active
    val line = document.lines.getOrNull(early) ?: return active
    val start = line.startMs ?: return active
    if (line.isInstrumental || line.text.isBlank()) return active
    if (positionMs < start - KINETIC_ENTRY_LEAD_MS) return active
    val previousEnd = document.lines.getOrNull(early - 1)?.endMs
    if (previousEnd != null && previousEnd > positionMs) return active
    val gap = if (previousEnd != null) start - previousEnd else Long.MAX_VALUE
    if (gap < KINETIC_ENTRY_LEAD_MS) return active
    return early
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
) {
    val timeline = remember(document) { LyricsTimeline(document) }
    val index by remember(timeline, position) {
        derivedStateOf { kineticDisplayLineAt(document, timeline, position.value) }
    }
    val latestStarted by remember(timeline, position) {
        derivedStateOf { document.activeLineIndex(position.value) }
    }
    val line = document.lines.getOrNull(index)?.takeUnless { it.isInstrumental || it.text.isBlank() }
    val sections = remember(document) { KineticSectionDetector.analyze(document) }
    val section = sections.sectionAt(index)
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
    BoxWithConstraints(
        modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 28.dp).clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val viewport = IntSize(constraints.maxWidth, (constraints.maxHeight - with(density) { 28.dp.roundToPx() }).coerceAtLeast(0))
        val cache = remember(document, trackKey, viewport, style, measurer, gap, strokeWidthPx) {
            object : LinkedHashMap<Int, KineticStageState>(5, .75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, KineticStageState>?): Boolean = size > 4
            }
        }
        // The cache is read and written only on the composition thread; measurement alone runs on the worker.
        fun cueAt(target: Int) = document.lines.getOrNull(target)
            ?.takeUnless { it.isInstrumental || it.text.isBlank() }
        fun measure(target: Int): KineticStageState {
            val cue = cueAt(target) ?: return KineticStageState.Unfit
            val scene = measureKineticScene(
                measurer,
                target,
                cue,
                31 * trackKey.hashCode() + target,
                viewport,
                style,
                gap,
                sections.sectionAt(target),
                sections.hasRefrain,
                strokeWidthPx,
            )
            return if (scene == null) KineticStageState.Unfit else KineticStageState.Ready(scene)
        }
        val stageState by produceState<KineticStageState>(
            initialValue = cache[index] ?: KineticStageState.Loading,
            trackKey,
            document,
            index,
            cache,
        ) {
            if (cueAt(index) == null || viewport.width <= 0 || viewport.height <= 0) {
                value = KineticStageState.Unfit
                return@produceState
            }
            value = cache[index] ?: withContext(worker) { measure(index) }.also { cache[index] = it }
            val next = index + 1
            if (!cache.containsKey(next) && cueAt(next) != null) {
                cache[next] = withContext(worker) { measure(next) }
            }
        }
        val current = (stageState as? KineticStageState.Ready)?.scene?.takeIf { it.index == index }
        // Remembers which phrase was really on screen. This rejects a stale cached scene after a seek
        // and tells a real line change apart from a jump over an instrumental line.
        val lastShownIndex = remember(document, trackKey, viewport, style) { mutableIntStateOf(-1) }
        var lastShownScene by remember(document, trackKey, viewport, style) { mutableStateOf<KineticScene?>(null) }
        val lineStart = current?.glyphs?.firstOrNull()?.cue?.startMs
            ?: document.lines.getOrNull(index)?.startMs
        val lineDuration = document.lines.getOrNull(index)?.endMs
            ?.let { end -> lineStart?.let { (end - it).coerceAtLeast(1L) } }
            ?: 3_000L
        // The outgoing scene is captured once per line, at the moment the line changes. If the new
        // scene was not prepared yet, there is no outgoing scene at all: the new line appears as
        // plain text and later fades in, so the old phrase can never reappear after a loading gap.
        val previous = remember(index, document, trackKey, cache) {
            if (index <= 0) {
                null
            } else {
                val currentAtChange = (cache[index] as? KineticStageState.Ready)?.scene
                val previousAtChange = (cache[index - 1] as? KineticStageState.Ready)?.scene
                val previousEnd = previousAtChange?.let { scene ->
                    document.lines.getOrNull(scene.index)?.endMs
                        ?: scene.glyphs.maxOfOrNull { it.cue.endMs ?: Long.MIN_VALUE }
                }?.takeIf { it != Long.MIN_VALUE }
                val currentStart = document.lines.getOrNull(index)?.startMs
                val gap = if (previousEnd != null && currentStart != null) {
                    currentStart - previousEnd
                } else {
                    0L
                }
                val continuous = lastShownIndex.intValue == index - 1
                if (currentAtChange != null && previousAtChange != null && continuous &&
                    !kineticGapSuppressesTransition(gap)
                ) {
                    previousAtChange
                } else {
                    null
                }
            }
        }
        // A shared word travels from its old position only when the lines are not mostly the same.
        val carryPrevious = remember(current, previous) {
            if (current != null && previous != null && kineticCarryAllowed(current, previous)) previous else null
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
            document.lines.getOrNull(scene.index)?.endMs
                ?: scene.glyphs.maxOfOrNull { it.cue.endMs ?: Long.MIN_VALUE }
        }?.takeIf { it != Long.MIN_VALUE }
        val gapNextStart = remember(document, gapIndex) {
            if (gapIndex >= 0) nextKineticVocalStart(document, gapIndex) else null
        }
        // The boolean only flips when the gap ends, while the fading alpha is read in the draw
        // phase from the same playback position. This keeps a long gap from recomposing per frame.
        val showGap by remember(gapScene, gapEnd, gapNextStart, position) {
            derivedStateOf {
                gapScene != null &&
                    (gapEnd == null || kineticGapAlpha(position.value, gapEnd, gapNextStart) > 0.01f)
            }
        }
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
        val displayedLine = when {
            current != null -> line
            showGap && gapScene != null -> document.lines.getOrNull(gapScene.index)
            else -> null
        }?.takeUnless { it.isInstrumental || it.text.isBlank() }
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
            kineticEntryLeadMs(document.lines.getOrNull(index - 1)?.endMs, lineStart)
        } else {
            0L
        }
        val transitionStart = lineStart?.minus(entryLeadMs)
        val transitionDuration = if (entryLeadMs > 0L) entryLeadMs else kineticTransitionDurationMs(lineDuration)
        if (tracing) {
            LaunchedEffect(document, index, section, stageState, transitionEnabled) {
                val scene = (stageState as? KineticStageState.Ready)?.scene
                Log.d(
                    "BgKinetic",
                    "cue source=${document.attribution.sourceId} mode=${document.syncMode} section=$section " +
                        "refrainConfidence=${sections.confidence} line=$index state=${stageState.label()} " +
                        "wholeLine=${scene?.wholeLine} glyphs=${scene?.glyphs?.size} seed=${scene?.seed} " +
                        "layout=${scene?.layoutNote ?: "none"} typeface=${scene?.style?.main?.typeface} " +
                        "accentTypeface=${scene?.style?.accent?.typeface} outline=${scene?.style?.outlineWords} " +
                        "transition=$effectiveTransition enabled=$transitionEnabled duration=$transitionDuration lead=$entryLeadMs " +
                        "viewport=${viewport.width}x${viewport.height} motion=${motion} positionMs=${position.value}",
                )
            }
        }
        val copyright = document.attribution.copyrightHolder
        Text(
            text = if (copyright.isNullOrBlank()) {
                stringResource(R.string.lyrics_source_attribution, document.attribution.sourceDisplayName)
            } else {
                stringResource(R.string.lyrics_copyright, copyright)
            },
            color = palette.textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        if (displayedScene != null && displayedLine != null) {
            Canvas(
                Modifier.fillMaxSize().testTag("bg-kinetic-canvas")
                    .semantics { text = AnnotatedString(displayedLine.text) },
            ) {
                if (tracing) Trace.beginSection("BG Kinetic draw")
                try {
                    val at = position.value
                    if (current == null && gapScene != null) {
                        // Between phrases the last prepared scene holds its final pose and fades
                        // only for a real pause, so the stage never blinks empty between lines.
                        drawKineticScene(
                            scene = gapScene,
                            atMs = at,
                            motion = motion,
                            beatSignal = beatSignal,
                            foreground = palette.textPrimary,
                            accent = palette.textPrimary,
                            globalAlpha = if (gapEnd == null) 1f else kineticGapAlpha(at, gapEnd, gapNextStart),
                            accentEnabled = false,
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
                            carryFrom = carryPrevious,
                        )
                    }
                } finally {
                    if (tracing) Trace.endSection()
                }
            }
        } else if (line != null) {
            // No prepared scene yet: keep the current line readable instead of showing an empty
            // frame or the previous phrase while the first measurement completes.
            Text(
                text = line.text,
                style = style,
                color = palette.textPrimary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


