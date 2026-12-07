package com.beykus.beygram.ui.screens.calls

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.beykus.beygram.domain.model.CallHistoryPage
import com.beykus.beygram.domain.model.CallRecord

/** Сохраняет уже загруженные страницы истории звонков при переключении вкладок: при возвращении они показываются сразу. */
internal class CallsScreenState : ViewModel() {
    var calls by mutableStateOf<List<CallRecord>>(emptyList())
    var nextOffset by mutableStateOf("")

    /**
     * The refreshed page is authoritative for its range. An older cached tail can follow it only
     * at a shared boundary; an overlap somewhere in the middle does not prove continuity.
     */
    fun replaceFirstPage(page: CallHistoryPage) {
        val boundary = page.calls.lastOrNull()?.key()
        val anchor = if (page.nextOffset.isNotEmpty() && boundary != null) {
            calls.indexOfLast { it.key() == boundary }
        } else -1
        val older = if (anchor >= 0) {
            val freshKeys = page.calls.map { it.key() }.toSet()
            calls.drop(anchor + 1).filterNot { it.key() in freshKeys }
        } else emptyList()
        calls = page.calls + older
        if (older.isEmpty()) nextOffset = page.nextOffset
    }

    /** Следующая страница дописывается в конец; звонки, которые уже есть в списке, не повторяются. */
    fun appendPage(page: CallHistoryPage) {
        val known = calls.map { it.key() }.toSet()
        calls = calls + page.calls.filterNot { it.key() in known }
        nextOffset = page.nextOffset
    }

    private fun CallRecord.key() = "$chatId:$messageId"
}
