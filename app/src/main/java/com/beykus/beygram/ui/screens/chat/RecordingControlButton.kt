package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.withTimeoutOrNull
import android.os.SystemClock
import kotlin.math.abs
import android.util.Log

internal data class DictationTrailingVoiceAction(
    val ui: DictationUiState,
    val locked: Boolean,
    val onSend: () -> Unit,
) {
    val indicatorOnly: Boolean
        get() = !locked && (ui.phase == DictationPhase.Preparing || ui.phase == DictationPhase.Listening)
    val canSend: Boolean
        get() = !indicatorOnly && ui.canSendVoice && (ui.hasVoice || ui.elapsedMs > 0L)
    val busy: Boolean
        get() = ui.phase == DictationPhase.Preparing || ui.phase == DictationPhase.Finalizing || ui.sendingVoice
}

@Composable
internal fun RecordingControlButton(
    mode: ComposerRecordingMode,
    active: Boolean,
    canceling: Boolean,
    enabled: Boolean,
    onTap: () -> Unit,
    onStart: () -> Unit,
    onAccessibleStart: () -> Unit,
    onCanceling: (Boolean) -> Unit,
    onLock: () -> Unit,
    onRelease: (Boolean) -> Unit,
    onDragOffset: (Float, Float) -> Unit = { _, _ -> },
    activeDescription: String? = null,
    activeIcon: ImageVector? = null,
    activeEnabled: Boolean? = null,
    onActiveClick: (() -> Unit)? = null,
    activeActionLabel: String? = null,
    onActiveAction: (() -> Unit)? = null,
    idleActionLabel: String? = null,
    onIdleAction: (() -> Unit)? = null,
    idleDictationAvailable: Boolean = false,
    activeIndicator: Boolean = false,
    dictationVoice: DictationTrailingVoiceAction? = null,
    onDictationSwipe: (() -> Boolean)? = null,
) {
    val palette = beyGramPalette()
    // Material 3 draws the idle voice control as a filled tonal circle, apart from the grey field beside it.
    val tonal = LocalDesignSystem.current.composerTonal
    val dragX = remember { mutableFloatStateOf(0f) }
    val dragY = remember { mutableFloatStateOf(0f) }
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onStart)
    val accessibleStart by rememberUpdatedState(onAccessibleStart)
    val cancelState by rememberUpdatedState(onCanceling)
    val lock by rememberUpdatedState(onLock)
    val release by rememberUpdatedState(onRelease)
    val dragOffset by rememberUpdatedState(onDragOffset)
    val activeClick by rememberUpdatedState(onActiveClick)
    val activeAction by rememberUpdatedState(onActiveAction)
    val showingIndicator = active && (dictationVoice?.indicatorOnly ?: activeIndicator)
    val currentVoice by rememberUpdatedState(dictationVoice.takeIf { active })
    val currentActiveEnabled by rememberUpdatedState(dictationVoice?.let { it.canSend && !canceling } ?: activeEnabled)
    // Do not key pointerInput on this state: the first hold must keep its release callback.
    val ignoreNewIndicatorGesture by rememberUpdatedState(showingIndicator)
    val idleAction by rememberUpdatedState(onIdleAction)
    val dictationSwipe by rememberUpdatedState(onDictationSwipe.takeIf { mode == ComposerRecordingMode.Voice })
    val dictationDistance = with(LocalDensity.current) { 64.dp.toPx() }
    val cancelDistance = with(LocalDensity.current) { 92.dp.toPx() }
    val lockDistance = with(LocalDensity.current) { 72.dp.toPx() }
    val longPressTimeout = LocalViewConfiguration.current.longPressTimeoutMillis
    val startLabel = stringResource(
        if (mode == ComposerRecordingMode.Voice) R.string.recording_a11y_start_voice
        else R.string.recording_a11y_start_video
    )
    val lockLabel = stringResource(R.string.recording_a11y_lock)
    val modeLabel = stringResource(R.string.recording_a11y_switch_mode)
    val cancelLabel = stringResource(R.string.recording_a11y_cancel)
    val sendLabel = stringResource(R.string.recording_a11y_send)
    val activeLabel = if (dictationVoice != null) {
        stringResource(if (showingIndicator) R.string.bg_speech_dictation else R.string.bg_speech_send_voice)
    } else activeDescription ?: lockLabel
    val currentActiveIcon = if (dictationVoice != null) Icons.Rounded.GraphicEq else activeIcon
    val primaryTag = if (active && dictationVoice != null && !showingIndicator) {
        Modifier.testTag("dictation_primary_send")
    } else Modifier

    // Semantics OnClick is used by TalkBack/Switch Access; it is deliberately
    // separate from raw tap/long-press so physical Telegram-style gestures stay intact.
    Box(Modifier.size(ComposerButtonSize).then(primaryTag).semantics(mergeDescendants = true) {
            if (!showingIndicator) role = Role.Button
            contentDescription = if (active) activeLabel else startLabel
            val clickEnabled = !showingIndicator && enabled && !(active && currentActiveEnabled == false)
            if (!clickEnabled) {
                if (!showingIndicator) disabled()
            }
            else {
                onClick(label = if (active) activeLabel else startLabel) {
                    if (!enabled || (active && currentActiveEnabled == false)) false
                    else {
                        if (active) (currentVoice?.onSend ?: activeClick ?: lock).invoke() else accessibleStart()
                        true
                    }
                }
                customActions = if (active) buildList {
                    add(CustomAccessibilityAction(cancelLabel) { release(true); true })
                    if (dictationVoice == null) {
                        add(CustomAccessibilityAction(activeActionLabel ?: sendLabel) {
                            if (activeActionLabel != null) activeAction?.invoke() else release(false)
                            true
                        })
                    }
                } else buildList {
                    add(CustomAccessibilityAction(modeLabel) { tap(); true })
                    if (idleActionLabel != null && idleAction != null) {
                        add(CustomAccessibilityAction(idleActionLabel) {
                            idleAction?.invoke()
                            true
                        })
                    }
                }
            }
        }.pointerInput(enabled, longPressTimeout) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (ignoreNewIndicatorGesture) return@awaitEachGesture
                if (currentVoice != null) {
                    // A standalone tap uses the same primary action as accessibility. The
                    // gesture that originally started capture still follows the hold logic below.
                    if (currentActiveEnabled != true) return@awaitEachGesture
                    val up = waitForUpOrCancellation()
                    val voice = currentVoice
                    if (up != null && voice != null && currentActiveEnabled == true) {
                        up.consume()
                        voice.onSend()
                    }
                    return@awaitEachGesture
                }
                var change = down
                val deadline = SystemClock.uptimeMillis() + longPressTimeout
                while (change.pressed && SystemClock.uptimeMillis() < deadline) {
                    val remaining = (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                    val event = withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Main) }
                    if (event == null) break
                    change = event.changes.firstOrNull { it.id == down.id } ?: break
                }
                if (!change.pressed && SystemClock.uptimeMillis() < deadline) {
                    Log.i(TAG, "recording_gesture_tap mode=$mode")
                    tap()
                    return@awaitEachGesture
                }
                Log.i(TAG, "recording_gesture_long_press mode=$mode")
                // Bind to the gesture that started this take; a later state change cannot arm an old press.
                val canDictateThisTake = dictationSwipe != null
                start()
                var committedDictation = false
                var locked = false
                var cancel = false
                var finished = false
                fun updateGesture(position: androidx.compose.ui.geometry.Offset) {
                    val dx = position.x - down.position.x
                    val dy = position.y - down.position.y
                    dragX.floatValue = dx.coerceIn(-cancelDistance * 1.4f, cancelDistance * 0.4f)
                    dragY.floatValue = dy.coerceIn(-lockDistance * 1.8f, lockDistance * 0.5f)
                    val left = -dx
                    val up = -dy
                    // Diagonal is its own lane, between straight up (lock) and straight left (cancel).
                    val aimingForDictation = canDictateThisTake && dictationSwipe != null &&
                        left > 0f && up > 0f && up >= left * 0.6f && left >= up * 0.6f
                    if (change.pressed && aimingForDictation && (left + up) * 0.7071f >= dictationDistance) {
                        committedDictation = dictationSwipe?.invoke() == true
                    }
                    // An aimed but unclaimed swipe still follows the original voice cancel rule.
                    cancel = dx < -cancelDistance && !committedDictation
                    dragOffset(dragX.floatValue, dragY.floatValue)
                    cancelState(cancel)
                }
                try {
                    updateGesture(change.position)
                    var pressed = change.pressed
                    while (pressed && !committedDictation) {
                        val event = awaitPointerEvent()
                        change = event.changes.firstOrNull { it.id == down.id } ?: break
                        updateGesture(change.position)
                        pressed = change.pressed
                    }
                    finished = true
                } finally {
                    locked = finished && !committedDictation && !cancel && change.position.let {
                        val dy = it.y - down.position.y
                        val dx = it.x - down.position.x
                        dy < -lockDistance && -dy >= abs(dx)
                    }
                    if (locked) {
                        Log.i(TAG, "recording_gesture_locked_on_release mode=$mode")
                        lock()
                    }
                    Log.i(TAG, "recording_gesture_end mode=$mode locked=$locked cancel=${cancel && !locked} complete=$finished")
                    dragX.floatValue = 0f
                    dragY.floatValue = 0f
                    dragOffset(0f, 0f)
                    cancelState(false)
                    // The same capture has moved to hands-free dictation. Lifting this finger must
                    // never run the original voice release (and cannot send or discard the audio).
                    if (!committedDictation) release(!finished || (cancel && !locked))
                }
            }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(ComposerButtonSize).graphicsLayer { translationX = dragX.floatValue; translationY = dragY.floatValue }
            .clip(CircleShape).testTag("recording_control_button"), contentAlignment = Alignment.Center) {
            if (showingIndicator && currentActiveIcon != null) {
                // While the original press is held, this face indicates capture, not Send.
                ComposerMaterial(
                    if (canceling) palette.danger else palette.accentSoft,
                    CircleShape, embedded = true, compactControl = true,
                )
                Icon(
                    currentActiveIcon, contentDescription = null,
                    tint = if (canceling) palette.onAccent else palette.accentInk,
                    modifier = Modifier.size(ComposerIconSize).testTag("recording_control_dictation_indicator"),
                )
            } else if (active && currentActiveIcon != null) {
                DictationVoiceSendControlFace(
                    canSend = enabled && (currentActiveEnabled ?: true),
                    busy = dictationVoice?.busy == true,
                )
            } else {
                ComposerMaterial(
                    when {
                        active || canceling -> palette.danger
                        tonal -> palette.accentSoft
                        else -> palette.surface2
                    },
                    CircleShape, embedded = active || canceling, compactControl = true
                )
                Box(Modifier.size(ComposerIconSize)) {
                    Icon(
                        if (mode == ComposerRecordingMode.Voice) Icons.Rounded.Mic else Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = when {
                            active || canceling -> palette.onAccent
                            tonal -> palette.accentInk
                            else -> palette.textSecondary
                        },
                        modifier = Modifier.align(Alignment.Center).size(ComposerIconSize)
                            .testTag("recording_control_glyph"),
                    )
                    if (!active && mode == ComposerRecordingMode.Voice && idleDictationAvailable) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = null,
                            tint = if (tonal) palette.accentInk else palette.textPrimary,
                            modifier = Modifier.align(Alignment.BottomEnd).size(12.dp)
                                .background(palette.surface2, CircleShape)
                                .testTag("dictation_recorder_hint"),
                        )
                    }
                }
            }
        }
    }
}

private const val TAG = "BeyGramRecorder"
