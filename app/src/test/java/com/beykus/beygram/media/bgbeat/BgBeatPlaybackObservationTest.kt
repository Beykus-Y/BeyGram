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
        val playback = MutableStateFlow(PlaybackState(item = growing, queue = listOf(growing, firstNext), queueIndex = 0))
        val enabled = MutableStateFlow(true)
        val account = MutableStateFlow<String?>("one")
        val checks = mutableListOf<Pair<String?, Boolean>>()
        backgroundScope.launch {
            playback.collectBgBeatChecks(enabled, account) { checks += playback.value.item?.path to it }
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
    }

    @Test
    fun boundedFallbackChecksReplacementAndStopsWhenDisabledOrEmpty() = runTest {
        val playback = MutableStateFlow(PlaybackState(item = song))
        val enabled = MutableStateFlow(true)
        val account = MutableStateFlow<String?>("one")
        var externalFileVersion = 1
        val checks = mutableListOf<Pair<Int, Boolean>>()
        backgroundScope.launch {
            playback.collectBgBeatChecks(enabled, account) { checks += externalFileVersion to it }
        }
        runCurrent()
        externalFileVersion = 2 // Replaced at the same path without a new PlaybackState.
        advanceTimeBy(1_999)
        runCurrent()
        assertEquals(listOf(1 to true), checks)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(1 to true, 2 to true), checks)

        enabled.value = false
        runCurrent()
        advanceTimeBy(6_000)
        runCurrent()
        assertEquals(listOf(1 to true, 2 to true, 2 to false), checks)

        playback.value = PlaybackState()
        enabled.value = true
        runCurrent()
        val checksWhileEmpty = checks.size
        advanceTimeBy(6_000)
        runCurrent()
        assertEquals(checksWhileEmpty, checks.size)
    }

    private val song = PlaybackItem(
        key = "current", kind = MediaKind.Audio, path = "/music/current.mp3", title = "Song", durationSeconds = 120
    )
}
