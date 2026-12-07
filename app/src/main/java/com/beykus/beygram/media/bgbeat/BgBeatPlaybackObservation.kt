package com.beykus.beygram.media.bgbeat

import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackRepeatMode
import com.beykus.beygram.playback.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private data class BgBeatPlaybackInputs(
    val item: PlaybackItem?,
    val queue: List<PlaybackItem>,
    val queueIndex: Int,
    val shuffleEnabled: Boolean,
    val repeatMode: PlaybackRepeatMode,
    val bgMixActive: Boolean,
    val timelineHasNext: Boolean?,
)

private fun PlaybackState.bgBeatInputs() = BgBeatPlaybackInputs(
    item, queue, queueIndex, shuffleEnabled, repeatMode, bgMixActive, timelineHasNext
)

/**
 * Progress, buffering and playback speed don't affect analysis identity. Source resolution in playback
 * still emits immediately; recheck on a slower clock while there is an item, because a same-path file
 * replacement or an asynchronously resolved lookahead need not change the playback snapshot.
 */
internal suspend fun Flow<PlaybackState>.collectBgBeatChecks(
    enabled: Flow<Boolean>,
    accountId: Flow<String?>,
    recheckMs: Long = 2_000L,
    onCheck: (enabled: Boolean) -> Unit,
) {
    combine(map { it.bgBeatInputs() }.distinctUntilChanged(), enabled, accountId) { input, enabledNow, account ->
        Triple(input, enabledNow, account)
    }.distinctUntilChanged().collectLatest { (input, enabledNow) ->
        onCheck(enabledNow)
        while (enabledNow && input.item != null) {
            delay(recheckMs)
            onCheck(true)
        }
    }
}
