package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechTranscript
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.theme.LocalMessageLineSpacing
import com.beykus.beygram.ui.theme.LocalMessageTextSize

internal data class LocalSpeechUi(
    val state: LocalSpeechState?,
    val allowCopy: Boolean,
    val highlight: Boolean,
    val request: (retry: Boolean) -> Unit,
    val cancel: () -> Unit,
)

internal class LocalSpeechControl(
    val expanded: Boolean,
    val click: () -> Unit,
)

@Composable
internal fun rememberLocalSpeechControl(playbackKey: String, ui: LocalSpeechUi): LocalSpeechControl {
    var expanded by rememberSaveable(playbackKey) { mutableStateOf(ui.state != null) }
    return LocalSpeechControl(expanded) {
        if (ui.state == null) {
            expanded = true
            ui.request(false)
        } else {
            expanded = !expanded
        }
    }
}

@Composable
internal fun LocalSpeechButton(
    ui: LocalSpeechUi,
    control: LocalSpeechControl,
    modifier: Modifier = Modifier,
    onVideo: Boolean = false,
) {
    val palette = beyGramPalette()
    val state = ui.state
    val error = state as? LocalSpeechState.Failed
    val pending = state as? LocalSpeechState.Pending
    val label = when {
        state == null -> R.string.transcription_action
        control.expanded -> R.string.video_note_hide_transcription
        else -> R.string.video_note_show_transcription
    }
    val status = when {
        state is LocalSpeechState.NeedsModel -> stringResource(R.string.bg_speech_first_download, state.sizeMiB)
        pending != null -> stringResource(pending.phase.labelResource)
        error != null -> stringResource(error.reason.messageResource)
        else -> null
    }
    val description = stringResource(label)
    val statusModifier = Modifier.semantics {
        contentDescription = description
        if (status != null) stateDescription = status
    }
    val ink = if (onVideo) Color.White else if (error != null) palette.danger else palette.accentInk
    val background = if (onVideo) Color.Black.copy(alpha = 0.68f) else palette.accent.copy(alpha = 0.18f)
    IconButton(onClick = control.click, modifier = modifier.then(statusModifier)) {
        Box(Modifier.size(30.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
            if (pending != null) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = ink, strokeWidth = 2.dp)
            } else {
                val icon = when {
                    error != null -> Icons.Rounded.ErrorOutline
                    control.expanded && state != null -> Icons.Rounded.ExpandLess
                    else -> Icons.Rounded.Subtitles
                }
                Icon(icon, null, Modifier.size(18.dp), tint = ink)
            }
        }
    }
}

@Composable
internal fun LocalSpeechSection(
    ui: LocalSpeechUi,
    playbackKey: String,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = ui.state ?: return
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.MediaExpand)
    AnimatedVisibility(
        visible = expanded,
        modifier = modifier,
        enter = if (motion.isInstant) EnterTransition.None else expandVertically(motion.animationSpec(), expandFrom = Alignment.Top),
        exit = if (motion.isInstant) ExitTransition.None else shrinkVertically(motion.animationSpec(), shrinkTowards = Alignment.Top),
    ) {
        Column(Modifier.padding(start = LocalBubbleMetrics.current.textInset, end = LocalBubbleMetrics.current.textInset, bottom = 4.dp)) {
            when (state) {
                is LocalSpeechState.NeedsModel -> {
                    Text(stringResource(R.string.bg_speech_first_download, state.sizeMiB), color = palette.textSecondary, fontSize = 13.sp)
                    TextButton(onClick = { ui.request(true) }) { Text(stringResource(R.string.bg_speech_download)) }
                }
                is LocalSpeechState.Pending -> {
                    Text(stringResource(state.phase.labelResource), color = palette.textSecondary, fontSize = 13.sp)
                    val fraction = state.fraction
                    if (fraction == null) LinearProgressIndicator(Modifier.width(205.dp))
                    else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.width(205.dp))
                    TextButton(onClick = ui.cancel) { Text(stringResource(R.string.common_cancel)) }
                }
                is LocalSpeechState.Failed -> {
                    Text(
                        stringResource(state.reason.messageResource),
                        modifier = Modifier.errorAnnouncement(),
                        color = palette.danger,
                        fontSize = 13.sp,
                    )
                    if (state.reason != SpeechError.Unsupported && state.reason != SpeechError.AudioTooLong) {
                        TextButton(onClick = { ui.request(true) }) { Text(stringResource(R.string.common_retry)) }
                    }
                }
                is LocalSpeechState.Ready -> {
                    if (state.transcript.words.isEmpty()) {
                        Text(stringResource(R.string.bg_speech_no_words), color = palette.textSecondary, fontSize = 13.sp)
                        TextButton(onClick = { ui.request(true) }) { Text(stringResource(R.string.common_retry)) }
                    } else if (ui.allowCopy) {
                        SelectionContainer { LocalSpeechText(state.transcript, playbackKey, ui.highlight, expanded) }
                    } else {
                        LocalSpeechText(state.transcript, playbackKey, ui.highlight, expanded)
                    }
                }
            }
        }
    }
}

private val LocalSpeechPhase.labelResource: Int
    get() = when (this) {
        LocalSpeechPhase.DownloadingModel -> R.string.bg_speech_downloading_model
        LocalSpeechPhase.DownloadingInput -> R.string.bg_speech_downloading_input
        LocalSpeechPhase.Recognizing -> R.string.transcription_pending
    }

private val SpeechError.messageResource: Int
    get() = when (this) {
        SpeechError.Unsupported -> R.string.bg_speech_unsupported
        SpeechError.ModelMissing, SpeechError.LanguageUnavailable -> R.string.bg_speech_model_missing
        SpeechError.Integrity, SpeechError.ModelIncompatible -> R.string.bg_speech_corrupt
        SpeechError.Network, SpeechError.MeteredNetwork -> R.string.bg_speech_network
        SpeechError.Storage -> R.string.bg_speech_storage
        SpeechError.Download -> R.string.bg_speech_download_error
        SpeechError.AudioTooLong -> R.string.bg_speech_audio_long
        else -> R.string.bg_speech_recognition_error
    }

@Composable
private fun LocalSpeechText(
    transcript: SpeechTranscript,
    key: String,
    highlight: Boolean,
    expanded: Boolean,
) {
    if (!highlight || !expanded) {
        SpeechTranscriptText(transcript)
        return
    }
    val playback = PlaybackEngine.speechState.collectAsStateWithLifecycle()
    val timeline = remember(transcript) { SpeechWordTimeline(transcript.words) }
    val isPlaying = playback.value.item?.key == key && playback.value.playing &&
        !playback.value.isBuffering && playback.value.started && !playback.value.ended && !playback.value.failed
    val displayPosition = remember(key, timeline) { mutableLongStateOf(playback.value.positionMs) }
    LaunchedEffect(key, timeline, isPlaying) {
        if (!isPlaying) {
            displayPosition.longValue = playback.value.positionMs
            return@LaunchedEffect
        }
        var observed = playback.value
        var anchorPositionMs = observed.positionMs
        var anchorFrameNs = 0L
        var frameCount = 0
        while (true) {
            val frameNs = withFrameNanos { it }
            val latest = playback.value
            if (latest != observed) {
                observed = latest
                anchorPositionMs = latest.positionMs
                anchorFrameNs = frameNs
                displayPosition.longValue = latest.positionMs
                frameCount = 0
            }
            if (latest.item?.key == key && latest.playing && !latest.isBuffering &&
                latest.started && !latest.ended && !latest.failed
            ) {
                if (anchorFrameNs == 0L) {
                    anchorPositionMs = latest.positionMs
                    anchorFrameNs = frameNs
                }
                if (++frameCount >= 2) {
                    val elapsedMs = (frameNs - anchorFrameNs).coerceAtLeast(0L) / 1_000_000L
                    displayPosition.longValue = speechPositionAt(anchorPositionMs, elapsedMs, latest.speed)
                    frameCount = 0
                }
            } else {
                anchorPositionMs = latest.positionMs
                anchorFrameNs = frameNs
                displayPosition.longValue = latest.positionMs
                frameCount = 0
            }
        }
    }
    val spoken = remember(key, timeline, playback, displayPosition) {
        derivedStateOf {
            timeline.spokenWord(key, playback.value.copy(positionMs = displayPosition.longValue))
        }
    }
    val active = remember(key, timeline, playback, displayPosition) {
        derivedStateOf {
            timeline.activeWord(key, playback.value.copy(positionMs = displayPosition.longValue))
        }
    }
    if (isPlaying) {
        SpeechTranscriptText(
            transcript,
            highlightedWord = { active.value },
            dimUnspoken = true,
            spokenWord = { spoken.value },
        )
    } else {
        SpeechTranscriptText(transcript)
    }
}

@Composable
internal fun SpeechTranscriptText(
    transcript: SpeechTranscript,
    highlightedWord: (() -> Int)? = null,
    dimUnspoken: Boolean = false,
    spokenWord: (() -> Int)? = null,
) {
    val palette = beyGramPalette()
    val textSize = LocalMessageTextSize.current
    val lineHeight = (textSize.value * LocalMessageLineSpacing.current).sp
    if (highlightedWord == null) {
        Text(transcript.text, color = palette.messageText, fontSize = textSize, lineHeight = lineHeight)
        return
    }
    val ranges = remember(transcript) {
        var offset = 0
        transcript.words.map { word ->
            if (offset > 0 && !word.join) offset++
            val start = offset
            offset += word.text.length
            WordRange(start until offset, word.hasTiming)
        }
    }
    val activeWord = highlightedWord()
    // Dim only ahead of an explicit spoken boundary with usable timings; -1 alone must not dim the whole text.
    val spoken = if (dimUnspoken && ranges.any { it.timed }) spokenWord?.invoke() else null
    val annotatedText = remember(transcript, ranges, activeWord, spoken, palette) {
        buildAnnotatedString {
            append(transcript.text)
            ranges.forEachIndexed { index, word ->
                val color = when {
                    index == activeWord -> palette.accent
                    spoken != null && word.timed && index > spoken -> palette.messageText.copy(alpha = 0.5f)
                    else -> null
                } ?: return@forEachIndexed
                if (!word.range.isEmpty() && word.range.first >= 0 && word.range.last < transcript.text.length) {
                    addStyle(SpanStyle(color = color), word.range.first, word.range.last + 1)
                }
            }
        }
    }
    Text(
        annotatedText,
        color = palette.messageText,
        fontSize = textSize,
        lineHeight = lineHeight,
    )
}

private class WordRange(val range: IntRange, val timed: Boolean)
