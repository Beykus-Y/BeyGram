package com.beykus.beygram.ui.screens.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val NO_POSITION = -1L
private const val MAX_INTERPOLATION_LEAD_MS = 120L
private const val MAX_SMOOTH_DRIFT_MS = 90.0
private const val MAX_CLOCK_STEP_MS = 100.0
private const val CORRECTION_WINDOW_MS = 120.0

/**
 * The last word whose real source timing has already started. Keeping it through a short gap avoids
 * dropping the emphasis between sung words and never runs ahead of the source cue.
 */
internal fun activeWordIndex(words: List<LyricWord>, positionMs: Long): Int =
    words.indexOfLast { positionMs >= it.startMs }

/**
 * Projects the audible position between confirmed engine snapshots without owning an accumulating clock.
 * Each confirmation is an anchor; the projection only advances from it by monotonic elapsed time and the
 * confirmed speed, is capped by [MAX_INTERPOLATION_LEAD_MS], and snaps on a seek or a large discontinuity.
 * Small offsets between the projection and a new confirmation are corrected gradually and never backwards.
 */
internal class LyricsSmoothClock {
    private var displayedMs = NO_POSITION
    private var lastNanos = 0L
    private var confirmedMs = NO_POSITION
    private var speed = 1f
    private var frozen = false
    private var correctionMs = 0.0
    private var correctionStartNanos = 0L

    fun confirm(positionMs: Long, speed: Float, interpolate: Boolean, nowNanos: Long): Long {
        if (positionMs < 0L || !interpolate) {
            reset(positionMs, nowNanos, frozen = true)
            return positionMs
        }
        val safeSpeed = speed.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.25f, 4f) ?: 1f
        val predicted = advanceTo(nowNanos)
        val drift = if (predicted < 0L) Double.POSITIVE_INFINITY else (positionMs - predicted).toDouble()
        if (predicted < 0L || kotlin.math.abs(drift) > MAX_SMOOTH_DRIFT_MS) {
            reset(positionMs, nowNanos)
            this.speed = safeSpeed
            return positionMs
        }
        this.speed = safeSpeed
        frozen = false
        lastNanos = nowNanos
        confirmedMs = positionMs
        correctionMs = drift
        correctionStartNanos = nowNanos
        return predicted
    }

    fun advance(nowNanos: Long): Long = advanceTo(nowNanos)

    private fun advanceTo(nowNanos: Long): Long {
        if (displayedMs < 0L || frozen) return displayedMs
        val elapsedMs = ((nowNanos - lastNanos) / 1_000_000.0).coerceIn(0.0, MAX_CLOCK_STEP_MS)
        val correctionActive = correctionMs != 0.0 &&
            nowNanos - correctionStartNanos < (CORRECTION_WINDOW_MS * 1_000_000.0).toLong()
        val rate = if (correctionActive) {
            (speed.toDouble() + correctionMs / CORRECTION_WINDOW_MS).coerceAtLeast(0.1)
        } else {
            speed.toDouble()
        }
        if (!correctionActive) correctionMs = 0.0
        var next = displayedMs + elapsedMs * rate
        val leadLimit = confirmedMs + MAX_INTERPOLATION_LEAD_MS
        if (next > leadLimit) next = leadLimit.toDouble()
        displayedMs = next.toLong()
        lastNanos = nowNanos
        return displayedMs
    }

    private fun reset(positionMs: Long, nowNanos: Long, frozen: Boolean = false) {
        displayedMs = positionMs
        lastNanos = nowNanos
        confirmedMs = positionMs
        this.frozen = frozen
        correctionMs = 0.0
        speed = 1f
    }
}

/**
 * Samples the current Media3 item directly while visible and playing. BG Mix publishes the native
 * master deck position through the same engine state and can change rate during a transition.
 */
@Composable
internal fun rememberLyricsPosition(player: MusicPlayerUi, targetFps: Int = 60): State<Long> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val item = player.item
    val occurrence = remember(item.key, item.accountId, player.queueIndex) {
        LyricsPlaybackOccurrence(item.key, item.accountId, player.queueIndex)
    }
    val position = remember(occurrence) { mutableLongStateOf(NO_POSITION) }
    val smoothClock = remember(occurrence) { LyricsSmoothClock() }
    LaunchedEffect(occurrence, owner, context, targetFps) {
        val interval = 1_000_000_000L / targetFps
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            PlaybackEngine.state.map { it.lyricsSignal(occurrence) }
                .distinctUntilChanged()
                .collectLatest { signal ->
                    val controller = if (signal.readMedia3) PlaybackEngine.player(context) else null
                    fun confirmedPosition(): Long {
                        if (controller == null) return signal.confirmedPositionMs
                        return if (controller.currentMediaItem?.mediaId == item.systemMediaId) {
                            controller.currentPosition.coerceAtLeast(0L)
                        } else {
                            NO_POSITION
                        }
                    }
                    position.longValue = smoothClock.confirm(
                        confirmedPosition(),
                        signal.speed,
                        signal.interpolateNative,
                        System.nanoTime(),
                    )
                    if (signal.interpolateNative) {
                        var nextFrame = Long.MIN_VALUE
                        while (true) {
                            val frame = withFrameNanos { it }
                            if (frame < nextFrame) continue
                            nextFrame = if (nextFrame == Long.MIN_VALUE) frame + interval
                            else nextFrame + ((frame - nextFrame) / interval + 1L) * interval
                            val snapshot = PlaybackEngine.state.value
                            if (!snapshot.matchesLyricsOccurrence(occurrence) || !snapshot.nativeLyricsPlaying()) break
                            position.longValue = smoothClock.advance(frame)
                        }
                        return@collectLatest
                    }
                    if (!signal.sampleMedia3) return@collectLatest
                    var nextFrame = Long.MIN_VALUE
                    while (true) {
                        val frame = withFrameNanos { it }
                        if (frame < nextFrame) continue
                        nextFrame = if (nextFrame == Long.MIN_VALUE) frame + interval
                        else nextFrame + ((frame - nextFrame) / interval + 1L) * interval
                        val snapshot = PlaybackEngine.state.value
                        if (!snapshot.matchesLyricsOccurrence(occurrence) || !snapshot.canReadMedia3() || !snapshot.playing) {
                            break
                        }
                        position.longValue = confirmedPosition()
                    }
                }
        }
    }
    return position
}

internal data class LyricsPlaybackOccurrence(val itemKey: String, val accountId: String, val queueIndex: Int)

internal data class LyricsPlaybackSignal(
    val confirmedPositionMs: Long,
    val readMedia3: Boolean = false,
    val sampleMedia3: Boolean = false,
    val interpolateNative: Boolean = false,
    val speed: Float = 1f,
)

internal fun PlaybackState.lyricsSignal(expected: LyricsPlaybackOccurrence): LyricsPlaybackSignal {
    if (!matchesLyricsOccurrence(expected)) return LyricsPlaybackSignal(NO_POSITION)
    // While sampling, emitting each engine tick would unnecessarily restart the frame collector.
    return if (canReadMedia3()) {
        LyricsPlaybackSignal(if (playing) NO_POSITION else positionMs, readMedia3 = true, sampleMedia3 = playing)
    } else {
        val nativePlaying = nativeLyricsPlaying()
        LyricsPlaybackSignal(
            confirmedPositionMs = positionMs.coerceAtLeast(0L),
            interpolateNative = nativePlaying,
            speed = speed,
        )
    }
}

private fun PlaybackState.matchesLyricsOccurrence(expected: LyricsPlaybackOccurrence): Boolean =
    item?.key == expected.itemKey && item.accountId == expected.accountId && queueIndex == expected.queueIndex

private fun PlaybackState.canReadMedia3(): Boolean =
    !bgMixActive && !isBuffering && !waitingForNetwork && !failed

/** BG Mix owns the audible deck and publishes native snapshots; only these may be interpolated. */
private fun PlaybackState.nativeLyricsPlaying(): Boolean =
    bgMixActive && playing && !isBuffering && !waitingForNetwork && !failed

