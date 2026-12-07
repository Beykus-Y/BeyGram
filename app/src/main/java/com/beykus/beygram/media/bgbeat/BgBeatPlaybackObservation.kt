package com.beykus.beygram.media.bgbeat

import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackRepeatMode
import com.beykus.beygram.playback.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private data class BgBeatPlaybackInputs(
    val item: PlaybackItem?,
    val queue: List<PlaybackItem>,
    val queueIndex: Int,
    val shuffleEnabled: Boolean,
    val repeatMode: PlaybackRepeatMode,
    val bgMixActive: Boolean,
    val intentPlaying: Boolean,
    val timelineHasNext: Boolean?,
)

private fun PlaybackState.bgBeatInputs() = BgBeatPlaybackInputs(
    item, queue, queueIndex, shuffleEnabled, repeatMode, bgMixActive, intentPlaying, timelineHasNext
)

internal data class BgBeatCheckTargets(val current: Boolean, val lookahead: Boolean) {
    val any: Boolean get() = current || lookahead

    companion object {
        val Both = BgBeatCheckTargets(current = true, lookahead = true)
        val LookaheadOnly = BgBeatCheckTargets(current = false, lookahead = true)
        val None = BgBeatCheckTargets(current = false, lookahead = false)
    }
}

private data class BgBeatObservedInputs(
    val playback: BgBeatPlaybackInputs,
    val enabled: Boolean,
    val account: String?,
)

/**
 * Ignore progress/buffering updates before touching the files. A source may still be resolved without a new playback
 * snapshot (notably for lookahead), so retry only the unresolved target for a short window while playback is intended.
 * Success, pausing, a new source or disabling cancels the old retry window. Analysis completion wakes lookahead only.
 */
internal suspend fun Flow<PlaybackState>.collectBgBeatChecks(
    enabled: Flow<Boolean>,
    accountId: Flow<String?>,
    lookaheadWake: Flow<Long> = flowOf(0L),
    recheckMs: Long = 2_000L,
    maxRetries: Int = 3,
    onCheck: (enabled: Boolean, targets: BgBeatCheckTargets) -> BgBeatCheckTargets,
) {
    var previous: BgBeatObservedInputs? = null
    combine(map { it.bgBeatInputs() }.distinctUntilChanged(), enabled, accountId, lookaheadWake) { input, on, account, wake ->
        BgBeatObservedInputs(input, on, account) to wake
    }.distinctUntilChanged().collectLatest { (input) ->
        val targets = if (input != previous) BgBeatCheckTargets.Both else BgBeatCheckTargets.LookaheadOnly
        previous = input
        var waiting = onCheck(input.enabled, targets)
        repeat(maxRetries) {
            if (!input.enabled || !input.playback.intentPlaying || !waiting.any) return@collectLatest
            delay(recheckMs)
            waiting = onCheck(true, waiting)
        }
    }
}
