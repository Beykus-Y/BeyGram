package com.beykus.beygram.ui.screens.settings

import android.content.Context
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.LocalMainTabsCovered
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.settings.ChatListStorySettingsStore
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.UpdateCheckOutcome
import com.beykus.beygram.data.update.UpdateCheckStore
import com.beykus.beygram.data.update.UpdateCheckView
import com.beykus.beygram.data.update.UpdateCoordinator
import com.beykus.beygram.data.update.UpdateStatus
import com.beykus.beygram.data.update.installedBuild
import com.beykus.beygram.data.update.updateChannelFor
import com.beykus.beygram.playback.TrackTransitionSettings
import com.beykus.beygram.ui.components.LocalNavigationDock
import com.beykus.beygram.ui.components.MainTabLayout
import com.beykus.beygram.ui.components.MainTabTitle
import com.beykus.beygram.ui.components.SearchField
import com.beykus.beygram.ui.components.Switch
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.components.mainTabInsets
import com.beykus.beygram.ui.components.scrollClearance
import com.beykus.beygram.ui.components.settingsIconTint
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground

/**
 * Settings grouped by the task a person is trying to complete. The root holds only search, four frequently used
 * destinations and five hubs; every leaf keeps its existing route and callback. The nested hubs are internal pages,
 * so no saved route or deep link changes. Search indexes all destinations, including the rare and experimental ones,
 * and opens them directly.
 */
@Composable
fun SettingsScreen(
    onNavigationSettings: () -> Unit,
    onAppearance: () -> Unit,
    onLastSeen: () -> Unit,
    onNotifications: () -> Unit,
    onStorage: () -> Unit,
    onProxy: () -> Unit,
    onVideoRecording: () -> Unit,
    onDiagnostics: () -> Unit,
    onUpdates: () -> Unit,
    onLanguage: () -> Unit,
    onSessions: () -> Unit,
    onSecondaryAccounts: () -> Unit,
    onPrivacy: () -> Unit,
    onAccountSecurity: () -> Unit,
    onAutoDownload: () -> Unit,
    onAppLock: () -> Unit = {},
    onEqualizer: () -> Unit = {},
    onMusicLibrary: () -> Unit = {},
    onExperiments: () -> Unit = {},
    onTriggerWords: () -> Unit = {},
    onSpeech: (() -> Unit)? = null,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val storySettings = remember(context) { ChatListStorySettingsStore.getInstance(context) }
    val storiesVisible by storySettings.visible.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf(SettingsPage.Root) }
    // The phone host preserves this settings page beneath pushed routes; it must not consume
    // Back while one of those routes (for example Music opened from this page) is on top.
    val covered = LocalMainTabsCovered.current
    var pendingResultFocus by remember { mutableStateOf<SettingsItem?>(null) }
    var returnResultFocus by remember { mutableStateOf<SettingsItem?>(null) }
    LaunchedEffect(covered) {
        if (covered) {
            returnResultFocus = pendingResultFocus
            pendingResultFocus = null
        }
    }
    BackHandler(enabled = !covered && query.isNotEmpty()) {
        pendingResultFocus = null
        returnResultFocus = null
        query = ""
    }
    BackHandler(enabled = !covered && query.isEmpty() && page != SettingsPage.Root) { page = SettingsPage.Root }

    val openItem: (SettingsItem) -> Unit = { item ->
        when (item) {
            SettingsItem.Language -> onLanguage()
            SettingsItem.Navigation -> onNavigationSettings()
            SettingsItem.Appearance -> onAppearance()
            SettingsItem.Stories -> storySettings.setVisible(!storiesVisible)
            SettingsItem.VideoMessages -> onVideoRecording()
            SettingsItem.Notifications -> onNotifications()
            SettingsItem.TriggerWords -> onTriggerWords()
            SettingsItem.Equalizer -> onEqualizer()
            SettingsItem.Music -> onMusicLibrary()
            SettingsItem.AccountSecurity -> onAccountSecurity()
            SettingsItem.AppLock -> onAppLock()
            SettingsItem.Privacy -> onPrivacy()
            SettingsItem.LastSeen -> onLastSeen()
            SettingsItem.Sessions -> onSessions()
            SettingsItem.SecondaryAccounts -> onSecondaryAccounts()
            SettingsItem.Storage -> onStorage()
            SettingsItem.AutoDownload -> onAutoDownload()
            SettingsItem.Proxy -> onProxy()
            SettingsItem.Speech -> onSpeech?.invoke()
            SettingsItem.Updates -> onUpdates()
            SettingsItem.Diagnostics -> onDiagnostics()
            SettingsItem.Experiments -> onExperiments()
        }
    }

    // Hubs open at the top; returning to the root restores the list position.
    val rootScroll = rememberScrollState()
    val scroll = if (page == SettingsPage.Root) rootScroll else rememberScrollState()

    val searchEntries = settingsSearchEntries(includeSpeech = onSpeech != null)
    val searchResults = if (query.isBlank()) {
        emptyList()
    } else {
        filterSettingsSearch(searchEntries, query)
    }

    MainTabLayout(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).mainTabInsets(),
        header = {
            if (page == SettingsPage.Root) {
                MainTabTitle(
                    stringResource(R.string.settings_title),
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
                )
            } else {
                SettingsHubHeader(
                    title = page.title(),
                    onBack = { page = SettingsPage.Root },
                )
            }
        }
    ) { headerInset ->
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            Spacer(Modifier.height(headerInset))

            if (page == SettingsPage.Root) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    SearchField(
                        query = query,
                        onChange = {
                            pendingResultFocus = null
                            returnResultFocus = null
                            query = it
                        },
                        placeholder = stringResource(R.string.settings_search_placeholder),
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            if (page == SettingsPage.Root && query.isNotBlank()) {
                SettingsSearchResults(
                    results = searchResults,
                    storiesVisible = storiesVisible,
                    onStoriesChange = storySettings::setVisible,
                    returnFocusTo = returnResultFocus.takeUnless { covered },
                    onFocusRestored = { returnResultFocus = null },
                    onOpenItem = { item, wasKeyboardFocused ->
                        pendingResultFocus = item.takeIf { wasKeyboardFocused }
                        openItem(item)
                    },
                )
            } else if (page == SettingsPage.Root) {
                SettingsRootContent(
                    onOpenItem = openItem,
                    onOpenPage = { page = it },
                )
            } else {
                SettingsHubContent(
                    page = page,
                    storiesVisible = storiesVisible,
                    onStoriesChange = storySettings::setVisible,
                    onOpenItem = openItem,
                    includeSpeech = onSpeech != null,
                )
            }

            Spacer(Modifier.height(12.dp + LocalNavigationDock.current.scrollClearance))
        }
    }
}

@Composable
private fun SettingsHubHeader(title: String, onBack: () -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val main = design.mainScreen
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = palette.textPrimary,
            )
        }
        Text(
            title,
            color = palette.textPrimary,
            fontSize = main.titleSize,
            fontWeight = main.titleWeight,
            letterSpacing = if (design.style == DesignStyle.Default) TextUnit.Unspecified else main.titleTracking,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
}

/** The short root: frequently used destinations first, then one row per task hub. */
@Composable
private fun SettingsRootContent(
    onOpenItem: (SettingsItem) -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
) {
    val frequent = listOf(
        SettingsItem.Notifications,
        SettingsItem.Privacy,
        SettingsItem.Appearance,
        SettingsItem.Storage,
    )
    SettingsGroup(stringResource(R.string.settings_group_frequent)) {
        frequent.forEachIndexed { index, item ->
            if (index > 0) SettingsRowDivider()
            SettingsLink(item.icon(), item.title(), onClick = { onOpenItem(item) })
        }
    }
    SettingsGroup(stringResource(R.string.settings_group_all)) {
        SettingsPage.entries.filter { it != SettingsPage.Root }.forEachIndexed { index, hub ->
            if (index > 0) SettingsRowDivider()
            SettingsLink(
                icon = hub.icon(),
                title = hub.title(),
                onClick = { onOpenPage(hub) },
                subtitle = hub.summary(),
            )
        }
    }
}

/** One hub page: the same rows as before, without repeating the hub title as a card heading. */
@Composable
private fun SettingsHubContent(
    page: SettingsPage,
    storiesVisible: Boolean,
    onStoriesChange: (Boolean) -> Unit,
    onOpenItem: (SettingsItem) -> Unit,
    includeSpeech: Boolean,
) {
    val items = SettingsItem.entries.filter { item ->
        item.page == page && (item != SettingsItem.Speech || includeSpeech)
    }
    Column(Modifier.padding(bottom = 14.dp)) {
        SettingsCard {
            items.forEachIndexed { index, item ->
                if (index > 0) SettingsRowDivider()
                SettingsItemRow(
                    item = item,
                    storiesVisible = storiesVisible,
                    onStoriesChange = onStoriesChange,
                    onOpenItem = onOpenItem,
                    subtitle = if (item == SettingsItem.Updates) updatesSettingsSubtitle() else null,
                )
            }
        }
    }
}

/**
 * Search results are grouped by hub. The live region announces the result count once, while each row keeps the same
 * semantics and tap target as the normal hub row.
 */
@Composable
private fun SettingsSearchResults(
    results: List<SettingsSearchEntry<SettingsItem>>,
    storiesVisible: Boolean,
    onStoriesChange: (Boolean) -> Unit,
    returnFocusTo: SettingsItem?,
    onFocusRestored: () -> Unit,
    onOpenItem: (SettingsItem, Boolean) -> Unit,
) {
    val palette = beyGramPalette()
    if (results.isEmpty()) {
        Text(
            stringResource(R.string.settings_search_no_results),
            color = palette.textSecondary,
            fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        return
    }
    Text(
        stringResource(R.string.search_results_count, results.size),
        color = palette.textSecondary,
        fontSize = 13.sp,
        modifier = Modifier.fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, top = 2.dp, bottom = 2.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
    val grouped = results.groupBy { it.value.page }
    SettingsPage.entries.forEach { page ->
        val pageResults = grouped[page] ?: return@forEach
        key(page) {
            SettingsGroup(page.title()) {
                pageResults.forEachIndexed { index, entry ->
                    if (index > 0) SettingsRowDivider()
                    key(entry.value) {
                        val focus = remember { FocusRequester() }
                        var keyboardFocused by remember { mutableStateOf(false) }
                        val restore = returnFocusTo == entry.value
                        LaunchedEffect(restore) {
                            if (restore) {
                                focus.requestFocus()
                                onFocusRestored()
                            }
                        }
                        SettingsItemRow(
                            item = entry.value,
                            storiesVisible = storiesVisible,
                            onStoriesChange = onStoriesChange,
                            onOpenItem = { onOpenItem(it, keyboardFocused) },
                            modifier = Modifier.focusRequester(focus)
                                .onFocusChanged { keyboardFocused = it.isFocused },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsItemRow(
    item: SettingsItem,
    storiesVisible: Boolean,
    onStoriesChange: (Boolean) -> Unit,
    onOpenItem: (SettingsItem) -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    if (item == SettingsItem.Stories) {
        SettingsToggle(
            icon = item.icon(),
            title = item.title(),
            subtitle = stringResource(R.string.settings_chat_list_stories_detail),
            checked = storiesVisible,
            onCheckedChange = onStoriesChange,
        )
    } else {
        SettingsLink(
            icon = item.icon(),
            title = item.title(),
            onClick = { onOpenItem(item) },
            subtitle = subtitle,
            modifier = modifier,
        )
    }
}

@Composable
private fun settingsSearchEntries(includeSpeech: Boolean): List<SettingsSearchEntry<SettingsItem>> =
    SettingsItem.entries
        .filter { includeSpeech || it != SettingsItem.Speech }
        .map { item ->
            SettingsSearchEntry(
                value = item,
                title = item.title(),
                keywords = item.keywords,
                section = item.page.title(),
            )
        }

/** Every group has its own heading and card; labels are announced as headings by TalkBack. */
@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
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
        SettingsCard(content)
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    // The style owns the group card: Default keeps its 20dp, Material 2 turns the card into a tight 4dp surface.
    val groupShape = RoundedCornerShape(design.shapes.card)
    Column(
        modifier = Modifier.padding(horizontal = 16.dp)
            // Material 3 groups its settings on the tonal container instead of the plain surface. The glass style
            // draws the group as a translucent card over the ambient glow instead.
            .glassCard(design, groupSurfaceColor(), palette.textSecondary, groupShape)
            .padding(vertical = 4.dp),
        content = content
    )
}

@Composable
internal fun SettingsLink(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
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
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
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
        Switch(checked = checked, onCheckedChange = null)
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

@Composable
private fun SettingsPage.title(): String = stringResource(
    when (this) {
        SettingsPage.Root -> R.string.settings_title
        SettingsPage.Communication -> R.string.settings_page_communication
        SettingsPage.AppearanceSound -> R.string.settings_page_appearance
        SettingsPage.PrivacyAccount -> R.string.settings_page_privacy
        SettingsPage.DataNetwork -> R.string.settings_page_data
        SettingsPage.UpdatesHelp -> R.string.settings_page_updates
    }
)

@Composable
private fun SettingsPage.summary(): String = stringResource(
    when (this) {
        SettingsPage.Root -> R.string.settings_title
        SettingsPage.Communication -> R.string.settings_page_communication_desc
        SettingsPage.AppearanceSound -> R.string.settings_page_appearance_desc
        SettingsPage.PrivacyAccount -> R.string.settings_page_privacy_desc
        SettingsPage.DataNetwork -> R.string.settings_page_data_desc
        SettingsPage.UpdatesHelp -> R.string.settings_page_updates_desc
    }
)

private fun SettingsPage.icon(): ImageVector = when (this) {
    SettingsPage.Root -> Icons.Rounded.Dashboard
    SettingsPage.Communication -> Icons.Rounded.Forum
    SettingsPage.AppearanceSound -> Icons.Rounded.Palette
    SettingsPage.PrivacyAccount -> Icons.Rounded.Security
    SettingsPage.DataNetwork -> Icons.Rounded.Storage
    SettingsPage.UpdatesHelp -> Icons.Rounded.SystemUpdate
}

@Composable
private fun SettingsItem.title(): String = stringResource(
    when (this) {
        SettingsItem.Notifications -> R.string.notif_title
        SettingsItem.TriggerWords -> R.string.trigger_title
        SettingsItem.Stories -> R.string.settings_chat_list_stories
        SettingsItem.VideoMessages -> R.string.settings_video_recording_title
        SettingsItem.Language -> R.string.feature_language
        SettingsItem.Navigation -> R.string.nav_title
        SettingsItem.Appearance -> R.string.theme_title
        SettingsItem.Equalizer -> R.string.settings_equalizer_title
        SettingsItem.Music -> R.string.settings_music_title
        SettingsItem.AccountSecurity -> R.string.account_security_title
        SettingsItem.AppLock -> R.string.app_lock_title
        SettingsItem.Privacy -> R.string.privacy_title
        SettingsItem.LastSeen -> R.string.settings_last_seen_title
        SettingsItem.Sessions -> R.string.feature_sessions
        SettingsItem.SecondaryAccounts -> R.string.secondary_accounts_title
        SettingsItem.Storage -> R.string.settings_storage_title
        SettingsItem.AutoDownload -> R.string.settings_auto_download_title
        SettingsItem.Proxy -> R.string.start_proxy_settings
        SettingsItem.Speech -> R.string.bg_speech_title
        SettingsItem.Updates -> R.string.updates_title
        SettingsItem.Diagnostics -> R.string.diagnostics_title
        SettingsItem.Experiments -> R.string.settings_experiments_title
    }
)

private fun SettingsItem.icon(): ImageVector = when (this) {
    SettingsItem.Notifications -> Icons.Rounded.Notifications
    SettingsItem.TriggerWords -> Icons.Rounded.Search
    SettingsItem.Stories -> Icons.Rounded.AutoStories
    SettingsItem.VideoMessages -> Icons.Rounded.Videocam
    SettingsItem.Language -> Icons.Rounded.Language
    SettingsItem.Navigation -> Icons.Rounded.Dashboard
    SettingsItem.Appearance -> Icons.Rounded.Palette
    SettingsItem.Equalizer -> Icons.Rounded.GraphicEq
    SettingsItem.Music -> Icons.Rounded.MusicNote
    SettingsItem.AccountSecurity -> Icons.Rounded.Key
    SettingsItem.AppLock -> Icons.Rounded.Fingerprint
    SettingsItem.Privacy -> Icons.Rounded.Security
    SettingsItem.LastSeen -> Icons.Rounded.Schedule
    SettingsItem.Sessions -> Icons.Rounded.Devices
    SettingsItem.SecondaryAccounts -> Icons.Rounded.People
    SettingsItem.Storage -> Icons.Rounded.Storage
    SettingsItem.AutoDownload -> Icons.Rounded.Download
    SettingsItem.Proxy -> Icons.Rounded.Lock
    SettingsItem.Speech -> Icons.Rounded.Subtitles
    SettingsItem.Updates -> Icons.Rounded.SystemUpdate
    SettingsItem.Diagnostics -> Icons.Rounded.BugReport
    SettingsItem.Experiments -> Icons.Rounded.Tune
}
