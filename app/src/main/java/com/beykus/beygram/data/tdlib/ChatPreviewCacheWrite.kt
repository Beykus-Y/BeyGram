package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.ChatPreview
import java.util.concurrent.ConcurrentHashMap

/**
 * Stores a preview returned by an asynchronous GetChat and returns the preview that owns the chat.
 *
 * A search or metadata lookup can answer after another update has cached the chat and published it. That newer preview
 * keeps the slot: replacing it here would change neither the cache size nor a pending chat-list delta, so the lists
 * could keep one row while a later full rebuild reads another. A missing chat is still filled, so search results and
 * their opening path can reuse its metadata without forcing it into a visible chat list.
 */
internal fun ConcurrentHashMap<Long, ChatPreview>.installDiscoveredPreview(
    chatId: Long,
    preview: ChatPreview
): ChatPreview = putIfAbsent(chatId, preview) ?: preview
