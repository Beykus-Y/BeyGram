package com.beykus.beygram.ui.screens.music

import kotlinx.coroutines.Job

/** Screen-owned, main-thread state. Superseding a tap or leaving the route invalidates a late resolve. */
internal class SimplePlayIntent {
    private var generation = 0L
    var pending: Job? = null
    fun invalidate() { generation++; pending?.cancel(); pending = null }
    fun begin(): Long { invalidate(); return generation }
    fun isCurrent(value: Long) = generation == value

    /** [fresh] is null unless the live transport still belongs to the exact recording. */
    fun accept(shown: SimpleTrackAction, fresh: SimpleTrackAction?, liveOwner: Boolean = true): AcceptedSimpleControl? {
        if (!liveOwner) return null
        val control = when (shown) {
            SimpleTrackAction.Playing -> if (fresh == SimpleTrackAction.Playing) SimpleTransportControl.Toggle else return null
            SimpleTrackAction.Continue -> if (fresh == SimpleTrackAction.Continue) SimpleTransportControl.Toggle else return null
            SimpleTrackAction.Loading, SimpleTrackAction.InPlayer -> return null
            SimpleTrackAction.Play, SimpleTrackAction.Retry -> when (fresh) {
                SimpleTrackAction.Playing, SimpleTrackAction.Loading -> return null
                SimpleTrackAction.Continue -> SimpleTransportControl.Toggle
                else -> SimpleTransportControl.Resolve
            }
        }
        return AcceptedSimpleControl(control, begin())
    }
}

internal enum class SimpleTransportControl { Resolve, Toggle }
internal data class AcceptedSimpleControl(val control: SimpleTransportControl, val generation: Long)
