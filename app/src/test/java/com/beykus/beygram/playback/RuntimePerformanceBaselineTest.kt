package com.beykus.beygram.playback

import com.beykus.beygram.data.music.MUSIC_MAX_TRACKS_PER_PLAYLIST
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.repository.TelegramRepository
import java.lang.management.ManagementFactory
import java.lang.reflect.Proxy
import java.util.RandomAccess
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bench-only measurement of two production paths with synthetic in-process data.
 * Wall times are JVM fixture timings, not Telegram network or Android UI timings.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RuntimePerformanceBaselineTest {
    @Test
    fun measureOriginResolution() = runTest {
        val cases = listOf(
            Triple("cold_same_80", 1, 80),
            Triple("cold_four_80", 4, 80),
            Triple("warm_same_80", 1, 80),
            Triple("warm_four_80", 4, 80),
            Triple("warm_one_1", 1, 1),
        )
        val allocated = allocationReader()
        repeat(128) { sample ->
            // Rotate cases to avoid giving the same case the coldest runtime every round.
            for (shift in cases.indices) {
                val (name, chats, size) = cases[(sample + shift) % cases.size]
                val warm = name.startsWith("warm")
                val origins = List(size) { i -> PlaybackOrigin((1 + i % chats).toLong(), (i + 1).toLong(), OWNER) }
                val repository = FixtureRepository(warm)
                val virtualStart = testScheduler.currentTime
                val allocationBefore = allocated()
                val start = System.nanoTime()
                val result = resolveMusicOrigins(repository, OWNER, origins)
                val elapsed = System.nanoTime() - start
                val allocationAfter = allocated()
                val virtualMs = testScheduler.currentTime - virtualStart
                val bytes = allocationDelta(allocationBefore, allocationAfter)

                assertEquals(origins, result.map { it?.origin })
                assertEquals(origins.toSet(), repository.messageCalls.toSet())
                assertEquals(origins.size, repository.messageCalls.size)
                assertEquals(if (warm) emptySet<Long>() else origins.map { it.chatId }.toSet(), repository.chatCalls.toSet())
                assertEquals(0, repository.chatInFlight)
                assertTrue(repository.peakChatInFlight in (if (warm) 0..0 else 1..6))
                if (sample >= 64) println("BG_PERF,resolver,$name,${sample - 64},$elapsed,$bytes,$virtualMs,${repository.chatCalls.size},${repository.peakChatInFlight},${repository.messageCalls.size}")
            }
        }
    }

    @Test
    fun preservesGapsOwnershipAndProtectionWithColdChats() = runTest {
        val permitted = PlaybackOrigin(1, 10, OWNER)
        val protected = PlaybackOrigin(2, 20, OWNER)
        val missing = PlaybackOrigin(1, 30, OWNER)
        val otherAccount = PlaybackOrigin(9, 90, "different")
        val repository = FixtureRepository(warm = false, protectedChats = setOf(2L), missingIds = setOf(30L))
        val origins = listOf(permitted, null, protected, missing, otherAccount, permitted, missing)
        assertEquals(
            listOf(permitted, null, null, null, null, permitted, null),
            resolveMusicOrigins(repository, OWNER, origins).map { it?.origin },
        )
        assertEquals(setOf(1L, 2L), repository.chatCalls.toSet())
        assertEquals(setOf(permitted, missing), repository.messageCalls.toSet())
        assertEquals(2, repository.messageCalls.size)
    }

    @Test
    fun measureSaveableSessionWindow() {
        val cases = listOf(80, 1_000, MUSIC_MAX_TRACKS_PER_PLAYLIST).flatMap { size ->
            val queue = List(size) { i -> item(i.toLong() + 1) }
            listOf(0, size / 2, size - 1).map { index ->
                val from = (index - 40).coerceIn(0, size - 80)
                val state = PlaybackState(item = queue[index], queue = queue, queueIndex = index, positionMs = 12_345L)
                val counter = ReadCountingList(queue)
                val sample = saveableMusicSession(state.copy(queue = counter), OWNER)!!
                assertEquals(queue.subList(from, from + 80).map { it.origin }, sample.origins)
                assertEquals(index - from, sample.currentIndex)
                WindowCase("${size}_$index", state, sample, counter.reads)
            }
        }
        val allocated = allocationReader()

        repeat(896) { sample ->
            for (shift in cases.indices) {
                val case = cases[(sample + shift) % cases.size]
                val allocBefore = allocated()
                val start = System.nanoTime()
                val result = saveableMusicSession(case.state, OWNER)
                val elapsed = System.nanoTime() - start
                val allocAfter = allocated()
                assertEquals(case.expected, result)
                val bytes = allocationDelta(allocBefore, allocAfter)
                if (sample >= 768) println("BG_PERF,window,${case.name},${sample - 768},$elapsed,$bytes,${case.indexedReads}")
            }
        }
    }

    private fun allocationReader(): () -> Long {
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        val thread = Thread.currentThread().id
        if (bean?.isThreadAllocatedMemorySupported == true && !bean.isThreadAllocatedMemoryEnabled) {
            runCatching { bean.isThreadAllocatedMemoryEnabled = true }
        }
        return {
            if (bean?.isThreadAllocatedMemoryEnabled == true && Thread.currentThread().id == thread) {
                bean.getThreadAllocatedBytes(thread)
            } else -1
        }
    }

    private fun allocationDelta(before: Long, after: Long): Long =
        if (before >= 0 && after >= before) after - before else -1

    private data class WindowCase(
        val name: String,
        val state: PlaybackState,
        val expected: SavedMusicSession,
        val indexedReads: Int,
    )

    private class ReadCountingList<T>(private val delegate: List<T>) : AbstractList<T>(), RandomAccess {
        var reads = 0
            private set
        override val size: Int get() = delegate.size
        override fun get(index: Int): T {
            reads++
            return delegate[index]
        }
    }

    private fun item(id: Long) = PlaybackItem(
        key = "fixture/$id", kind = MediaKind.Audio, path = "", title = "Fixture", durationSeconds = 1,
        origin = PlaybackOrigin(1, id, OWNER), accountId = OWNER, fileId = id.toInt(),
    )

    private class FixtureRepository(
        private val warm: Boolean,
        private val protectedChats: Set<Long> = emptySet(),
        private val missingIds: Set<Long> = emptySet(),
    ) : TelegramRepository by unusedRepository() {
        private val fixtureChats = mutableMapOf<Long, MutableStateFlow<ChatPreview?>>()
        val chatCalls = mutableListOf<Long>()
        val messageCalls = mutableListOf<PlaybackOrigin>()
        var chatInFlight = 0
            private set
        var peakChatInFlight = 0
            private set

        private fun preview(id: Long) = ChatPreview(
            id, "Fixture", "F", UiText.Raw(""), "", 0, 0L, hasProtectedContent = id in protectedChats,
        )
        private fun chat(id: Long): MutableStateFlow<ChatPreview?> =
            fixtureChats.getOrPut(id) { MutableStateFlow(if (warm) preview(id) else null) }

        override fun observeChat(chatId: Long): StateFlow<ChatPreview?> = chat(chatId)

        override suspend fun loadChat(chatId: Long): Result<Unit> {
            chatCalls += chatId
            chatInFlight++
            peakChatInFlight = maxOf(peakChatInFlight, chatInFlight)
            try {
                // Yield all outstanding resolvers into contention before publishing the preview.
                delay(3)
                chat(chatId).value = preview(chatId)
                return Result.success(Unit)
            } finally {
                chatInFlight--
            }
        }

        override suspend fun singleMessage(chatId: Long, messageId: Long): Result<ChatMessage?> {
            messageCalls += PlaybackOrigin(chatId, messageId, OWNER)
            delay(2)
            return Result.success(
                if (messageId in missingIds) null else ChatMessage(
                    id = messageId, chatId = chatId, text = "", time = "", isOutgoing = false,
                    media = MessageMedia(MediaKind.Audio, fileId = messageId.toInt(), fileName = "fixture.mp3"),
                ),
            )
        }

        override fun observeFile(fileId: Int): StateFlow<MediaFileState> = MutableStateFlow(MediaFileState(fileId))
    }

    private companion object {
        const val OWNER = "perf-fixture"

        fun unusedRepository(): TelegramRepository = Proxy.newProxyInstance(
            TelegramRepository::class.java.classLoader,
            arrayOf(TelegramRepository::class.java),
        ) { _, method, _ -> error("Unexpected repository call: ${method.name}") } as TelegramRepository
    }
}
