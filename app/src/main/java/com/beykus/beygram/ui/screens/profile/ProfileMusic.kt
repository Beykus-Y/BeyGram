package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.AutoDownloadRequest
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileAudio
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackQueueSource
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Добавление трека из общего плеера в профиль. Значение задаёт корень приложения через репозиторий текущего
 * аккаунта; null прячет действие, например в режиме без аккаунта.
 */
val LocalAddProfileAudio = compositionLocalOf<(suspend (PlaybackItem) -> Result<Unit>)?> { null }

internal const val ProfileMusicRowTag = "profile_music_row"
internal const val ProfileMusicPlayTag = "profile_music_play"
internal const val ProfileMusicOpenListTag = "profile_music_list"

/** Controlled screenshot comparator only; release ProfileScreen always ignores this value. */
internal val LocalHorizonMusicLegacyComparison = staticCompositionLocalOf { false }

/**
 * Полоса музыки под аватаром. Играет через общий плеер, как и музыка из чатов, поэтому мини-плеер и экран
 * плеера работают одинаково. У своего профиля список открывается с перестановкой и удалением, у чужого только
 * прослушивание.
 */
@Composable
internal fun ProfileMusicBar(
    ownerId: Long,
    tracks: List<ProfileAudio>,
    own: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)?,
    removeTrack: suspend (Int) -> Result<Unit>,
    moveTrackToFront: suspend (Int) -> Result<Unit>,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) return
    val palette = beyGramPalette()
    val context = LocalContext.current
    val accountId = LocalPlaybackAccountId.current
    val trackKeys = remember(accountId, ownerId, tracks) {
        tracks.map { track -> profileAudioPlaybackKey(accountId, ownerId, track.fileId) }
    }
    val trackKeySet = remember(trackKeys) { trackKeys.toSet() }
    val playbackProjection = remember(trackKeySet) { profileMusicPlaybackView(PlaybackEngine.state, trackKeySet) }
    val initialPlayback = remember(playbackProjection) { PlaybackEngine.state.value.toProfileMusicPlayback(trackKeySet) }
    val playback = if (compact) playbackProjection.collectAsStateWithLifecycle(initialValue = initialPlayback).value
        else playbackProjection.collectAsState(initial = initialPlayback).value
    var listOpen by rememberSaveable(ownerId) { mutableStateOf(false) }
    // Bar shows the track that is playing from this profile; otherwise the first one.
    val playingIndex = playback.activeKey?.let(trackKeys::indexOf) ?: -1
    val index = if (playingIndex >= 0) playingIndex else 0
    val shown = tracks[index]
    val isPlaying = playingIndex >= 0 && playback.playing
    val playLabel = stringResource(R.string.profile_music_play)
    val pauseLabel = stringResource(R.string.profile_music_pause)
    val playbackLabel = if (isPlaying) pauseLabel else playLabel
    val subtitle = if (tracks.size > 1) stringResource(R.string.profile_music_track_count, index + 1, tracks.size) else shown.performer
    // The list also opens for a single track on the own profile, because a track is removed from there.
    val canOpenList = own || tracks.size > 1

    fun play(start: Int, pauseRequested: Boolean = false) {
        val queue = tracks.map { track ->
            track.playbackItem(accountId, ownerId, observeFile(track.fileId).value.localPath.orEmpty())
        }
        val source = PlaybackQueueSource(accountId, observeFile, downloadFile, autoDownloadFile)
        if (compact) PlaybackEngine.controlQueueItemFromUi(context, queue, start, source, pauseRequested)
        else PlaybackEngine.playQueue(context, queue, start, source)
    }
    fun togglePlayback() {
        if (compact) play(index, pauseRequested = isPlaying)
        else if (playingIndex >= 0) PlaybackEngine.togglePlayPauseFromUi() else play(index)
    }

    if (compact) {
        val state = remember(accountId, ownerId, shown.fileId, observeFile) { observeFile(shown.fileId) }
        val file by state.collectAsStateWithLifecycle()
        CompactProfileMusicStrip(
            track = shown,
            trackKey = trackKeys[index],
            localAudioPath = file.localPath.takeIf { file.id == shown.fileId },
            playing = isPlaying,
            playbackLabel = playbackLabel,
            listPosition = if (canOpenList) subtitle else null,
            onOpenList = if (canOpenList) ({ listOpen = true }) else null,
            onPlayPause = ::togglePlayback,
            modifier = modifier,
        )
    } else {
        val design = LocalDesignSystem.current
        val cardShape = RoundedCornerShape(design.shapes.groupCard)
        val cardElevation = design.surfaces.cardElevation
        Row(
            modifier
                .fillMaxWidth()
                .testTag(ProfileMusicRowTag)
                // Same glass-card fill, corner and depth tokens as the neighbouring profile cards, without their 16 dp side
                // inset, so the bar keeps its place under the header.
                .then(if (cardElevation > 0.dp) Modifier.shadow(cardElevation, cardShape, clip = false) else Modifier)
                .glassCard(design, palette.accentSoft.copy(alpha = 0.6f), palette.textSecondary, cardShape)
                .clickable(role = Role.Button, onClickLabel = if (canOpenList) null else playbackLabel) {
                    if (canOpenList) listOpen = true else togglePlayback()
                }
                .semantics {
                    // When the row itself plays the only track, its labelled click already exposes play/pause.
                    if (canOpenList) {
                        customActions = listOf(CustomAccessibilityAction(playbackLabel) { togglePlayback(); true })
                    }
                }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The disc handles touch; the enclosing semantics node exposes one playback action.
            Box(Modifier.clearAndSetSemantics {}) {
                Box(
                    Modifier
                        .minimumInteractiveComponentSize()
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable(role = Role.Button) { togglePlayback() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = palette.onAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    shown.displayTitle,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) Text(
                    subtitle,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (canOpenList) Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }

    if (listOpen) ProfileMusicSheet(
        ownerId = ownerId,
        tracks = tracks,
        own = own,
        accountId = accountId,
        playingKey = playback.activeKey,
        onDismiss = { listOpen = false },
        onPlay = { position ->
            listOpen = false
            if (compact || position != playingIndex) play(position)
            else PlaybackEngine.togglePlayPauseFromUi()
        },
        removeTrack = removeTrack,
        moveTrackToFront = moveTrackToFront
    )
}

@Composable
private fun CompactProfileMusicStrip(
    track: ProfileAudio,
    trackKey: String,
    localAudioPath: String?,
    playing: Boolean,
    playbackLabel: String,
    listPosition: String?,
    onOpenList: (() -> Unit)?,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    val shape = styledShape(15.dp)
    val listLabel = stringResource(R.string.profile_music_title)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(palette.surface.copy(alpha = 1f))
            .border(1.dp, palette.divider, shape).testTag(ProfileMusicRowTag)
            .padding(start = 9.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            artworkPath = null, audioPath = localAudioPath, modifier = Modifier.size(40.dp),
            background = palette.surface2, tint = palette.accentInk,
            symbolSize = 19.dp, cornerRadius = 9.dp, trackKey = trackKey, visualScope = trackKey,
        )
        Spacer(Modifier.width(10.dp))
        val listControl = if (onOpenList != null) {
            Modifier.testTag(ProfileMusicOpenListTag).heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = listLabel, onClick = onOpenList)
                .semantics { listPosition?.let { stateDescription = it } }
        } else Modifier
        Row(
            Modifier.weight(1f).then(listControl).padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    track.trackTitle.ifBlank { listLabel }, color = palette.textPrimary,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (track.performer.isNotBlank()) Text(
                    track.performer, color = palette.textSecondary, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (onOpenList != null) Icon(
                Icons.Rounded.ChevronRight, null, tint = palette.textSecondary,
                modifier = Modifier.padding(start = 3.dp).size(17.dp),
            )
        }
        IconButton(
            onClick = onPlayPause,
            modifier = Modifier.size(48.dp).testTag(ProfileMusicPlayTag),
        ) {
            Box(
                Modifier.size(36.dp).clip(CircleShape)
                    .background(if (playing) palette.accentSoft else palette.surface2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, playbackLabel,
                    tint = if (playing) palette.accentInk else palette.textPrimary,
                    modifier = Modifier.size(23.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileMusicSheet(
    ownerId: Long,
    tracks: List<ProfileAudio>,
    own: Boolean,
    accountId: String,
    playingKey: String?,
    onDismiss: () -> Unit,
    onPlay: (Int) -> Unit,
    removeTrack: suspend (Int) -> Result<Unit>,
    moveTrackToFront: suspend (Int) -> Result<Unit>
) {
    val palette = beyGramPalette()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var failure by remember { mutableStateOf<String?>(null) }
    BeyGramSheet(onDismissRequest = onDismiss, scrollableContent = false) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.profile_music_title),
                color = palette.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
            )
            failure?.let { Text(it, color = palette.danger, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
            tracks.forEachIndexed { position, track ->
                ProfileMusicRow(
                    track = track,
                    position = position,
                    active = profileAudioPlaybackKey(accountId, ownerId, track.fileId) == playingKey,
                    own = own,
                    onPlay = { onPlay(position) },
                    onMakeFirst = {
                        scope.launch {
                            moveTrackToFront(track.fileId)
                                .onSuccess { failure = null }
                                .onFailure { failure = it.userMessage(context, R.string.profile_music_failed) }
                        }
                    },
                    onRemove = {
                        scope.launch {
                            removeTrack(track.fileId)
                                .onSuccess { failure = null }
                                .onFailure { failure = it.userMessage(context, R.string.profile_music_failed) }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ProfileMusicRow(
    track: ProfileAudio,
    position: Int,
    active: Boolean,
    own: Boolean,
    onPlay: () -> Unit,
    onMakeFirst: () -> Unit,
    onRemove: () -> Unit
) {
    val palette = beyGramPalette()
    var menuOpen by remember { mutableStateOf(false) }
    val moreLabel = stringResource(R.string.player_menu)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onPlay)
            .padding(start = 24.dp, end = if (own) 8.dp else 24.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = if (active) palette.accent else palette.textSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            track.displayTitle,
            color = if (active) palette.accentInk else palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (own) Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, moreLabel, tint = palette.textSecondary)
            }
            BeyGramPopover(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (position > 0) BeyGramPopoverItem(
                    text = stringResource(R.string.profile_music_make_first),
                    onClick = {
                        menuOpen = false
                        onMakeFirst()
                    }
                )
                BeyGramPopoverItem(
                    text = stringResource(R.string.profile_music_remove),
                    danger = true,
                    onClick = {
                        menuOpen = false
                        onRemove()
                    }
                )
            }
        }
    }
}
