package com.beykus.beygram.data.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChatListStorySettingsPersistenceTest {
    @Test fun preferenceDefaultsVisibleAndSurvivesStoreRecreation() {
        val context = RuntimeEnvironment.getApplication()
        val preferences = context.getSharedPreferences("chat-list-stories", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        try {
            val store = ChatListStorySettingsStore(context)
            assertTrue(store.visible.value)
            store.setVisible(false)
            assertFalse(ChatListStorySettingsStore(context).visible.value)
            store.setVisible(true)
            assertTrue(ChatListStorySettingsStore(context).visible.value)
        } finally { preferences.edit().clear().commit() }
    }
}
