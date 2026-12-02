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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
    val index by remember(timeline, position) { derivedStateOf { timeline.activeLineAt(position.value) } }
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
        val cache = remember(document, viewport, style, measurer, gap) {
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
        val previous = (cache[index - 1] as? KineticStageState.Ready)?.scene
            ?.takeIf { it.index == index - 1 }
        val lineStart = current?.glyphs?.firstOrNull()?.cue?.startMs
        val lineDuration = document.lines.getOrNull(index)?.endMs
            ?.let { end -> lineStart?.let { (end - it).coerceAtLeast(1L) } }
            ?: 3_000L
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
        val transitionDuration = kineticTransitionDurationMs(lineDuration)
        val showPlaceholder = current == null && previous != null && stageState != KineticStageState.Unfit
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
                        "transition=$effectiveTransition enabled=$transitionEnabled duration=$transitionDuration " +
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
        if ((current != null || showPlaceholder) && line != null) {
            Canvas(Modifier.fillMaxSize().testTag("bg-kinetic-canvas").semantics { text = AnnotatedString(line.text) }) {
                if (tracing) Trace.beginSection("BG Kinetic draw")
                try {
                    val at = position.value
                    val progress = if (transitionEnabled) {
                        kineticTransitionProgress(at, lineStart!!, transitionDuration)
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
                    if (previous != null && progress < 1f) {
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
                        )
                    } else if (current == null && previous != null && showPlaceholder) {
                        // A prepared outgoing scene stays as a neutral, non-vocal placeholder for one frame.
                        drawKineticScene(
                            scene = previous,
                            atMs = at,
                            motion = motion,
                            beatSignal = beatSignal,
                            foreground = palette.textPrimary,
                            accent = palette.textPrimary,
                            globalAlpha = 0.35f,
                            accentEnabled = false,
                        )
                    }
                    if (current != null) {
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
                        )
                    }
                } finally {
                    if (tracing) Trace.endSection()
                }
            }
        } else if (line != null) {
            // No prepared scene and no outgoing scene: keep the current line readable instead of
            // showing an empty frame while the first measurement completes or an unfit line stays.
            Text(
                text = line.text,
                style = style,
                color = palette.textPrimary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

