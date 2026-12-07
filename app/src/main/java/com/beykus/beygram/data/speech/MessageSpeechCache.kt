package com.beykus.beygram.data.speech

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal data class MessageSpeechKey(
    val account: String,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val language: SpeechLanguage,
    val revision: String,
)

internal class MessageSpeechCache(context: Context) {
    private val directory = File(context.cacheDir, "bg-speech-transcripts-v1")

    suspend fun read(key: MessageSpeechKey): SpeechTranscript? = withContext(Dispatchers.IO) {
        disk.withLock {
            val file = fileFor(key)
            if (file.length() !in 1..maxEntryBytes || file.lastModified() < cutoff()) return@withLock null
            try {
                val json = JSONArray(AtomicFile(file).readFully().decodeToString())
                val words = List(json.length()) { index ->
                    val word = json.getJSONArray(index)
                    SpeechWord(word.getString(0), word.getLong(1), word.getLong(2), word.getBoolean(3))
                }
                file.setLastModified(System.currentTimeMillis())
                SpeechTranscript(key.language.code, words)
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun save(
        key: MessageSpeechKey,
        transcript: SpeechTranscript,
        canCommit: () -> Boolean = { true },
    ) = withContext(Dispatchers.IO) {
        disk.withLock {
            if (!canCommit()) return@withLock
            val row = JSONArray()
            transcript.words.forEach { word ->
                row.put(JSONArray().put(word.text).put(word.startMs).put(word.endMs).put(word.join))
            }
            val bytes = row.toString().encodeToByteArray()
            if (bytes.size > maxEntryBytes || (!directory.mkdirs() && !directory.isDirectory)) return@withLock
            val file = AtomicFile(fileFor(key))
            try {
                val output = file.startWrite()
                try {
                    output.write(bytes)
                    // Cancellation during staging must not publish the temporary entry over the cache.
                    if (!canCommit()) {
                        file.failWrite(output)
                        return@withLock
                    }
                    file.finishWrite(output)
                } catch (failure: IOException) {
                    file.failWrite(output)
                    throw failure
                }
            } catch (_: IOException) {
                // Storage pressure must not hide a successful result.
                return@withLock
            }
            val files = directory.listFiles { item -> item.name.endsWith(".json") }.orEmpty()
            val cutoff = cutoff()
            files.sortedByDescending(File::lastModified).forEachIndexed { index, cached ->
                if (index >= maxEntries || cached.lastModified() < cutoff) AtomicFile(cached).delete()
            }
        }
    }

    private fun fileFor(key: MessageSpeechKey): File {
        val fields = listOf(key.account, key.chatId, key.messageId, key.fileId, key.language.modelId, key.language.code, key.revision)
        val digest = MessageDigest.getInstance("SHA-256").digest(fields.joinToString("\u0000").encodeToByteArray())
        return File(directory, digest.joinToString("") { "%02x".format(it) } + ".json")
    }

    private fun cutoff() = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L

    private companion object {
        val disk = Mutex()
        const val maxEntryBytes = 128L * 1024
        const val maxEntries = 128
    }
}
