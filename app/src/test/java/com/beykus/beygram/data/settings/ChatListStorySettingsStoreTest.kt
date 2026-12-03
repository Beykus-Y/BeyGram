package com.beykus.beygram.data.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatListStorySettingsStoreTest {
    private class FakeStorage : ChatListStorySettingsStorage {
        var value: Boolean? = null
        override fun readVisible() = value ?: true
        override fun writeVisible(visible: Boolean) { value = visible }
    }

    @Test fun defaultsToVisibleAndPersistsBothChanges() {
        val storage = FakeStorage()
        val store = ChatListStorySettingsStore(storage)
        assertTrue(store.visible.value)
        store.setVisible(false)
        assertFalse(store.visible.value)
        assertFalse(ChatListStorySettingsStore(storage).visible.value)
        store.setVisible(true)
        assertTrue(store.visible.value)
        assertTrue(ChatListStorySettingsStore(storage).visible.value)
    }
}
