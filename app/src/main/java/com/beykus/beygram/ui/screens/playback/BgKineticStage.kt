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
        if (tracing) {
            LaunchedEffect(document, index, section, stageState) {
                val scene = (stageState as? KineticStageState.Ready)?.scene
                Log.d(
                    "BgKinetic",
                    "cue source=${document.attribution.sourceId} mode=${document.syncMode} section=$section " +
                        "refrainConfidence=${sections.confidence} line=$index state=${stageState.label()} " +
                        "wholeLine=${scene?.wholeLine} glyphs=${scene?.glyphs?.size} seed=${scene?.seed} " +
                        "layout=${scene?.layoutNote ?: "none"} " +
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
        if (current != null && line != null) {
            Canvas(Modifier.fillMaxSize().testTag("bg-kinetic-canvas").semantics { text = AnnotatedString(line.text) }) {
                if (tracing) Trace.beginSection("BG Kinetic draw")
                try {
                    drawKineticScene(current, position.value, motion, beatSignal, palette.textPrimary, palette.accent)
                } finally {
                    if (tracing) Trace.endSection()
                }
            }
        } else if (line != null && stageState == KineticStageState.Unfit) {
            Text(
                text = line.text,
                style = style,
                color = palette.textPrimary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
