package com.beykus.beygram.ui.screens.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

internal const val DEFAULT_GIFT_ANIMATION_BUDGET = 4

/**
 * Limits how many gift stickers may animate concurrently on a single surface (gifts list, profile showcase, chat).
 * Slots are acquired when a sticker is visible and autoplay-eligible, and released immediately when scrolled off-screen
 * or paused.
 */
@Stable
internal class GiftAnimationBudget(val maxActive: Int = DEFAULT_GIFT_ANIMATION_BUDGET) {
    private var activeKeys by mutableStateOf<Set<Any>>(emptySet())
    // Visible cells that asked while all slots were busy. They are granted in request order when a slot frees up,
    // so a wait never depends on an unrelated recomposition of that cell.
    private var waitingKeys by mutableStateOf<List<Any>>(emptyList())

    val activeCount: Int get() = activeKeys.size

    fun isActive(key: Any): Boolean = key in activeKeys

    /** Registers interest in a slot. Returns whether [key] may animate now; a false result stays queued. */
    fun request(key: Any): Boolean {
        if (key in activeKeys) return true
        val waiting = waitingKeys - key
        if (activeKeys.size < maxActive) {
            activeKeys = activeKeys + key
            waitingKeys = waiting
            return true
        }
        waitingKeys = waiting + key
        return false
    }

    fun release(key: Any) {
        val remainingActive = activeKeys - key
        val remainingWaiting = waitingKeys - key
        if (remainingActive == activeKeys && remainingWaiting == waitingKeys) return
        val promoted = remainingWaiting.take((maxActive - remainingActive.size).coerceAtLeast(0))
        activeKeys = remainingActive + promoted
        waitingKeys = remainingWaiting.drop(promoted.size)
    }
}

internal val LocalGiftAnimationBudget = compositionLocalOf<GiftAnimationBudget?> { null }

@Composable
internal fun ProvideGiftAnimationBudget(
    maxActive: Int = DEFAULT_GIFT_ANIMATION_BUDGET,
    content: @Composable () -> Unit
) {
    val budget = remember(maxActive) { GiftAnimationBudget(maxActive) }
    CompositionLocalProvider(LocalGiftAnimationBudget provides budget, content = content)
}
