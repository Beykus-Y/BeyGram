package com.beykus.beygram.ui.screens.chat

import android.content.Context
import com.beykus.beygram.domain.model.RecentEmojiHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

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
}