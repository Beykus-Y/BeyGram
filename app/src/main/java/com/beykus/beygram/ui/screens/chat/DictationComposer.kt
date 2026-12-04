package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.ui.accessibility.statusAnnouncement
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.squareSendButton
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlinx.coroutines.flow.collect

/**
 * The live dictation surface inside the existing composer field container. It is one composition for every style:
 * typography, colours and shapes come from the active design tokens, and only the semantic recording colours differ.
 */
@Composable
internal fun DictationLiveSurface(
    ui: DictationUiState,
    modifier: Modifier = Modifier,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onSendVoice: () -> Unit,
    onInsertPartial: () -> Unit,
) {
    if (!ui.isActive) return
    val palette = beyGramPalette()
    val scroll = rememberScrollState()
    val annotated = remember(ui.stableText, ui.draftText, palette) {
        buildAnnotatedString {
            append(ui.stableText)
            if (ui.stableText.isNotEmpty() && ui.draftText.isNotEmpty()) append(' ')
            val tailStart = length
            append(ui.draftText)
            if (ui.draftText.isNotEmpty()) {
                addStyle(SpanStyle(color = palette.textSecondary), tailStart, length)
            }
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.maxValue }.collect { maximum ->
            if (maximum > 0) scroll.scrollTo(maximum)
        }
    }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DictationLevelMeter(ui.level, ui.phase == DictationPhase.Listening)
            Text(
                duration((ui.elapsedMs / 1000).toInt()),
                color = palette.textPrimary,
                fontSize = 14.sp,
                maxLines = 1,
            )
            Text(
                stringResource(dictationStatus(ui)),
                color = if (ui.phase == DictationPhase.Failed) palette.danger else palette.textSecondary,
                fontSize = 13.sp,
                maxLines = if (ui.phase == DictationPhase.Failed) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).statusAnnouncement(),
            )
            if (ui.canPause) {
                DictationIconButton(
                    icon = Icons.Rounded.Pause,
                    label = stringResource(R.string.bg_speech_pause),
                    tag = "dictation_pause",
                    onClick = onPause,
                )
            }
            if (ui.canResume) {
                DictationIconButton(
                    icon = Icons.Rounded.PlayArrow,
                    label = stringResource(R.string.bg_speech_resume),
                    tag = "dictation_resume",
                    onClick = onResume,
                )
            }
            if (ui.phase == DictationPhase.Finalizing) {
                CircularProgressIndicator(
                    Modifier.size(18.dp).testTag("dictation_finalizing"),
                    color = palette.accent,
                    strokeWidth = 2.dp,
                )
            }
            if (ui.canSendVoice) {
                DictationIconButton(
                    icon = Icons.Rounded.Mic,
                    label = stringResource(R.string.bg_speech_send_voice),
                    tag = "dictation_send_voice",
                    onClick = onSendVoice,
                )
            }
            DictationIconButton(
                icon = Icons.Rounded.Close,
                label = stringResource(R.string.bg_speech_cancel_dictation),
                tag = "dictation_cancel",
                tint = palette.danger,
                onClick = onCancel,
            )
        }
        if (ui.hasLiveText) {
            Box(
                Modifier.fillMaxWidth()
                    .heightIn(max = 144.dp)
                    .verticalScroll(scroll)
                    .padding(horizontal = 14.dp, vertical = 2.dp),
            ) {
                Text(
                    annotated,
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    modifier = Modifier.testTag("dictation_live_text"),
                )
            }
        } else if (ui.phase == DictationPhase.Listening || ui.phase == DictationPhase.Paused) {
            Text(
                stringResource(R.string.bg_speech_listening_hint),
                color = palette.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }
        if (ui.phase == DictationPhase.Failed) {
            if (ui.hasVoice) {
                Text(
                    stringResource(R.string.bg_speech_voice_kept),
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.Start,
            ) {
                if (ui.canInsertPartial) {
                    TextButton(onClick = onInsertPartial) {
                        Text(stringResource(R.string.bg_speech_use_text))
                    }
                }
                if (ui.hasVoice) {
                    TextButton(onClick = onSendVoice) {
                        Text(stringResource(R.string.bg_speech_send_voice))
                    }
                }
            }
        }
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f))
    }
}

/** The composer's right control while dictating: an explicit finish, never an automatic send. */
@Composable
internal fun DictationFinishControl(ui: () -> DictationUiState, onClick: () -> Unit) {
    val state = ui()
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val label = stringResource(R.string.bg_speech_finish)
    val busy = state.phase == DictationPhase.Preparing || state.phase == DictationPhase.Finalizing
    val enabled = !busy && (state.canFinish || state.canInsertPartial)
    Box(
        Modifier.size(ComposerButtonSize)
            .testTag("dictation_finish_control")
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (!enabled) disabled()
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ComposerMaterial(
            when {
                busy -> palette.accentSoft
                enabled -> palette.accent
                else -> palette.disabled
            },
            if (design.squareSendButton) RoundedCornerShape(design.shapes.button) else CircleShape,
            compactControl = true,
        )
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = palette.accentInk, strokeWidth = 2.dp)
        } else {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (enabled) palette.onAccent else palette.textSecondary,
                modifier = Modifier.size(ComposerIconSize),
            )
        }
    }
}

@Composable
private fun DictationIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color? = null,
) {
    val palette = beyGramPalette()
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(40.dp).testTag(tag),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint ?: palette.textSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A small four-bar PCM meter; it is decorative, so screen readers get the status text instead. */
@Composable
private fun DictationLevelMeter(level: Float, listening: Boolean) {
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    val animated by animateFloatAsState(
        targetValue = if (listening) level.coerceIn(0f, 1f) else 0f,
        animationSpec = motion.animationSpec(),
        label = "dictation_level",
    )
    Row(
        Modifier.height(18.dp).clearAndSetSemantics { },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(4) { index ->
            val threshold = (index + 1) / 4f
            val active = animated >= threshold * 0.72f
            Box(
                Modifier.width(3.dp)
                    .height((5 + index * 3).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (active) palette.accent else palette.textSecondary.copy(alpha = 0.26f)),
            )
        }
    }
}

private fun dictationStatus(ui: DictationUiState): Int = when (ui.phase) {
    DictationPhase.Preparing -> R.string.bg_speech_preparing
    DictationPhase.Listening -> R.string.bg_speech_listening
    DictationPhase.Paused -> R.string.bg_speech_paused
    DictationPhase.Finalizing -> R.string.bg_speech_finalizing
    DictationPhase.Failed -> ui.failure ?: R.string.bg_speech_recognition_error
    DictationPhase.Idle -> R.string.bg_speech_dictation
}
