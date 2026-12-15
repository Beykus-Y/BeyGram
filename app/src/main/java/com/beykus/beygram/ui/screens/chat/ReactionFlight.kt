package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull

internal data class ReactionFlightTarget(val messageId: Long, val option: ReactionOption)

internal class ReactionFlightState {
    class Flight(val target: ReactionFlightTarget, val source: Offset)

    val anchors = mutableMapOf<ReactionFlightTarget, LayoutCoordinates>()
    private var latest: Flight? = null
    var active by mutableStateOf<Flight?>(null)
        private set

    fun capture(target: ReactionFlightTarget, source: Offset): Flight =
        Flight(target, source).also { latest = it; active = null }

    fun accept(flight: Flight) {
        if (latest === flight) {
            latest = null
            active = flight
        }
    }

    fun finish(flight: Flight) {
        if (active === flight) active = null
    }
}

internal val LocalReactionFlight = compositionLocalOf<ReactionFlightState?> { null }

internal fun reactionFlightPosition(source: Offset, target: Offset, progress: Float, lift: Float): Offset =
    source + (target - source) * progress - Offset(0f, 4f * progress * (1f - progress) * lift)

private fun Offset.isInside(size: IntSize): Boolean =
    x in 0f..size.width.toFloat() && y in 0f..size.height.toFloat()

/** The transport confirms the addition first. Presentation then waits briefly for the actual chip to be laid out. */
@Composable
internal fun ReactionFlightOverlay(
    state: ReactionFlightState,
    observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit
) {
    val flight = state.active ?: return
    val motion = rememberMotionSpec(MotionToken.ReactionFlight)
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val progress = remember(flight) { Animatable(0f) }
    var ready by remember(flight) { mutableStateOf(false) }
    LaunchedEffect(flight, motion) {
        if (!motion.isInstant) {
            ready = withTimeoutOrNull(450) {
                while (true) {
                    withFrameNanos { }
                    val viewport = root ?: continue
                    val origin = viewport.mediaScreenBounds()?.topLeft ?: continue
                    val target = state.anchors[flight.target]?.mediaScreenBounds()?.center ?: continue
                    if (!(flight.source - origin).isInside(viewport.size) || !(target - origin).isInside(viewport.size)) break
                    return@withTimeoutOrNull true
                }
                false
            } == true
            if (ready) progress.animateTo(1f, motion.animationSpec())
        }
        state.finish(flight)
    }
    if (motion.isInstant) return
    Box(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned { root = it }) {
        if (ready) {
            Box(
                Modifier.size(32.dp).clearAndSetSemantics { }
                    .graphicsLayer {
                        val viewport = root
                        val origin = viewport?.mediaScreenBounds()?.topLeft
                        val target = state.anchors[flight.target]?.mediaScreenBounds()?.center
                        if (viewport == null || origin == null || target == null || !(target - origin).isInside(viewport.size)) {
                            alpha = 0f
                        } else {
                            val fraction = progress.value
                            val point = reactionFlightPosition(flight.source, target, fraction, 28.dp.toPx() * motion.intensity) - origin
                            translationX = point.x - size.width / 2f
                            translationY = point.y - size.height / 2f
                            scaleX = 1f - fraction * 0.3f
                            scaleY = scaleX
                            alpha = ((1f - fraction) * 5f).coerceIn(0f, 1f)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                ReactionGlyph(flight.target.option, 28.dp, 24.sp, observeCustomEmoji, observeFile, downloadFile, animated = false)
            }
        }
    }
}
