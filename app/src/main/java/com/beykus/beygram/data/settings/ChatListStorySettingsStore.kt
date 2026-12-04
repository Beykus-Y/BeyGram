package com.beykus.beygram.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal interface ChatListStorySettingsStorage {
    fun readVisible(): Boolean
    fun writeVisible(visible: Boolean)
}

private class SharedPreferencesChatListStorySettingsStorage(context: Context) : ChatListStorySettingsStorage {
    private val preferences = context.applicationContext.getSharedPreferences("chat-list-stories", Context.MODE_PRIVATE)
    override fun readVisible(): Boolean = preferences.getBoolean("visible", true)
    override fun writeVisible(visible: Boolean) { preferences.edit().putBoolean("visible", visible).apply() }
}

/** Local display preference; it does not change story access or requests. */
class ChatListStorySettingsStore internal constructor(private val storage: ChatListStorySettingsStorage) {
    internal constructor(context: Context) : this(SharedPreferencesChatListStorySettingsStorage(context))
    private val mutableVisible = MutableStateFlow(storage.readVisible())
    val visible: StateFlow<Boolean> = mutableVisible.asStateFlow()

    @Synchronized
    fun setVisible(visible: Boolean) {
        storage.writeVisible(visible)
        mutableVisible.value = visible
    }

    companion object {
        @Volatile private var instance: ChatListStorySettingsStore? = null
        fun getInstance(context: Context): ChatListStorySettingsStore = instance ?: synchronized(this) {
            instance ?: ChatListStorySettingsStore(context).also { instance = it }
        }
    }
}
