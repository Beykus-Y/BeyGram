package com.beykus.beygram.ui.screens.chat

internal data class DictationCaptureConditions(
    val foreground: Boolean,
    val enabled: Boolean,
    val ownerMatches: Boolean,
    val competingMicrophone: Boolean,
)

internal fun mayBeginDictationCapture(conditions: DictationCaptureConditions): Boolean =
    conditions.foreground && conditions.enabled && conditions.ownerMatches && !conditions.competingMicrophone

internal class PendingDictationPermissionStart {
    private var generation = 0
    private var pendingGeneration = 0

    fun begin() {
        pendingGeneration = ++generation
    }

    fun cancel() {
        generation++
        pendingGeneration = 0
    }

    /** Consume once. A delayed system result after lifecycle cancellation cannot authorize capture. */
    fun consumeResult(): Boolean {
        val current = pendingGeneration != 0 && pendingGeneration == generation
        pendingGeneration = 0
        return current
    }
}

internal enum class DictationLifecycleStopAction { CancelPending, PauseActive, None }

internal fun dictationLifecycleStopAction(phase: DictationPhase): DictationLifecycleStopAction = when (phase) {
    DictationPhase.Preparing -> DictationLifecycleStopAction.CancelPending
    DictationPhase.Listening -> DictationLifecycleStopAction.PauseActive
    else -> DictationLifecycleStopAction.None
}
