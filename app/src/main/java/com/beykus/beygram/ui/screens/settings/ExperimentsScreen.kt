package com.beykus.beygram.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.media.bgbeat.BgBeatSettingsStore
import com.beykus.beygram.media.bgmix.BgMixSettingsStore
import com.beykus.beygram.media.bgmotion.BgMascotSettingsStore
import com.beykus.beygram.playback.TrackTransitionSettings
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.playback.LyricsStyleStore
import com.beykus.beygram.ui.screens.playback.rememberLyricsStyleConfig
import com.beykus.beygram.ui.screens.profile.ProfileSceneDensity
import com.beykus.beygram.ui.screens.profile.ProfileSceneSettings
import com.beykus.beygram.ui.screens.profile.ProfileToolbar
import com.beykus.beygram.ui.components.GlassScreenScaffold
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

/**
 * Experimental features in their own screen, grouped by area. Music holds BG Mix, BG Beat, the BG Mascot
 * test rig, and the two transition settings of the regular player. The transitions do not depend on BG Mix:
 * they apply to every queue the regular player plays, and BG Mix has transitions of its own, so they stay
 * available when BG Mix is off.
 */
@Composable
fun ExperimentsScreen(videoSettings: VideoMessageSettingsStore, onBack: () -> Unit, onMusicAccount: () -> Unit = {}) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val cameraExperiments = remember(context) { context.getSharedPreferences("camera_experiments", android.content.Context.MODE_PRIVATE) }
    var ultraHdr by remember { mutableStateOf(cameraExperiments.getBoolean("ultra_hdr", false)) }
    val bgBeatSettings = remember { BgBeatSettingsStore.getInstance(context) }
    val bgBeatEnabled by bgBeatSettings.enabled.collectAsStateWithLifecycle()
    val lyricsStyle = rememberLyricsStyleConfig()
    val speech = remember(context) { SpeechService.get(context) }
    val speechSettings by speech.settings.settings.collectAsStateWithLifecycle()
    val videoMessageSettings by videoSettings.settings.collectAsStateWithLifecycle()
    val bgMascotSettings = remember { BgMascotSettingsStore.getInstance(context) }
    val bgMascotEnabled by bgMascotSettings.enabled.collectAsStateWithLifecycle()
    val bgMascotDebugOverlay by bgMascotSettings.debugOverlay.collectAsStateWithLifecycle()
    remember(context) { BgMixSettingsStore.load(context) }
    val bgMixEnabled by BgMixSettingsStore.enabled.collectAsStateWithLifecycle()
    remember(context) { TrackTransitionSettings.load(context) }
    remember(context) { ProfileSceneSettings.load(context) }
    val profileScene by ProfileSceneSettings.enabled.collectAsStateWithLifecycle()
    val profileDensity by ProfileSceneSettings.density.collectAsStateWithLifecycle()
    val skipSilence by TrackTransitionSettings.skipSilence.collectAsStateWithLifecycle()
    val crossfade by TrackTransitionSettings.crossfade.collectAsStateWithLifecycle()
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).windowInsetsPadding(WindowInsets.safeDrawing),
        toolbar = {
            ProfileToolbar(stringResource(R.string.settings_experiments_title), onBack)
        }
    ) { chrome ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Spacer(Modifier.height(chrome.top))
            Text(
                stringResource(R.string.settings_experiments_intro),
                color = palette.textSecondary, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)
            )
            SettingsGroup(stringResource(R.string.camera_ultra_hdr_group)) {
                SettingsToggle(
                    icon = Icons.Rounded.Videocam,
                    title = stringResource(R.string.camera_ultra_hdr_title),
                    subtitle = stringResource(R.string.camera_ultra_hdr_description),
                    checked = ultraHdr,
                    onCheckedChange = { ultraHdr = it; cameraExperiments.edit().putBoolean("ultra_hdr", it).apply() }
                )
            }
            SettingsGroup(stringResource(R.string.settings_experiments_group_video_notes)) {
                SettingsToggle(
                    icon = Icons.Rounded.Videocam,
                    title = stringResource(R.string.settings_experiments_gpu_video_notes_title),
                    subtitle = stringResource(R.string.settings_experiments_gpu_video_notes_desc),
                    checked = videoMessageSettings.gpuVideoNotesEnabled,
                    onCheckedChange = { enabled ->
                        videoSettings.updateSettings { it.copy(gpuVideoNotesEnabled = enabled) }
                    }
                )
                Text(
                    stringResource(R.string.settings_experiments_gpu_video_notes_status),
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                )
            }
            // Optional sources only expose an entry when their provider is configured.
            val musicHost = remember { ProviderSettingsHosts.yandex() }
            if (musicHost != null) musicHost.ExperimentsEntries(onOpenSignIn = onMusicAccount)
            SettingsGroup(stringResource(R.string.settings_experiments_group_music)) {
                SettingsToggle(
                    icon = Icons.Rounded.SwapHoriz,
                    title = stringResource(R.string.settings_bgmix_title),
                    subtitle = stringResource(R.string.settings_bgmix_desc),
                    checked = bgMixEnabled,
                    onCheckedChange = { BgMixSettingsStore.setEnabled(context, it) }
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.settings_bgbeat_title),
                    subtitle = stringResource(R.string.settings_bgbeat_desc),
                    checked = bgBeatEnabled,
                    onCheckedChange = { bgBeatSettings.setEnabled(it) }
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.bg_kinetic_title),
                    subtitle = stringResource(R.string.bg_kinetic_experiment_desc),
                    checked = lyricsStyle.kineticAvailable,
                    onCheckedChange = { enabled ->
                        LyricsStyleStore.update(context) { it.copy(kineticAvailable = enabled) }
                    }
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.bg_speech_lyrics_align),
                    subtitle = stringResource(R.string.bg_speech_lyrics_experiment),
                    checked = speechSettings.alignLyrics,
                    onCheckedChange = { enabled -> speech.settings.update { it.copy(alignLyrics = enabled) } },
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.bg_speech_lyrics_verify),
                    subtitle = stringResource(R.string.bg_speech_lyrics_experiment),
                    checked = speechSettings.verifyLyrics,
                    onCheckedChange = { enabled -> speech.settings.update { it.copy(verifyLyrics = enabled) } },
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.bg_speech_lyrics_generate),
                    subtitle = stringResource(R.string.bg_speech_lyrics_experiment),
                    checked = speechSettings.generateLyrics,
                    onCheckedChange = { enabled -> speech.settings.update { it.copy(generateLyrics = enabled) } },
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.SmartToy,
                    title = stringResource(R.string.settings_mascot_title),
                    subtitle = stringResource(R.string.settings_mascot_desc),
                    checked = bgMascotEnabled,
                    onCheckedChange = { bgMascotSettings.setEnabled(context, it) }
                )
                if (bgMascotEnabled) {
                    SettingsRowDivider()
                    SettingsToggle(
                        icon = Icons.Rounded.BugReport,
                        title = stringResource(R.string.settings_mascot_debug_title),
                        subtitle = stringResource(R.string.settings_mascot_debug_desc),
                        checked = bgMascotDebugOverlay,
                        onCheckedChange = { bgMascotSettings.setDebugOverlay(context, it) }
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_experiments_group_profile)) {
                SettingsToggle(
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.settings_profile_scene_title),
                    subtitle = stringResource(R.string.settings_profile_scene_desc),
                    checked = profileScene,
                    onCheckedChange = { ProfileSceneSettings.setEnabled(context, it) }
                )
                if (profileScene) {
                    SettingsRowDivider()
                    ProfileSceneDensityRow(
                        selected = profileDensity,
                        onSelect = { ProfileSceneSettings.setDensity(context, it) }
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_experiments_group_transitions)) {
                SettingsToggle(
                    icon = Icons.Rounded.SkipNext,
                    title = stringResource(R.string.settings_skip_silence_title),
                    subtitle = stringResource(R.string.settings_skip_silence_desc),
                    checked = skipSilence,
                    onCheckedChange = { TrackTransitionSettings.setSkipSilence(context, it) }
                )
                SettingsRowDivider()
                SettingsToggle(
                    icon = Icons.Rounded.SwapHoriz,
                    title = stringResource(R.string.settings_crossfade_title),
                    subtitle = stringResource(R.string.settings_crossfade_desc),
                    checked = crossfade,
                    onCheckedChange = { TrackTransitionSettings.setCrossfade(context, it) }
                )
                if (crossfade) {
                    val crossfadeSeconds by TrackTransitionSettings.crossfadeSeconds.collectAsStateWithLifecycle()
                    CrossfadeLengthRow(
                        seconds = crossfadeSeconds,
                        onChange = { TrackTransitionSettings.setCrossfadeSeconds(context, it) }
                    )
                }
            }
            Text(
                stringResource(R.string.settings_experiments_transitions_note),
                color = palette.textSecondary, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileSceneDensityRow(
    selected: ProfileSceneDensity,
    onSelect: (ProfileSceneDensity) -> Unit
) {
    val palette = beyGramPalette()
    val descriptionRes = when (selected) {
        ProfileSceneDensity.Calm -> R.string.settings_profile_density_calm_desc
        ProfileSceneDensity.Balanced -> R.string.settings_profile_density_balanced_desc
        ProfileSceneDensity.Rich -> R.string.settings_profile_density_rich_desc
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(
            stringResource(R.string.settings_profile_density_title),
            color = palette.textPrimary,
            fontSize = 15.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(descriptionRes),
            color = palette.textSecondary,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ProfileSceneDensity.entries.forEach { preset ->
                val labelRes = when (preset) {
                    ProfileSceneDensity.Calm -> R.string.settings_profile_density_calm
                    ProfileSceneDensity.Balanced -> R.string.settings_profile_density_balanced
                    ProfileSceneDensity.Rich -> R.string.settings_profile_density_rich
                }
                FilterChip(
                    selected = selected == preset,
                    onClick = { onSelect(preset) },
                    label = { Text(stringResource(labelRes)) }
                )
            }
        }
    }
}
