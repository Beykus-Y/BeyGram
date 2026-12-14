package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.beykus.beygram.R
import com.beykus.beygram.ui.accessibility.statusAnnouncement
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest

/**
 * The live dictation dock expands from the 48 dp input action slot into the message field above its text/reply content.
 * Ordinary voice/video recording keeps its existing press/drag path and recorder.
 */
@Composable
internal fun ComposerDictationTransition(
    ui: DictationUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onSendVoice: () -> Unit,
) {
    val motion = rememberMotionSpec(MotionToken.MediaExpand)
    val lastActiveUi = remember { mutableStateOf(ui) }
    val currentUi = rememberUpdatedState(ui)
    val currentOnPause = rememberUpdatedState(onPause)
    val currentOnResume = rememberUpdatedState(onResume)
    val currentOnCancel = rememberUpdatedState(onCancel)
    val currentOnSendVoice = rememberUpdatedState(onSendVoice)
    val pauseIfActive = { if (currentUi.value.isActive) currentOnPause.value() }
    val resumeIfActive = { if (currentUi.value.isActive) currentOnResume.value() }
    val cancelIfActive = { if (currentUi.value.isActive) currentOnCancel.value() }
    val sendVoiceIfActive = { if (currentUi.value.isActive) currentOnSendVoice.value() }
    val stableSnapshot = ui.copy(level = 0f)
    val stablePrevious = lastActiveUi.value.copy(level = 0f)
    SideEffect {
        // Ignore PCM-only level changes: retaining the last semantic state is enough to draw the exit animation.
        if (ui.isActive && stableSnapshot != stablePrevious) lastActiveUi.value = ui
    }

    if (motion.isInstant) {
        if (ui.isActive) DictationLiveSurface(
            ui = ui,
            interactive = true,
            onPause = pauseIfActive,
            onResume = resumeIfActive,
            onCancel = cancelIfActive,
            onSendVoice = sendVoiceIfActive,
        )
    } else {
        AnimatedContent(
            targetState = ui.isActive,
            transitionSpec = {
                (fadeIn(motion.animationSpec()) + expandVertically(
                    animationSpec = motion.animationSpec(),
                    expandFrom = Alignment.Top,
                )) togetherWith (fadeOut(motion.animationSpec()) + shrinkVertically(
                    animationSpec = motion.animationSpec(),
                    shrinkTowards = Alignment.Top,
                ))
            },
            label = "composer_dictation_transition",
        ) { active ->
            if (active) {
                // AnimatedContent retains this outgoing branch after the session itself becomes Idle.
                // Render its last active state until the collapse completes instead of returning a blank slot.
                DictationLiveSurface(
                    ui = currentUi.value.takeIf { it.isActive } ?: lastActiveUi.value,
                    interactive = currentUi.value.isActive,
                    onPause = pauseIfActive,
                    onResume = resumeIfActive,
                    onCancel = cancelIfActive,
                    onSendVoice = sendVoiceIfActive,
                )
            } else {
                Spacer(Modifier.fillMaxWidth().height(0.dp))
            }
        }
    }
}

/** A ready model uses the microphone gesture only; keep status and setup for every other state. */
@Composable
internal fun DictationSetupEntry(status: Int?, onClick: (() -> Unit)?) {
    if (status != R.string.bg_speech_model_ready && onClick != null) {
        DictationComposerEntry(status = status, onClick = onClick)
    }
}
/** Compact 48 dp dictation action in the existing recorder/input action geometry (no idle header row). */
@Composable
internal fun DictationEntryAction(enabled: Boolean, onClick: () -> Unit) {
    val palette = beyGramPalette()
    val title = stringResource(R.string.bg_speech_entry_title)
    val hint = stringResource(R.string.bg_speech_entry_hint)
    Box(
        Modifier.size(48.dp)
            .clip(CircleShape)
            .testTag("dictation_entry_action")
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "$title. $hint"
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.RecordVoiceOver, contentDescription = null,
            tint = if (enabled) palette.accent else palette.disabled,
            modifier = Modifier.size(ComposerIconSize),
        )
    }
}

/**
 * The live dictation surface inside the existing composer field container. It is one composition for every style:
 * typography, colours and shapes come from the active design tokens, and only the semantic recording colours differ.
 */
@Composable
internal fun DictationLiveSurface(
    ui: DictationUiState,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onSendVoice: () -> Unit,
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
        val spaciousControls = maxWidth >= 240.dp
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
                    // The trailing text action is the single Insert text choice; keep voice recovery available here.
                    if (ui.hasVoice) {
                        TextButton(onClick = onSendVoice, enabled = interactive, modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp)) {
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
                                enabled = interactive,
                                onClick = onPause,
                            )
                            ui.canResume -> DictationIconButton(
                                icon = Icons.Rounded.PlayArrow,
                                label = stringResource(R.string.bg_speech_resume),
                                tag = "dictation_resume",
                                enabled = interactive,
                                onClick = onResume,
                            )
                        }
                    }
                    if (ui.canSendVoice && ui.phase != DictationPhase.Failed && spaciousControls) {
                        TextButton(
                            onClick = onSendVoice,
                            enabled = interactive,
                            modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp).testTag("dictation_send_voice"),
                        ) {
                            Text(
                                stringResource(R.string.bg_speech_send_voice),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = type.labelMedium,
                            )
                        }
                    } else {
                        DictationControlSlot {
                            if (ui.canSendVoice && ui.phase != DictationPhase.Failed) {
                                DictationSendVoiceButton(
                                    label = stringResource(R.string.bg_speech_send_voice),
                                    enabled = interactive,
                                    onClick = onSendVoice,
                                )
                            }
                        }
                    }
                }
                DictationIconButton(
                    icon = Icons.Rounded.Close,
                    label = stringResource(R.string.bg_speech_cancel_dictation),
                    tag = "dictation_cancel",
                    tint = if (ui.phase == DictationPhase.Failed) palette.danger else palette.textSecondary,
                    enabled = interactive,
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
                    if (ui.hasVoice) {
                        TextButton(onClick = onSendVoice, enabled = interactive, modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp)) {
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

/** Visible even when the ordinary composer has text and its right button is Send. */
@Composable
internal fun DictationComposerEntry(status: Int?, onClick: () -> Unit) {
    val palette = beyGramPalette()
    MaterialTextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp).testTag("dictation_composer_entry"),
    ) {
        Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(stringResource(R.string.bg_speech_entry_title), color = palette.textPrimary)
            if (status != null) {
                Text(stringResource(status), color = palette.textSecondary, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    modifier = Modifier.testTag("dictation_model_readiness"))
            }
        }
    }
}

/** Text stays editable here until an explicit, destination-checked action accepts it. */
/** The current recording's own temporary composer field. It never writes the real draft on input. */
@Composable
internal fun DictationInlineReview(
    ui: DictationUiState,
    focusEditor: Boolean,
    allowCopy: Boolean,
    onEdit: (String) -> Unit,
    onAccept: () -> Unit,
    onSendVoice: (() -> Unit)? = null,
    onCancel: () -> Unit,
) {
    val palette = beyGramPalette()
    val type = androidx.compose.material3.MaterialTheme.typography
    val design = LocalDesignSystem.current
    val transcriptLabel = stringResource(R.string.bg_speech_review_transcript)
    val insertLabel = stringResource(R.string.bg_speech_insert_into_draft)
    val draftLabel = stringResource(R.string.bg_speech_to_draft)
    val draftButtonPadding = 12.dp
    val draftIconSize = 18.dp
    val draftIconGap = 4.dp
    val textMeasurer = rememberTextMeasurer()
    val voiceLabel = stringResource(R.string.bg_speech_send_voice)
    val canInsert = !ui.sendingVoice && ui.reviewedText.isNotBlank()
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("dictation_review")) {
        val fontScale = LocalDensity.current.fontScale
        // Reserve room for Cancel and, in standalone previews, the inline voice action.
        val labelWidth = with(LocalDensity.current) {
            textMeasurer.measure(
                AnnotatedString(draftLabel), style = type.labelLarge, maxLines = 1, softWrap = false,
            ).size.width.toDp()
        }
        val draftButtonWidth = maxOf(48.dp, labelWidth + draftIconSize + draftIconGap + draftButtonPadding * 2)
        val inlineVoiceWidth = when {
            onSendVoice == null -> 0.dp
            ui.sendingVoice -> 18.dp
            ui.hasVoice -> 48.dp
            else -> 0.dp
        }
        // At elevated accessibility scales, reserve the short row for predictable 48 dp actions.
        val showDraftLabel = fontScale <= 1.15f && maxWidth >= draftButtonWidth + 48.dp + inlineVoiceWidth
        val showDuration = ui.hasVoice && ui.elapsedMs > 0 && maxWidth - inlineVoiceWidth -
            (if (showDraftLabel) draftButtonWidth else 48.dp) - 48.dp >= 84.dp * fontScale
        // A multiline refusal/status can use the space that normally fits the two rows.
        // Keep the editor and retry reachable even just above the normal size threshold.
        val scrollWhenConstrained = maxHeight.value.isFinite() &&
            (ui.failure != null || maxHeight < 72.dp + 55.dp * fontScale)
        val scroll = rememberScrollState()
        // One surface: the transcript is first and remains at the same origin as the live words.
        // Keep actions outside the editable semantics / selection handling of BasicTextField.
        val shape = RoundedCornerShape(design.shapes.composer)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(composerFieldContainer(design)).then(
                if (scrollWhenConstrained) Modifier.verticalScroll(scroll) else Modifier
            ),
        ) {
            ui.failure?.let {
                Text(stringResource(it), color = palette.danger, style = type.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = design.spacing.sm).statusAnnouncement())
            }
            // No trailing actions take space from the transcript. A private cursor avoids
            // altering the saved draft selection on IME edits.
            val cursor = remember { ComposerCursor() }
            FormattingTextField(
                value = ui.reviewedText, entities = emptyList(), onChange = onEdit, onEntitiesChange = {},
                placeholder = transcriptLabel, locked = ui.sendingVoice, isError = ui.failure != null,
                modifier = Modifier.fillMaxWidth(), embedded = true,
                cursor = cursor, maxLines = 2, formattingAvailable = false, focusOnMount = focusEditor,
                clipboardExportAllowed = allowCopy,
                textFieldModifier = Modifier.testTag("dictation_review_text").semantics {
                    contentDescription = transcriptLabel
                },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                DictationIconButton(
                    Icons.Rounded.Close, stringResource(R.string.bg_speech_cancel_dictation),
                    "dictation_review_cancel", onClick = onCancel,
                )
                if (showDuration) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null,
                        tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(duration((ui.elapsedMs / 1000).toInt()), style = type.labelMedium,
                        color = palette.textSecondary, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                if (showDraftLabel) {
                    MaterialTextButton(
                        onClick = onAccept, enabled = canInsert,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("dictation_review_accept_text"),
                        contentPadding = PaddingValues(horizontal = draftButtonPadding),
                    ) {
                        Icon(Icons.Rounded.Done, contentDescription = null, modifier = Modifier.size(draftIconSize))
                        Spacer(Modifier.width(draftIconGap))
                        Text(draftLabel, style = type.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    DictationIconButton(
                        Icons.Rounded.Done, insertLabel, "dictation_review_accept_text",
                        enabled = canInsert, tint = palette.accent, onClick = onAccept,
                    )
                }
                if (onSendVoice != null && ui.sendingVoice) {
                    CircularProgressIndicator(Modifier.size(18.dp).testTag("dictation_finalizing"), strokeWidth = 2.dp)
                } else if (onSendVoice != null && ui.hasVoice) {
                    DictationSendVoiceButton(
                        label = voiceLabel, enabled = ui.canSendVoice, onClick = onSendVoice,
                        tag = "dictation_review_send_voice",
                    )
                }
            }
        }
    }
}

/** Minimum dock width for the labelled "to draft" action, scaled with the user's font size. */
private val DictationVoiceTextActionMin = 240.dp

/** Compact active recorder content used by the production composer while shared-PCM dictation is opted in. */
@Composable
internal fun DictationVoiceRecordingDock(
    ui: DictationUiState,
    locked: Boolean,
    modifier: Modifier = Modifier,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onUseText: () -> Unit,
    canceling: Boolean = false,
    onSendVoice: (() -> Unit)? = null,
    inlineTranscript: Boolean = false,
    sendVoiceInComposer: Boolean = false,
    showDictationSwipeHint: Boolean = false,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val type = androidx.compose.material3.MaterialTheme.typography
    BoxWithConstraints(modifier.fillMaxWidth().testTag("dictation_voice_recording_dock")) {
        val held = !locked && (ui.phase == DictationPhase.Preparing || ui.phase == DictationPhase.Listening)
        // Scale the text budget, not the fixed 48 dp controls. One line is preferable to losing the transcript
        // in a short locked dock; if even that will not fit, keep the transport and explicit actions reachable.
        val fontScale = LocalDensity.current.fontScale
        val previewScale = fontScale.coerceAtLeast(1f)
        val boundedHeight = maxHeight.value.isFinite()
        val failed = ui.phase == DictationPhase.Failed
        val reserveLivePreview = locked && (
            ui.phase == DictationPhase.Listening || ui.phase == DictationPhase.Paused ||
                ui.phase == DictationPhase.Finalizing
            )
        val previewLines = when {
            !locked || (!reserveLivePreview && !ui.hasLiveText) ||
                maxHeight < maxOf(150.dp, 68.dp + 36.dp * previewScale) -> 0
            maxHeight < 150.dp + 56.dp * (previewScale - 1f) -> 1
            else -> 2
        }
        // A labelled text action needs more room as the user's font grows. Below that room, keep the same 48 dp action
        // as an icon with an explicit accessibility label instead of clipping/overlapping the pause and cancel controls.
        val compactTextAction = maxWidth < DictationVoiceTextActionMin * fontScale
        val dockVoiceSend = onSendVoice.takeUnless { sendVoiceInComposer }
        val canEditTranscript = sendVoiceInComposer || dockVoiceSend != null
        val inlineVoice = inlineTranscript && maxWidth >= 224.dp &&
            dockVoiceSend != null && (ui.canSendVoice || ui.sendingVoice)
        val showUseTextIcon = compactTextAction || (inlineVoice && maxWidth < 282.dp * fontScale)
        val canUseText = ui.canFinish || ui.canInsertPartial
        val useTextLabel = stringResource(
            if (canEditTranscript) R.string.bg_speech_edit_transcript else R.string.bg_speech_finish_and_use_text
        )
        val annotated = remember(ui.stableText, ui.draftText, palette.textPrimary, palette.textSecondary) {
            buildAnnotatedString {
                withStyle(SpanStyle(color = palette.textPrimary)) { append(ui.stableText) }
                if (ui.stableText.isNotEmpty() && ui.draftText.isNotEmpty()) append(' ')
                withStyle(SpanStyle(color = palette.textSecondary, fontStyle = FontStyle.Italic)) { append(ui.draftText) }
            }
        }
        val status: @Composable () -> Unit = {
            Row(
                Modifier.fillMaxWidth()
                    .then(if (held) Modifier.heightIn(min = ComposerButtonSize) else Modifier)
                    .padding(
                        horizontal = if (failed) design.spacing.xs else design.spacing.md,
                        vertical = if (failed) 0.dp else design.spacing.xs,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(design.spacing.sm),
            ) {
                if (!failed) {
                    DictationLevelMeter(ui.level, ui.phase == DictationPhase.Listening)
                    Text(duration((ui.elapsedMs / 1000).toInt()), color = palette.textPrimary, style = type.labelMedium, maxLines = 1)
                }
                Text(
                    stringResource(if (held && canceling) R.string.recorder_release_to_cancel else dictationStatus(ui)),
                    color = when {
                        failed -> palette.danger
                        held && canceling -> palette.warningText
                        else -> palette.textSecondary
                    },
                    // Use the existing compact type token for wrapped recovery copy, not a
                    // fixed-dp font size. Accessibility font scaling still applies.
                    style = if (failed && compactTextAction) {
                        type.labelSmall.copy(letterSpacing = type.labelMedium.letterSpacing)
                    } else type.labelMedium,
                    maxLines = if (failed) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("dictation_voice_status").statusAnnouncement(),
                )
                if (ui.phase == DictationPhase.Finalizing) {
                    CircularProgressIndicator(Modifier.size(18.dp).testTag("dictation_finalizing"), color = palette.accent, strokeWidth = 2.dp)
                }
            }
        }
        // A held microphone already owns the pointer. Keep one recording row, and show separate
        // text/voice choices only after release or in the hands-free recorder.
        if (held) {
            Column(Modifier.fillMaxWidth()) {
                status()
                if (showDictationSwipeHint && !canceling) {
                    Text(
                        text = stringResource(R.string.bg_speech_swipe_to_dictate_hint),
                        color = palette.textSecondary, style = type.labelMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.End).padding(end = design.spacing.md, bottom = design.spacing.xs)
                            .testTag("dictation_swipe_hint"),
                    )
                }
            }
            return@BoxWithConstraints
        }
        val unified = sendVoiceInComposer && inlineTranscript
        val compactTransport = unified && fontScale <= 1.15f && maxWidth >= 276.dp &&
            (ui.phase == DictationPhase.Listening || ui.phase == DictationPhase.Paused)
        val editWidth = (maxWidth - 166.dp).coerceAtLeast(48.dp)
        val liveStyle = if (unified) type.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp) else type.bodyMedium
        val preview: @Composable (Modifier) -> Unit = { previewSpace ->
            if (inlineTranscript && previewLines > 0) {
                val fieldShape = RoundedCornerShape(design.shapes.composer)
                Box(
                    previewSpace.fillMaxWidth().heightIn(min = ComposerButtonSize).clip(fieldShape)
                        .testTag("dictation_locked_preview")
                        .clickable(enabled = canUseText, onClickLabel = useTextLabel, role = Role.Button, onClick = onUseText),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (!unified) ComposerMaterial(composerFieldContainer(design), fieldShape, false)
                    if (ui.hasLiveText) {
                        val previewScroll = rememberScrollState()
                        val lineHeight = liveStyle.lineHeight.takeIf { it.isSpecified } ?: 20.sp
                        val previewHeight = with(LocalDensity.current) { lineHeight.toDp() } * previewLines
                        // Show the newest words without growing the composer or retaining a live reader selection.
                        LaunchedEffect(previewScroll) {
                            snapshotFlow { previewScroll.maxValue }.collectLatest { maximum ->
                                if (maximum != Int.MAX_VALUE) previewScroll.scrollTo(maximum)
                            }
                        }
                        Text(annotated, style = liveStyle, color = palette.textPrimary,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (unified) 12.dp else design.spacing.xs)
                                .heightIn(max = previewHeight).verticalScroll(previewScroll))
                    } else {
                        Text(stringResource(R.string.bg_speech_listening_hint), style = type.bodyMedium,
                            color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            } else if (previewLines > 0) {
                val previewScroll = rememberScrollState()
                val lineHeight = type.bodyMedium.lineHeight.takeIf { it.isSpecified } ?: 20.sp
                val previewHeight = with(LocalDensity.current) { lineHeight.toDp() } * previewLines
                // A height cap alone still lets each new line resize the bottom composer.
                val slot = previewSpace.fillMaxWidth().then(
                    if (reserveLivePreview) Modifier.height(previewHeight) else Modifier.heightIn(max = previewHeight)
                )
                if (!ui.hasLiveText) {
                    Spacer(slot)
                } else {
                    LaunchedEffect(previewScroll) {
                        snapshotFlow { previewScroll.maxValue }.collectLatest { maximum ->
                            if (maximum != Int.MAX_VALUE) previewScroll.scrollTo(maximum)
                        }
                    }
                    Text(
                        annotated,
                        color = palette.textPrimary,
                        style = type.bodyMedium,
                        modifier = slot.testTag("dictation_locked_preview")
                            .then(if (!canEditTranscript) Modifier else Modifier.clickable(
                                enabled = canUseText, onClickLabel = useTextLabel, role = Role.Button, onClick = onUseText
                            ))
                            .verticalScroll(previewScroll).padding(horizontal = design.spacing.md),
                    )
                }
            }
        }
        // A very short IME pane can scroll to both labelled actions instead of clipping.
        val scrollActions = canEditTranscript && boundedHeight && maxHeight < 170.dp
        val surface = if (unified) Modifier.clip(RoundedCornerShape(design.shapes.composer))
            .background(composerFieldContainer(design)) else Modifier
        Column(Modifier.fillMaxWidth().then(surface).then(if (scrollActions) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
            if (boundedHeight && !scrollActions) {
                // Outer Column measures the non-weighted 48 dp actions first. Even a live status
                // can be taller than the remaining strip above the IME at large font scales.
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                    if (!compactTransport) status()
                    preview(Modifier.weight(1f, fill = false))
                }
            } else {
                if (!compactTransport) status()
                preview(Modifier)
            }
            Row(
                Modifier.fillMaxWidth().then(if (unified) Modifier else
                    Modifier.padding(horizontal = design.spacing.xs, vertical = design.spacing.xxs)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(design.spacing.xxs),
            ) {
                val cancelAction: @Composable () -> Unit = {
                    DictationIconButton(
                        icon = Icons.Rounded.Close,
                        label = stringResource(R.string.bg_speech_cancel_dictation),
                        tag = "dictation_cancel",
                        tint = if (ui.phase == DictationPhase.Failed) palette.danger else palette.textSecondary,
                        enabled = true,
                        onClick = onCancel,
                    )
                }
                if (unified) cancelAction()
                if (ui.canPause) DictationIconButton(
                    icon = Icons.Rounded.Pause,
                    label = stringResource(R.string.bg_speech_pause),
                    tag = "dictation_pause",
                    enabled = true,
                    onClick = onPause,
                )
                else if (ui.canResume) DictationIconButton(
                    icon = Icons.Rounded.PlayArrow,
                    label = stringResource(R.string.bg_speech_resume),
                    tag = "dictation_resume",
                    enabled = true,
                    onClick = onResume,
                ) else if (ui.phase == DictationPhase.Finalizing) {
                    // Pause is no longer available, but Cancel must not move under the same pointer.
                    DictationControlSlot {}
                }
                if (!unified) cancelAction()
                if (compactTransport) {
                    val statusLabel = stringResource(dictationStatus(ui))
                    Row(
                        Modifier.weight(1f).testTag("dictation_voice_status")
                            .statusAnnouncement().semantics(mergeDescendants = true) { contentDescription = statusLabel },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DictationLevelMeter(ui.level, ui.phase == DictationPhase.Listening)
                        Text(duration((ui.elapsedMs / 1000).toInt()), style = type.labelMedium,
                            color = palette.textSecondary, maxLines = 1)
                    }
                }
                if (inlineVoice) DictationSendVoiceButton(
                    label = stringResource(R.string.bg_speech_send_voice), enabled = ui.canSendVoice,
                    onClick = { dockVoiceSend?.invoke() }, tag = "dictation_live_send_voice",
                )
                if (!compactTransport) Spacer(Modifier.weight(1f))
                if (showUseTextIcon) {
                    Box(
                        Modifier.size(48.dp)
                            .testTag("dictation_use_text")
                            .clickable(enabled = canUseText, role = Role.Button, onClick = onUseText)
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = useTextLabel
                                if (!canUseText) disabled()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Description,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    MaterialTextButton(
                        onClick = onUseText,
                        enabled = canUseText,
                        modifier = Modifier.heightIn(min = 48.dp).then(
                            if (compactTransport) Modifier.widthIn(max = editWidth) else Modifier
                        ).testTag("dictation_use_text"),
                        contentPadding = PaddingValues(horizontal = if (compactTransport) 6.dp else 12.dp),
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            contentColor = if (unified) palette.accent else palette.textSecondary,
                        ),
                    ) {
                        Text(if (canEditTranscript) useTextLabel else stringResource(R.string.bg_speech_to_draft),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (dockVoiceSend != null && !inlineVoice && (ui.canSendVoice || ui.sendingVoice)) {
                MaterialTextButton(
                    onClick = dockVoiceSend,
                    enabled = ui.canSendVoice,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dictation_live_send_voice"),
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.bg_speech_send_voice))
                }
            }
        }
    }
}

/** A single 48 dp audio send target. Neither glyph is a second action. */
@Composable
internal fun DictationVoiceSendControlFace(canSend: Boolean, busy: Boolean = false) {
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    val tint by animateColorAsState(
        targetValue = if (canSend || busy) palette.accentInk else palette.disabled,
        animationSpec = motion.animationSpec(), label = "dictation_voice_tint",
    )
    Box(Modifier.size(ComposerButtonSize), contentAlignment = Alignment.Center) {
        ComposerMaterial(if (canSend || busy) palette.accentSoft else palette.surface2,
            CircleShape, embedded = true, compactControl = true)
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = tint, strokeWidth = 2.dp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = tint,
                    modifier = Modifier.size(18.dp).testTag("dictation_audio_send_indicator"))
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = tint,
                    modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DictationControlSlot(content: @Composable () -> Unit) {
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { content() }
}

/** Compact explicit audio-send action; the waveform and send glyph cannot be mistaken for recording. */
@Composable
private fun DictationSendVoiceButton(
    label: String,
    enabled: Boolean,
    tag: String = "dictation_send_voice",
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).testTag(tag)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (!enabled) disabled()
            },
    ) {
        Box(Modifier.size(ComposerIconSize)) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.align(Alignment.Center).size(20.dp),
            )
            Icon(
                Icons.AutoMirrored.Rounded.Send,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.align(Alignment.BottomEnd).size(12.dp)
                    .background(palette.surface, CircleShape)
                    .testTag("dictation_voice_send_badge"),
            )
        }
    }
}

/** The composer's right control while dictating: an explicit finish, never an automatic send. */
@Composable
internal fun DictationFinishControl(ui: () -> DictationUiState, onClick: () -> Unit) {
    val state = ui()
    val label = stringResource(R.string.bg_speech_use_text)
    val accessibleLabel = stringResource(R.string.bg_speech_finish_and_use_text)
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val busy = state.phase == DictationPhase.Preparing || state.phase == DictationPhase.Finalizing
    val enabled = !busy && (state.canFinish || state.canInsertPartial)
    Box(
        Modifier.widthIn(min = 88.dp, max = 116.dp).height(ComposerButtonSize)
            .clip(styledShape(design.shapes.button))
            .background(palette.accentSoft)
            .testTag("dictation_finish_control")
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = accessibleLabel
                if (!enabled) disabled()
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(label, color = palette.accentInk, style = androidx.compose.material3.MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    enabled: Boolean = true,
) {
    val palette = beyGramPalette()
    IconButton(
        onClick = onClick,
        enabled = enabled,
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
    DictationPhase.Reviewing -> R.string.bg_speech_review_transcript
    DictationPhase.Failed -> ui.failure ?: R.string.bg_speech_recognition_error
    DictationPhase.Idle -> R.string.bg_speech_dictation
}
