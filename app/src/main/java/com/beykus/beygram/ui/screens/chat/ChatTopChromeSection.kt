package com.beykus.beygram.ui.screens.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.ChatTopPanelLayout
import com.beykus.beygram.data.appearance.MessageAnimationConfig
import com.beykus.beygram.data.appearance.MessageAnimationPreset
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.data.settings.AppLocale
import com.beykus.beygram.data.settings.ChatOverridesStore
import com.beykus.beygram.data.settings.ForumNavigationMode
import com.beykus.beygram.data.settings.TranslationSettingsStore
import com.beykus.beygram.data.settings.translationTargetLanguage
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.deeplink.copyableMessageLinks
import com.beykus.beygram.domain.model.*
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.domain.search.appendDistinctBy
import com.beykus.beygram.domain.search.isCurrentChatSearch
import com.beykus.beygram.domain.search.nextChatSearchCursor
import com.beykus.beygram.playback.CoexistenceAction
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackQueueSource
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.GlassNotice
import com.beykus.beygram.ui.components.LocalWindowLayout
import com.beykus.beygram.ui.components.NoticeTone
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.noticeIconTint
import com.beykus.beygram.ui.design.ComposerVariant
import com.beykus.beygram.ui.design.GlassEdge
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.HairlineEdge
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.SurfaceTreatment
import com.beykus.beygram.ui.design.TopBarVariant
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.signatureChrome
import com.beykus.beygram.ui.design.squareSendButton
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.fadeEnter
import com.beykus.beygram.ui.motion.fadeExit
import com.beykus.beygram.ui.motion.motionEntrance
import com.beykus.beygram.ui.motion.rememberMotionInstant
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.motion.scrollToItemRespectingMotion
import com.beykus.beygram.ui.screens.music.AddToPlaylistSheet
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import com.beykus.beygram.ui.screens.playback.PlayerExpansion
import com.beykus.beygram.ui.screens.playback.receiptsAllowedOf
import com.beykus.beygram.ui.text.resolve
import com.beykus.beygram.ui.text.userMessage
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The top chrome of the chat screen (#1238 A-3), moved out of ChatScreen without a behaviour change: the header row
 * (selection bar, search bar or chat header), the forum topic strip, the now-playing strip, the pinned-messages bar
 * and the floating panel capsule. ChatScreen still owns every piece of state; this file only lays it out, and each
 * write goes back through a named event lambda.
 */
internal data class ChatTopChromeState(
    val chat: ChatPreview,
    val info: ProfileInfo?,
    val lastSeenStyle: LastSeenStyle,
    val observeFile: (Int) -> StateFlow<MediaFileState>,
    val forumTopicTitle: String?,
    val observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>,
    val forumTopic: ForumTopic?,
    val profileTransition: com.beykus.beygram.ui.motion.ChatProfileHeaderSource?,
    val hasUnread: Boolean,
    val secretChat: SecretChatDetails?,
    val pinnedBelow: Boolean,
    val showBack: Boolean,
    val compact: Boolean,
    val pinnedCount: Int,
    val forumNavigationMode: ForumNavigationMode?,
    val forumAllMessages: Boolean,
    val selectionMode: Boolean,
    val selectionCount: Int,
    val selectionBusy: Boolean,
    val selectionError: String?,
    val canCopy: Boolean,
    val canSave: Boolean,
    val searching: Boolean,
    val searchQuery: String,
    val searchFilter: ChatSearchFilter,
    val searchSenders: List<ChatSearchSender>,
    val topicStrip: (@Composable () -> Unit)?,
    val showNowPlaying: Boolean
)

/** Header row, topic strip and now-playing strip: the first part of the top chrome's pane. */
@Composable
internal fun ChatTopChromeBar(
    state: ChatTopChromeState,
    onSelectionClose: () -> Unit,
    onSelectionMore: (() -> Unit)?,
    onSelectionForward: () -> Unit,
    onSelectionDelete: () -> Unit,
    onSelectionCopy: () -> Unit,
    onSelectionSave: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchFilterChange: (ChatSearchFilter) -> Unit,
    onSearchClose: () -> Unit,
    onBack: () -> Unit,
    onChatInfo: () -> Unit,
    onSearch: () -> Unit,
    onDownloadFile: (Int) -> Unit,
    onSelectMessages: () -> Unit,
    onMarkUnread: () -> Unit,
    onJumpUnread: () -> Unit,
    onScheduled: () -> Unit,
    onChatSettings: () -> Unit,
    onDictationSettings: (() -> Unit)?,
    onStatistics: (() -> Unit)?,
    onExport: () -> Unit,
    onPinnedHeaderMeasured: (Rect?) -> Unit,
    onOpenPinned: () -> Unit,
    onForumNavigationMode: ((ForumNavigationMode) -> Unit)?
) {
    if (state.selectionMode) SelectionActionBar(
        count = state.selectionCount,
        busy = state.selectionBusy,
        error = state.selectionError,
        canCopy = state.canCopy,
        canSave = state.canSave,
        onClose = onSelectionClose,
        onMore = onSelectionMore,
        onForward = onSelectionForward,
        onDelete = onSelectionDelete,
        onCopy = onSelectionCopy,
        onSave = onSelectionSave
    ) else if (state.searching) ChatSearchBar(
        query = state.searchQuery,
        onQueryChange = onSearchQueryChange,
        filter = state.searchFilter,
        senders = state.searchSenders,
        onFilterChange = onSearchFilterChange,
        onClose = onSearchClose
    ) else ChatTopBar(
        state.chat, state.info, state.lastSeenStyle, onBack, onChatInfo, onSearch,
        state.observeFile, onDownloadFile, state.forumTopicTitle,
        observeCustomEmoji = state.observeCustomEmoji,
        forumTopic = state.forumTopic,
        profileTransition = state.profileTransition,
        hasUnread = state.hasUnread,
        onSelectMessages = onSelectMessages,
        onMarkUnread = onMarkUnread,
        onJumpUnread = onJumpUnread,
        onScheduled = onScheduled,
        onChatSettings = onChatSettings,
        onDictationSettings = onDictationSettings,
        onStatistics = onStatistics,
        onExport = onExport,
        secretChat = state.secretChat,
        pinnedBelow = state.pinnedBelow,
        showBack = state.showBack,
        compact = state.compact,
        pinnedCount = state.pinnedCount,
        onPinnedHeaderMeasured = onPinnedHeaderMeasured,
        onOpenPinned = onOpenPinned,
        forumNavigationMode = state.forumNavigationMode,
        onForumNavigationMode = onForumNavigationMode,
        forumAllMessages = state.forumAllMessages
    )
    // The forum's Tabs strip sits under the header. Search and selection own that band while they are open.
    val topicStrip = state.topicStrip
    if (!state.selectionMode && !state.searching && topicStrip != null) topicStrip()
    // Keep playback accessible below the chat header, not between messages and the composer.
    // The input/IME and reply controls should remain adjacent to the message list.
    // In the split layout the player already lives under the list on the left, so the chat has no strip of its own.
    if (state.showNowPlaying) NowPlayingBar(compact = true)
}

/**
 * The pinned-messages bar. It derives the oldest message on screen itself, so a scroll re-reads only this node and
 * not the whole chat screen. ChatScreen calls it from the header pane and from the floating panels.
 */
@Composable
internal fun ChatTopPinnedBar(
    pinnedChrome: ChatPinnedChromeState,
    conversation: ConversationRepository,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    listState: LazyListState,
    messageListItems: List<ChatMessageListItem>,
    coveredByChrome: () -> Pair<Int, Int>,
    showPinnedBar: Boolean,
    floating: Boolean,
    sharedSurface: Boolean,
    onOpen: (ChatMessage) -> Unit,
    onHideBar: () -> Unit,
    onUnpin: (ChatMessage) -> Unit
) {
    // The boundary must reflect what the reader really sees: rows fully hidden behind the overlapping chrome do
    // not pick the pin, and fast scrolling stays stable because partially visible rows still count.
    val visibleOldestPinnedBoundary by remember(listState, messageListItems) {
        derivedStateOf {
            var oldest: Long? = null
            val layout = listState.layoutInfo
            val (coveredTop, coveredBottom) = coveredByChrome()
            for (item in layout.visibleItemsInfo) {
                // Reverse list: the lower offsets are under the composer/system area, the higher under the header.
                if (chatVisibleItemHeight(item.offset, item.size, layout.viewportStartOffset, layout.viewportEndOffset, coveredTop, coveredBottom) == 0) continue
                val messages = messageListItems.getOrNull(item.index)?.messages ?: continue
                for (message in messages) if (oldest == null || message.id < oldest) oldest = message.id
            }
            oldest
        }
    }
    if (showPinnedBar) PinnedMessagesBar(
        state = pinnedChrome.messages,
        conversation = conversation,
        observeFile = observeFile,
        visibleOldestMessageId = visibleOldestPinnedBoundary,
        onOpen = onOpen,
        onOpenList = pinnedChrome::openList,
        onOpenListFromPreview = pinnedChrome::openListFromPreview,
        hiddenPreviewId = pinnedChrome.previewSource?.id?.takeIf { pinnedChrome.isListOpen },
        onPreviewMeasured = { pinnedChrome.livePreview = it },
        onHideBar = onHideBar,
        onUnpin = onUnpin,
        onRowShownChange = { pinnedChrome.previewShown = it },
        floating = floating,
        sharedSurface = sharedSurface
    )
}

/** The floating panels: the player and the pinned bar, laid out by the chosen top-panel placement. */
@Composable
internal fun ChatTopChromeFloating(
    topPanels: ChatTopPanelLayout,
    pinInHeader: Boolean,
    showChatPlayer: Boolean,
    pinnedBar: @Composable () -> Unit
) {
    when (topPanels) {
        ChatTopPanelLayout.Current -> if (!pinInHeader) pinnedBar()
        ChatTopPanelLayout.Separate -> {
            if (showChatPlayer) Box(Modifier.fillMaxWidth().chatTopPanelSpacing()) {
                NowPlayingBar(floatingDock = true, compact = true)
            }
            pinnedBar()
        }
        ChatTopPanelLayout.Combined -> ChatTopPanelCapsule(showChatPlayer, pinnedBar)
    }
}
