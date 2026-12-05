package com.beykus.beygram.ui.screens.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.playback.PlaybackRadio
import kotlinx.coroutines.flow.collect

/**
 * Requests the full music player from anywhere in the app (for example the music bubble). The currently composed
 * mini-player owns the sheet, so cards do not open a second, independent copy of the player.
 */
internal object MusicPlayerLauncher {
    private val _openRequests = kotlinx.coroutines.flow.MutableSharedFlow<PlayerPanel>(extraBufferCapacity = 1)
    val openRequests: kotlinx.coroutines.flow.SharedFlow<PlayerPanel> = _openRequests
    fun open(panel: PlayerPanel = PlayerPanel.Player) {
        _openRequests.tryEmit(panel)
    }
}

/** A launcher request selects a panel only when it will create a fresh overlay mount. */
internal fun initialPanelForOpenRequest(
    currentInitialPanel: PlayerPanel,
    requestedPanel: PlayerPanel,
    phase: PlayerExpansionPhase
): PlayerPanel = if (phase == PlayerExpansionPhase.Collapsed) requestedPanel else currentInitialPanel

/** Only the selected Telegram account's repository may resolve the music origin. */
internal data class PlaybackRepositorySource(val accountId: String, val repository: TelegramRepository)

internal val LocalPlaybackRepositorySource = compositionLocalOf<PlaybackRepositorySource?> { null }

internal data class PlaybackSourceLabel(
    val text: String,
    val kind: PlaybackSourceKind,
    val canOpen: Boolean,
    /** Small line above [text] in the player header; null keeps «Воспроизводится из». */
    val caption: String? = null,
    /** The queue is a radio: the header marks the caption with the accent colour and a wave icon. */
    val isRadio: Boolean = false
)

/**
 * The chat [origin] names, read from the selected account's repository, never a different Telegram login. Null while the
 * chat is not known, and for an origin of another account, which is not looked up here.
 */
/**
 * The chat identity the source name depends on. The origin also carries a message id, which changes with every new track
 * from the same chat, so the name is keyed by account and chat only.
 */
internal data class OriginChatKey(val accountId: String, val chatId: Long)

internal fun PlaybackOrigin.chatKey(): OriginChatKey = OriginChatKey(accountId = accountId, chatId = chatId)

@Composable
internal fun rememberOriginChat(origin: PlaybackOrigin?): ChatPreview? {
    val selected = LocalPlaybackRepositorySource.current
    val key = origin?.chatKey()
    val scoped = selected?.takeIf { key != null && it.accountId == key.accountId }
    val repository = scoped?.repository
    // The initial value is read synchronously, so a track from a known chat keeps its name on the first frame.
    var preview by remember(key, selected) {
        mutableStateOf(if (repository != null && key != null) repository.observeChat(key.chatId).value else null)
    }
    LaunchedEffect(key, selected) {
        val chatId = key?.chatId ?: return@LaunchedEffect
        val source = repository ?: return@LaunchedEffect
        val flow = source.observeChat(chatId)
        preview = flow.value
        if (preview == null) source.loadChat(chatId)
        flow.collect { preview = it }
    }
    return preview
}

/** Resolves music source names from the selected account's repository, never a different Telegram login. */
@Composable
internal fun rememberPlaybackSourceLabel(
    origin: PlaybackOrigin?,
    isProviderTrack: Boolean = false,
    radio: PlaybackRadio? = null
): PlaybackSourceLabel {
    val preview = rememberOriginChat(origin)
    val kind = playbackSourceKind(
        hasOrigin = origin != null,
        isSavedMessages = preview?.isSavedMessages == true,
        isChannel = preview?.isChannel == true,
        isGroup = preview?.isGroup == true,
        isProviderTrack = isProviderTrack
    )
    val generic = when (kind) {
        PlaybackSourceKind.Provider -> stringResource(R.string.player_source_provider_yandex)
        PlaybackSourceKind.Local -> stringResource(R.string.player_source_local)
        PlaybackSourceKind.SavedMessages -> stringResource(R.string.player_source_saved)
        PlaybackSourceKind.Channel -> stringResource(R.string.player_source_channel)
        PlaybackSourceKind.Group -> stringResource(R.string.player_source_group)
        PlaybackSourceKind.Chat -> stringResource(R.string.player_source_chat)
    }
    val title = preview?.title?.trim().orEmpty()
    val text = when (kind) {
        PlaybackSourceKind.Local, PlaybackSourceKind.SavedMessages, PlaybackSourceKind.Provider -> generic
        PlaybackSourceKind.Channel ->
            listOf(generic, title).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { generic }
        PlaybackSourceKind.Group ->
            listOf(generic, title).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { generic }
        PlaybackSourceKind.Chat -> title.ifBlank { generic }
    }
    if (radio != null && kind == PlaybackSourceKind.Provider) {
        // A radio names itself: its title takes the small top line, what it was built from goes below.
        return PlaybackSourceLabel(text = radio.subtitle, kind = kind, canOpen = false, caption = radio.title, isRadio = true)
    }
    return PlaybackSourceLabel(text = text, kind = kind, canOpen = origin != null)
}
