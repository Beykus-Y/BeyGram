package com.beykus.beygram.ui.screens.settings

import com.beykus.beygram.ui.components.settingsIconTint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import com.beykus.beygram.ui.components.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.content.Context
import android.text.format.DateUtils
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.data.settings.ChatListStorySettingsStore
import com.beykus.beygram.data.update.UpdateCheckOutcome
import com.beykus.beygram.data.update.UpdateCheckStore
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.UpdateCoordinator
import com.beykus.beygram.data.update.UpdateStatus
import com.beykus.beygram.data.update.UpdateCheckView
import com.beykus.beygram.data.update.installedBuild
import com.beykus.beygram.data.update.updateChannelFor
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.media.bgbeat.BgBeatSettingsStore
import com.beykus.beygram.media.bgmix.BgMixSettingsStore
import com.beykus.beygram.playback.TrackTransitionSettings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.MainTabLayout
import com.beykus.beygram.ui.components.MainTabTitle
import com.beykus.beygram.ui.components.LocalNavigationDock
import com.beykus.beygram.ui.components.scrollClearance
import com.beykus.beygram.ui.components.mainTabInsets
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground

/** Settings grouped by purpose. Routes remain owned by the caller. */
@Composable
fun SettingsScreen(onNavigationSettings: () -> Unit, onAppearance: () -> Unit, onLastSeen: () -> Unit,
    onNotifications: () -> Unit, onStorage: () -> Unit, onProxy: () -> Unit, onVideoRecording: () -> Unit,
    onDiagnostics: () -> Unit, onUpdates: () -> Unit, onLanguage: () -> Unit, onSessions: () -> Unit,
    onSecondaryAccounts: () -> Unit, onPrivacy: () -> Unit, onAccountSecurity: () -> Unit, onAutoDownload: () -> Unit, onAppLock: () -> Unit = {}, onEqualizer: () -> Unit = {}, onMusicLibrary: () -> Unit = {}, onExperiments: () -> Unit = {}, onTriggerWords: () -> Unit = {}, onSpeech: (() -> Unit)? = null) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val storySettings = remember(context) { ChatListStorySettingsStore.getInstance(context) }
    val storiesVisible by storySettings.visible.collectAsStateWithLifecycle()
    MainTabLayout(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).mainTabInsets(),
        header = {
            MainTabTitle(
                stringResource(R.string.settings_title),
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
            )
        }
    ) { headerInset ->
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(headerInset))

        SettingsGroup(stringResource(R.string.settings_group_interface)) {
            SettingsLink(Icons.Rounded.Language, stringResource(R.string.feature_language), onLanguage)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Dashboard, stringResource(R.string.nav_title), onNavigationSettings)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Palette, stringResource(R.string.theme_title), onAppearance)
            SettingsRowDivider()
            SettingsToggle(
                icon = Icons.Rounded.AutoStories,
                title = stringResource(R.string.settings_chat_list_stories),
                subtitle = stringResource(R.string.settings_chat_list_stories_detail),
                checked = storiesVisible,
                onCheckedChange = storySettings::setVisible,
            )
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Videocam, stringResource(R.string.settings_video_recording_title), onVideoRecording)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Notifications, stringResource(R.string.notif_title), onNotifications)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Search, stringResource(R.string.trigger_title), onTriggerWords)
        }
        SettingsGroup(stringResource(R.string.settings_group_sound_playback)) {
            SettingsLink(Icons.Rounded.GraphicEq, stringResource(R.string.settings_equalizer_title), onEqualizer)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.MusicNote, stringResource(R.string.settings_music_title), onMusicLibrary)
        }
        SettingsGroup(stringResource(R.string.settings_group_devices_privacy)) {
            SettingsLink(Icons.Rounded.Key, stringResource(R.string.account_security_title), onAccountSecurity)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Fingerprint, stringResource(R.string.app_lock_title), onAppLock)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Security, stringResource(R.string.privacy_title), onPrivacy)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.People, stringResource(R.string.secondary_accounts_title), onSecondaryAccounts)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Devices, stringResource(R.string.feature_sessions), onSessions)
            SettingsRowDivider()
            // Local text formatting only; the server privacy rule lives under PrivacySettings.
            SettingsLink(Icons.Rounded.Schedule, stringResource(R.string.settings_last_seen_title), onLastSeen)
        }
        SettingsGroup(stringResource(R.string.settings_group_network)) {
            SettingsLink(Icons.Rounded.Lock, stringResource(R.string.start_proxy_settings), onProxy)
        }
        SettingsGroup(stringResource(R.string.settings_group_data_diagnostics)) {
            SettingsLink(Icons.Rounded.Storage, stringResource(R.string.settings_storage_title), onStorage)
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.Download, stringResource(R.string.settings_auto_download_title), onAutoDownload)
            if (onSpeech != null) {
                SettingsRowDivider()
                SettingsLink(Icons.Rounded.Subtitles, stringResource(R.string.bg_speech_title), onSpeech)
            }
            SettingsRowDivider()
            SettingsLink(Icons.Rounded.BugReport, stringResource(R.string.diagnostics_title), onDiagnostics)
        }
        SettingsGroup(stringResource(R.string.settings_group_updates)) {
            SettingsLink(
                Icons.Rounded.SystemUpdate,
                stringResource(R.string.updates_title),
                onUpdates,
                subtitle = updatesSettingsSubtitle(),
            )
        }
        SettingsGroup(stringResource(R.string.settings_group_experiments)) {
            SettingsLink(Icons.Rounded.Tune, stringResource(R.string.settings_experiments_title), onExperiments)
        }
        Spacer(Modifier.height(12.dp + LocalNavigationDock.current.scrollClearance))
        }
    }
}

/** Every group has its own heading and card; labels are announced as headings by TalkBack. */
@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    // The style owns the group card: Default keeps its 20dp, Material 2 turns the card into a tight 4dp surface.
    val groupShape = RoundedCornerShape(design.shapes.card)
    Column(Modifier.padding(bottom = 14.dp)) {
        Text(
            // Material 2 shouts its headings; the other styles keep the sentence case of the resource.
            if (design.mainScreen.sectionLabelUppercase) title.uppercase() else title,
            color = palette.textSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = design.mainScreen.sectionLabelTracking,
            modifier = Modifier.fillMaxWidth()
                .padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 8.dp)
                .semantics { heading() }
        )
        Column(
            modifier = Modifier.padding(horizontal = 16.dp)
                // Material 3 groups its settings on the tonal container instead of the plain surface. The glass style
                // draws the group as a translucent card over the ambient glow instead.
                .glassCard(design, groupSurfaceColor(), palette.textSecondary, groupShape)
                .padding(vertical = 4.dp),
            content = content
        )
    }
}

@Composable
internal fun SettingsLink(icon: ImageVector, title: String, onClick: () -> Unit, subtitle: String? = null) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = settingsIconTint(), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = palette.textPrimary, fontSize = 16.sp)
            if (subtitle != null) {
                Text(subtitle, color = palette.textSecondary, fontSize = 13.sp)
            }
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
    }
}

/**
 * The installed build, then the last manual check when one is recorded: its result and date, or only its date when it
 * is stale. Nothing is fetched here; the record is re-read when the screen resumes.
 */
@Composable
private fun updatesSettingsSubtitle(): String {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var record by remember { mutableStateOf(UpdateCheckStore.load(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) record = UpdateCheckStore.load(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val isDev = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
    val installedLine = if (isDev) {
        installedBuildLabel(installedBuild(BuildConfig.DEV_BUILD_NUMBER, BuildConfig.BUILD_GIT_SHA))
    } else {
        stringResource(R.string.updates_installed_stable, BuildConfig.VERSION_NAME)
    }
    val checkLine: String? = when (val view = UpdateCheckStore.evaluate(
        record, context.packageName, BuildConfig.VERSION_CODE.toLong(), System.currentTimeMillis()
    )) {
        UpdateCheckView.None -> null
        is UpdateCheckView.Stale -> stringResource(
            R.string.updates_settings_stale, formatSettingsDate(context, view.record.checkedAt)
        )
        is UpdateCheckView.Fresh -> {
            val result: String? = when (view.record.outcome) {
                UpdateCheckOutcome.Current -> stringResource(R.string.updates_settings_current)
                UpdateCheckOutcome.Available -> view.record.availableLabel?.let {
                    stringResource(R.string.updates_settings_available, it)
                }
                UpdateCheckOutcome.Failed -> stringResource(R.string.updates_settings_failed)
            }
            result?.let {
                stringResource(R.string.updates_settings_with_date, it, formatSettingsDate(context, view.record.checkedAt))
            }
        }
    }
    // A running download or a verified APK comes from the shared update coordinator; it reads only local state.
    val updateState by remember { UpdateCoordinator.get(context) }.state.collectAsStateWithLifecycle()
    val activeLine: String? = when (val status = updateState.status) {
        is UpdateStatus.Downloading -> stringResource(R.string.updates_settings_downloading, status.progress.percent)
        is UpdateStatus.Verifying -> stringResource(R.string.updates_settings_verifying)
        else -> if (updateState.ready != null) stringResource(R.string.updates_settings_ready) else null
    }
    return listOfNotNull(installedLine, activeLine ?: checkLine).joinToString(separator = "\n")
}

private fun formatSettingsDate(context: Context, millis: Long): String =
    DateUtils.formatDateTime(
        context,
        millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
    )

@Composable
internal fun SettingsToggle(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = settingsIconTint(), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
            Text(title, color = palette.textPrimary, fontSize = 16.sp)
            if (subtitle != null) {
                Text(subtitle, color = palette.textSecondary, fontSize = 12.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

/** The length of the overlap between tracks, from one to twelve seconds. Shown only while the crossfade is on. */
@Composable
internal fun CrossfadeLengthRow(seconds: Int, onChange: (Int) -> Unit) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            stringResource(R.string.settings_crossfade_length, seconds),
            color = palette.textPrimary,
            fontSize = 15.sp
        )
        androidx.compose.material3.Slider(
            value = seconds.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = TrackTransitionSettings.MIN_CROSSFADE_SECONDS.toFloat()..TrackTransitionSettings.MAX_CROSSFADE_SECONDS.toFloat(),
            steps = TrackTransitionSettings.MAX_CROSSFADE_SECONDS - TrackTransitionSettings.MIN_CROSSFADE_SECONDS - 1
        )
    }
}
