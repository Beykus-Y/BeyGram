package com.beykus.beygram.ui.screens.playback

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.lyrics.KineticSpeech
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechException
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsUnavailableReasonV2
import com.beykus.beygram.domain.lyrics.SpeechLyricAlignment
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.lyrics.lyricsAudioUsePolicy
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.speech.downloadFailureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class KineticSpeechUi {
    var document by mutableStateOf<LyricsDocument?>(null)
    var showOriginal by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var running by mutableStateOf(false)
    var downloading by mutableStateOf(false)
    var missingModelSize by mutableStateOf<Long?>(null)
    var generateAfterDownload = false
    var status by mutableStateOf<Int?>(null)
    var job: Job? = null

    suspend fun installModel(download: suspend () -> Unit) {
        downloading = true
        // Until download actually completes, preserve the explicit Download model action for
        // cancellation (including the playback guard) and retain the original Generate/Align intent.
        download()
        missingModelSize = null
        downloading = false
        progress = 0f
    }
}

internal data class KineticSpeechActions(
    val state: KineticSpeechUi,
    @param:StringRes val label: Int,
    val playing: Boolean,
    val start: () -> Unit,
    val hasOriginal: Boolean,
    val generateAnother: (() -> Unit)?,
)

internal fun canOfferKineticSpeechAction(
    speechEnabled: Boolean,
    analysisAllowed: Boolean,
    durationMs: Long,
    hasCompatibleModel: Boolean,
): Boolean = speechEnabled && analysisAllowed && durationMs > 0L && hasCompatibleModel

@Composable
internal fun rememberKineticSpeech(
    track: TrackIdentity,
    lyrics: LyricsLoadState,
    playing: Boolean,
    hasLocalAudio: Boolean = !track.localFilePath.isNullOrBlank(),
): KineticSpeechActions? {
    val context = LocalContext.current
    val service = remember(context) { SpeechService.get(context) }
    val settings by service.settings.settings.collectAsStateWithLifecycle()
    val usePolicy = lyricsAudioUsePolicy(track, hasLocalAudio = hasLocalAudio)
    val language = settings.language
    val model = service.models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }
    if (!canOfferKineticSpeechAction(
            speechEnabled = settings.enabled,
            analysisAllowed = usePolicy.canAnalyzeLocally,
            durationMs = track.durationMs,
            hasCompatibleModel = model != null,
        )
    ) return null
    val original = (lyrics as? LyricsLoadState.Ready)?.takeUnless { it.isUpgrading }?.document
    val missing = (lyrics as? LyricsLoadState.Unavailable)?.reason == LyricsUnavailableReasonV2.NoText
    val action = when {
        missing && settings.generateLyrics -> R.string.bg_speech_lyrics_generate
        original == null || original.isInstrumentalTrack -> return null
        original.hasWordTimings && settings.verifyLyrics -> R.string.bg_speech_lyrics_verify
        !original.hasWordTimings && settings.alignLyrics -> R.string.bg_speech_lyrics_align
        else -> return null
    }
    val worker = remember(context) { KineticSpeech(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val state = remember(track, original, action, settings.language) { KineticSpeechUi() }
    DisposableEffect(state) {
        onDispose { state.job?.cancel() }
    }
    LaunchedEffect(state, playing) {
        if (playing) state.job?.cancel()
    }
    LaunchedEffect(state, model, missing, settings.generateLyrics) {
        if (missing && settings.generateLyrics && model != null && state.missingModelSize == null &&
            model.id !in service.models.installed()
        ) {
            state.missingModelSize = model.downloadMiB
            state.generateAfterDownload = missing
        }
    }

    fun start(generate: Boolean, downloadModel: Boolean = false) {
        if (playing || state.running) return
        state.progress = 0f
        state.status = null
        state.running = true
        state.job = scope.launch {
            try {
                if (downloadModel && model != null) {
                    state.installModel {
                        service.models.download(model, settings.unmeteredOnly) { state.progress = it }
                    }
                }
                when (val result = worker.analyze(track, original.takeUnless { generate }, language) { state.progress = it }) {
                    SpeechLyricAlignment.Confirmed -> state.status = R.string.bg_speech_lyrics_confirmed
                    SpeechLyricAlignment.InsufficientMatch -> {
                        state.status = if (generate || missing) R.string.bg_speech_no_words else R.string.bg_speech_lyrics_mismatch
                    }
                    is SpeechLyricAlignment.Adjusted -> {
                        state.document = result.document
                        state.showOriginal = false
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: SpeechException) {
                if (model != null && (state.downloading || failure.reason == SpeechError.ModelMissing)) {
                    state.missingModelSize = model.downloadMiB
                    state.generateAfterDownload = generate
                }
                state.status = when (failure.reason) {
                    SpeechError.ModelMissing -> null
                    SpeechError.LanguageUnavailable -> R.string.bg_speech_model_missing
                    SpeechError.Unsupported -> R.string.bg_speech_unsupported
                    SpeechError.PolicyDenied -> R.string.bg_speech_lyrics_analysis_denied
                    else -> failure.reason.downloadFailureText ?: R.string.bg_speech_lyrics_error
                }
            } catch (_: Exception) {
                state.status = R.string.bg_speech_lyrics_error
            } finally {
                state.running = false
                state.downloading = false
            }
        }
    }
    return KineticSpeechActions(
        state = state,
        label = if (state.missingModelSize != null) R.string.bg_speech_download else action,
        playing = playing,
        start = {
            val needsDownload = state.missingModelSize != null
            start(if (needsDownload) state.generateAfterDownload else missing, downloadModel = needsDownload)
        },
        hasOriginal = original != null,
        generateAnother = if (original != null && settings.generateLyrics) ({ start(true) }) else null,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KineticSpeechControls(actions: KineticSpeechActions) {
    val palette = beyGramPalette()
    val state = actions.state
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("kinetic_speech_controls")) {
        if (state.running) {
            if (state.downloading) {
                Text(stringResource(R.string.bg_speech_downloading_model), color = palette.textSecondary, fontSize = 12.sp)
            }
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { state.job?.cancel() }) { Text(stringResource(R.string.common_cancel)) }
        } else if (state.document == null) {
            state.missingModelSize?.let { size ->
                Text(stringResource(R.string.bg_speech_first_download, size), color = palette.textSecondary, fontSize = 12.sp)
            }
            FlowRow {
                TextButton(onClick = actions.start, enabled = !actions.playing) { Text(stringResource(actions.label)) }
                val alternate = actions.generateAnother
                if (state.status == R.string.bg_speech_lyrics_mismatch && alternate != null) {
                    TextButton(onClick = alternate, enabled = !actions.playing) {
                        Text(stringResource(R.string.bg_speech_lyrics_generate))
                    }
                }
            }
            if (actions.playing) Text(stringResource(R.string.bg_speech_lyrics_pause), color = palette.textSecondary, fontSize = 12.sp)
        } else {
            val generated = state.document?.attribution?.sourceId == LyricsSourceId.LocalSpeech
            val description = when {
                state.showOriginal -> R.string.bg_speech_lyrics_original
                generated -> R.string.bg_speech_lyrics_approximate
                else -> R.string.bg_speech_lyrics_adjusted
            }
            Text(stringResource(description), color = palette.textSecondary, fontSize = 12.sp)
            if (actions.hasOriginal) {
                TextButton(onClick = { state.showOriginal = !state.showOriginal }) {
                    Text(stringResource(if (state.showOriginal) R.string.bg_speech_lyrics_show_analysis else R.string.bg_speech_lyrics_show_source))
                }
            }
        }
        state.status?.let { Text(stringResource(it), color = palette.textSecondary, fontSize = 12.sp) }
    }
}
