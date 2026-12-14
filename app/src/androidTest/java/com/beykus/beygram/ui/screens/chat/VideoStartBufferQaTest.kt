package com.beykus.beygram.ui.screens.chat

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.VideoBufferQaActivity
import com.beykus.beygram.playback.VideoStartBuffer
import com.beykus.beygram.playback.loadControlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class VideoStartBufferQaTest {
    private data class Case(val buffer: VideoStartBuffer, val growing: Boolean)
    private data class Row(val ttffMs: Long, val seekMs: Long, val rebuffers: Int, val rebufferMs: Long)

    @Test
    fun compareRealGrowingFileAndCompleteFile() {
        assertEquals("1.11.1", BuildConfig.MEDIA3_VERSION)
        val run = InstrumentationRegistry.getInstrumentation()
        val clip = run.context.assets.open("video-buffer-qa-1121.mp4").use { it.readBytes() }
        assertTrue("fixture cannot cover both controlled stalls", clip.size in 650_000..900_000)
        val cases = VideoStartBuffer.entries.map { Case(it, true) } +
            listOf(Case(VideoStartBuffer.DEFAULT, false), Case(VideoStartBuffer.MS_100, false))
        val random = Random(1121)
        val samples = cases.associateWith { mutableListOf<Row>() }
        ActivityScenario.launch(VideoBufferQaActivity::class.java).use { screen ->
            lateinit var activity: VideoBufferQaActivity
            screen.onActivity { activity = it }
            assertTrue("video test has no actual surface", activity.surfaceReady.await(5, TimeUnit.SECONDS))
            repeat(5) { round ->
                cases.shuffled(random).forEach { case ->
                    val row = measure(activity, clip, case)
                    samples.getValue(case) += row
                    Log.i("BGVideoBufferQa", "BG_VIDEO_QA_ROW round=" + (round + 1) + " growing=" + case.growing +
                        " buffer=" + case.buffer.wire + " ttff_ms=" + row.ttffMs + " seek_ready_ms=" +
                        row.seekMs + " rebuffers=" + row.rebuffers + " rebuffer_ms=" + row.rebufferMs)
                }
            }
        }
        // Positive/negative controls. A clip that never starves does not validate the experiment.
        assertTrue(samples.getValue(Case(VideoStartBuffer.DEFAULT, true)).count { it.rebuffers > 0 } >= 3)
        assertTrue(samples.filterKeys { !it.growing }.values.flatten().all { it.rebuffers == 0 })
        Log.i("BGVideoBufferQa", "BG_VIDEO_QA_CONTROLS_OK samples=35 seed=1121")
    }

    private fun measure(activity: VideoBufferQaActivity, clip: ByteArray, case: Case): Row {
        val run = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("video-buffer-qa-", ".mp4", activity.cacheDir)
        try {
            RandomAccessFile(file, "rw").use { writer ->
                val available = AtomicInteger()
                fun publish(to: Int) {
                    val before = available.get()
                    writer.seek(before.toLong())
                    writer.write(clip, before, to - before)
                    available.set(to) // Publish availability only after the actual write returns.
                }

                publish(if (case.growing) 24 * 1024 else clip.size)
                lateinit var player: ExoPlayer
                val probe = Probe()
                run.runOnMainSync {
                    val builder = ExoPlayer.Builder(activity)
                    if (case.growing) case.buffer.loadControlOrNull()?.let { builder.setLoadControl(it) }
                    player = builder.build()
                    player.setVideoSurface(checkNotNull(activity.output))
                    player.addListener(probe)
                    if (case.growing) {
                        val source = ProgressiveMediaSource.Factory {
                            ProgressiveFileDataSource(
                                filePath = file.path,
                                totalSize = clip.size.toLong(),
                                isComplete = { available.get() == clip.size },
                                isDownloading = { available.get() < clip.size },
                                readableAt = { offset -> (available.get().toLong() - offset).coerceAtLeast(0) },
                                onNeedMore = {},
                            )
                        }
                        player.setMediaSource(source.createMediaSource(MediaItem.fromUri("beygram-progressive://1121")))
                    } else {
                        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    }
                    probe.started = SystemClock.elapsedRealtime()
                    player.playWhenReady = true
                    player.prepare()
                }
                try {
                    fun at(ms: Long) {
                        val delay = probe.started + ms - SystemClock.elapsedRealtime()
                        if (delay > 0) Thread.sleep(delay)
                    }
                    if (case.growing) {
                        repeat(18) { i ->
                            at((i + 1) * 100L)
                            publish((24 + (i + 1) * 4) * 1024)
                        }
                        at(5_400)
                        publish(520 * 1024)
                        at(6_500)
                    } else {
                        at(1_500)
                    }
                    check(probe.rendered.await(2, TimeUnit.SECONDS)) { "first rendered frame was not observed" }
                    probe.error?.let { throw AssertionError("player error before seek", it) }
                    check(probe.firstFrameMs >= 0) { "renderer reported no first frame" }
                    run.runOnMainSync {
                        check(player.playbackState == Player.STATE_READY && player.isPlaying) { "seek begins in buffering" }
                        probe.seekStarted = SystemClock.elapsedRealtime()
                        player.seekTo(12_000)
                    }
                    if (case.growing) {
                        at(7_600)
                        publish(clip.size)
                    }
                    check(probe.sought.await(5, TimeUnit.SECONDS)) { "seek did not reach READY" }
                    probe.error?.let { throw AssertionError("player error", it) }
                    return Row(probe.firstFrameMs, probe.seekReadyMs, probe.rebuffers, probe.rebufferMs)
                } finally {
                    run.runOnMainSync { player.release() }
                }
            }
        } finally {
            file.delete()
        }
    }

    private class Probe : Player.Listener {
        var started = 0L
        val rendered = CountDownLatch(1)
        val sought = CountDownLatch(1)
        var firstFrameMs = -1L
        var seekStarted: Long? = null
        var seekReadyMs = -1L
        var rebuffers = 0
        var rebufferMs = 0L
        @Volatile var error: PlaybackException? = null
        private var interruptedAt: Long? = null
        private var seekApplied = false

        override fun onRenderedFirstFrame() {
            if (firstFrameMs >= 0) return
            firstFrameMs = SystemClock.elapsedRealtime() - started
            rendered.countDown()
        }

        override fun onPlaybackStateChanged(state: Int) {
            val now = SystemClock.elapsedRealtime()
            if (state == Player.STATE_BUFFERING && firstFrameMs >= 0 && seekStarted == null && interruptedAt == null) {
                interruptedAt = now
                rebuffers++
            }
            if (state != Player.STATE_BUFFERING) {
                interruptedAt?.let { rebufferMs += now - it }
                interruptedAt = null
            }
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, next: Player.PositionInfo, reason: Int) {
            if (reason != Player.DISCONTINUITY_REASON_SEEK || next.positionMs != 12_000L) return
            seekApplied = true
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (!seekApplied || player.playbackState != Player.STATE_READY || seekReadyMs >= 0) return
            val requested = seekStarted ?: return
            seekReadyMs = SystemClock.elapsedRealtime() - requested
            sought.countDown()
        }

        override fun onPlayerError(error: PlaybackException) {
            this.error = error
            rendered.countDown()
            sought.countDown()
        }
    }
}
