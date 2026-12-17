package com.beykus.beygram.ui.screens.profile

import android.widget.Toast
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionInstant
import com.beykus.beygram.ui.motion.rememberMotionSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.media.AutoDownloadNetworkStatus
import com.beykus.beygram.data.settings.AutoDownloadSettingsStore
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.deeplink.yandexMusicEntityLink
import com.beykus.beygram.deeplink.yandexMusicNativeReady
import com.beykus.beygram.domain.model.AutoDownloadRequest
import com.beykus.beygram.domain.model.ChatHistory
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import kotlinx.coroutines.flow.MutableStateFlow
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.domain.model.ForumTopic
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessageSearchPage
import com.beykus.beygram.domain.model.SharedCounts
import com.beykus.beygram.domain.model.SharedMediaKind
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.validTextEntities
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.playback.PlaybackQueueSource
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.playbackItem
import com.beykus.beygram.playback.playbackKey
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import com.beykus.beygram.ui.screens.playback.rememberMusicCardPlayback
import com.beykus.beygram.ui.screens.chat.ForwardChatDialog
import com.beykus.beygram.ui.screens.chat.ForwardTarget
import com.beykus.beygram.ui.screens.chat.LocalMediaImage
import com.beykus.beygram.ui.screens.chat.LocalAutoDownloadFile
import com.beykus.beygram.ui.screens.chat.MediaViewer
import com.beykus.beygram.ui.screens.chat.MediaViewerActions
import com.beykus.beygram.ui.screens.chat.MediaViewerItem
import com.beykus.beygram.ui.screens.chat.MediaViewerPolicy
import com.beykus.beygram.ui.screens.chat.MessageRights
import com.beykus.beygram.ui.screens.chat.SharedMediaWindow
import com.beykus.beygram.ui.screens.chat.duration
import com.beykus.beygram.ui.screens.chat.formatMediaSize
import com.beykus.beygram.ui.screens.chat.formatSearchDate
import com.beykus.beygram.ui.screens.chat.openExternalMedia
import com.beykus.beygram.ui.screens.chat.safeMessageUrl
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal const val GRID_COLUMNS = 3
private const val GRID_PREVIEW_PX = 256
/** Сколько ячеек или строк остаётся до конца вкладки, когда следующая страница уже нужна. */
private const val PREFETCH_CELLS = 12

/** Сколько превью греем за каждым краем видимой части сетки, чтобы при прокрутке они уже были готовы. */
private const val PREFETCH_NEIGHBOURS = 6
internal const val PREFETCH_ROWS = 6

/** Do not silently retry a failed page; preserve its cursor for explicit retry. */
internal fun shouldAutoLoadSharedMediaPage(nearEnd: Boolean, hasOlder: Boolean, loading: Boolean, error: String?): Boolean =
    nearEnd && hasOlder && !loading && error == null
private const val PAGER_SCREEN_FRACTION = 0.7f
private val PAGER_MIN_HEIGHT = 360.dp
/** Personal/group chat profiles show the same media kinds; the tab bar scrolls on narrow screens. */
internal val chatSharedKinds: List<SharedMediaKind> = SharedMediaKind.entries

/**
 * Profile attachment pages share one retained set of windows. Hosts may place the section's
 * controls before other profile details and keep the result surface at the original position.
 */
@Composable
internal fun SharedMediaSection(
    chatId: Long, counts: SharedCounts?, load: suspend (SharedMediaKind, Long, Boolean) -> Result<MessageSearchPage>,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, confirmExport: suspend (Long) -> Boolean,
    messageRights: suspend (Long) -> MessageCapabilities?, forwardMessage: suspend (Long, Long) -> Result<Unit>, chats: List<ChatPreview>,
    onContentOpened: (Long) -> Unit, onOpenMessage: (messageId: Long, forumTopicId: Long) -> Unit,
    /** Repository-backed automatic download for the shared-media viewer. */
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    protectedContent: Boolean? = null,
    access: ProfileAttachmentAccess = ProfileAttachmentAccess.fromProtected(protectedContent),
    /** Opens a Yandex Music link natively; null keeps the link in the browser. */
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null,
    loadForwardTopics: (suspend (Long) -> Result<List<ForumTopic>?>)? = null,
    forwardToTopic: (suspend (Long, Long, Long) -> Result<Unit>)? = null,
    recipientRepository: TelegramRepository? = null,
    showAttachmentTabs: Boolean = true,
    selectedKind: SharedMediaKind? = null,
    onSelectKind: ((SharedMediaKind) -> Unit)? = null,
    compactAttachmentTabs: Boolean = false,
) {
    val mediaAccess = if (protectedContent == true) ProfileAttachmentAccess.Protected else access
    val palette = beyGramPalette()
    val accountId = LocalPlaybackAccountId.current
    val tabs = key(chatId, accountId, mediaAccess) { rememberSharedMediaWindows(chatId, load) }
    // Retry/paging jobs are retired with the old window; a saved callback cannot act on a newly authorized window.
    val scope = key(tabs) { rememberCoroutineScope() }
    val currentTabs by rememberUpdatedState(tabs)
    val currentAccess by rememberUpdatedState(mediaAccess)
    var localKind by rememberSaveable(accountId, chatId) { mutableStateOf<SharedMediaKind?>(null) }
    // A non-null callback chooses the external owner, even when its selection explicitly is null.
    val activeKind = if (onSelectKind != null) selectedKind else localKind
    // Удаления и новые сообщения приходят из репозитория событиями, без опроса: открытые вкладки обновляются по ним.
    val deletedFlow = remember(chatId, recipientRepository) {
        recipientRepository?.observeDeletedMessages(chatId) ?: MutableStateFlow(emptySet<Long>())
    }
    val deletedIds by deletedFlow.collectAsStateWithLifecycle()
    LaunchedEffect(tabs, deletedIds) { tabs.values.forEach { it.removeDeleted(deletedIds) } }
    val historyFlow = remember(chatId, recipientRepository) {
        recipientRepository?.observeChatHistory(chatId) ?: MutableStateFlow(ChatHistory())
    }
    val history by historyFlow.collectAsStateWithLifecycle()
    val latestMessageId = history.messages.maxOfOrNull { it.id } ?: 0L
    LaunchedEffect(tabs, latestMessageId) {
        if (mediaAccess.allowsInline && latestMessageId != 0L) tabs.values.forEach { it.refreshNewer() }
    }
    val openMessage: (Long) -> Unit = { id -> onOpenMessage(id, tabs.topicOf(id)) }
    // Do not compose any page before an explicit selection. Each tab retains its own scroll state.
    val scroll = rememberSharedMediaScrollStates(chatId)
    val pagerHeight = (LocalConfiguration.current.screenHeightDp * PAGER_SCREEN_FRACTION).dp.coerceAtLeast(PAGER_MIN_HEIGHT)
    var viewing by remember(accountId, chatId, mediaAccess) { mutableStateOf<Long?>(null) }
    fun loadMore(kind: SharedMediaKind, window: SharedMediaWindow) {
        if (currentAccess != ProfileAttachmentAccess.Unknown && currentTabs[kind] === window) {
            scope.launch {
                if (currentAccess != ProfileAttachmentAccess.Unknown && currentTabs[kind] === window) window.loadOlder()
            }
        }
    }

    if (showAttachmentTabs) {
        if (!compactAttachmentTabs) {
            Text(stringResource(R.string.profile_shared_header), color = palette.textSecondary, fontSize = 11.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp))
        }
        ProfileAttachmentTabs(chatSharedKinds, activeKind, counts, onSelect = { kind ->
            if (onSelectKind != null) onSelectKind(kind) else localKind = kind
        }, compact = compactAttachmentTabs)
    }
    if (activeKind != null) {
        if (mediaAccess == ProfileAttachmentAccess.Unknown) {
            Text(stringResource(R.string.profile_sections_open_in_chat), color = palette.textSecondary, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
        } else {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(pagerHeight)) {
                val activeWindow = tabs.getValue(activeKind)
                SharedMediaPageContent(activeKind, chatId, activeWindow, onMore = { loadMore(activeKind, activeWindow) },
                    observeFile = observeFile, downloadFile = downloadFile, confirmExport = confirmExport, onContentOpened = onContentOpened,
                    onOpenMedia = { messageId -> viewing = messageId }, onOpenMessage = openMessage, autoDownloadFile = autoDownloadFile,
                    access = mediaAccess, onOpenMessageEntity = onOpenMessageEntity, scroll = scroll)
            }
        }
    }

    SharedMediaViewer(media = tabs.getValue(SharedMediaKind.Media), viewing = viewing, onViewing = { viewing = it }, access = mediaAccess,
        chatId = chatId,
        observeFile = observeFile, downloadFile = downloadFile, onOpenMessage = openMessage,
        confirmExport = confirmExport, messageRights = messageRights, forwardMessage = forwardMessage, chats = chats,
        onContentOpened = onContentOpened, autoDownloadFile = autoDownloadFile,
        loadForwardTopics = loadForwardTopics, forwardToTopic = forwardToTopic, recipientRepository = recipientRepository)
}

/** A forum message opens in its own topic, not in the topic list. */
internal fun Map<SharedMediaKind, SharedMediaWindow>.topicOf(messageId: Long): Long =
    values.firstNotNullOfOrNull { window -> window.messages.firstOrNull { it.id == messageId } }?.forumTopicId ?: 0L

/** Окна вкладок по видам вложений. Новые создаются только при смене чата и переживают пересборку экрана. */
@Composable
internal fun rememberSharedMediaWindows(
    chatId: Long, load: suspend (SharedMediaKind, Long, Boolean) -> Result<MessageSearchPage>
): Map<SharedMediaKind, SharedMediaWindow> {
    val context = LocalContext.current
    val accountId = LocalPlaybackAccountId.current
    // Retained playback queues must not accidentally use another chat's callback after navigation.
    val scopedLoad = remember(chatId, accountId) { mutableStateOf(load) }
    SideEffect { scopedLoad.value = load }
    return remember(chatId, accountId) {
        SharedMediaKind.entries.associateWith { kind ->
            SharedMediaWindow(
                load = { from, newer ->
                    currentCoroutineContext().ensureActive()
                    val result = scopedLoad.value(kind, from, newer)
                    // Some repository adapters return a Result even as the owning profile is disposed.
                    currentCoroutineContext().ensureActive()
                    result
                },
                failure = { error -> error.userMessage(context, R.string.profile_shared_load_failed) }
            )
        }
    }
}

/** Просмотрщик фото и видео из вкладки «Медиа». Листает загруженное; секретные открываются в чате, где есть все проверки. */
@Composable
internal fun SharedMediaViewer(
    media: SharedMediaWindow, viewing: Long?, onViewing: (Long?) -> Unit,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, onOpenMessage: (Long) -> Unit,
    confirmExport: suspend (Long) -> Boolean = { false }, messageRights: suspend (Long) -> MessageCapabilities? = { null },
    forwardMessage: suspend (Long, Long) -> Result<Unit> = { _, _ -> Result.failure(IllegalStateException()) }, chats: List<ChatPreview> = emptyList(),
    onContentOpened: (Long) -> Unit = {},
    chatId: Long = 0L,
    /** Repository-backed automatic download; keeps viewer preview/full requests cancellable by policy. */
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    loadForwardTopics: (suspend (Long) -> Result<List<ForumTopic>?>)? = null,
    forwardToTopic: (suspend (Long, Long, Long) -> Result<Unit>)? = null,
    recipientRepository: TelegramRepository? = null,
    access: ProfileAttachmentAccess = ProfileAttachmentAccess.Unknown,
) {
    val currentAccess by rememberUpdatedState(access)
    if (!access.allowsInline) {
        LaunchedEffect(viewing) { if (viewing != null) onViewing(null) }
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentRights by rememberUpdatedState(messageRights)
    var viewerRights by remember(media) { mutableStateOf<MessageRights?>(null) }
    var forwardId by remember(media) { mutableStateOf<Long?>(null) }
    var forwardBusy by remember(media) { mutableStateOf(false) }
    var forwardError by remember(media) { mutableStateOf<String?>(null) }
    val selected = viewing
    val pages = media.messages.mapNotNull { message ->
        message.media?.takeIf { access.allowsInlineMessage(message) }
            ?.let { MediaViewerItem(message.id, it, chatId = chatId.takeIf { id -> id > 0L }) }
    }
    // Права на сообщение нужны кнопкам просмотрщика: сохранение и пересылка показываются, только если Telegram их разрешает.
    val selectionEligible = selected != null && pages.any { it.messageId == selected }
    LaunchedEffect(selected, selectionEligible) {
        viewerRights = if (selected == null || !selectionEligible) null
            else currentRights(selected)?.takeIf { currentAccess.allowsInline }?.let { MessageRights(selected, it) }
    }
    val viewedRights = selected?.let { MediaViewerPolicy.rightsFor(it, viewerRights) }
    if (selected != null && selectionEligible) MediaViewer(
        pages = pages, selectedId = selected,
        onSelect = { id ->
            onViewing(id)
            scope.launch { if (currentAccess.allowsInline) media.loadNear(id) { currentAccess.allowsInlineMessage(it) } }
        },
        observeFile = observeFile,
        downloadFile = { id -> if (currentAccess.allowsInline) downloadFile(id) },
        autoDownloadFile = autoDownloadFile?.let { download -> { request -> if (currentAccess.allowsInline) download(request) } },
        onViewed = { id -> if (currentAccess.allowsInline) onContentOpened(id) }, onClose = { onViewing(null) },
        // Сохранение заново проверяет право на сообщение перед каждым действием, как строки списка.
        canExport = viewedRights?.canSave == true,
        confirmExport = { id -> currentAccess.allowsInline && confirmExport(id) && currentAccess.allowsInline },
        actions = if (viewedRights?.canForward == true) MediaViewerActions(
            canForward = true, canEdit = false, canDelete = false,
            onForward = { if (currentAccess.allowsInline) { forwardId = selected; onViewing(null) } }, onEdit = {}, onDelete = {}
        ) else null,
        onShowInChat = { messageId -> onViewing(null); onOpenMessage(messageId) }
    )
    forwardId?.let { id ->
        var retryBlocked by remember(id) { mutableStateOf(false) }
        ForwardChatDialog(
            chats, forwardBusy, forwardError, observeFile, downloadFile, allowComment = false,
            previewText = stringResource(R.string.share_forward_message_count, 1),
            previewMedia = media.messages.firstOrNull { it.id == id && currentAccess.allowsInlineMessage(it) }?.media,
            retryBlocked = retryBlocked,
            loadTopics = loadForwardTopics.takeIf { forwardToTopic != null },
            recipientRepository = recipientRepository,
            onSend = { targets, _ ->
                forwardBusy = true; forwardError = null
                val failed = mutableListOf<ForwardTarget>()
                var lastError: String? = null
                try {
                    targets.forEach { target ->
                        val eligible = currentAccess.allowsInline &&
                            media.messages.any { it.id == id && currentAccess.allowsInlineMessage(it) } &&
                            currentRights(id)?.canForward == true && currentAccess.allowsInline
                        val result = when {
                            !eligible -> Result.failure(IllegalStateException(context.getString(R.string.chat_forward_failed)))
                            target.topicId == 0L -> forwardMessage(id, target.chatId)
                            else -> forwardToTopic?.invoke(id, target.chatId, target.topicId) ?: Result.failure(IllegalStateException())
                        }
                        result.onFailure {
                            failed += target
                            if (com.beykus.beygram.share.isShareOutcomeUnknown(it)) retryBlocked = true
                            lastError = it.userMessage(context, R.string.chat_forward_failed)
                        }
                    }
                } finally { forwardBusy = false }
                if (failed.isEmpty()) Toast.makeText(context, context.getString(R.string.chat_message_forwarded), Toast.LENGTH_SHORT).show()
                else forwardError = lastError
                failed
            },
            onClose = { forwardId = null; forwardError = null })
    }
}

/** Состояния прокрутки раздела: сетка «Медиа» и списки остальных вкладок. */
internal class SharedMediaScrollStates(val grid: LazyGridState, val lists: Map<SharedMediaKind, LazyListState>)

/** Состояния прокрутки живут, пока открыт чат: при смене чата они пересоздаются, чтобы не переносить позицию в другой чат. */
@Composable
internal fun rememberSharedMediaScrollStates(chatId: Long): SharedMediaScrollStates = key(chatId, LocalPlaybackAccountId.current) {
    SharedMediaScrollStates(
        grid = rememberLazyGridState(),
        lists = SharedMediaKind.entries.map { it to rememberLazyListState() }.toMap()
    )
}

@Composable
private fun SharedMediaPageContent(
    kind: SharedMediaKind, chatId: Long, tab: SharedMediaWindow, onMore: () -> Unit,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, confirmExport: suspend (Long) -> Boolean,
    onContentOpened: (Long) -> Unit, onOpenMedia: (Long) -> Unit, onOpenMessage: (Long) -> Unit,
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    access: ProfileAttachmentAccess,
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null,
    scroll: SharedMediaScrollStates
) {
    // The effect owns initial loading (not the general paging scope) and follows the exact access window.
    // Switching permission or the source chat retires this load even if the category has not changed.
    LaunchedEffect(kind, tab) { if (!tab.loaded) tab.loadOlder() }
    when {
        tab.messages.isEmpty() -> SharedMediaStatus(kind, tab, onRetry = onMore)
        kind == SharedMediaKind.Media && access.allowsInline ->
            SharedMediaGrid(tab, onMore, observeFile, downloadFile, onOpenMedia, onOpenMessage, scroll.grid)
        else -> SharedMediaList(kind, chatId, tab, onMore, observeFile, downloadFile, confirmExport, onContentOpened, onOpenMessage, autoDownloadFile, !access.allowsInline, onOpenMessageEntity,
            scroll.lists.getValue(kind))
    }
}

@Composable
internal fun SharedMediaStatus(kind: SharedMediaKind, tab: SharedMediaWindow, onRetry: () -> Unit) {
    val palette = beyGramPalette()
    val error = tab.error
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        when {
            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error, color = palette.danger, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.errorAnnouncement())
                TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
            }
            // Пусто только тогда, когда дальше грузить нечего: страница без нужных вложений ещё не значит пустую вкладку.
            tab.loaded && !tab.hasOlder -> Text(stringResource(kind.emptyRes()), color = palette.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
            else -> CircularProgressIndicator(Modifier.size(28.dp), color = palette.accent, strokeWidth = 2.dp)
        }
    }
}

@Composable
internal fun SharedMediaFooter(tab: SharedMediaWindow, onRetry: () -> Unit) {
    val palette = beyGramPalette()
    val error = tab.error
    if (!tab.loading && error == null) return
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (error != null) {
            Text(error, color = palette.danger, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.errorAnnouncement())
            TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
        } else CircularProgressIndicator(Modifier.size(24.dp), color = palette.accent, strokeWidth = 2.dp)
    }
}

@Composable
private fun SharedMediaGrid(
    tab: SharedMediaWindow, onMore: () -> Unit, observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit,
    onOpenMedia: (Long) -> Unit, onOpenMessage: (Long) -> Unit, gridState: LazyGridState
) {
    val nearEnd by remember(tab) { derivedStateOf { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index >= tab.messages.size - PREFETCH_CELLS } ?: true } }
    LaunchedEffect(nearEnd, tab.messages.size, tab.hasOlder, tab.loading, tab.error) {
        if (shouldAutoLoadSharedMediaPage(nearEnd, tab.hasOlder, tab.loading, tab.error)) onMore()
    }
    val autoDownload = LocalAutoDownloadFile.current
    val visibleRange by remember(tab) {
        derivedStateOf { gridState.layoutInfo.visibleItemsInfo.let { v -> if (v.isEmpty()) -1 to -1 else v.first().index to v.last().index } }
    }
    // Соседние за краем экрана греем тем же путём, что и видимые ячейки: только по политике автозагрузки и без спойлеров.
    LaunchedEffect(visibleRange, tab.messages.size) {
        val (first, last) = visibleRange
        if (first < 0 || autoDownload == null) return@LaunchedEffect
        val reversed = tab.messages.asReversed()
        val from = (first - PREFETCH_NEIGHBOURS).coerceAtLeast(0)
        val to = (last + PREFETCH_NEIGHBOURS).coerceAtMost(reversed.lastIndex)
        for (index in from..to) {
            if (index in first..last) continue
            val message = reversed.getOrNull(index) ?: continue
            if (!ProfileAttachmentAccess.Ordinary.allowsInlineMessage(message)) continue
            val media = message.media ?: continue
            if (!shouldLoadSharedPreview(media, revealed = !media.hasSpoiler)) continue
            val thumbId = media.thumbnailFileId ?: media.fileId
            autoDownload(
                AutoDownloadRequest(
                    fileId = thumbId, kind = MediaKind.Photo, sizeBytes = observeFile(thumbId).value.size,
                    isSecret = media.isSecret, isSecretChat = media.isSecretChat, hasSpoiler = false
                )
            )
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS), state = gridState, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(tab.messages.asReversed(), key = { it.id }) { message ->
            if (!ProfileAttachmentAccess.Ordinary.allowsInlineMessage(message)) {
                ProfileRestrictedAttachmentRow(message.id, onOpenMessage)
            } else message.media?.let { media ->
                SharedMediaCell(media, observeFile, downloadFile, onClick = { onOpenMedia(message.id) })
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { SharedMediaFooter(tab, onRetry = onMore) }
    }
}

@Composable
private fun SharedMediaList(
    kind: SharedMediaKind, chatId: Long, tab: SharedMediaWindow, onMore: () -> Unit,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, confirmExport: suspend (Long) -> Boolean,
    onContentOpened: (Long) -> Unit, onOpenMessage: (Long) -> Unit,
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    protectedContent: Boolean = false,
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null,
    listState: LazyListState
) {
    val shown = remember(kind, tab.messages) { tab.messages.asReversed().filter { kind == SharedMediaKind.Links || it.media != null } }
    val nearEnd by remember(tab, shown) { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index >= shown.size - PREFETCH_ROWS } ?: true } }
    LaunchedEffect(nearEnd, tab.messages.size, tab.hasOlder, tab.loading, tab.error) {
        if (shouldAutoLoadSharedMediaPage(nearEnd, tab.hasOlder, tab.loading, tab.error)) onMore()
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = 4.dp)) {
        items(shown, key = { it.id }) { message ->
            if (protectedContent) {
                ProfileRestrictedAttachmentRow(message.id, onOpenMessage)
            } else if (kind == SharedMediaKind.Music) {
                message.media?.let { SharedMusicRow(chatId, shown, message, it, observeFile, downloadFile, onOpenMessage, autoDownloadFile,
                    protectedContent = protectedContent,
                    loadOlderMusic = {
                        val known = tab.messages.mapTo(HashSet()) { it.id }
                        if (tab.hasOlder) tab.loadOlder()
                        tab.messages.filter { it.id !in known }.sortedByDescending { it.id }
                    }) }
            } else {
                SharedMediaRowItem(kind, chatId, message, observeFile, downloadFile, confirmExport, onContentOpened, onOpenMessage, onOpenMessageEntity, protectedContent)
            }
        }
        item(key = "footer") { SharedMediaFooter(tab, onRetry = onMore) }
    }
}

/** Строка списка. Ссылка может быть обычным текстом, поэтому для вкладки «Ссылки» вложение не нужно. */
@Composable
internal fun SharedMediaRowItem(
    kind: SharedMediaKind, chatId: Long, message: ChatMessage, observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit, confirmExport: suspend (Long) -> Boolean, onContentOpened: (Long) -> Unit,
    onOpenMessage: (Long) -> Unit,
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null,
    protectedContent: Boolean = true
) {
    if (protectedContent || message.isViewOnce || message.media?.let { it.isSecret || it.isSecretChat } == true) {
        ProfileRestrictedAttachmentRow(message.id, onOpenMessage)
        return
    }
    val you = stringResource(R.string.search_you)
    val meta = listOf(if (message.isOutgoing) you else message.senderName, formatSearchDate(message.dateSeconds)).filter { it.isNotBlank() }.joinToString(" · ")
    when (kind) {
        SharedMediaKind.Files -> message.media?.let { SharedFileRow(message, it, meta, observeFile, downloadFile, confirmExport, onContentOpened, onOpenMessage) }
        SharedMediaKind.Links -> SharedLinkRow(message, meta, onOpenMessage, onOpenMessageEntity)
        SharedMediaKind.Voice -> message.media?.let { SharedVoiceRow(chatId, message, it, meta, observeFile, downloadFile, onContentOpened, onOpenMessage, protectedContent) }
        SharedMediaKind.Media -> Unit
        // Playlist rows are handled by both group and personal profile containers.
        SharedMediaKind.Music -> Unit
    }
}

@Composable
private fun SharedFileRow(
    message: ChatMessage, media: MessageMedia, meta: String, observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit, confirmExport: suspend (Long) -> Boolean, onContentOpened: (Long) -> Unit,
    onOpenMessage: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file by remember(media.fileId) { observeFile(media.fileId) }.collectAsStateWithLifecycle()
    val title = media.fileName.ifBlank { stringResource(R.string.media_kind_file) }
    SharedRow(
        Icons.Rounded.InsertDriveFile, title, listOf(formatMediaSize(file.size), meta).filter { it.isNotBlank() }.joinToString(" · "),
        onClick = {
            when (val action = sharedRowAction(media, file.localPath)) {
                SharedRowAction.ShowInChat -> onOpenMessage(message.id)
                SharedRowAction.Download -> downloadFile(media.fileId)
                // Открыть в другом приложении значит передать файл наружу, поэтому право на сообщение проверяем при каждом открытии.
                is SharedRowAction.Open -> scope.launch {
                    val error = if (confirmExport(message.id)) openExternalMedia(context, action.path, media.mimeType) else context.getString(R.string.media_export_denied)
                    // Открытый файл отмечается просмотренным, как в просмотрщике чата; отказ показываем сообщением.
                    if (error == null) onContentOpened(message.id) else Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }
            }
        },
        onShowInChat = { onOpenMessage(message.id) }
    )
}

/** Голосовое играет на месте в общем плеере; сообщение передаём, чтобы мини-плеер мог открыть его в чате. */
@Composable
private fun SharedVoiceRow(
    chatId: Long, message: ChatMessage, media: MessageMedia, meta: String, observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit, onContentOpened: (Long) -> Unit, onOpenMessage: (Long) -> Unit,
    protectedContent: Boolean
) {
    val context = LocalContext.current
    val accountId = LocalPlaybackAccountId.current
    val file by remember(media.fileId) { observeFile(media.fileId) }.collectAsStateWithLifecycle()
    val label = stringResource(R.string.media_kind_voice)
    SharedRow(
        Icons.Rounded.Mic, label + " · " + duration(media.durationSeconds), meta,
        onClick = {
            if (protectedContent || message.isViewOnce || media.isSecretChat) {
                onOpenMessage(message.id)
                return@SharedRow
            }
            when (val action = sharedRowAction(media, file.localPath)) {
                SharedRowAction.ShowInChat -> onOpenMessage(message.id)
                SharedRowAction.Download -> downloadFile(media.fileId)
                is SharedRowAction.Open -> {
                    val state = PlaybackEngine.speechState.value
                    val origin = PlaybackOrigin(chatId, message.id, accountId)
                    // Голосовое отмечаем прослушанным, когда плеер сообщит о старте, как в пузыре чата. Пауза не отмечает.
                    val pausing = state.item?.key == media.playbackKey(accountId, origin) && state.playing
                    val onStarted = if (pausing) null else ({ onContentOpened(message.id) })
                    PlaybackEngine.toggle(context, media.playbackItem(action.path, label, origin, accountId = accountId), onStarted)
                }
            }
        },
        onShowInChat = { onOpenMessage(message.id) }
    )
}

/**
 * Трек вкладки «Музыка». Нажатие ставит в общий плеер всю вкладку по порядку показа, поэтому следующий трек играет сам.
 * В очередь попадают и ещё не скачанные треки: общий плеер лениво разрешает их путь и предзагружает только 1–2 следующих.
 */
@Composable
internal fun SharedMusicRow(
    chatId: Long, tracks: List<ChatMessage>, message: ChatMessage, media: MessageMedia,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, onOpenMessage: (Long) -> Unit,
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    loadOlderMusic: (suspend () -> List<ChatMessage>)? = null,
    protectedContent: Boolean = true
) {
    if (protectedContent || !ProfileAttachmentAccess.Ordinary.allowsInlineMessage(message)) {
        ProfileRestrictedAttachmentRow(message.id, onOpenMessage)
        return
    }
    val context = LocalContext.current
    val accountId = LocalPlaybackAccountId.current
    val palette = beyGramPalette()
    val automaticDownload = autoDownloadFile ?: LocalAutoDownloadFile.current
    val file by remember(media.fileId) { observeFile(media.fileId) }.collectAsStateWithLifecycle()
    val label = stringResource(R.string.media_kind_audio)
    val you = stringResource(R.string.search_you)
    val meta = listOf(if (message.isOutgoing) you else message.senderName, formatSearchDate(message.dateSeconds)).filter { it.isNotBlank() }.joinToString(" · ")
    val title = media.title.ifBlank { media.fileName.ifBlank { label } }
    val origin = remember(chatId, message.id, accountId) { PlaybackOrigin(chatId, message.id, accountId) }
    val playbackKey = remember(media.fileId, accountId, origin) { media.playbackKey(accountId, origin) }
    val card = rememberMusicCardPlayback(playbackKey)
    val statusLabel = when {
        card.failed -> stringResource(R.string.music_card_failed)
        card.ended -> stringResource(R.string.music_card_ended)
        card.playing -> stringResource(R.string.music_card_playing)
        card.buffering -> stringResource(R.string.music_card_buffering)
        card.isCurrent -> stringResource(R.string.music_card_paused)
        else -> ""
    }
    val details = listOf(
        media.performer,
        if (media.durationSeconds > 0) duration(media.durationSeconds) else "",
        meta,
        statusLabel
    ).filter { it.isNotBlank() }.joinToString(" · ")
    SharedRow(
        Icons.Rounded.MusicNote, title, details,
        onClick = {
            when (val action = sharedRowAction(media, file.localPath)) {
                SharedRowAction.ShowInChat -> onOpenMessage(message.id)
                else -> {
                    // Текущий трек берём с путём из нажатия: его файл мог только что скачаться, а состояние ещё не дошло.
                    val path = (action as? SharedRowAction.Open)?.path.orEmpty()
                    val current = media.playbackItem(
                        path, label, origin,
                        accountId = accountId,
                        sizeBytes = file.size,
                        viewOnce = message.isViewOnce
                    )
                    if (protectedContent || current.systemPrivate) {
                        PlaybackEngine.toggle(context, current.copy(secret = true))
                        return@SharedRow
                    }
                    val queue = tracks.mapNotNull { track ->
                        if (track.id == message.id) current
                        else musicTrack(track, chatId, observeFile, label, accountId)
                    }
                    val index = queue.indexOfFirst { it.origin?.messageId == message.id }
                    if (index >= 0) {
                        PlaybackEngine.playQueue(
                            context,
                            queue,
                            index,
                            PlaybackQueueSource(accountId, observeFile, downloadFile, automaticDownload,
                                loadMore = loadOlderMusic?.let { loader ->
                                    suspend {
                                        loader().mapNotNull { track -> musicTrack(track, chatId, observeFile, label, accountId) }
                                    }
                                })
                        )
                    }
                }
            }
        },
        onShowInChat = { onOpenMessage(message.id) },
        leading = {
            TrackArtwork(
                artworkPath = null,
                audioPath = file.localPath,
                modifier = Modifier.size(44.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 20.dp,
                cornerRadius = 10.dp,
                border = palette.divider.copy(alpha = 0.55f)
            )
        }
    )
}

/** Трек очереди: скачанный файл или ещё не скачанный TDLib-файл, который плеер загрузит по требованию. */
private fun musicTrack(message: ChatMessage, chatId: Long, observeFile: (Int) -> StateFlow<MediaFileState>, label: String, accountId: String): PlaybackItem? {
    if (message.isViewOnce) return null
    val media = message.media?.takeUnless { it.isSecret || it.isSecretChat } ?: return null
    if (media.kind != MediaKind.Audio) return null
    val file = observeFile(media.fileId).value
    return media.playbackItem(
        file.localPath.orEmpty(), label, PlaybackOrigin(chatId, message.id, accountId),
        accountId = accountId,
        sizeBytes = file.size
    )
}

/** Ссылка открывается с той же проверкой адреса, что и в тексте сообщения. */
@Composable
private fun SharedLinkRow(message: ChatMessage, meta: String, onOpenMessage: (Long) -> Unit, onOpenMessageEntity: ((MessageEntityLink) -> Unit)?) {
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val link = sharedLinkTitle(message)
    val underSpoiler = sharedLinkUnderSpoiler(message)
    // Адрес под спойлером прячем, как в тексте сообщения: нажатие на заголовок его раскрывает.
    var revealed by remember(message.id) { mutableStateOf(false) }
    val hidden = underSpoiler && !revealed
    SharedRow(
        Icons.Rounded.Link, if (hidden) stringResource(R.string.profile_shared_spoiler) else link, meta,
        onClick = {
            // Ссылку под спойлером открываем только в чате: там она появляется после нажатия, как в тексте сообщения.
            if (underSpoiler) onOpenMessage(message.id) else {
                val safe = safeMessageUrl(link)
                val yandexLink = safe?.let { yandexMusicEntityLink(it) }
                if (yandexLink != null && onOpenMessageEntity != null && yandexMusicNativeReady(context)) {
                    onOpenMessageEntity(yandexLink)
                } else if (safe == null || runCatching { uri.openUri(safe) }.isFailure) {
                    Toast.makeText(context, R.string.chat_link_failed, Toast.LENGTH_SHORT).show()
                }
            }
        },
        onShowInChat = { onOpenMessage(message.id) },
        onTitleClick = if (hidden) ({ revealed = true }) else null
    )
}

@Composable
private fun SharedRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onShowInChat: () -> Unit,
    onTitleClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val palette = beyGramPalette()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { leading() }
        } else {
            Icon(icon, null, tint = palette.accentInk, modifier = Modifier.size(44.dp).background(palette.accentSoft, CircleShape).padding(11.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            // Заголовок со спойлером раскрывается нажатием на сам заголовок, остальная строка по-прежнему ведёт в чат.
            val titleModifier = if (onTitleClick != null) Modifier.clickable(role = Role.Button, onClick = onTitleClick) else Modifier
            Text(title, modifier = titleModifier, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, color = palette.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onShowInChat) { Text(stringResource(R.string.media_show_in_chat), fontSize = 13.sp, maxLines = 1) }
    }
}

/**
 * Превью грузим, только когда спойлер открыт: до этого файл на устройство не скачивается.
 * Секретные вложения и видео без миниатюры превью не имеют.
 */
internal fun shouldLoadSharedPreview(media: MessageMedia, revealed: Boolean): Boolean =
    revealed && !media.isSecret && (media.thumbnailFileId != null || media.kind == MediaKind.Photo)

/** Что делает нажатие на вложение в списке: секретное открываем в чате, ещё не скачанное сначала скачиваем, скачанное открываем. */
internal sealed class SharedRowAction {
    object ShowInChat : SharedRowAction()
    object Download : SharedRowAction()
    data class Open(val path: String) : SharedRowAction()
}

internal fun sharedRowAction(media: MessageMedia, localPath: String?): SharedRowAction = when {
    media.isSecret -> SharedRowAction.ShowInChat
    localPath == null -> SharedRowAction.Download
    else -> SharedRowAction.Open(localPath)
}

/**
 * Превью в сетке. Спойлер: первое нажатие открывает превью, второе открывает вложение, как в ленте чата.
 * Видео без превью не грузим: TDLib отдал бы весь файл, а картинки нет. Секретные вложения не грузим и не показываем.
 */
@Composable
internal fun SharedMediaCell(media: MessageMedia, observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    val thumbId = media.thumbnailFileId ?: media.fileId
    val thumb by remember(thumbId) { observeFile(thumbId) }.collectAsStateWithLifecycle()
    // У секретного вложения превью не показываем, поэтому спойлер ему не нужен: сразу открываем.
    var revealed by remember(media.fileId) { mutableStateOf(!media.hasSpoiler || media.isSecret) }
    val loadPreview = shouldLoadSharedPreview(media, revealed)
    val autoDownload = autoDownloadFile ?: LocalAutoDownloadFile.current
    val accountId = LocalPlaybackAccountId.current
    val policySettings by remember(context, accountId) {
        AutoDownloadSettingsStore.getInstance(context.applicationContext, accountId).settings
    }.collectAsStateWithLifecycle()
    val policyNetwork by AutoDownloadNetworkStatus.network.collectAsStateWithLifecycle()
    LaunchedEffect(context) { AutoDownloadNetworkStatus.ensureStarted(context) }
    LaunchedEffect(thumbId, loadPreview, thumb.size, media.isSecret, media.isSecretChat, media.hasSpoiler, policySettings, policyNetwork) {
        if (loadPreview) {
            val request = AutoDownloadRequest(
                fileId = thumbId,
                kind = MediaKind.Photo,
                sizeBytes = thumb.size,
                isSecret = media.isSecret,
                isSecretChat = media.isSecretChat,
                hasSpoiler = media.hasSpoiler && !revealed
            )
            if (autoDownload != null) autoDownload(request) else downloadFile(thumbId)
        }
    }
    val path = thumb.localPath
    // Превью мягко появляется один раз на вложение: повторный вход ячейки при скролле не анимируем заново.
    val fadeSpec = rememberMotionSpec(MotionToken.MediaExpand)
    var previewShown by remember(thumbId) { mutableStateOf(SharedPreviewFadeMemory.contains(thumbId)) }
    LaunchedEffect(thumbId, loadPreview, path) {
        if (loadPreview && path != null && !previewShown) {
            previewShown = true
            SharedPreviewFadeMemory.add(thumbId)
        }
    }
    val previewAlpha by animateFloatAsState(
        targetValue = if (previewShown) 1f else 0f,
        animationSpec = if (fadeSpec.isInstant) snap() else fadeSpec.animationSpec()
    )
    Box(
        modifier.aspectRatio(1f).clip(styledShape(4.dp)).background(palette.disabled)
            .clickable(onClick = { if (!revealed) revealed = true else onClick() }),
        contentAlignment = Alignment.Center
    ) {
        if (loadPreview && path != null) LocalMediaImage(path, Modifier.fillMaxSize().graphicsLayer { this.alpha = previewAlpha }, maxDimension = GRID_PREVIEW_PX)
        if (!revealed) Text(stringResource(R.string.profile_shared_spoiler), color = palette.textSecondary, fontSize = 11.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(4.dp))
        if (media.isSecret) Icon(Icons.Rounded.Lock, null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
        if (revealed && media.kind == MediaKind.Video && media.durationSeconds > 0) Text(
            duration(media.durationSeconds), color = Color.White, fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), styledShape(4.dp)).padding(horizontal = 4.dp)
        )
    }
}

/**
 * Какие превью уже проявились в этом процессе, по id файла. Ограничено по размеру, чтобы не расти бесконечно.
 * Синхронизировано: ячейки композируются на главном потоке, но доступ всё равно защищаем.
 */
internal object SharedPreviewFadeMemory {
    private const val LIMIT = 512
    private val faded = object : LinkedHashMap<Int, Unit>(LIMIT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Unit>?): Boolean = size > LIMIT
    }

    @Synchronized fun contains(fileId: Int): Boolean = faded.containsKey(fileId)

    @Synchronized fun add(fileId: Int) { faded[fileId] = Unit }
}

/** Адрес для строки вкладки «Ссылки»: адрес, спрятанный под текстом, или сам текст ссылки. Без ссылки показываем текст сообщения. */
internal fun sharedLinkTitle(message: ChatMessage): String {
    val link = validTextEntities(message.text, message.entities).firstOrNull { it.kind == TextStyleKind.Url }
        ?: return message.text.trim()
    return link.argument.ifEmpty { message.text.substring(link.offset, link.offset + link.length) }
}

/** Ссылка, которую скрывает спойлер: в тексте сообщения такая ссылка открывается только после нажатия на спойлер. */
internal fun sharedLinkUnderSpoiler(message: ChatMessage): Boolean {
    val entities = validTextEntities(message.text, message.entities)
    val link = entities.firstOrNull { it.kind == TextStyleKind.Url } ?: return false
    return entities.any { it.kind == TextStyleKind.Spoiler && it.offset < link.offset + link.length && link.offset < it.offset + it.length }
}


private fun SharedMediaKind.emptyRes(): Int = when (this) {
    SharedMediaKind.Media -> R.string.profile_shared_empty_media
    SharedMediaKind.Files -> R.string.profile_shared_empty_files
    SharedMediaKind.Links -> R.string.profile_shared_empty_links
    SharedMediaKind.Voice -> R.string.profile_shared_empty_voice
    SharedMediaKind.Music -> R.string.profile_shared_empty_music
}

internal fun SharedCounts.countOf(kind: SharedMediaKind): Int? = when (kind) {
    SharedMediaKind.Media -> media
    SharedMediaKind.Files -> files
    SharedMediaKind.Links -> links
    SharedMediaKind.Voice -> voice
    SharedMediaKind.Music -> music
}
