package com.beykus.beygram.playback

import java.util.Locale

internal enum class MusicVoiceCommand { Play, Pause, Next, Previous }

private val russianMusicVoiceCommands = mapOf(
    "играй" to MusicVoiceCommand.Play,
    "включи музыку" to MusicVoiceCommand.Play,
    "продолжи" to MusicVoiceCommand.Play,
    "продолжи музыку" to MusicVoiceCommand.Play,
    "стоп" to MusicVoiceCommand.Pause,
    "пауза" to MusicVoiceCommand.Pause,
    "поставь на паузу" to MusicVoiceCommand.Pause,
    "останови музыку" to MusicVoiceCommand.Pause,
    "дальше" to MusicVoiceCommand.Next,
    "следующий трек" to MusicVoiceCommand.Next,
    "назад" to MusicVoiceCommand.Previous,
    "предыдущий трек" to MusicVoiceCommand.Previous,
)
private val englishMusicVoiceCommands = mapOf(
    "play" to MusicVoiceCommand.Play,
    "resume" to MusicVoiceCommand.Play,
    "play music" to MusicVoiceCommand.Play,
    "pause" to MusicVoiceCommand.Pause,
    "stop" to MusicVoiceCommand.Pause,
    "pause music" to MusicVoiceCommand.Pause,
    "next track" to MusicVoiceCommand.Next,
    "previous track" to MusicVoiceCommand.Previous,
)
private val commandWhitespace = Regex("\\s+")

internal fun parseMusicVoiceCommand(language: String, transcript: String): MusicVoiceCommand? {
    if (transcript.length > 100) return null
    val commands = when (language) {
        "ru" -> russianMusicVoiceCommands
        "en" -> englishMusicVoiceCommands
        else -> return null
    }
    val phrase = transcript.trim().trimEnd('.', '!', '?', '…').trim()
        .lowercase(Locale.ROOT).replace('ё', 'е').replace(commandWhitespace, " ")
    return commands[phrase]
}

internal fun supportsMusicVoiceCommands(language: String): Boolean = language == "ru" || language == "en"

/** One explicit intent; partial transcripts and repeated finals can never consume it twice. */
internal class MusicVoiceCommandTicket {
    private var blocked = false

    fun cancel() { blocked = true }

    fun acceptFinal(language: String, transcript: String, current: Boolean): MusicVoiceCommand? {
        if (blocked) return null
        blocked = true
        return if (current) parseMusicVoiceCommand(language, transcript) else null
    }
}
