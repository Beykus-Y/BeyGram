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

/**
 * The last word whose real source timing has already started. Keeping it through a short gap avoids
 * dropping the emphasis between sung words and never runs ahead of the source cue.
 */
internal fun activeWordIndex(words: List<LyricWord>, positionMs: Long): Int =
    words.indexOfLast { positionMs >= it.startMs }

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
                    position.longValue = confirmedPosition()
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
)

internal fun PlaybackState.lyricsSignal(expected: LyricsPlaybackOccurrence): LyricsPlaybackSignal {
    if (!matchesLyricsOccurrence(expected)) return LyricsPlaybackSignal(NO_POSITION)
    // While sampling, emitting each engine tick would unnecessarily restart the frame collector.
    return if (canReadMedia3()) {
        LyricsPlaybackSignal(if (playing) NO_POSITION else positionMs, readMedia3 = true, sampleMedia3 = playing)
    } else {
        LyricsPlaybackSignal(positionMs.coerceAtLeast(0L))
    }
}

private fun PlaybackState.matchesLyricsOccurrence(expected: LyricsPlaybackOccurrence): Boolean =
    item?.key == expected.itemKey && item.accountId == expected.accountId && queueIndex == expected.queueIndex

private fun PlaybackState.canReadMedia3(): Boolean =
    !bgMixActive && !isBuffering && !waitingForNetwork && !failed
