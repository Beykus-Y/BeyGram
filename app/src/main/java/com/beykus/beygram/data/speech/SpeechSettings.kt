package com.beykus.beygram.data.speech

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class SpeechSettings(
    val enabled: Boolean,
    val unmeteredOnly: Boolean,
    val language: SpeechLanguage,
    val highlight: Boolean = true,
    val dictation: Boolean = false,
    val generateLyrics: Boolean = false,
    val verifyLyrics: Boolean = false,
    val alignLyrics: Boolean = false,
    val musicVoiceCommands: Boolean = false,
)

internal class SpeechSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("bg-speech", Context.MODE_PRIVATE)
    private val defaultLanguage = context.resources.configuration.locales[0].language
        .let { code ->
            val model = TinyAsrModelSource.models.firstOrNull { code in it.languages }
            if (model == null) SpeechLanguage(TinyAsrModelSource.models.first().id, "en")
            else SpeechLanguage(model.id, code)
        }
    private val mutableSettings = MutableStateFlow(
        SpeechSettings(
            enabled = preferences.getBoolean("enabled", false),
            unmeteredOnly = preferences.getBoolean("unmeteredOnly", true),
            highlight = preferences.getBoolean("highlight", true),
            dictation = preferences.getBoolean("dictation", false),
            generateLyrics = preferences.getBoolean("generateLyrics", false),
            verifyLyrics = preferences.getBoolean("verifyLyrics", false),
            alignLyrics = preferences.getBoolean("alignLyrics", false),
            musicVoiceCommands = preferences.getBoolean("musicVoiceCommands", false),
            language = SpeechLanguage(
                preferences.getString("model", null) ?: defaultLanguage.modelId,
                preferences.getString("language", null) ?: defaultLanguage.code,
            ),
        ),
    )
    val settings = mutableSettings.asStateFlow()

    @Synchronized
    fun update(transform: (SpeechSettings) -> SpeechSettings) {
        val updated = transform(settings.value)
        preferences.edit().putBoolean("enabled", updated.enabled)
            .putBoolean("unmeteredOnly", updated.unmeteredOnly)
            .putBoolean("highlight", updated.highlight)
            .putBoolean("dictation", updated.dictation)
            .putBoolean("generateLyrics", updated.generateLyrics)
            .putBoolean("verifyLyrics", updated.verifyLyrics)
            .putBoolean("alignLyrics", updated.alignLyrics)
            .putBoolean("musicVoiceCommands", updated.musicVoiceCommands)
            .putString("model", updated.language.modelId)
            .putString("language", updated.language.code)
            .apply()
        mutableSettings.value = updated
    }
}
