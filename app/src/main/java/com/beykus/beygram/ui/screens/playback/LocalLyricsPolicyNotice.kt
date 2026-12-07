package com.beykus.beygram.ui.screens.playback

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.lyrics.LyricsAnalysisBlockReason
import com.beykus.beygram.domain.lyrics.LyricsAudioUsePolicy
import com.beykus.beygram.domain.lyrics.LyricsExportBlockReason
import com.beykus.beygram.data.speech.SpeechService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.design.styledShape

@Composable
internal fun LocalLyricsPolicyNotice(
    policy: LyricsAudioUsePolicy,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    val analysisReason = policy.analysisBlock ?: return
    Surface(
        modifier = modifier.testTag("lyrics_local_policy_notice"),
        shape = styledShape(14.dp),
        color = palette.warningSurface,
        contentColor = palette.warningText,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                text = stringResource(R.string.bg_speech_lyrics_local_unavailable_title),
                color = palette.warningText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(analysisReason.messageRes()),
                color = palette.warningText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            policy.exportBlock?.let { reason ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(reason.messageRes()),
                    color = palette.warningText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
internal fun LyricsNoTextWithPolicy(
    policy: LyricsAudioUsePolicy,
    actions: KineticSpeechActions? = null,
    audioDownload: LyricsAudioDownloadStatus = LyricsAudioDownloadStatus(),
    onOpenSpeechSettings: (() -> Unit)? = null,
    onOpenSpeechExperiments: (() -> Unit)? = null,
    generationOptInRequired: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    Column(
        modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.lyrics_none_for_track),
            color = palette.textSecondary,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (audioDownload.downloading) {
            Spacer(Modifier.height(12.dp))
            LocalLyricsDownloadStatus(audioDownload)
        }
        if (!(policy.canAnalyzeLocally && actions != null)) {
            when {
                policy.analysisBlock == LyricsAnalysisBlockReason.LocalAudioUnavailable && audioDownload.downloading -> Unit
                else -> {
                    Spacer(Modifier.height(12.dp))
                    if (policy.analysisBlock != null) LocalLyricsPolicyNotice(policy = policy, modifier = Modifier.fillMaxWidth())
                    else LocalLyricsSpeechSetup(onOpenSpeechSettings, onOpenSpeechExperiments, generationOptInRequired)
                }
            }
        }
    }
}

@Composable
private fun LocalLyricsDownloadStatus(status: LyricsAudioDownloadStatus) {
    val progress = status.progressFraction
    val palette = beyGramPalette()
    Surface(shape = styledShape(14.dp), color = palette.surface2, contentColor = palette.textPrimary) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(stringResource(R.string.bg_speech_audio_download_in_progress), color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            progress?.let {
                Text(stringResource(R.string.bg_speech_download_percent, (it * 100).toInt()), color = palette.textSecondary, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.bg_speech_audio_current_download_detail), color = palette.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun LocalLyricsSpeechSetup(
    onOpenSettings: (() -> Unit)?,
    onOpenExperiments: (() -> Unit)?,
    generationOptInRequired: Boolean,
) {
    val context = LocalContext.current
    val service = androidx.compose.runtime.remember(context) { SpeechService.get(context) }
    val settings by service.settings.settings.collectAsStateWithLifecycle()
    val modelAvailable = service.models.models.any {
        it.id == settings.language.modelId && settings.language.code in it.languages
    }
    when {
        !settings.enabled -> LocalLyricsSetupPrompt(
            title = R.string.bg_speech_disabled_for_lyrics,
            detail = R.string.bg_speech_enable_for_lyrics,
            onOpenSettings = onOpenSettings,
        )
        generationOptInRequired && !settings.generateLyrics -> LocalLyricsSetupPrompt(
            title = R.string.bg_speech_generation_disabled,
            detail = R.string.bg_speech_enable_generation,
            onOpenSettings = onOpenExperiments,
        )
        !modelAvailable -> LocalLyricsSetupPrompt(
            title = R.string.bg_speech_model_unavailable_title,
            detail = R.string.bg_speech_model_unavailable_detail,
            onOpenSettings = onOpenSettings,
        )
        else -> LocalLyricsSetupPrompt(
            title = R.string.bg_speech_transcription_unavailable,
            detail = R.string.bg_speech_transcription_try_again,
            onOpenSettings = onOpenSettings,
        )
    }
}

@Composable
internal fun LocalLyricsSetupPrompt(title: Int, detail: Int, onOpenSettings: (() -> Unit)?) {
    val palette = beyGramPalette()
    Surface(shape = styledShape(14.dp), color = palette.surface2, contentColor = palette.textPrimary) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(stringResource(title), color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(detail), color = palette.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            if (onOpenSettings != null) {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.bg_speech_open_settings)) }
            }
        }
    }
}

@Composable
internal fun LyricsAnalysisBlockReason.messageRes(): Int = when (this) {
    LyricsAnalysisBlockReason.PrivateMedia -> R.string.bg_speech_lyrics_private_media
    LyricsAnalysisBlockReason.ProtectedContent -> R.string.bg_speech_lyrics_protected_content
    LyricsAnalysisBlockReason.UnknownPrivacy -> R.string.bg_speech_lyrics_privacy_unknown
    LyricsAnalysisBlockReason.RestrictedCatalog -> R.string.bg_speech_lyrics_restricted_catalog
    LyricsAnalysisBlockReason.ProviderPolicyUnconfirmed -> R.string.bg_speech_lyrics_source_unconfirmed
    LyricsAnalysisBlockReason.LocalAudioUnavailable -> R.string.bg_speech_lyrics_audio_unavailable
}

@Composable
internal fun LyricsExportBlockReason.messageRes(): Int = when (this) {
    LyricsExportBlockReason.PrivateMedia -> R.string.bg_speech_lyrics_private_export
    LyricsExportBlockReason.ProtectedContent -> R.string.bg_speech_lyrics_protected_export
    LyricsExportBlockReason.UnknownPrivacy -> R.string.bg_speech_lyrics_privacy_unknown
    LyricsExportBlockReason.RestrictedCatalog -> R.string.bg_speech_lyrics_restricted_export
}
