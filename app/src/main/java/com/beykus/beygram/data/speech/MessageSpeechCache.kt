package com.beykus.beygram.data.speech

import java.io.File
import java.nio.file.Files
import java.util.Comparator

internal data class MessageSpeechKey(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val language: SpeechLanguage,
    val revision: String,
)

/** Transcripts do not survive authorization loss or a process restart. No speech text is written here. */
internal class MessageSpeechCache {
    internal class Session internal constructor(internal val account: String, internal val owner: Any)

    private data class Entry(val session: Session, val key: MessageSpeechKey)
    private val sessions = mutableMapOf<String, Session>()
    private val transcripts = LinkedHashMap<Entry, SpeechTranscript>(16, 0.75f, true)

    @Synchronized
    fun authorized(account: String, owner: Any) {
        if (sessions[account]?.owner === owner) return
        revoke(account)
        sessions[account] = Session(account, owner)
    }

    @Synchronized
    fun revoke(account: String, owner: Any? = null) {
        val session = sessions[account] ?: return
        if (owner != null && session.owner !== owner) return
        sessions.remove(account)
        transcripts.keys.removeAll { it.session === session }
    }

    @Synchronized
    fun current(account: String): Session? = sessions[account]

    @Synchronized
    fun isCurrent(session: Session): Boolean = sessions[session.account] === session

    @Synchronized
    fun read(session: Session, key: MessageSpeechKey): SpeechTranscript? =
        if (sessions[session.account] === session) transcripts[Entry(session, key)] else null

    @Synchronized
    fun save(session: Session, key: MessageSpeechKey, transcript: SpeechTranscript, canCommit: () -> Boolean) {
        if (sessions[session.account] !== session || !canCommit()) return
        // Bound both the number of entries and their estimated contents.
        if (transcript.words.sumOf { 32L + 2L * it.text.length } > MAX_ENTRY_BYTES) return
        transcripts[Entry(session, key)] = transcript
        if (transcripts.size > MAX_ENTRIES) transcripts.entries.iterator().apply { next(); remove() }
    }

    @Synchronized
    fun whileCurrent(session: Session, publish: () -> Unit) {
        if (sessions[session.account] === session) publish()
    }

    companion object {
        val shared = MessageSpeechCache()
        private const val MAX_ENTRY_BYTES = 64L * 1024
        private const val MAX_ENTRIES = 32

        /** Only the obsolete app-private cache is removed. Files.walk does not follow symlinks. */
        fun purgeLegacy(cacheDir: File) {
            val obsolete = File(cacheDir, "bg-speech-transcripts-v1").toPath()
            if (!Files.exists(obsolete, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
            Files.walk(obsolete).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
