package com.beykus.beygram.ui.screens.music

import kotlinx.coroutines.Job

/** Screen-owned, main-thread state. Superseding a tap or leaving the route invalidates a late resolve. */
internal class SimplePlayIntent {
    private var generation = 0L
    var pending: Job? = null
    fun invalidate() { generation++; pending?.cancel(); pending = null }
    fun begin(): Long { invalidate(); return generation }
    fun isCurrent(value: Long) = generation == value
}
