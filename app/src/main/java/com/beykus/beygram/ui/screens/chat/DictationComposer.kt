package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.ui.accessibility.statusAnnouncement
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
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
    val design = LocalDesignSystem.current
    val type = androidx.compose.material3.MaterialTheme.typography
    val annotated = remember(ui.stableText, ui.draftText, palette.textPrimary, palette.textSecondary) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = palette.textPrimary)) { append(ui.stableText) }
            if (ui.stableText.isNotEmpty() && ui.draftText.isNotEmpty()) append(' ')
            withStyle(SpanStyle(color = palette.textSecondary, fontStyle = FontStyle.Italic)) {
                append(ui.draftText)
            }
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.maxValue }.collect { maximum ->
            scroll.scrollTo(maximum)
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Landscape and a split window can leave the composer only the strip above an open IME. Measure that strip and
        // drop the growing text preview before it pushes Pause/Cancel/Finish or the Failed recovery under the field clip.
        val compact = maxHeight.value.isFinite() && maxHeight < DictationCompactSurfaceBelow
        val minimal = maxHeight.value.isFinite() && maxHeight < DictationMinimalSurfaceBelow
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(
                    horizontal = design.spacing.md,
                    vertical = if (compact) 0.dp else design.spacing.xs,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(design.spacing.sm),
            ) {
                DictationLevelMeter(ui.level, ui.phase == DictationPhase.Listening)
                Text(
                    duration((ui.elapsedMs / 1000).toInt()),
                    color = palette.textPrimary,
                    style = type.labelMedium,
                    maxLines = 1,
                )
                Text(
                    stringResource(dictationStatus(ui)),
                    color = if (ui.phase == DictationPhase.Failed) palette.danger else palette.textSecondary,
                    style = type.labelMedium,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).statusAnnouncement(),
                )
                if (ui.phase == DictationPhase.Finalizing) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp).testTag("dictation_finalizing"),
                        color = palette.accent,
                        strokeWidth = 2.dp,
                    )
                }
            }
            if (!minimal) {
                Box(
                    Modifier.fillMaxWidth()
                        .heightIn(
                            min = if (compact) 24.dp else 56.dp,
                            max = if (compact) 32.dp else 144.dp,
                        )
                        .verticalScroll(scroll)
                        .padding(horizontal = design.spacing.md, vertical = design.spacing.xs),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (ui.hasLiveText) {
                        Text(
                            annotated,
                            color = palette.textPrimary,
                            style = type.bodyMedium,
                            modifier = Modifier.fillMaxWidth().testTag("dictation_live_text"),
                        )
                    }
                    else if (ui.phase == DictationPhase.Listening || ui.phase == DictationPhase.Paused) {
                        Text(
                            stringResource(R.string.bg_speech_listening_hint),
                            color = palette.textSecondary,
                            style = type.bodySmall,
                            modifier = Modifier.testTag("dictation_listening_hint"),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(
                    horizontal = design.spacing.sm,
                    vertical = if (compact) 0.dp else design.spacing.xxs,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(design.spacing.xs),
            ) {
                if (minimal && ui.phase == DictationPhase.Failed) {
                    // At the tightest height the empty pause/voice slots are reused by the recovery actions, so a kept
                    // recording still has Insert text / Send voice even when only one 48 dp row fits above the field.
                    if (ui.canInsertPartial) {
                        TextButton(onClick = onInsertPartial, modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp)) {
                            Text(stringResource(R.string.bg_speech_use_text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (ui.hasVoice) {
                        TextButton(onClick = onSendVoice, modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp)) {
                            Text(stringResource(R.string.bg_speech_send_voice), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    DictationControlSlot {
                        when {
                            ui.canPause -> DictationIconButton(
                                icon = Icons.Rounded.Pause,
                                label = stringResource(R.string.bg_speech_pause),
                                tag = "dictation_pause",
                                onClick = onPause,
                            )
                            ui.canResume -> DictationIconButton(
                                icon = Icons.Rounded.PlayArrow,
                                label = stringResource(R.string.bg_speech_resume),
                                tag = "dictation_resume",
                                onClick = onResume,
                            )
                        }
                    }
                    DictationControlSlot {
                        if (ui.canSendVoice && ui.phase != DictationPhase.Failed) {
                            DictationIconButton(
                                icon = Icons.Rounded.Mic,
                                label = stringResource(R.string.bg_speech_send_voice),
                                tag = "dictation_send_voice",
                                onClick = onSendVoice,
                            )
                        }
                    }
                }
                DictationIconButton(
                    icon = Icons.Rounded.Close,
                    label = stringResource(R.string.bg_speech_cancel_dictation),
                    tag = "dictation_cancel",
                    tint = if (ui.phase == DictationPhase.Failed) palette.danger else palette.textSecondary,
                    onClick = onCancel,
                )
            }
            if (ui.phase == DictationPhase.Failed && !minimal) {
                if (ui.hasVoice && !compact) {
                    Text(
                        stringResource(R.string.bg_speech_voice_kept),
                        color = palette.textSecondary,
                        style = type.bodySmall,
                        modifier = Modifier.padding(horizontal = design.spacing.md, vertical = design.spacing.xxs),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(
                        horizontal = design.spacing.sm,
                        vertical = if (compact) 0.dp else design.spacing.xxs,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(design.spacing.xs),
                ) {
                    if (ui.canInsertPartial) {
                        TextButton(onClick = onInsertPartial, modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp)) {
                            Text(
                                stringResource(R.string.bg_speech_use_text),
                                maxLines = if (compact) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (ui.hasVoice) {
                        TextButton(onClick = onSendVoice, modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp)) {
                            Text(
                                stringResource(R.string.bg_speech_send_voice),
                                maxLines = if (compact) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = palette.divider)
        }
    }
}

/**
 * The field's header gets the remaining composer height. Normal windows are far above these limits; only a short
 * landscape/split window or the space above an open IME reaches them. Compact keeps a one-line preview and hides the
 * redundant "voice kept" caption; minimal drops the preview and, in Failed, folds the recovery actions into the one
 * action row so they stay visible above the field's clipped input row.
 */
private val DictationCompactSurfaceBelow = 300.dp
private val DictationMinimalSurfaceBelow = 220.dp

@Composable
private fun DictationControlSlot(content: @Composable () -> Unit) {
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { content() }
}

/** The composer's right control while dictating: an explicit finish, never an automatic send. */
@Composable
internal fun DictationFinishControl(ui: () -> DictationUiState, onClick: () -> Unit) {
    val state = ui()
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
        SendControlFace(busy = busy, canSend = enabled, editing = true)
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
        modifier = Modifier.size(48.dp).testTag(tag),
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
