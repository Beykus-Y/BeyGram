package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.archiveChatOrder
import com.beykus.beygram.domain.model.isInArchive
import com.beykus.beygram.domain.model.isInFolder
import com.beykus.beygram.domain.model.isInMainList
import com.beykus.beygram.domain.model.telegramFolderRow
import com.beykus.beygram.domain.model.telegramListOrder

/** The chat-list lists after an update. A list that no change reached is the same instance as before. */
internal class ChatListSnapshot(
    val main: List<ChatPreview>,
    val archive: List<ChatPreview>,
    val folders: Map<Int, List<ChatPreview>>
)

/**
 * Keeps the Main, Archive and server-folder lists without sorting every list on each publish.
 *
 * A chat has changed when the row it would show differs from the row the lists hold. A new cache entry that is equal
 * to the old row, or a mute state that leaves the row the same, is not a change. Only the lists that held a changed
 * chat before, or hold it now, are rebuilt: rows of unchanged chats are reused and the changed rows are merged back in
 * their order. A list that no change reaches keeps its instance, so a StateFlow holding it does not re-emit and
 * Compose can skip it.
 *
 * Each list equals a full sort of the same chats, because [telegramListOrder] and [archiveChatOrder] are total orders
 * over unique chat IDs. Not thread-safe: the chat-list publisher calls [update] one run at a time.
 *
 * A caller that knows exactly which cached chats changed may pass that delta to [update]. That avoids scanning every
 * chat, checking its mute state and comparing the known rows. If the cache grew, shrank, or the folder set changed,
 * the projection ignores the hint and rescans everything, so a missed update cannot hide a chat. A same-size
 * replacement cannot be noticed by that check: its writer must name the chat or request a full rebuild.
 */
internal class ChatListProjection {
    /** [preview] is the cache entry seen last; [row] is that chat as the lists hold it, with its mute state applied. */
    private class Known(val preview: ChatPreview, val row: ChatPreview)

    /** A chat whose row changed. [before] is the row the lists held, or null when they did not hold the chat. */
    private class Change(val id: Long, val before: ChatPreview?)

    private val known = HashMap<Long, Known>()
    private var knownFolderIds: List<Int> = emptyList()
    private var main: List<ChatPreview> = emptyList()
    private var archive: List<ChatPreview> = emptyList()
    private var folders: Map<Int, List<ChatPreview>> = emptyMap()

    fun update(
        chats: Map<Long, ChatPreview>,
        folderIds: List<Int>,
        isMuted: (Long) -> Boolean,
        changedChatIds: Set<Long>? = null
    ): ChatListSnapshot {
        val activeFolderIds = folderIds.distinct()
        val changes = if (changedChatIds != null && canApplyDelta(chats, activeFolderIds, changedChatIds)) {
            recordDelta(chats, isMuted, changedChatIds)
        } else {
            recordChanges(chats, isMuted)
        }
        if (changes.isEmpty() && activeFolderIds == knownFolderIds) return snapshot()

        val changedIds = LongArray(changes.size) { changes[it].id }
        changedIds.sort()

        if (changes.any { it.before?.isInMainList() == true || rowOf(it.id)?.isInMainList() == true }) {
            val added = changes.mapNotNull { rowOf(it.id) }.filter { it.isInMainList() }
            main = spliceRows(main, changedIds, added, telegramListOrder)
        }
        if (changes.any { it.before?.isInArchive() == true || rowOf(it.id)?.isInArchive() == true }) {
            val added = changes.mapNotNull { rowOf(it.id) }.filter { it.isInArchive() }
            archive = spliceRows(archive, changedIds, added, archiveChatOrder)
        }

        val nextFolders = LinkedHashMap<Int, List<ChatPreview>>()
        var foldersChanged = activeFolderIds != knownFolderIds
        for (folderId in activeFolderIds) {
            val previous = folders[folderId]
            val rows: List<ChatPreview> = if (previous == null) {
                // A folder the lists did not have yet: every known chat is a candidate.
                known.values.mapNotNull { telegramFolderRow(it.row, folderId) }.sortedWith(telegramListOrder)
            } else if (changes.any { it.before?.isInFolder(folderId) == true || rowOf(it.id)?.isInFolder(folderId) == true }) {
                val added = changes.mapNotNull { change -> rowOf(change.id)?.let { telegramFolderRow(it, folderId) } }
                spliceRows(previous, changedIds, added, telegramListOrder)
            } else {
                previous
            }
            nextFolders[folderId] = rows
            if (rows !== previous) foldersChanged = true
        }
        if (foldersChanged) folders = nextFolders
        knownFolderIds = activeFolderIds
        return snapshot()
    }

    private fun snapshot(): ChatListSnapshot = ChatListSnapshot(main, archive, folders)

    private fun rowOf(id: Long): ChatPreview? = known[id]?.row

    /**
     * A delta is safe only while the cache has the same chats as the last update and the folder set is unchanged.
     * A new or removed chat that is not named in [changedChatIds] needs the full scan, because a delta alone cannot
     * discover it.
     */
    private fun canApplyDelta(
        chats: Map<Long, ChatPreview>,
        activeFolderIds: List<Int>,
        changedChatIds: Set<Long>
    ): Boolean {
        if (changedChatIds.isEmpty() || activeFolderIds != knownFolderIds) return false
        if (chats.size != known.size) return false
        return changedChatIds.all { chats.containsKey(it) && known.containsKey(it) }
    }

    /** Compares the cache with the last update. A chat whose row is equal to the shown one is not a change. */
    private fun recordChanges(chats: Map<Long, ChatPreview>, isMuted: (Long) -> Boolean): List<Change> {
        val changes = ArrayList<Change>()
        for ((id, preview) in chats) {
            recordChange(id, preview, known[id], isMuted)?.let { changes += it }
        }
        val removed = known.keys.filter { !chats.containsKey(it) }
        for (id in removed) {
            val entry = known.remove(id) ?: continue
            changes += Change(id, entry.row)
        }
        return changes
    }

    /** Applies only the source-named rows; [canApplyDelta] has already checked the cache structure. */
    private fun recordDelta(
        chats: Map<Long, ChatPreview>,
        isMuted: (Long) -> Boolean,
        changedChatIds: Set<Long>
    ): List<Change> {
        val changes = ArrayList<Change>(changedChatIds.size)
        for (id in changedChatIds) {
            val preview = chats[id] ?: continue
            val entry = known[id] ?: continue
            recordChange(id, preview, entry, isMuted)?.let { changes += it }
        }
        return changes
    }

    /** Updates [known] for [id] and returns a [Change] only when the row the lists hold differs. */
    private fun recordChange(
        id: Long,
        preview: ChatPreview,
        entry: Known?,
        isMuted: (Long) -> Boolean
    ): Change? {
        val muted = isMuted(id)
        if (entry != null && entry.preview === preview && entry.row.isMuted == muted) return null
        val row = if (preview.isMuted == muted) preview else preview.copy(isMuted = muted)
        if (entry != null && entry.row == row) {
            // A new cache entry that shows the same row: the lists keep the row they already hold.
            known[id] = Known(preview, entry.row)
            return null
        }
        known[id] = Known(preview, row)
        return Change(id, entry?.row)
    }

    /**
     * [previous] without the rows of [changedIds], merged with the [added] rows in [order]. [previous] is already in
     * [order], so the result is too. [changedIds] must be sorted.
     */
    private fun spliceRows(
        previous: List<ChatPreview>,
        changedIds: LongArray,
        added: List<ChatPreview>,
        order: Comparator<ChatPreview>
    ): List<ChatPreview> {
        val incoming = added.sortedWith(order)
        val merged = ArrayList<ChatPreview>(previous.size + incoming.size)
        var next = 0
        for (row in previous) {
            if (changedIds.binarySearch(row.id) >= 0) continue
            while (next < incoming.size && order.compare(incoming[next], row) < 0) merged.add(incoming[next++])
            merged.add(row)
        }
        while (next < incoming.size) merged.add(incoming[next++])
        return merged
    }
}
