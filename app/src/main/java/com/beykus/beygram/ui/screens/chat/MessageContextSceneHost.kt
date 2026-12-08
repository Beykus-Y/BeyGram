package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.model.CustomReactionAccess
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the message may be lifted out of the timeline into the foreground context scene.
 *
 * A private chat is *wave capable* — [isWaveChat] is true for every ordinary one-to-one chat, because a BG Wave
 * invitation can arrive there — so the chat type says nothing about this message. Only the message decides: a BG Wave
 * card draws its own card (and hides its service link), and secret, protected, view-once, self-destructing, spoiler and
 * album rows keep the compact fallback.
 */
internal fun messageContextSceneEligible(
    chat: ChatPreview,
    message: ChatMessage,
    capabilities: MessageCapabilities?
): Boolean {
    if (chat.isSecret || chat.hasProtectedContent) return false
    if (!message.supportsContextScene()) return false
    // The scene copy renders text, not the wave card; it must never expose the hidden invitation link as plain text.
    if (bgWaveStateOf(message) != null) return false
    if (message.media == null) return true
    // Unknown rights make the bubble a candidate only; the presentation defers drawing until the answer.
    return capabilities == null ||
        capabilities.canForward ||
        (capabilities.canCopy && message.text.isNotBlank())
}

/**
 * Action wiring of the chat screen. Kept together so the scene host and its tests speak one contract instead of a
 * hand-copied call site.
 */
internal data class MessageContextCallbacks(
    val capabilities: MessageCapabilities?,
    val error: String?,
    val reactionOptions: List<ReactionOption>,
    val chosenReactions: Set<ReactionOption>,
    val canPin: Boolean,
    val isPinned: Boolean,
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    val onReply: () -> Unit,
    val onCopy: () -> Unit,
    val onEdit: () -> Unit,
    val onDelete: () -> Unit,
    val onTogglePin: () -> Unit,
    val onCopyLink: () -> Unit = {},
    val onCopyEntity: (() -> Unit)? = null,
    val onQuickReaction: ((ReactionOption) -> Unit)? = null,
    val onQuickReactionAt: ((ReactionOption, Offset) -> Unit)? = null,
    val reactionsExpanded: Boolean = false,
    val reactionCatalog: ConversationRepository? = null,
    val customReactionAccess: CustomReactionAccess = CustomReactionAccess.Unavailable,
    val onReactions: (() -> Unit)? = null,
    val onForward: () -> Unit = {},
    val onForwardCopy: () -> Unit = {},
    val onSelect: () -> Unit = {},
    val onTranslate: (() -> Unit)? = null,
    val onReport: (() -> Unit)? = null,
    val onAddToPlaylist: (() -> Unit)? = null,
    val onPlayNext: (() -> Unit)? = null,
    val onEnqueue: (() -> Unit)? = null
)

/**
 * The one call site of [MessageContextPopover] for a chat: decides eligibility, draws the passive copy of the message
 * and wires quoting, copying and the action list. ChatScreen passes its state here, tests pass the same contract.
 */
@Composable
internal fun MessageContextSceneHost(
    chat: ChatPreview,
    message: ChatMessage,
    isRead: Boolean,
    senderHeader: Boolean,
    anchorBounds: Rect?,
    paneBounds: Rect?,
    composerBounds: Rect?,
    quoteMaxLength: Int,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    onDownloadFile: (Int) -> Unit,
    observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>,
    onQuoteFragment: (SelectedMessageQuote) -> Unit,
    onCopyFragment: (String) -> Unit,
    onForegroundVisible: (Boolean) -> Unit,
    actions: MessageContextCallbacks,
    translation: TranslationUiState? = null
) {
    val capabilities = actions.capabilities
    val presentation = rememberContextScenePresentation(chat, message, capabilities, capabilityLoadFailed = actions.error != null)
    if (presentation == ContextScenePresentation.AwaitingMediaRights) return
    val eligible = presentation == ContextScenePresentation.Lifted
    // TDLib already forbids this; keep a local guard so a stale capability response cannot expose view-once.
    val guarded = capabilities?.let { caps ->
        if (message.isViewOnce) caps.copy(canForward = false, canCopy = false, canGetLink = false, canEdit = false) else caps
    }
    MessageContextPopover(
        anchorBounds = anchorBounds,
        paneBounds = paneBounds,
        composerBounds = composerBounds,
        foreground = if (eligible) {
            { selection ->
                MessageContextForegroundBubble(
                    message = message,
                    isRead = isRead,
                    senderHeader = senderHeader,
                    selection = selection,
                    translation = translation,
                    observeFile = observeFile,
                    onDownloadFile = onDownloadFile,
                    observeCustomEmoji = observeCustomEmoji
                )
            }
        } else null,
        foregroundText = message.text.takeIf { eligible && it.isNotBlank() },
        foregroundEntities = message.entities,
        quoteMaxLength = quoteMaxLength,
        onQuoteFragment = onQuoteFragment,
        onCopyFragment = onCopyFragment,
        onForegroundVisible = onForegroundVisible,
        isOutgoing = message.isOutgoing,
        capabilities = guarded,
        error = actions.error,
        hasText = message.text.isNotBlank(),
        isMedia = message.media != null,
        canPin = actions.canPin,
        isPinned = actions.isPinned,
        reactionOptions = actions.reactionOptions,
        chosenReactions = actions.chosenReactions,
        observeCustomEmoji = observeCustomEmoji,
        observeFile = observeFile,
        onDownloadFile = onDownloadFile,
        onQuickReaction = actions.onQuickReaction,
        onQuickReactionAt = actions.onQuickReactionAt,
        onClose = actions.onClose,
        onRetry = actions.onRetry,
        onReply = actions.onReply,
        onCopy = actions.onCopy,
        onEdit = actions.onEdit,
        onDelete = actions.onDelete,
        onTogglePin = actions.onTogglePin,
        onCopyLink = actions.onCopyLink,
        onCopyEntity = actions.onCopyEntity,
        reactionsExpanded = actions.reactionsExpanded,
        reactionCatalog = actions.reactionCatalog,
        customReactionAccess = actions.customReactionAccess,
        onReactions = actions.onReactions,
        onForward = actions.onForward,
        onForwardCopy = actions.onForwardCopy,
        onSelect = actions.onSelect,
        onTranslate = actions.onTranslate,
        onReport = actions.onReport,
        onAddToPlaylist = actions.onAddToPlaylist,
        onPlayNext = actions.onPlayNext,
        onEnqueue = actions.onEnqueue
    )
}

/**
 * The passive copy drawn in the scene: a preview of the message, not a second live row. Every gesture that would open
 * media, start playback or select the row is removed, so only text selection and the selection handles remain.
 */
@Composable
private fun MessageContextForegroundBubble(
    message: ChatMessage,
    isRead: Boolean,
    senderHeader: Boolean,
    selection: MessageContextTextSelection?,
    translation: TranslationUiState?,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    onDownloadFile: (Int) -> Unit,
    observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>
) {
    val bubble: @Composable (Dp) -> Unit = { minHeight ->
        MessageBubble(
            message = message,
            observeFile = observeFile,
            onDownloadFile = onDownloadFile,
            isRead = isRead,
            onOpen = {},
            onPlayed = {},
            onAutoDownloadFile = {},
            onReaction = { _, _ -> },
            onMusicPlay = { _, _ -> },
            animateSpecial = false,
            observeCustomEmoji = observeCustomEmoji,
            showSenderHeader = senderHeader,
            paneInset = false,
            translation = translation,
            contextTextSelection = selection,
            // Match the source footer's dimensions without creating another usable bot keyboard.
            inlineContent = { InlineBotButtonRows(message, enabled = false) {} },
            contextScenePassive = true,
            contextBubbleMinHeight = minHeight
        )
    }
    if (message.inlineKeyboard.isEmpty()) {
        bubble(0.dp)
    } else {
        // The popup has the measured source height. TextField can measure slightly shorter than plain
        // text; pin the shared keyboard/footer to the same bottom edge rather than moving its rows.
        BoxWithConstraints { bubble(maxHeight) }
    }
}
