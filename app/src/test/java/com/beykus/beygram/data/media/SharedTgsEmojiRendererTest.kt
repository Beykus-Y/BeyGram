package com.beykus.beygram.data.media

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedTgsEmojiRendererTest {

    private fun fakeFrame(sizePx: Int = 64): CachedFrame {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        return CachedFrame(bmp.asImageBitmap(), sizePx * sizePx * 4)
    }

    @Test
    fun sharedContextDeduplicatesPreparationAndFramesAcrossMultipleTargets() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        var prepareCalls = 0
        val renderedProgresses = mutableListOf<Float>()
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                frameCache = EmojiFrameCache(),
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> {
                        prepareCalls++
                        return Result.success(
                            PreparedEmojiAnimation(
                                frameCount = 4,
                                durationMs = 400L,
                                renderFrame = { progress ->
                                    renderedProgresses += progress
                                    fakeFrame(sizePx)
                                }
                            )
                        )
                    }
                },
                clockMs = { testScheduler.currentTime }
            )
            val targets = (1..10).map {
                renderer.attach("acc-1", "/tmp/emoji.tgs", sizePx = 56, playing = true)
            }
            runCurrent()
            assertEquals(1, renderer.activeContextCount())
            assertEquals(10, renderer.totalTargetCount())
            assertEquals(1, prepareCalls)
            assertNotNull(targets.first().frameState.value)
            targets.forEach { target ->
                assertSame(targets.first().frameState, target.frameState)
            }
            advanceTimeBy(220L)
            runCurrent()
            assertTrue(renderedProgresses.size >= 2)
            targets.forEach { renderer.detach(it) }
            assertEquals(0, renderer.activeContextCount())
            assertEquals(0, renderer.totalTargetCount())
        } finally {
            scope.cancel()
        }
    }


    @Test
    fun queuedRasterDoesNotDrawForADetachedContextEvenIfTheSameFileIsReattached() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val worker = QueuedWorker(dispatcher)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val rendered = mutableListOf<Float>()
        try {
            val renderer = queuedFrameRenderer(scope, dispatcher, worker, { testScheduler.currentTime }, rendered)
            val old = renderer.attach("acc-1", "/unused/stale-queued.tgs", sizePx = 64, playing = true)
            runCurrent()
            assertEquals(listOf(0f), rendered)

            worker.hold = true
            advanceTimeBy(140L)
            runCurrent()
            assertEquals(1, worker.waiting)

            renderer.detach(old)
            val replacement = renderer.attach("acc-1", "/unused/stale-queued.tgs", sizePx = 64, playing = true)
            worker.release()
            runCurrent()
            assertEquals(listOf(0f), rendered)
            assertNotNull(replacement.frameState.value)

            // The replacement can still deliberately request and rasterize the same frame.
            advanceTimeBy(140L)
            runCurrent()
            assertEquals(listOf(0f, 0.25f), rendered)
            renderer.detach(replacement)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun queuedRasterUsesFrameThatEnteredCacheWhileWorkerWasWaiting() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val worker = QueuedWorker(dispatcher)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val file = File.createTempFile("bg-emoji-late-frame", ".tgs")
        val rendered = mutableListOf<Float>()
        try {
            val renderer = queuedFrameRenderer(scope, dispatcher, worker, { testScheduler.currentTime }, rendered)
            val target = renderer.attach("acc-1", file.path, sizePx = 64, playing = true)
            runCurrent()

            worker.hold = true
            advanceTimeBy(140L)
            runCurrent()
            assertEquals(1, worker.waiting)
            val key = EmojiRenderKey("acc-1", file.path, file.length(), file.lastModified(), 64)
            val lateFrame = fakeFrame()
            renderer.frameCache.putFrame(key, 1, lateFrame)

            worker.release()
            runCurrent()
            assertEquals(listOf(0f), rendered)
            assertSame(lateFrame.bitmap, target.frameState.value)
            renderer.detach(target)
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    private fun queuedFrameRenderer(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        worker: QueuedWorker,
        clock: () -> Long,
        rendered: MutableList<Float>
    ): SharedTgsEmojiRenderer = SharedTgsEmojiRenderer(
        scope = scope,
        mainDispatcher = dispatcher,
        schedulerDispatcher = dispatcher,
        workerDispatcher = worker,
        rasterizer = object : EmojiFrameRasterizer {
            override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                Result.success(PreparedEmojiAnimation(4, 400L) { progress ->
                    rendered += progress
                    fakeFrame(sizePx)
                })
        },
        clockMs = clock
    )

    private class QueuedWorker(private val delegate: CoroutineDispatcher) : CoroutineDispatcher() {
        private val queue = ArrayDeque<Pair<CoroutineContext, Runnable>>()
        var hold = false
        val waiting: Int get() = queue.size

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (hold) queue.addLast(context to block) else delegate.dispatch(context, block)
        }

        fun release() {
            hold = false
            while (queue.isNotEmpty()) {
                val (context, work) = queue.removeFirst()
                delegate.dispatch(context, work)
            }
        }
    }

    @Test
    fun staticTargetsShowFirstFrameWithoutStartingScheduler() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(PreparedEmojiAnimation(10, 1000L) { fakeFrame(sizePx) })
                },
                clockMs = { testScheduler.currentTime }
            )
            val target = renderer.attach("acc-1", "/tmp/static.tgs", sizePx = 64, playing = false)
            runCurrent()
            assertNotNull(target.frameState.value)
            assertFalse(renderer.isSchedulerRunning())
            renderer.detach(target)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun detachingLastTargetReleasesContextAndStopsScheduler() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(PreparedEmojiAnimation(10, 1000L) { fakeFrame(sizePx) })
                },
                clockMs = { testScheduler.currentTime }
            )
            val first = renderer.attach("acc-1", "/tmp/a.tgs", sizePx = 64, playing = true)
            val second = renderer.attach("acc-1", "/tmp/a.tgs", sizePx = 64, playing = true)
            runCurrent()
            assertTrue(renderer.isSchedulerRunning())

            renderer.detach(first)
            assertEquals(1, renderer.activeContextCount())
            assertTrue(renderer.isSchedulerRunning())

            renderer.detach(second)
            assertEquals(0, renderer.activeContextCount())
            assertEquals(0, renderer.totalTargetCount())
            assertFalse(renderer.isSchedulerRunning())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun frameCacheEnforcesByteBudgetAndIsolatesAccounts() {
        val frameBytes = 64 * 64 * 4
        val cache = EmojiFrameCache(
            firstFrameBudgetBytes = frameBytes * 2,
            frameBudgetBytes = frameBytes * 2
        )
        val key1 = EmojiRenderKey("acc-1", "/tmp/1.tgs", 10L, 1L, 64)
        val key2 = EmojiRenderKey("acc-1", "/tmp/2.tgs", 10L, 1L, 64)
        val key3 = EmojiRenderKey("acc-2", "/tmp/3.tgs", 10L, 1L, 64)

        cache.putFirstFrame(key1, fakeFrame(64))
        cache.putFirstFrame(key2, fakeFrame(64))
        cache.putFirstFrame(key3, fakeFrame(64))
        assertEquals(2, cache.firstFrameCount())
        assertNull(cache.getFirstFrame(key1))
        assertNotNull(cache.getFirstFrame(key2))
        assertNotNull(cache.getFirstFrame(key3))

        cache.putFrame(key2, 1, fakeFrame(64))
        cache.putFrame(key3, 1, fakeFrame(64))
        cache.clearAccount("acc-1")
        assertNull(cache.getFirstFrame(key2))
        assertNull(cache.getFrame(key2, 1))
        assertNotNull(cache.getFirstFrame(key3))
        assertNotNull(cache.getFrame(key3, 1))
    }

    @Test
    fun adaptiveFpsAndActiveBudgetRespectDeviceTierAndPriority() {
        assertEquals(30, adaptiveEmojiFps(activePlayingContexts = 8, lowRam = false))
        assertEquals(24, adaptiveEmojiFps(activePlayingContexts = 20, lowRam = false))
        assertEquals(15, adaptiveEmojiFps(activePlayingContexts = 32, lowRam = false))

        assertEquals(24, adaptiveEmojiFps(activePlayingContexts = 8, lowRam = true))
        assertEquals(18, adaptiveEmojiFps(activePlayingContexts = 14, lowRam = true))
        assertEquals(12, adaptiveEmojiFps(activePlayingContexts = 20, lowRam = true))

        assertEquals(16, maxConcurrentEmojiAnimations(lowRam = false))
        assertEquals(10, maxConcurrentEmojiAnimations(lowRam = true))
        assertEquals(64, bucketEmojiSizePx(56))
    }

    @Test
    fun repeatedOpenCloseCyclesLeaveZeroLeakedContexts() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(PreparedEmojiAnimation(8, 800L) { fakeFrame(sizePx) })
                },
                clockMs = { testScheduler.currentTime }
            )
            repeat(20) { cycle ->
                val batch = (0 until 40).map { idx ->
                    val path = "/tmp/emoji_${idx % 20}.tgs"
                    renderer.attach("acc-${cycle % 2}", path, sizePx = 64, playing = true)
                }
                runCurrent()
                advanceTimeBy(40L)
                runCurrent()
                batch.forEach { renderer.detach(it) }
            }
            assertEquals(0, renderer.activeContextCount())
            assertEquals(0, renderer.totalTargetCount())
            assertFalse(renderer.isSchedulerRunning())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun firstAdmissionsUseSaverTierSetWhileBindingBeforePublication() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val animationFrames = mutableSetOf<String>()
        val paths = (1..16).map { "/tmp/saver-admission-$it.tgs" }
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                performanceTier = MediaPerformanceTier.High,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(PreparedEmojiAnimation(20, 1_000L) { progress ->
                            // Every target may prepare a first still. Only changing phases are scheduler admissions.
                            if (progress > 0f) animationFrames += path
                            fakeFrame(sizePx)
                        })
                },
                clockMs = { testScheduler.currentTime },
            )
            lateinit var source: MediaPerformanceTierSource
            renderer.followPerformanceTier { changed ->
                MediaPerformanceTierSource(
                    isLowRam = false, memoryClassMb = 512, cpuCores = 8,
                    powerSaveMode = false, onChanged = changed,
                ).also {
                    source = it
                    it.updatePowerSaveMode(true)
                }
            }

            val targets = paths.map { renderer.attach("fixture", it, sizePx = 64, playing = true) }
            runCurrent()
            advanceTimeBy(180L)
            runCurrent()
            assertEquals(paths.take(10).toSet(), animationFrames)

            source.updatePowerSaveMode(false)
            advanceTimeBy(180L)
            runCurrent()
            assertEquals(paths.toSet(), animationFrames)
            targets.forEach(renderer::detach)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun previewPriorityTargetIsAdmittedAheadOfGridTargetsWhenBudgetExceeded() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val renderedPaths = mutableListOf<String>()
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                lowRam = false,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(
                            PreparedEmojiAnimation(4, 400L) {
                                renderedPaths += path
                                fakeFrame(sizePx)
                            }
                        )
                },
                clockMs = { testScheduler.currentTime }
            )
            val gridTargets = (1..20).map { i ->
                renderer.attach("acc-1", "/tmp/grid_$i.tgs", sizePx = 64, playing = true, priority = 0)
            }
            val previewTarget = renderer.attach("acc-1", "/tmp/preview.tgs", sizePx = 64, playing = true, priority = 10)
            runCurrent()
            advanceTimeBy(150L)
            runCurrent()

            assertTrue(renderedPaths.count { it == "/tmp/preview.tgs" } >= 2)
            gridTargets.forEach { renderer.detach(it) }
            renderer.detach(previewTarget)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pausingTargetStopsSchedulerAndResumingRestartsIt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(PreparedEmojiAnimation(10, 1000L) { fakeFrame(sizePx) })
                },
                clockMs = { testScheduler.currentTime }
            )
            val target = renderer.attach("acc-1", "/tmp/a.tgs", sizePx = 64, playing = true, priority = 0)
            runCurrent()
            assertTrue(renderer.isSchedulerRunning())

            renderer.updateTarget(target, playing = false, priority = 0)
            assertFalse(renderer.isSchedulerRunning())

            renderer.updateTarget(target, playing = true, priority = 10)
            assertTrue(renderer.isSchedulerRunning())
            renderer.detach(target)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun attachDoesNotPerformDiskIoAndPeekFirstFrameServesWarmCache() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val renderer = SharedTgsEmojiRenderer(
                scope = scope,
                mainDispatcher = dispatcher,
                schedulerDispatcher = dispatcher,
                workerDispatcher = dispatcher,
                rasterizer = object : EmojiFrameRasterizer {
                    override suspend fun prepare(path: String, sizePx: Int): Result<PreparedEmojiAnimation> =
                        Result.success(PreparedEmojiAnimation(4, 400L) { fakeFrame(sizePx) })
                },
                clockMs = { testScheduler.currentTime }
            )
            assertNull(renderer.peekFirstFrame("acc-1", "/tmp/does_not_exist.tgs", 64))
            val first = renderer.attach("acc-1", "/tmp/does_not_exist.tgs", sizePx = 64, playing = false)
            runCurrent()
            assertNotNull(first.frameState.value)
            renderer.detach(first)

            val peeked = renderer.peekFirstFrame("acc-1", "/tmp/does_not_exist.tgs", 64)
            assertNotNull(peeked)
            val second = renderer.attach("acc-1", "/tmp/does_not_exist.tgs", sizePx = 64, playing = false)
            assertNotNull(second.frameState.value)
            renderer.detach(second)
        } finally {
            scope.cancel()
        }
    }
}
