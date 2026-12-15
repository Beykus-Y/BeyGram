package com.beykus.beygram.ui.screens.chat

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.beykus.beygram.domain.model.RecentEmojiHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentEmojiStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        RecentEmojiStore.clearMemoryCache()
        context.getSharedPreferences("emoji_panel", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun recoveredEmojiFollowLocalOnesWithoutDuplicates() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        store.record("❤️")
        val merged = store.mergeRecovered(
            RecentEmojiHistory(unicode = listOf("❤️", "🔥", "🎉")),
            store.beginRestore()
        )?.first
        // Local order is kept; only unseen recovered entries are appended.
        assertEquals(listOf("❤️", "🎉", "🔥"), merged)
        assertEquals(merged, store.load())
    }

    @Test
    fun customRecentsMergeAndRecordNewestFirst() {
        val store = RecentEmojiStore(context, "1")
        store.recordCustom(10L)
        store.recordCustom(20L)
        assertEquals(listOf(20L, 10L), store.loadCustom())
        assertEquals(
            listOf(20L, 10L, 30L),
            store.mergeRecovered(RecentEmojiHistory(customEmojiIds = listOf(10L, 30L)), store.beginRestore())?.second
        )
    }

    @Test
    fun explicitRestoreCanRepopulateAListAfterItWasCleared() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        store.recordCustom(10L)
        assertEquals(emptyList<String>() to emptyList<Long>(), store.clearAll())
        RecentEmojiStore.clearMemoryCache()
        assertTrue(store.load().isEmpty())
        assertTrue(store.loadCustom().isEmpty())

        store.record("🔥")
        val merged = store.mergeRecovered(RecentEmojiHistory(listOf("🎉", "🔥"), listOf(10L)), store.beginRestore())
        assertEquals(listOf("🔥", "🎉") to listOf(10L), merged)
        RecentEmojiStore.clearMemoryCache()
        assertEquals(listOf("🔥", "🎉") to listOf(10L), store.load() to store.loadCustom())
    }

    @Test
    fun recoveryStartedBeforeAnExplicitClearCannotResurrectClearedEntries() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        store.recordCustom(10L)
        val restoreToken = store.beginRestore()

        store.clearAll()

        assertNull(store.mergeRecovered(RecentEmojiHistory(listOf("🎉", "🔥"), listOf(10L)), restoreToken))
        assertTrue(store.load().isEmpty())
        assertTrue(store.loadCustom().isEmpty())
        RecentEmojiStore.clearMemoryCache()
        assertTrue(RecentEmojiStore(context, "1").load().isEmpty())
        assertTrue(RecentEmojiStore(context, "1").loadCustom().isEmpty())
    }

    @Test
    fun startingANewRestoreRetiresThePreviousRequestWithoutAClear() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        val olderRestore = store.beginRestore()
        val newerRestore = store.beginRestore()

        // No clear between the two requests: only the request id distinguishes them.
        assertNull(store.mergeRecovered(RecentEmojiHistory(listOf("🔥")), olderRestore))
        assertEquals(
            listOf("🎉", "❤️") to listOf(7L),
            store.mergeRecovered(RecentEmojiHistory(listOf("❤️"), listOf(7L)), newerRestore)
        )
        assertEquals(listOf("🎉", "❤️"), store.load())
        assertEquals(listOf(7L), store.loadCustom())
    }

    @Test
    fun lateRecoveryCannotOverwriteANewerExplicitImport() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        val olderRestore = store.beginRestore()

        store.clearAll()
        val newerRestore = store.beginRestore()
        val imported = store.mergeRecovered(RecentEmojiHistory(listOf("🔥")), newerRestore)

        assertEquals(listOf("🔥") to emptyList<Long>(), imported)
        assertNull(store.mergeRecovered(RecentEmojiHistory(listOf("🎉")), olderRestore))
        assertEquals(listOf("🔥"), store.load())
    }

    @Test
    fun manualChoiceDuringRecoveryStaysFirstAndIsNotDroppedByItsResult() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        val restoreToken = store.beginRestore()

        store.record("🔥")

        assertEquals(
            listOf("🔥", "🎉", "❤️") to emptyList<Long>(),
            store.mergeRecovered(RecentEmojiHistory(listOf("🎉", "❤️")), restoreToken)
        )
    }

    @Test
    fun recentsAreIsolatedByAccount() {
        RecentEmojiStore(context, "1").record("🎉")
        assertTrue(RecentEmojiStore(context, "2").load().isEmpty())
        assertEquals(listOf("🎉"), RecentEmojiStore(context, "1").load())
    }

    @Test
    fun restoreTokensAndClearsStayWithinOneAccount() {
        val first = RecentEmojiStore(context, "1")
        val second = RecentEmojiStore(context, "2")
        val firstToken = first.beginRestore()
        val secondToken = second.beginRestore()

        first.clearAll()

        assertNull(first.mergeRecovered(RecentEmojiHistory(listOf("🔥")), firstToken))
        assertEquals(
            listOf("🎉") to emptyList<Long>(),
            second.mergeRecovered(RecentEmojiHistory(listOf("🎉")), secondToken)
        )
        assertEquals(listOf("🎉"), second.load())
        assertTrue(first.load().isEmpty())
    }

    @Test
    fun legacyRecentsMigrateOnceOnlyToLegacyAccount() {
        context.getSharedPreferences("emoji_panel", Context.MODE_PRIVATE)
            .edit()
            .putString("recent", "🔥,🎉")
            .commit()

        val secondary = RecentEmojiStore(context, "2")
        assertTrue(secondary.load().isEmpty())

        val legacy = RecentEmojiStore(context, "legacy")
        assertEquals(listOf("🔥", "🎉"), legacy.load())
        assertFalse(context.getSharedPreferences("emoji_panel", Context.MODE_PRIVATE).contains("recent"))
    }

    @Test
    fun clearAccountResetsRecentsForSlotReuse() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        store.recordCustom(10L)

        RecentEmojiStore.clearAccount(context, "1")

        val reused = RecentEmojiStore(context, "1")
        assertTrue(reused.load().isEmpty())
        assertTrue(reused.loadCustom().isEmpty())
    }

    @Test
    fun clearAccountRetiresARecoveryStartedBeforeIt() {
        val store = RecentEmojiStore(context, "1")
        store.record("🎉")
        store.recordCustom(10L)
        val restoreToken = store.beginRestore()

        RecentEmojiStore.clearAccount(context, "1")

        assertNull(store.mergeRecovered(RecentEmojiHistory(listOf("🎉", "🔥"), listOf(10L)), restoreToken))
        assertTrue(store.load().isEmpty())
        assertTrue(store.loadCustom().isEmpty())
        val prefs = context.getSharedPreferences("emoji_panel", Context.MODE_PRIVATE)
        assertFalse(prefs.contains("recent_1"))
        assertFalse(prefs.contains("custom_recent_1"))
        assertFalse(prefs.contains("restore_done_1"))
        assertFalse(prefs.contains("restore_suppressed_1"))
        assertFalse(prefs.contains("restore_attempt_1"))
    }

    @Test(timeout = 15_000)
    fun accountClearFromAnotherThreadWaitsForARecoveryCommitAndLeavesNothingBehind() {
        val application = RuntimeEnvironment.getApplication()
        val realPreferences = application.getSharedPreferences("emoji_panel", Context.MODE_PRIVATE)
        realPreferences.edit().clear().commit()
        val readReached = CountDownLatch(1)
        val releaseRead = CountDownLatch(1)
        val blocked = AtomicBoolean()
        // The first read happens after mergeRecovered has validated its token and taken the account lock. Pausing there
        // reproduces the former check/read/write gap without sleeping.
        val blockingPreferences = object : SharedPreferences by realPreferences {
            override fun getString(key: String?, defValue: String?): String? {
                if (key == "recent_1" && blocked.compareAndSet(false, true)) {
                    readReached.countDown()
                    check(releaseRead.await(5, TimeUnit.SECONDS)) { "The recovery read was not released" }
                }
                return realPreferences.getString(key, defValue)
            }
        }
        val isolatedContext = object : ContextWrapper(application) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = blockingPreferences
        }
        val store = RecentEmojiStore(isolatedContext, "1")
        val restoreToken = store.beginRestore()
        val mergeResult = AtomicReference<Pair<List<String>, List<Long>>?>()
        val mergeThread = Thread {
            mergeResult.set(
                store.mergeRecovered(RecentEmojiHistory(listOf("🔥"), listOf(10L)), restoreToken)
            )
        }
        mergeThread.start()
        assertTrue(readReached.await(5, TimeUnit.SECONDS))

        val clearDone = CountDownLatch(1)
        val clearThread = Thread {
            RecentEmojiStore.clearAccount(isolatedContext, "1")
            clearDone.countDown()
        }
        clearThread.start()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (clearThread.state != Thread.State.BLOCKED && clearThread.isAlive && System.nanoTime() < deadline) {
            Thread.yield()
        }
        // The account clear must wait for the commit that already passed the token check; otherwise it could finish
        // first and the late save would resurrect its data.
        assertEquals(Thread.State.BLOCKED, clearThread.state)

        releaseRead.countDown()
        mergeThread.join(5_000)
        clearThread.join(5_000)
        assertFalse(mergeThread.isAlive)
        assertFalse(clearThread.isAlive)
        assertTrue(clearDone.await(1, TimeUnit.SECONDS))
        assertNotNull(mergeResult.get())
        assertNull(store.mergeRecovered(RecentEmojiHistory(listOf("🎉")), restoreToken))
        assertTrue(RecentEmojiStore(isolatedContext, "1").load().isEmpty())
        assertTrue(RecentEmojiStore(isolatedContext, "1").loadCustom().isEmpty())
        assertFalse(realPreferences.contains("recent_1"))
        assertFalse(realPreferences.contains("custom_recent_1"))
    }
}
