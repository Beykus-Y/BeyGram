package com.beykus.beygram.ui.screens.music

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

/** UI preference only. No account IDs, tracks or source credentials are stored here. */
internal object MusicHomeModeStore {
    private const val KEY = "home_mode"
    private fun prefs(context: Context) = context.getSharedPreferences("music_home", Context.MODE_PRIVATE)
    fun read(context: Context) = MusicHomeMode.fromKey(prefs(context).getString(KEY, null))
    fun write(context: Context, mode: MusicHomeMode) = prefs(context).edit().putString(KEY, mode.key).apply()

    @Composable fun observe(): MusicHomeMode {
        val ctx = LocalContext.current.applicationContext
        var mode by remember(ctx) { mutableStateOf(read(ctx)) }
        DisposableEffect(ctx) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == KEY || key == null) mode = read(ctx)
            }
            val preferences = prefs(ctx)
            preferences.registerOnSharedPreferenceChangeListener(listener)
            mode = read(ctx)
            onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return mode
    }
}
