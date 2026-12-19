package com.beykus.beygram.ui.screens.contacts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.beykus.beygram.domain.model.ContactPreview

internal const val CONTACTS_FRESH_FOR_MS = 30_000L

/**
 * One authenticated account in the active app composition. The list survives tab eviction, not account/session
 * changes. Calls are made on Main by the screen; the token protects it from superseded/cancelled responses.
 */
internal class ContactsScreenState {
    private data class Snapshot(val contacts: List<ContactPreview>, val refreshedAtMs: Long?)
    private var snapshot by mutableStateOf<Snapshot?>(null)
    private var nextRequest = 0L
    private var activeRequest: Long? = null

    val contacts: List<ContactPreview> get() = snapshot?.contacts.orEmpty()
    val hasSnapshot: Boolean get() = snapshot != null

    fun beginRefresh(nowMs: Long, force: Boolean = false): Long? {
        val refreshedAt = snapshot?.refreshedAtMs
        val fresh = refreshedAt != null && nowMs - refreshedAt in 0L until CONTACTS_FRESH_FOR_MS
        if (!force && (activeRequest != null || fresh)) return null
        // A mutation invalidates freshness even if its follow-up refresh fails or is cancelled.
        if (force) snapshot = snapshot?.copy(refreshedAtMs = null)
        return (++nextRequest).also { activeRequest = it }
    }

    fun isCurrent(request: Long): Boolean = request == activeRequest

    fun accept(request: Long, contacts: List<ContactPreview>, nowMs: Long) {
        if (isCurrent(request)) snapshot = Snapshot(contacts, nowMs)
    }

    fun finishRefresh(request: Long): Boolean {
        if (!isCurrent(request)) return false
        activeRequest = null
        return true
    }

    fun removeCached(userId: Long) {
        snapshot = snapshot?.let {
            Snapshot(it.contacts.filterNot { contact -> contact.userId == userId }, refreshedAtMs = null)
        }
    }
}
