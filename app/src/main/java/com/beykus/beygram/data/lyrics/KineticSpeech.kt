package com.beykus.beygram.data.lyrics

import android.content.Context
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechException
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.data.speech.decodeSpeechAudio
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.domain.lyrics.SpeechLyricAlignment
import com.beykus.beygram.domain.lyrics.VocalWord
import com.beykus.beygram.domain.lyrics.YandexLocalAnalysisPolicy
import com.beykus.beygram.domain.lyrics.lyricsAudioUsePolicy
import com.beykus.beygram.domain.lyrics.alignSpeechLyrics
import com.beykus.beygram.domain.music.TrackIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

internal class KineticSpeech(
    context: Context,
    private val providerAnalysisAllowed: (TrackIdentity) -> Boolean = { YandexLocalAnalysisPolicy.allows(it) },
) {
    private val speech = SpeechService.get(context)
    private val cache = LyricsDiskCache(File(context.cacheDir, "bg-speech-lyrics-v1"), maxTotalBytes = 8L * 1024 * 1024)

    suspend fun analyze(
        track: TrackIdentity,
        original: LyricsDocument?,
        language: SpeechLanguage,
        progress: (Float) -> Unit,
    ): SpeechLyricAlignment = withContext(Dispatchers.IO) {
        val policy = lyricsAudioUsePolicy(
            track,
            hasLocalAudio = !track.localFilePath.isNullOrBlank(),
            yandexAnalysisConfirmed = providerAnalysisAllowed(track),
        )
        if (!policy.canAnalyzeLocally) {
            // Defense in depth: UI gating is not the permission boundary for decoding source audio.
            throw SpeechException(SpeechError.PolicyDenied)
        }
        if (!speech.isSupported()) throw SpeechException(SpeechError.Unsupported)
        val model = speech.models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }
            ?: throw SpeechException(SpeechError.LanguageUnavailable)
        val path = track.localFilePath
            ?: throw SpeechException(SpeechError.InvalidAudio)
        val audio = File(path)
        val length = audio.length()
        val modified = audio.lastModified()
        val duration = track.durationMs
        if (!audio.isFile || length <= 0L || duration <= 0L) throw SpeechException(SpeechError.InvalidAudio)
        if (length > 160L * 1024 * 1024 || duration > 15 * 60_000L) throw SpeechException(SpeechError.AudioTooLong)

        val audioHash = contentHash(audio)
        val textHash = sha256(original?.toString()?.encodeToByteArray() ?: ByteArray(0))
        val key = "${track.accountId}|speech-1|$audioHash|$textHash|$duration|${language.code}|${model.id}|${model.revision}"
        val now = System.currentTimeMillis()
        cache.get(key, now)?.let { cached ->
            if (audio.length() != length || audio.lastModified() != modified) throw SpeechException(SpeechError.InvalidAudio)
            progress(1f)
            if (cached.document == original) return@withContext SpeechLyricAlignment.Confirmed
            return@withContext SpeechLyricAlignment.Adjusted(cached.document)
        }
        if (model.id !in speech.models.installed()) throw SpeechException(SpeechError.ModelMissing)

        val words = ArrayList<SpeechWord>()
        speech.recognizeFiles(
            language = language,
            inputs = 0L until duration step windowMs,
            readPcm = { start ->
                val from = (start - overlapMs).coerceAtLeast(0L)
                val until = minOf(duration, start + windowMs + overlapMs)
                decodeSpeechAudio(path, from, until)
            },
        ) { start, result ->
            val end = minOf(duration, start + windowMs)
            val readFrom = (start - overlapMs).coerceAtLeast(0L)
            for (relative in result.words) {
                val word = relative.copy(startMs = relative.startMs + readFrom, endMs = relative.endMs + readFrom)
                val center = (word.startMs + word.endMs) / 2
                if (center !in start until end || word.endMs > duration || word.startMs >= word.endMs) continue
                val last = words.lastOrNull()
                if (last == null || word.startMs >= last.endMs || word.text != last.text) words += word
            }
            progress(end.toFloat() / duration)
        }
        if (audio.length() != length || audio.lastModified() != modified) throw SpeechException(SpeechError.InvalidAudio)
        coroutineContext.ensureActive()
        val result = if (original == null) {
            generateSpeechLyrics(words)?.let(SpeechLyricAlignment::Adjusted) ?: SpeechLyricAlignment.InsufficientMatch
        } else {
            alignSpeechLyrics(original, words.map { VocalWord(it.text, it.startMs, it.endMs) }, duration)
        }
        val cacheDocument = when (result) {
            SpeechLyricAlignment.Confirmed -> original
            is SpeechLyricAlignment.Adjusted -> result.document
            SpeechLyricAlignment.InsufficientMatch -> null
        }
        if (cacheDocument != null) cache.put(key, cacheDocument, 30 * 24 * 60 * 60 * 1000L, now)
        result
    }

    private suspend fun contentHash(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val bytes = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val count = input.read(bytes)
                if (count < 0) break
                hash.update(bytes, 0, count)
            }
        }
        return hash.digest().hex()
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private companion object {
        const val windowMs = 30_000L
        const val overlapMs = 1_500L
    }
}

private fun generateSpeechLyrics(words: List<SpeechWord>): LyricsDocument? {
    if (words.size < 6) return null
    val groups = mutableListOf<MutableList<SpeechWord>>()
    for (word in words) {
        val current = groups.lastOrNull()
        val previous = current?.lastOrNull()
        if (current == null || previous == null || current.size >= 8 ||
            word.startMs - previous.endMs > 700L || previous.text.endsWith('.') ||
            previous.text.endsWith('!') || previous.text.endsWith('?')
        ) {
            groups += mutableListOf(word)
        } else current += word
    }
    val lines = groups.map { group ->
        val text = StringBuilder()
        val timings = group.map { word ->
            if (text.isNotEmpty() && !word.join) text.append(' ')
            val start = text.length
            text.append(word.text)
            LyricWord(word.startMs, word.endMs, start, text.length)
        }
        RichLyricLine(timings.first().startMs, timings.last().endMs, text.toString(), words = timings)
    }
    return LyricsDocument(
        syncMode = LyricsSyncMode.WordSynced,
        lines = lines,
        plainText = lines.joinToString("\n") { it.text },
        attribution = LyricsAttribution(LyricsSourceId.LocalSpeech, "BG Speech"),
    )
}
