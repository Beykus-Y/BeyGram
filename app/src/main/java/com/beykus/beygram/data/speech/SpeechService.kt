package com.beykus.beygram.data.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToLong
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal enum class SpeechError {
    Unsupported, LanguageUnavailable, ModelMissing, ModelIncompatible, Integrity, Storage, PolicyDenied,
    Network, MeteredNetwork, Download, AudioTooLong, InvalidAudio, Recognition
}

internal class SpeechException(val reason: SpeechError, cause: Throwable? = null) : Exception(reason.name, cause)

internal data class SpeechLanguage(val modelId: String, val code: String)

internal data class SpeechWord(val text: String, val startMs: Long, val endMs: Long, val join: Boolean)

internal data class SpeechTranscript(val language: String, val words: List<SpeechWord>) {
    val text: String get() = buildString {
        for (word in words) {
            if (isNotEmpty() && !word.join) append(' ')
            append(word.text)
        }
    }
}

internal data class SpeechPartial(
    val committed: List<SpeechWord>,
    val stable: List<SpeechWord>,
    val draft: List<SpeechWord>,
)

internal data class SpeechPcm(val samples: FloatArray, val count: Int = samples.size)

internal class SpeechService private constructor(context: Context) {
    private val engine = Mutex()
    private val foreground = AtomicInteger()
    private val backgroundJob = AtomicReference<Job>()
    val models = SpeechModelStore(context, TinyAsrModelSource, engine)
    val settings = SpeechSettingsStore(context)

    suspend fun isSupported(): Boolean = withContext(Dispatchers.IO) { NativeSpeech.available }

    suspend fun recognize(
        language: SpeechLanguage,
        progress: (Float) -> Unit = {},
        readPcm: suspend () -> SpeechPcm,
    ): SpeechTranscript = withModel(language) { model ->
        recognizeFile(model, language, readPcm(), progress)
    }

    suspend fun <T> recognizeFiles(
        language: SpeechLanguage,
        inputs: Iterable<T>,
        readPcm: suspend (T) -> SpeechPcm,
        consume: (T, SpeechTranscript) -> Unit,
    ) {
        withModel(language, background = true) { model ->
            for (input in inputs) {
                coroutineContext.ensureActive()
                consume(input, recognizeFile(model, language, readPcm(input)))
            }
        }
    }

    private suspend fun recognizeFile(
        model: Long,
        language: SpeechLanguage,
        pcm: SpeechPcm,
        progress: (Float) -> Unit = {},
    ): SpeechTranscript {
        validate(pcm, maxFileSamples)
        coroutineContext.ensureActive()
        val file = NativeSpeech.openFile(model, language.code, pcm.samples, pcm.count)
        if (file == 0L) throw SpeechException(SpeechError.Recognition)
        try {
            val words = buildList {
                while (true) {
                    coroutineContext.ensureActive()
                    val batch = NativeSpeech.nextFile(file) ?: break
                    addAll(readWords(JSONArray(batch.decodeToString())))
                    progress(NativeSpeech.fileProgress(file))
                }
            }
            coroutineContext.ensureActive()
            progress(1f)
            return SpeechTranscript(language.code, words)
        } finally {
            NativeSpeech.closeFile(file)
        }
    }

    suspend fun stream(
        language: SpeechLanguage,
        pcm: Flow<SpeechPcm>,
        partial: suspend (SpeechPartial) -> Unit,
    ): SpeechTranscript = withModel(language) { model ->
        val session = NativeSpeech.openStream(model, language.code)
        if (session == 0L) throw SpeechException(SpeechError.Recognition)
        val committed = mutableListOf<SpeechWord>()
        try {
            var samples = 0
            pcm.collect { chunk ->
                coroutineContext.ensureActive()
                validate(chunk, sampleRate)
                samples += chunk.count
                if (samples > maxFileSamples) throw SpeechException(SpeechError.AudioTooLong)
                val events = NativeSpeech.pushStream(session, chunk.samples, chunk.count)
                    ?: throw SpeechException(SpeechError.Recognition)
                processEvents(events, committed, partial)
            }
            val events = NativeSpeech.finishStream(session) ?: throw SpeechException(SpeechError.Recognition)
            processEvents(events, committed, partial)
            SpeechTranscript(language.code, committed.toList())
        } finally {
            NativeSpeech.closeStream(session)
        }
    }

    private suspend fun <T> withModel(
        language: SpeechLanguage,
        background: Boolean = false,
        block: suspend (Long) -> T,
    ): T = withContext(Dispatchers.IO) {
        val job = checkNotNull(coroutineContext[Job])
        if (background) {
            if (!backgroundJob.compareAndSet(null, job)) throw CancellationException("Background speech busy")
        } else {
            foreground.incrementAndGet()
            backgroundJob.get()?.cancel()
        }
        try {
            if (background && foreground.get() > 0) throw CancellationException("Speech is busy")
            engine.withLock {
                coroutineContext.ensureActive()
                val model = models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }
                    ?: throw SpeechException(SpeechError.LanguageUnavailable)
                val handle = models.open(model)
                try {
                    coroutineContext.ensureActive()
                    block(handle)
                } finally {
                    NativeSpeech.closeModel(handle)
                }
            }
        } finally {
            if (background) backgroundJob.compareAndSet(job, null)
            else foreground.decrementAndGet()
        }
    }

    private suspend fun processEvents(
        bytes: ByteArray,
        committed: MutableList<SpeechWord>,
        partial: suspend (SpeechPartial) -> Unit,
    ) {
        val events = JSONArray(bytes.decodeToString())
        for (index in 0 until events.length()) {
            val event = events.getJSONObject(index)
            when (event.getString("type")) {
                "commit" -> {
                    committed.addAll(readWords(event.getJSONArray("words")))
                    partial(SpeechPartial(committed.toList(), emptyList(), emptyList()))
                }
                "partial" -> partial(SpeechPartial(
                    committed.toList(), readWords(event.getJSONArray("open")), readWords(event.getJSONArray("tail")),
                ))
            }
        }
    }

    private fun validate(pcm: SpeechPcm, limit: Int) {
        if (pcm.count > limit) throw SpeechException(SpeechError.AudioTooLong)
        if (pcm.count !in 1..pcm.samples.size) throw SpeechException(SpeechError.InvalidAudio)
    }

    companion object {
        const val sampleRate = 16_000
        const val maxFileSamples = sampleRate * 120

        @Volatile private var instance: SpeechService? = null
        fun get(context: Context): SpeechService = instance ?: synchronized(this) {
            instance ?: SpeechService(context.applicationContext).also { instance = it }
        }
    }
}

private fun readWords(words: JSONArray): List<SpeechWord> = buildList(words.length()) {
    for (index in 0 until words.length()) {
        val word = words.getJSONObject(index)
        val text = word.getString("text")
        val start = word.getDouble("start")
        val end = word.getDouble("end")
        if (text.isNotBlank() && start.isFinite() && end.isFinite() && start >= 0 && end >= start) {
            add(SpeechWord(text, (start * 1000).roundToLong(), (end * 1000).roundToLong(), word.optBoolean("join")))
        }
    }
}
