package com.beykus.beygram.ui.screens.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.music.*
import com.beykus.beygram.data.music.provider.*
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexAccountIdentity
import com.beykus.beygram.data.soundcloud.SoundCloudMusicProvider
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.screens.music.soundcloud.SoundCloudMusicHost
import com.beykus.beygram.ui.screens.music.yandex.YandexLibrarySnapshots
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

private val noLogin = MutableStateFlow<YandexAccountIdentity?>(null)

/** Entered instead of Advanced, before any tab's refresh effect or secondary TDLib download scan. */
@Composable
internal fun SimpleMusicDestination(
    accountId: String, telegram: TelegramRepository, onBack: () -> Unit,
    onSettings: () -> Unit, bottomInset: Boolean,
) {
    val context = LocalContext.current
    val repo = remember(context) { MusicLibraries.get(context) }
    val library = rememberMusicLibrary(accountId)
    val storageError by repo.storageError.collectAsStateWithLifecycle()
    val yandex = remember(context) { MusicProviders.yandex(context) as? YandexMusicProvider }
    val login by (yandex?.accountIdentityState ?: noLogin).collectAsStateWithLifecycle()
    val uid = login?.uid
    val liked = key(login) {
        produceState(emptyList<ProviderTrack>(), uid) {
            if (!uid.isNullOrBlank()) value = withContext(Dispatchers.IO) {
                YandexLibrarySnapshots.read(context, uid)?.likedPreview.orEmpty()
            }
        }.value
    }
    val soundCloud = remember(context) { MusicProviders.soundCloud(context) as? SoundCloudMusicProvider }
    val scHost = remember { ProviderMusicHosts.soundcloud() as? SoundCloudMusicHost }
    val discoveries = scHost?.cachedDiscoveriesFor(soundCloud).orEmpty()
    val recordings = remember(accountId, library, login, liked, discoveries) {
        val recent = library?.let(::recentTracks).orEmpty()
        val local = recent.asSequence() + library?.favorites?.tracks.orEmpty().asSequence() +
            library?.playlists.orEmpty().asSequence().filterNot { it.isFavorites }.flatMap { it.tracks.asSequence() }
        simpleRecordings(accountId, local.take(256), uid, liked, discoveries, login?.generation)
    }
    val scope = rememberCoroutineScope()
    val selection = remember { SimplePlayIntent() }
    DisposableEffect(selection) { onDispose { selection.invalidate() } }
    val design = LocalDesignSystem.current
    var searching by remember { mutableStateOf(false) }
    BackHandler(enabled = searching) { searching = false }
    val startPlayback: (SimpleRecording) -> Unit = { recording ->
            val intent = selection.begin()
            when (recording) {
                is SimpleRecording.Telegram -> if (recording.track.origin?.accountId == accountId &&
                    repo.library.value.accountId == accountId) {
                    // Resolve just the selected recording. A stale message cannot fall through to a different song.
                    selection.pending = scope.launch {
                        val item = resolvePlaylistTracks(telegram, accountId, listOf(recording.track)).singleOrNull()
                        ensureActive()
                        if (!selection.isCurrent(intent) || repo.library.value.accountId != accountId) return@launch
                        if (item == null) context.showMusicToast(context.getString(R.string.music_play_none))
                        else com.beykus.beygram.playback.PlaybackEngine.playQueue(
                            context, listOf(item), 0, com.beykus.beygram.playback.PlaybackQueueSource(
                                accountId, telegram::observeFile, telegram::downloadFile, telegram::autoDownloadFile
                            )
                        )
                    }
                }
                is SimpleRecording.Catalog -> {
                    val current = yandex?.accountIdentity()
                    if (recording.sessionMatches(current?.uid, soundCloud != null, current?.generation)) {
                        ProviderArtwork.playTracks(context, listOf(recording.track), 0)
                    } else context.showMusicToast(context.getString(R.string.music_play_none))
                }
            }
    }
    val player: @Composable () -> Unit = {
            Column {
                PreviewNowBar()
                Box(Modifier.fillMaxWidth().padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)
                    .testTag(if (bottomInset) MusicPlayerLocalInsetTag else MusicPlayerMainDockInsetTag)) {
                    NowPlayingBar(bottomInset = bottomInset, floatingDock = design.usesGlassPanels)
                }
            }
    }
    if (searching) {
        key(login, soundCloud) {
            SimpleMusicSearchRoute(recordings, login, yandex, soundCloud, onClose = { searching = false },
                onPlay = startPlayback, bottomBar = player)
        }
    } else {
        SimpleMusicHome(recordings, loading = library == null, storageError = storageError,
            onRetry = { scope.launch { repo.retryReadIfCurrent(accountId) } },
            onBack = onBack, onSearch = { searching = true }, onSettings = onSettings,
            onPlay = startPlayback, bottomBar = player)
    }
}
