package com.beykus.beygram.navigation

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MusicNavigationTest {
    @Test fun defaultsAndExistingPreferencesKeepMusicOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("navigation", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = MainTabPreferences(context)
        assertEquals(listOf(MainTab.Chats, MainTab.Calls, MainTab.Contacts, MainTab.Settings),
            MainTab.entries.filter { store.load().isVisible(it) })
        prefs.edit().putStringSet("hidden_tabs", setOf("Calls", "Chats")).commit()
        val existing = store.load()
        assertFalse(existing.isVisible(MainTab.Music))
        assertFalse(existing.isVisible(MainTab.Calls))
        assertTrue(existing.isVisible(MainTab.Chats))
    }

    @Test fun musicOptInPersistsAndCanBeDisabledWithoutChangingOtherTabs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("navigation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = MainTabPreferences(context)
        val initial = store.load().withVisible(MainTab.Calls, false)
        store.save(initial.withVisible(MainTab.Music, true))
        val restored = MainTabPreferences(context).load()
        assertTrue(restored.isVisible(MainTab.Music))
        assertEquals(AppRoute.MyMusic, MainTab.Music.route)
        assertFalse(restored.isVisible(MainTab.Calls))
        assertTrue(restored.withVisible(MainTab.Chats, false).isVisible(MainTab.Chats))
        store.save(restored.withVisible(MainTab.Music, false))
        val disabled = MainTabPreferences(context).load()
        assertFalse(disabled.isVisible(MainTab.Music))
        assertFalse(disabled.isVisible(MainTab.Calls))
    }
}
