package com.beykus.beygram.media.bgbeat

import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.GrowingPlaybackSource
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BgBeatPlaybackObservationTest {
    @Test
    fun ticksAreIgnoredButResolvedFilesQueueAndAccountChangesCheckImmediately() = runTest {
        val growing = song.copy(growing = GrowingPlaybackSource(
            totalSize = 100L,
            readablePrefix = { 20L },
            isComplete = { false },
            completedPath = { null },
            isDownloading = { true },
            onNeedMore = {},
        ))
        val firstNext = song.copy(key = "next", path = "/music/next.mp3")
        val playback = MutableStateFlow(
            PlaybackState(item = growing, queue = listOf(growing, firstNext), queueIndex = 0, intentPlaying = true)
        )
        val enabled = MutableStateFlow(true)
        val account = MutableStateFlow<String?>("one")
        val checks = mutableListOf<Pair<String?, Boolean>>()
        backgroundScope.launch {
            playback.collectBgBeatChecks(enabled, account) { active, _ ->
                checks += playback.value.item?.path to active
                BgBeatCheckTargets.None
            }
        }
        runCurrent()

        repeat(7) { tick ->
            advanceTimeBy(250)
            playback.value = playback.value.copy(
                positionMs = (tick + 1) * 250L, bufferedFraction = (tick + 1) / 10f, speed = 1.25f
            )
            runCurrent()
        }
        assertEquals(listOf(song.path to true), checks)

        val completed = growing.copy(path = "/music/complete.mp3", growing = null)
        playback.value = playback.value.copy(item = completed, queue = listOf(completed, firstNext))
        runCurrent()
        assertEquals(2, checks.size)
        assertEquals(completed.path to true, checks.last())

        playback.value = playback.value.copy(queue = listOf(completed, firstNext.copy(key = "replacement")))
        runCurrent()
        assertEquals(3, checks.size)

        account.value = "two"
        runCurrent()
        assertEquals(4, checks.size)
        advanceTimeBy(20_000)
        runCurrent()
        assertEquals(4, checks.size)
    }

    @Test
    fun onlyPendingLookaheadIsRetriedAndChecksStopAsSoonAsItResolves() = runTest {
        val playback = MutableStateFlow(PlaybackState(item = song, intentPlaying = true))
        val enabled = MutableStateFlow(true)
        val account = MutableStateFlow<String?>("one")
        var nextResolved = false
        val checks = mutableListOf<BgBeatCheckTargets>()
        backgroundScope.launch {
            playback.collectBgBeatChecks(enabled, account) { _, targets ->
                checks += targets
                if (targets.lookahead && !nextResolved) BgBeatCheckTargets.LookaheadOnly else BgBeatCheckTargets.None
            }
        }
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(BgBeatCheckTargets.Both, BgBeatCheckTargets.LookaheadOnly), checks)

        nextResolved = true // The next item's source resolves without a new PlaybackState.
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(BgBeatCheckTargets.LookaheadOnly, checks.last())
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(3, checks.size)
    }

    @Test
    fun pausingCancelsRetriesAndResumingHasABoundedRetryWindow() = runTest {
        val playback = MutableStateFlow(PlaybackState(item = song, intentPlaying = true))
        val enabled = MutableStateFlow(true)
        val account = MutableStateFlow<String?>("one")
        val checks = mutableListOf<Boolean>()
        backgroundScope.launch {
            playback.collectBgBeatChecks(enabled, account) { active, _ ->
                checks += active
                BgBeatCheckTargets.Both
            }
        }
        runCurrent()
        advanceTimeBy(1_000)
        playback.value = playback.value.copy(intentPlaying = false)
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(2, checks.size) // Initial check and pause, no background stats.

        playback.value = playback.value.copy(intentPlaying = true)
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(6, checks.size) // Resume and exactly three retries.
        enabled.value = false
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(listOf(true, true, true, true, true, true, false), checks)
    }

    @Test
    fun finishingCurrentAnalysisWakesLookaheadWithoutRecheckingCurrent() = runTest {
        val playback = MutableStateFlow(PlaybackState(item = song, intentPlaying = true))
        val enabled = MutableStateFlow(true)
        val account = MutableStateFlow<String?>("one")
        val wake = MutableStateFlow(0L)
        val checks = mutableListOf<BgBeatCheckTargets>()
        backgroundScope.launch {
            playback.collectBgBeatChecks(enabled, account, wake) { _, targets ->
                checks += targets
                BgBeatCheckTargets.None
            }
        }
        runCurrent()
        wake.value = 1L
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf(BgBeatCheckTargets.Both, BgBeatCheckTargets.LookaheadOnly), checks)
    }

    private val song = PlaybackItem(
        key = "current", kind = MediaKind.Audio, path = "/music/current.mp3", title = "Song", durationSeconds = 120
    )
}
