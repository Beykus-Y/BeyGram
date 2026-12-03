package com.beykus.beygram.ui.screens.chat

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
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

internal data class LocalSpeechUi(
    val state: LocalSpeechState?,
    val allowCopy: Boolean,
    val highlight: Boolean,
    val request: (retry: Boolean) -> Unit,
    val cancel: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSpeechSection(ui: LocalSpeechUi, playbackKey: String) {
    val context = LocalContext.current
    val palette = beyGramPalette()
    var open by rememberSaveable(playbackKey) { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        when (val state = ui.state) {
            null -> TextButton(onClick = { open = true; ui.request(false) }) {
                Text(stringResource(R.string.bg_speech_transcribe))
            }
            is LocalSpeechState.NeedsModel -> {
                Text(stringResource(R.string.bg_speech_first_download, state.sizeMiB), color = palette.textSecondary, fontSize = 13.sp)
                TextButton(onClick = { ui.request(true) }) { Text(stringResource(R.string.bg_speech_download)) }
            }
            is LocalSpeechState.Pending -> {
                val label = if (state.downloadingModel) R.string.bg_speech_downloading_model else R.string.transcription_pending
                Text(stringResource(label), color = palette.textSecondary, fontSize = 13.sp)
                val fraction = state.fraction
                if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = ui.cancel) { Text(stringResource(R.string.common_cancel)) }
            }
            is LocalSpeechState.Failed -> {
                Text(
                    stringResource(when (state.reason) {
                        SpeechError.Unsupported -> R.string.bg_speech_unsupported
                        SpeechError.ModelMissing, SpeechError.LanguageUnavailable -> R.string.bg_speech_model_missing
                        SpeechError.Integrity, SpeechError.ModelIncompatible -> R.string.bg_speech_corrupt
                        SpeechError.Network, SpeechError.MeteredNetwork -> R.string.bg_speech_network
                        SpeechError.Storage -> R.string.bg_speech_storage
                        SpeechError.Download -> R.string.bg_speech_download_error
                        SpeechError.AudioTooLong -> R.string.bg_speech_audio_long
                        else -> R.string.bg_speech_recognition_error
                    }),
                    modifier = Modifier.errorAnnouncement(),
                    color = palette.danger,
                    fontSize = 13.sp,
                )
                if (state.reason != SpeechError.Unsupported && state.reason != SpeechError.AudioTooLong) {
                    TextButton(onClick = { ui.request(true) }) { Text(stringResource(R.string.common_retry)) }
                }
            }
            is LocalSpeechState.Ready -> {
                val transcript = state.transcript
                if (open) {
                    if (transcript.words.isEmpty()) {
                        Text(stringResource(R.string.bg_speech_no_words), color = palette.textSecondary, fontSize = 13.sp)
                    } else {
                        LocalSpeechText(transcript, playbackKey, ui.highlight)
                    }
                }
                FlowRow {
                    TextButton(onClick = { open = !open }) {
                        Text(stringResource(if (open) R.string.bg_speech_hide else R.string.bg_speech_show))
                    }
                    if (open && ui.allowCopy && transcript.words.isNotEmpty()) {
                        TextButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                ClipData.newPlainText(context.getString(R.string.bg_speech_title), transcript.text)
                            )
                        }) { Text(stringResource(R.string.message_selection_copy)) }
                    }
                    if (open && transcript.words.isEmpty()) {
                        TextButton(onClick = { ui.request(true) }) { Text(stringResource(R.string.common_retry)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalSpeechText(transcript: SpeechTranscript, key: String, highlight: Boolean) {
    val palette = beyGramPalette()
    if (!highlight) {
        Text(transcript.text, color = palette.messageText, fontSize = 14.sp, lineHeight = 19.sp)
        return
    }
    val playback = PlaybackEngine.speechState.collectAsStateWithLifecycle()
    val timedWords = remember(transcript) {
        transcript.words.withIndex().filter { it.value.startMs < it.value.endMs }.sortedBy { it.value.startMs }
    }
    val active by remember(key, timedWords, playback) {
        derivedStateOf {
            val state = playback.value
            if (state.item?.key != key) {
                -1
            } else {
                val position = timedWords.binarySearchBy(state.positionMs) { it.value.startMs }
                timedWords.getOrNull(if (position >= 0) position else -position - 2)?.index ?: -1
            }
        }
    }
    val text = remember(transcript, active, palette.accent) {
        buildAnnotatedString {
            transcript.words.forEachIndexed { index, word ->
                if (index != 0 && !word.join) append(' ')
                if (index == active) {
                    withStyle(SpanStyle(color = palette.accent, fontWeight = FontWeight.Bold)) { append(word.text) }
                } else append(word.text)
            }
        }
    }
    Text(text, color = palette.messageText, fontSize = 14.sp, lineHeight = 19.sp)
}
