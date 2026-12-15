package com.beykus.beygram.media.bgmix

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Experimental switch for BG Mix music transitions. On by default. */
object BgMixSettingsStore {
    private const val PREFS_NAME = "bgmix_settings"
    private const val KEY_ENABLED = "bgmix_enabled"
    private const val KEY_PROVIDER_TEMPO_ENABLED = "bgmix_provider_tempo_enabled"
    const val DEFAULT_ENABLED = true
    private const val DEFAULT_PROVIDER_TEMPO_ENABLED = true

    private val _enabled = MutableStateFlow(DEFAULT_ENABLED)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _providerTempoEnabled = MutableStateFlow(DEFAULT_PROVIDER_TEMPO_ENABLED)
    val providerTempoEnabled: StateFlow<Boolean> = _providerTempoEnabled.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            _enabled.value = try {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_ENABLED, DEFAULT_ENABLED)
            } catch (_: RuntimeException) {
                DEFAULT_ENABLED
            }
            _providerTempoEnabled.value = try {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_PROVIDER_TEMPO_ENABLED, DEFAULT_PROVIDER_TEMPO_ENABLED)
            } catch (_: RuntimeException) {
                DEFAULT_PROVIDER_TEMPO_ENABLED
            }
            loaded = true
        }
    }

    internal fun resetForTests() {
        synchronized(this) {
            loaded = false
            _enabled.value = DEFAULT_ENABLED
            _providerTempoEnabled.value = DEFAULT_PROVIDER_TEMPO_ENABLED
        }
    }

    /** Already prepared tracks are not reanalyzed or interrupted by this setting. */
    fun setProviderTempoEnabled(context: Context, value: Boolean) {
        _providerTempoEnabled.value = value
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PROVIDER_TEMPO_ENABLED, value)
                .apply()
        } catch (_: RuntimeException) {
            // The in-memory value still applies for this process.
        }
    }

    fun setEnabled(context: Context, value: Boolean) {
        _enabled.value = value
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, value)
                .apply()
        } catch (_: RuntimeException) {
            // The in-memory value still applies for this process.
        }
    }
}
