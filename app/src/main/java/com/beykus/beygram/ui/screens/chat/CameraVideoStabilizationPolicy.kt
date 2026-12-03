package com.beykus.beygram.ui.screens.chat

/** Prefer CameraX's verified preview+recording stabilization combination, then retry without it. */
internal object CameraVideoStabilizationPolicy {
    fun attempts(): List<Boolean> = listOf(true, false)

    /** Unknown support may use only the existing compact, unstabilized fallback. */
    fun allowsUnknown(
        isCompactProfile: Boolean,
        stabilizationEnabled: Boolean
    ): Boolean = isCompactProfile && !stabilizationEnabled
}
