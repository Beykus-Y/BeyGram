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
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackQueueSource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

private val noLogin = MutableStateFlow<YandexAccountIdentity?>(null)

/** Entered instead of Advanced, before any tab's refresh effect or secondary TDLib download scan. */
@Composable
internal fun SimpleMusicDestination(
    accountId: String, telegram: TelegramRepository, onBack: () -> Unit,
    onSettings: () -> Unit, onOpenPlaylist: (String) -> Unit, bottomInset: Boolean,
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
    val playbackFlow = remember { PlaybackEngine.state.map { it.simpleMusicPlayback() }.distinctUntilChanged() }
    val playback by playbackFlow.collectAsStateWithLifecycle(PlaybackEngine.state.value.simpleMusicPlayback())
    var resolving by remember { mutableStateOf<String?>(null) }
    var unavailable by remember(login, soundCloud) { mutableStateOf<String?>(null) }
    val startPlayback: (SimpleRecording, SimpleTrackAction) -> Unit = start@{ recording, shown ->
        // Check the live owner before accepting any action: an expired search result cannot cancel someone's
        // still-valid pending selection. With Main ownership there is no suspension between check and acceptance.
        val currentLogin = yandex?.accountIdentity()
        val liveOwner = when (recording) {
            is SimpleRecording.Telegram -> recording.track.origin?.accountId == accountId &&
                repo.library.value.accountId == accountId
            is SimpleRecording.Catalog -> recording.sessionMatches(currentLogin?.uid,
                soundCloud?.state?.value is MusicProviderState.SignedIn, currentLogin?.generation)
        }
        val freshPlayback = PlaybackEngine.state.value.simpleMusicPlayback()
        if (freshPlayback.sameCatalogKeyInPlayer(recording) && freshPlayback.action != SimpleTrackAction.Retry &&
            freshPlayback.action != SimpleTrackAction.Play) return@start
        val accepted = selection.accept(shown, freshPlayback.action.takeIf { freshPlayback.matches(recording) }, liveOwner)
            ?: return@start
        resolving = null
        unavailable = null
        if (accepted.control == SimpleTransportControl.Toggle) {
            PlaybackEngine.togglePlayPauseFromUi()
            return@start
        }
        val intent = accepted.generation
        when (recording) {
            is SimpleRecording.Telegram -> {
                resolving = recording.id
                // Resolve just the selected recording. A stale message cannot fall through to a different song.
                selection.pending = scope.launch {
                    try {
                        val item = resolvePlaylistTracks(telegram, accountId, listOf(recording.track)).singleOrNull()
                        ensureActive()
                        if (!selection.isCurrent(intent) || repo.library.value.accountId != accountId) return@launch
                        if (item == null) {
                            unavailable = recording.id
                            context.showMusicToast(context.getString(R.string.music_play_none))
                        } else PlaybackEngine.playQueue(
                            context, listOf(item), 0, PlaybackQueueSource(
                                accountId, telegram::observeFile, telegram::downloadFile, telegram::autoDownloadFile
                            )
                        )
                    } finally {
                        if (selection.isCurrent(intent)) resolving = null
                    }
                }
            }
            is SimpleRecording.Catalog -> ProviderArtwork.playTracks(context, listOf(recording.track), 0)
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
    val actionFor: (SimpleRecording) -> SimpleTrackAction = { recording ->
        when {
            playback.sameCatalogKeyInPlayer(recording) && playback.action == SimpleTrackAction.Retry -> SimpleTrackAction.Retry
            playback.sameCatalogKeyInPlayer(recording) && playback.action != SimpleTrackAction.Play -> SimpleTrackAction.InPlayer
            resolving == recording.id -> SimpleTrackAction.Loading
            unavailable == recording.id -> SimpleTrackAction.Retry
            playback.matches(recording) -> playback.action
            else -> SimpleTrackAction.Play
        }
    }
    if (searching) {
        key(login, soundCloud) {
            SimpleMusicSearchRoute(recordings, login, yandex, soundCloud, onClose = { searching = false },
                stateFor = actionFor, onPlay = startPlayback, bottomBar = player)
        }
    } else {
        val featured = recordings.firstOrNull(playback::matches) ?: recordings.firstOrNull()
        SimpleMusicHome(recordings, featured, loading = library == null, storageError = storageError,
            stateFor = actionFor,
            localCoverFor = playback::cover,
            onRetry = { scope.launch { repo.retryReadIfCurrent(accountId) } },
            onBack = onBack, onSearch = { searching = true }, onSettings = onSettings,
            onFavorites = { onOpenPlaylist(MUSIC_FAVORITES_PLAYLIST_ID) },
            onPlay = startPlayback, bottomBar = player)
    }
}
