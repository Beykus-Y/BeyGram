package com.beykus.beygram.data.chatmemory

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.beykus.beygram.data.tdlib.TdAccountStorageLayout
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Chat Memory's database of one account: the latest text of each seen message, the earlier texts of edited messages and
 * the messages the other side deleted. Every call holds the store's lock, so a change that touches several rows is never
 * seen half done. The calls are quick but touch the disk, so the repository runs them off the TDLib update thread.
 */
internal class ChatMemoryStore internal constructor(private val helper: SQLiteOpenHelper) {

    // Set when the store is closed for good, after its account's files were deleted. Guarded by the store's lock.
    private var closed = false

    /**
     * Records what TDLib showed or changed. A new message gets a row when [insertMissing] is set. A message whose text
     * changed keeps its earlier text as a version. A deleted message is not changed any more.
     * Returns the new version count of each message whose earlier text was kept by this call, keyed by chat and message id.
     */
    @Synchronized
    fun observe(
        observations: List<MemoryObservation>,
        nowMillis: Long,
        insertMissing: Boolean = true
    ): Map<Pair<Long, Long>, Int> {
        if (observations.isEmpty()) return emptyMap()
        val db = database()
        val archived = LinkedHashMap<Pair<Long, Long>, Int>()
        db.beginTransaction()
        try {
            for (observation in observations) {
                val change = observeLocked(db, observation, nowMillis, insertMissing) ?: continue
                archived[change.first] = change.second
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return archived
    }

    /**
     * Keeps messages the other side deleted. A message without a row is kept only when [fallback] knows it, because the
     * text on screen is then the only copy there is. A message that is already deleted keeps its first deletion time.
     */
    @Synchronized
    fun markDeleted(chatId: Long, messageIds: Collection<Long>, fallback: Map<Long, MemoryObservation>, nowMillis: Long) {
        if (messageIds.isEmpty()) return
        val db = database()
        db.beginTransaction()
        try {
            for (messageId in messageIds) {
                val row = readRowLocked(db, chatId, messageId)
                if (row == null) {
                    val known = fallback[messageId] ?: continue
                    // Our own messages are not kept: deleting one is our own action, or a group admin's.
                    if (known.isOutgoing) continue
                    insertMessageLocked(db, known.copy(chatId = chatId, messageId = messageId), nowMillis, deletedAtMillis = nowMillis)
                } else if (!row.isOutgoing && row.deletedAtMillis == null) {
                    val values = ContentValues().apply { put("deleted_at", nowMillis) }
                    db.update("messages", values, WHERE_MESSAGE, keyArgs(chatId, messageId))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** The deleted messages of [chatId] whose ids lie in [fromMessageId]..[toMessageId], oldest first. */
    @Synchronized
    fun deletedMessages(chatId: Long, fromMessageId: Long, toMessageId: Long): List<MemorizedMessage> {
        if (fromMessageId > toMessageId) return emptyList()
        return database().rawQuery(
            "SELECT $COLUMNS FROM messages WHERE chat_id = ? AND deleted_at IS NOT NULL AND message_id BETWEEN ? AND ? ORDER BY message_id ASC",
            arrayOf(chatId.toString(), fromMessageId.toString(), toMessageId.toString())
        ).use { cursor -> readMessages(cursor) }
    }

    /** The message as the store has it now, or null when it is not stored. */
    @Synchronized
    fun memorized(chatId: Long, messageId: Long): MemorizedMessage? =
        database().rawQuery(
            "SELECT $COLUMNS FROM messages WHERE chat_id = ? AND message_id = ?",
            keyArgs(chatId, messageId)
        ).use { cursor -> readMessages(cursor).firstOrNull() }

    /** The earlier texts of one message, oldest first. */
    @Synchronized
    fun versions(chatId: Long, messageId: Long): List<MemorizedVersion> =
        database().rawQuery(
            "SELECT text, has_attachment, replaced_at FROM versions WHERE chat_id = ? AND message_id = ? ORDER BY seq ASC",
            keyArgs(chatId, messageId)
        ).use { cursor ->
            val result = mutableListOf<MemorizedVersion>()
            while (cursor.moveToNext()) {
                result += MemorizedVersion(cursor.getString(0), cursor.getInt(1) != 0, cursor.getLong(2))
            }
            result
        }

    /** The number of earlier texts for each message of [messageIds] that has any. */
    @Synchronized
    fun versionCounts(chatId: Long, messageIds: Collection<Long>): Map<Long, Int> {
        if (messageIds.isEmpty()) return emptyMap()
        val db = database()
        val counts = HashMap<Long, Int>()
        for (chunk in messageIds.chunked(QUERY_CHUNK)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = arrayOf(chatId.toString()) + chunk.map { it.toString() }
            db.rawQuery(
                "SELECT message_id, version_count FROM messages WHERE chat_id = ? AND version_count > 0 AND message_id IN ($placeholders)",
                args
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    counts[cursor.getLong(0)] = cursor.getInt(1)
                }
            }
        }
        return counts
    }

    @Synchronized
    fun usage(): ChatMemoryUsage {
        val db = database()
        val messageTotals = db.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(CASE WHEN deleted_at IS NULL THEN 0 ELSE 1 END), 0), " +
                "COALESCE(SUM(LENGTH(CAST(text AS BLOB)) + LENGTH(CAST(sender_name AS BLOB))), 0) FROM messages",
            null
        ).use { cursor ->
            cursor.moveToFirst()
            Triple(cursor.getLong(0), cursor.getLong(1), cursor.getLong(2))
        }
        val versionTotals = db.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(LENGTH(CAST(text AS BLOB))), 0) FROM versions",
            null
        ).use { cursor ->
            cursor.moveToFirst()
            Pair(cursor.getLong(0), cursor.getLong(1))
        }
        val messages = messageTotals.first
        val deleted = messageTotals.second
        val storedVersions = versionTotals.first
        val rows = messages + storedVersions
        return ChatMemoryUsage(
            messages = messages.toInt(),
            deletedMessages = deleted.toInt(),
            versions = storedVersions.toInt(),
            bytes = messageTotals.third + versionTotals.second + rows * ROW_OVERHEAD_BYTES
        )
    }

    /**
     * Removes whole messages, with their versions, until the store fits in [limitBytes]. Messages the other side has not
     * deleted go first, least recently seen first; deleted messages go last, oldest deletion first.
     * Returns how many messages were removed.
     *
     * The store is measured once at the start and, after a committed batch brings it under the limit, once more before
     * the trim stops. Between those reads the excess only loses the bytes of the batches that were actually committed:
     * [victimsLocked] uses the same measure as [usage], so a message and its versions free exactly the bytes that were
     * counted. The closing read confirms the result and, if the store ever measured differently, the trim continues from
     * that value instead of trusting the running total.
     *
     * [batchSize] and [onUsageRead] are for tests: they force several small batches on a synthetic store and count the
     * whole-store reads. Production uses the batch limit and the final reconciliation.
     */
    // Runs on the writer only, so no other write changes the store between the batches. Only the delete of a batch holds the
    // lock, so a read of a chat waits for one batch and not for the whole trim.
    fun trim(
        limitBytes: Long,
        batchSize: Int = MAX_EVICTION_BATCH.toInt(),
        onUsageRead: () -> Unit = {}
    ): Int {
        val db = database()
        var removed = 0
        var excess = measuredBytes(onUsageRead) - limitBytes
        while (excess > 0L) {
            val victims = victimsLocked(db, batchSize)
            if (victims.isEmpty()) break
            // Only as many of the oldest victims as the excess needs go. Each one is measured, so one long edit history
            // does not take the deleted messages behind it along.
            val chosen = mutableListOf<Victim>()
            var freed = 0L
            for (victim in victims) {
                if (freed >= excess) break
                chosen += victim
                freed += victim.bytes
            }
            synchronized(this) {
                db.beginTransaction()
                try {
                    for (victim in chosen) {
                        db.delete("versions", WHERE_MESSAGE, keyArgs(victim.chatId, victim.messageId))
                        db.delete("messages", WHERE_MESSAGE, keyArgs(victim.chatId, victim.messageId))
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            removed += chosen.size
            // Count the bytes only after the transaction committed, so a failed batch frees nothing.
            excess -= freed
            if (excess <= 0L) {
                // The batch crossed the limit. Check the whole store once, as the old loop did before it stopped.
                excess = measuredBytes(onUsageRead) - limitBytes
            }
        }
        return removed
    }

    private fun measuredBytes(onUsageRead: () -> Unit): Long {
        val bytes = usage().bytes
        onUsageRead()
        return bytes
    }

    /** Removes everything the store holds, for example when the user clears Chat Memory. */
    @Synchronized
    fun clearAll() {
        val db = database()
        db.beginTransaction()
        try {
            db.delete("versions", null, null)
            db.delete("messages", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Drops the copies of [messageIds] that are not kept as deleted: the user deleted those messages, so neither their text nor
     * their earlier texts stay. A copy the other side deleted is left alone.
     */
    @Synchronized
    fun forget(chatId: Long, messageIds: Collection<Long>) {
        if (messageIds.isEmpty()) return
        val db = database()
        db.beginTransaction()
        try {
            for (messageId in messageIds) {
                val row = readRowLocked(db, chatId, messageId) ?: continue
                if (row.deletedAtMillis != null) continue
                db.delete("versions", WHERE_MESSAGE, keyArgs(chatId, messageId))
                db.delete("messages", WHERE_MESSAGE, keyArgs(chatId, messageId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun close() {
        closed = true
        helper.close()
    }

    /**
     * The open database. Once the store is closed, no call opens it again: the account's files may have been deleted, and
     * opening the database would create them again.
     */
    @Synchronized
    private fun database(): SQLiteDatabase {
        check(!closed) { "Chat memory of this account is closed" }
        return helper.writableDatabase
    }

    private fun observeLocked(
        db: SQLiteDatabase,
        observation: MemoryObservation,
        nowMillis: Long,
        insertMissing: Boolean
    ): Pair<Pair<Long, Long>, Int>? {
        val row = readRowLocked(db, observation.chatId, observation.messageId)
        if (row == null) {
            if (insertMissing) insertMessageLocked(db, observation, nowMillis, deletedAtMillis = null)
            return null
        }
        // A deleted message keeps the text it had when the other side deleted it.
        if (row.deletedAtMillis != null) return null
        val snapshot = observation.snapshot
        if (row.text == snapshot.text && row.hasAttachment == snapshot.hasAttachment) {
            val values = ContentValues().apply {
                put("seen_at", nowMillis)
            }
            db.update("messages", values, WHERE_MESSAGE, keyArgs(observation.chatId, observation.messageId))
            return null
        }
        val versionNumber = row.versionCount + 1
        val version = ContentValues().apply {
            put("chat_id", observation.chatId)
            put("message_id", observation.messageId)
            put("seq", versionNumber)
            put("text", row.text)
            put("has_attachment", row.hasAttachment)
            put("replaced_at", nowMillis)
        }
        db.insertOrThrow("versions", null, version)
        val values = ContentValues().apply {
            put("text", snapshot.text)
            put("has_attachment", snapshot.hasAttachment)
            put("version_count", versionNumber)
            put("seen_at", nowMillis)
        }
        db.update("messages", values, WHERE_MESSAGE, keyArgs(observation.chatId, observation.messageId))
        return Pair(observation.chatId to observation.messageId, versionNumber)
    }

    private fun insertMessageLocked(db: SQLiteDatabase, observation: MemoryObservation, nowMillis: Long, deletedAtMillis: Long?) {
        val values = ContentValues().apply {
            put("chat_id", observation.chatId)
            put("message_id", observation.messageId)
            put("is_outgoing", observation.isOutgoing)
            put("date", observation.dateSeconds)
            put("sender_id", observation.senderId)
            put("sender_name", observation.senderName)
            put("text", observation.snapshot.text)
            put("has_attachment", observation.snapshot.hasAttachment)
            put("version_count", 0)
            put("seen_at", nowMillis)
            if (deletedAtMillis != null) put("deleted_at", deletedAtMillis) else putNull("deleted_at")
        }
        db.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun readRowLocked(db: SQLiteDatabase, chatId: Long, messageId: Long): Row? =
        db.rawQuery(
            "SELECT text, has_attachment, is_outgoing, deleted_at, version_count FROM messages WHERE chat_id = ? AND message_id = ?",
            keyArgs(chatId, messageId)
        ).use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                Row(
                    text = cursor.getString(0),
                    hasAttachment = cursor.getInt(1) != 0,
                    isOutgoing = cursor.getInt(2) != 0,
                    deletedAtMillis = if (cursor.isNull(3)) null else cursor.getLong(3),
                    versionCount = cursor.getInt(4)
                )
            }
        }

    /**
     * The messages trim would remove next, in order, each with the bytes it holds: its text, sender name, row cost and
     * versions. This is the same measure as [usage], so the bytes freed are the bytes the limit counts.
     */
    private fun victimsLocked(db: SQLiteDatabase, limit: Int): List<Victim> =
        db.rawQuery(
            "SELECT m.chat_id, m.message_id, " +
                "COALESCE(LENGTH(CAST(m.text AS BLOB)), 0) + COALESCE(LENGTH(CAST(m.sender_name AS BLOB)), 0) + $ROW_OVERHEAD_BYTES + " +
                "COALESCE((SELECT SUM(COALESCE(LENGTH(CAST(v.text AS BLOB)), 0) + $ROW_OVERHEAD_BYTES) FROM versions v " +
                "WHERE v.chat_id = m.chat_id AND v.message_id = m.message_id), 0) " +
                "FROM messages m ORDER BY (m.deleted_at IS NOT NULL) ASC, COALESCE(m.deleted_at, m.seen_at) ASC LIMIT ?",
            arrayOf(limit.toString())
        ).use { cursor ->
            val result = mutableListOf<Victim>()
            while (cursor.moveToNext()) {
                result += Victim(chatId = cursor.getLong(0), messageId = cursor.getLong(1), bytes = cursor.getLong(2))
            }
            result
        }

    /** A message trim would remove next, with the bytes that removing it frees. */
    private class Victim(val chatId: Long, val messageId: Long, val bytes: Long)

    private class Row(val text: String, val hasAttachment: Boolean, val isOutgoing: Boolean, val deletedAtMillis: Long?, val versionCount: Int)

    companion object {
        private val stores = ConcurrentHashMap<String, ChatMemoryStore>()

        /** The store of one account, opened on first use. Its database lives in the account's no-backup storage. */
        fun forAccount(context: Context, accountId: String): ChatMemoryStore {
            require(TdAccountStorageLayout.isValidAccountId(accountId)) { "Invalid account id for chat memory" }
            return stores.computeIfAbsent(accountId) {
                val appContext = context.applicationContext
                val file = databaseFile(appContext, accountId)
                file.parentFile?.mkdirs()
                ChatMemoryStore(ChatMemoryDatabase(appContext, file.path))
            }
        }

        /**
         * Closes the store of a removed account and deletes its database files. The writes queued for the account are stored
         * first, so none of them creates the database again. Throws when a writer is still busy or a file cannot be deleted,
         * so that the caller keeps its tombstone and the cleanup runs again.
         */
        fun deleteAccountFiles(context: Context, accountId: String) {
            if (!ChatMemoryRecorder.stopAccount(accountId, STOP_WAIT_MILLIS)) {
                throw IOException("Chat memory of a removed account is still being written")
            }
            stores.remove(accountId)?.close()
            val file = databaseFile(context.applicationContext, accountId)
            val stuck = listOf("", "-wal", "-shm", "-journal").map { File(file.path + it) }.filter { candidate ->
                candidate.exists() && !candidate.delete() && candidate.exists()
            }
            if (stuck.isNotEmpty()) {
                throw IOException("Chat memory files of a removed account could not be deleted: ${stuck.joinToString { it.name }}")
            }
        }

        /** Whether the account has a database on disk. Checking does not create one. */
        fun hasDatabase(context: Context, accountId: String): Boolean =
            databaseFile(context.applicationContext, accountId).exists()

        private fun databaseFile(context: Context, accountId: String): File =
            File(context.noBackupFilesDir, "chat-memory/$accountId.db")
    }
}

/** The database of Chat Memory. Version 1 is the first schema, so a later upgrade rebuilds the tables. */
internal class ChatMemoryDatabase(context: Context, path: String) : SQLiteOpenHelper(context, path, null, SCHEMA_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        createSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS versions")
        db.execSQL("DROP TABLE IF EXISTS messages")
        createSchema(db)
    }
}

private const val SCHEMA_VERSION = 1
private const val QUERY_CHUNK = 500
private const val MAX_EVICTION_BATCH = 5000L

/** How long removing an account waits for the writes already queued for it. */
private const val STOP_WAIT_MILLIS = 5_000L

/** A fixed cost per stored row, added to the text sizes so that many short messages count for what they take. */
private const val ROW_OVERHEAD_BYTES = 64L
private const val WHERE_MESSAGE = "chat_id = ? AND message_id = ?"
private const val COLUMNS =
    "chat_id, message_id, is_outgoing, date, sender_id, sender_name, text, has_attachment, deleted_at, version_count"

private fun keyArgs(chatId: Long, messageId: Long): Array<String> = arrayOf(chatId.toString(), messageId.toString())

private fun createSchema(db: SQLiteDatabase) {
    db.execSQL(
        "CREATE TABLE IF NOT EXISTS messages (" +
            "chat_id INTEGER NOT NULL, " +
            "message_id INTEGER NOT NULL, " +
            "is_outgoing INTEGER NOT NULL, " +
            "date INTEGER NOT NULL, " +
            "sender_id INTEGER NOT NULL, " +
            "sender_name TEXT NOT NULL, " +
            "text TEXT NOT NULL, " +
            "has_attachment INTEGER NOT NULL, " +
            "version_count INTEGER NOT NULL, " +
            "seen_at INTEGER NOT NULL, " +
            "deleted_at INTEGER, " +
            "PRIMARY KEY (chat_id, message_id))"
    )
    db.execSQL(
        "CREATE TABLE IF NOT EXISTS versions (" +
            "chat_id INTEGER NOT NULL, " +
            "message_id INTEGER NOT NULL, " +
            "seq INTEGER NOT NULL, " +
            "text TEXT NOT NULL, " +
            "has_attachment INTEGER NOT NULL, " +
            "replaced_at INTEGER NOT NULL, " +
            "PRIMARY KEY (chat_id, message_id, seq))"
    )
}

private fun readMessages(cursor: Cursor): List<MemorizedMessage> {
    val result = mutableListOf<MemorizedMessage>()
    while (cursor.moveToNext()) {
        result += MemorizedMessage(
            chatId = cursor.getLong(0),
            messageId = cursor.getLong(1),
            isOutgoing = cursor.getInt(2) != 0,
            dateSeconds = cursor.getLong(3),
            senderId = cursor.getLong(4),
            senderName = cursor.getString(5),
            text = cursor.getString(6),
            hasAttachment = cursor.getInt(7) != 0,
            deletedAtMillis = if (cursor.isNull(8)) null else cursor.getLong(8),
            versionCount = cursor.getInt(9)
        )
    }
    return result
}
