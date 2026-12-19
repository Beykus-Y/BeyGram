package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.domain.model.*
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.chat.SharedMediaWindow
import com.beykus.beygram.ui.screens.music.ChatLibraryLink
import com.beykus.beygram.ui.screens.music.ChatLibraryMusicRow
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.motion.collapsingOverlayActive
import com.beykus.beygram.ui.motion.expandedBadgesAlpha
import com.beykus.beygram.ui.motion.expandedHeaderIdentityAlpha
import com.beykus.beygram.ui.motion.lerpRect
import com.beykus.beygram.ui.text.resolve
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Attachments have their own tabs; members open the permission-gated paged list. */
internal enum class GroupTab(val kind: SharedMediaKind) {
    Media(SharedMediaKind.Media), Files(SharedMediaKind.Files), Links(SharedMediaKind.Links), Voice(SharedMediaKind.Voice),
    Music(SharedMediaKind.Music)
}

/** Во сколько раз уменьшается аватар, когда шапка свёрнута. */
private const val AVATAR_SHRINK = 0.5f
private val SHARED_STATUS_HEIGHT = 240.dp

/** Доля сжатия шапки: 0 — раскрыта, 1 — свёрнута. Свёрнута, как только первым на экране стал элемент после шапки. */
internal fun collapseFraction(firstVisibleIndex: Int, scrollOffsetPx: Int, collapseRangePx: Int): Float {
    if (firstVisibleIndex > 0) return 1f
    if (collapseRangePx <= 0) return 0f
    return (scrollOffsetPx.toFloat() / collapseRangePx).coerceIn(0f, 1f)
}

/**
 * Профиль группы одним списком: шапка сжимается при прокрутке, название переезжает в панель, полоска вкладок закрепляется сверху.
 * Вкладки вложений догружают страницы по мере прокрутки, как в профиле чата.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupProfileScreen(
    info: ProfileInfo, state: ProfileState, lastSeenStyle: LastSeenStyle,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit,
    onBack: () -> Unit, onRefresh: () -> Unit, onAvatarClick: () -> Unit,
    onDelete: suspend () -> Result<Unit>, onDeleted: () -> Unit,
    onMembers: () -> Unit,
    onStatistics: (() -> Unit)?,
    sharedMessages: (suspend (SharedMediaKind, Long, Boolean) -> Result<MessageSearchPage>)?, confirmExport: suspend (Long) -> Boolean,
    messageRights: suspend (Long) -> MessageCapabilities?, forwardMessage: suspend (Long, Long) -> Result<Unit>, chats: List<ChatPreview>,
    onContentOpened: (Long) -> Unit, onOpenMessage: (messageId: Long, forumTopicId: Long) -> Unit,
    onManage: (() -> Unit)? = null,
    /** Repository-backed automatic download for the shared-media viewer. */
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    /** The chat's library tracks, shown as a row when there are some. Null hides the row. */
    chatLibrary: ChatLibraryLink? = null,
    /** Opens a Yandex Music link from the links tab natively; null keeps it in the browser. */
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null,
    loadForwardTopics: (suspend (Long) -> Result<List<ForumTopic>?>)? = null,
    forwardToTopic: (suspend (Long, Long, Long) -> Result<Unit>)? = null,
    recipientRepository: TelegramRepository? = null,
    /** The shared-element transition back to the chat (#999); null keeps the plain navigation. */
    profileTransition: com.beykus.beygram.ui.motion.ChatProfileHeaderTarget? = null,
    showChatReturnAction: Boolean = false,
    protectedContent: Boolean? = null,
    chatHorizonEnabled: Boolean = false,
    profileAudioPlayback: Flow<Boolean>? = null,
    parentCoverBlocked: Boolean = false,
    chatMuted: Boolean? = null,
    onToggleChatMute: (() -> Unit)? = null,
) {
    val palette = beyGramPalette()
    // This screen is only reached from a chat or non-self group detail, never Settings My Profile.
    val horizon = useChatProfileHorizon(chatHorizonEnabled, protectedContent, own = false, photoScene = false)
    val attachments = ProfileAttachmentAccess.fromProtected(protectedContent)
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val viewportHeight = with(density) { viewportHeightPx.takeIf { it > 0 }?.toDp() }
    val fallbackWidth = LocalWindowInfo.current.containerSize.width
    val paneWidth = with(density) { (viewportWidthPx.takeIf { it > 0 } ?: fallbackWidth).toDp() }
    // Like a personal Horizon profile, a group must not lay the scrolling identity over its
    // toolbar at accessibility text sizes. Keep one stable heading and clip the portrait/actions.
    val fixedNarrowIdentity = horizon && showChatReturnAction && paneWidth < 360.dp && density.fontScale >= 1.5f
    val actionViewport = if (fixedNarrowIdentity) remember { LayoutBoundsHolder() } else null
    // Прокрутку читаем только при рисовании: иначе каждый кадр прокрутки перекомпоновывал бы весь экран.
    val collapse = remember { derivedStateOf { collapseFraction(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, headerHeightPx) } }
    val collapseGeometry = remember(info.id) { ProfileCollapseGeometry() }
    val windows = key(attachments) {
        rememberSharedMediaWindows(info.id) { kind, from, newer ->
            if (attachments == ProfileAttachmentAccess.Unknown) Result.failure(IllegalStateException())
            else sharedMessages?.invoke(kind, from, newer) ?: Result.failure(IllegalStateException())
        }
    }
    val openMessage: (Long) -> Unit = { id -> onOpenMessage(id, windows.topicOf(id)) }
    val tabs = if (sharedMessages == null || attachments == ProfileAttachmentAccess.Unknown) emptyList() else GroupTab.entries
    var selectedTab by rememberSaveable(info.id, attachments) { mutableStateOf<GroupTab?>(null) }
    var detailsExpanded by rememberSaveable(info.id) { mutableStateOf(false) }
    // Do not start a shared-message search until the user chooses an attachment tab.
    val activeTab = selectedTab?.takeIf { it in tabs }
    var viewing by remember(info.id, attachments) { mutableStateOf<Long?>(null) }
    val window = activeTab?.kind?.let { windows.getValue(it) }
    val title = info.title.ifBlank { stringResource(R.string.user_name_unknown) }
    val compactStatus = info.profileSubtitleLine(lastSeenStyle)
    val intro = if (horizon) profileIntroRows(context, info) else emptyList()
    val details = profileRows(context, info, withSharedCounts = sharedMessages == null, includeIntro = !horizon)
    val hasDetails = details.isNotEmpty() || chatLibrary != null
    val canManage = onManage != null && info.groupAdmin?.canManageAnything == true
    val hasSecondaryInfo = hasDetails || canManage || onStatistics != null
    val tabsIndex = 1 // The identity is the only lazy item before the sticky attachment strip.
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index >= listState.layoutInfo.totalItemsCount - PREFETCH_ROWS } ?: true } }
    // Пока список дошёл до конца вкладки, грузим её страницы; первая страница вкладки грузится тем же путём.
    if (window != null) LaunchedEffect(window, nearEnd, window.messages.size, window.hasOlder) {
        if (nearEnd && window.hasOlder) window.loadOlder()
    }
    Box(
        Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).windowInsetsPadding(chatProfilePaneInsets(horizon))
            .onSizeChanged { viewportHeightPx = it.height; viewportWidthPx = it.width }
    ) {
    Column(Modifier.fillMaxSize()) {
        GroupProfileToolbar(title, collapse, info, compactStatus, observeFile, downloadFile, collapseGeometry = collapseGeometry,
            onBack = onBack, onDelete = onDelete, onDeleted = onDeleted, profileTransition = profileTransition,
            horizonTone = if (horizon) chatProfileHeroTone(palette.screen, palette.accent) else null,
            fixedProfileIdentity = fixedNarrowIdentity)
        if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        // Ошибку показываем над списком: в конце длинной вкладки она оказалась бы за сотнями строк.
        state.error?.let { error ->
            ProfileLoadError(error.resolve(), state.isLoading, onRefresh)
        }
        // The compact toolbar identity is the return flight's source from a collapsed profile.
        LaunchedEffect(profileTransition, collapse, fixedNarrowIdentity) {
            if (profileTransition == null) return@LaunchedEffect
            snapshotFlow { !fixedNarrowIdentity && collapse.value > com.beykus.beygram.ui.motion.ProfileCollapsedSwitch }
                .distinctUntilChanged()
                .collect { profileTransition.reportCollapsed(it) }
        }
        val transitionFingerprint = profileTransition?.let {
            val container = LocalWindowInfo.current.containerSize
            val densityScale = LocalDensity.current.density
            remember(container, densityScale) {
                com.beykus.beygram.ui.motion.ChatProfileWindowFingerprint(container.width, container.height, densityScale)
            }
        }
        CompositionLocalProvider(LocalHorizonActionViewport provides actionViewport) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (actionViewport != null) Modifier.clipToBounds().layoutBounds(actionViewport) else Modifier),
            state = listState,
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item(key = "header") {
                val avatarSlot: @Composable (Dp) -> Unit = { avatarSize ->
                    val portraitVisibility = rememberHorizonControlVisibility()
                    val atRest by remember { derivedStateOf { collapse.value <= 0f } }
                    val canOpen = portraitVisibility.interactive && info.photo != null && atRest &&
                        (profileTransition == null || !profileTransition.flightActive())
                    Box(
                        portraitVisibility.modifier
                            .then(if (canOpen) {
                                Modifier.clickable(role = Role.Button, onClick = portraitVisibility.guard(onAvatarClick))
                                    .semantics { contentDescription = context.getString(R.string.a11y_profile_photo_open) }
                            } else Modifier)
                            .graphicsLayer {
                                alpha = (if (fixedNarrowIdentity) 1f else
                                    expandedHeaderIdentityAlpha(collapse.value, collapseGeometry.overlayReady)) *
                                    (profileTransition?.headerVisibility() ?: 1f)
                            }
                            .onGloballyPositioned { coordinates ->
                                val bounds = coordinates.boundsInWindow()
                                if (fixedNarrowIdentity) {
                                    if (profileTransition != null && transitionFingerprint != null) {
                                        profileTransition.reportAvatar(
                                            bounds.takeIf {
                                                it.width >= coordinates.size.width - 1f && it.height >= coordinates.size.height - 1f
                                            },
                                            transitionFingerprint,
                                        )
                                    }
                                } else {
                                    val scrollOffset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f
                                    val zeroBounds = bounds.translate(0f, scrollOffset)
                                    if (listState.firstVisibleItemIndex == 0) collapseGeometry.expandedAvatarAtZero = zeroBounds
                                    if (profileTransition != null && transitionFingerprint != null) {
                                        val visualBounds = collapseGeometry.compactAvatar?.let { compact ->
                                            if (collapse.value > 0f) lerpRect(zeroBounds, compact, collapse.value) else bounds
                                        } ?: bounds
                                        profileTransition.reportAvatar(visualBounds, transitionFingerprint)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        TelegramAvatar(info.initials, palette.accent, avatarSize, info.photo, observeFile, downloadFile,
                            Modifier.clearAndSetSemantics {})
                    }
                }
                val titleSlot: @Composable () -> Unit = {
                    Text(title, color = palette.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = expandedHeaderIdentityAlpha(collapse.value, collapseGeometry.overlayReady) *
                                    (profileTransition?.headerVisibility() ?: 1f)
                            }
                            .onGloballyPositioned { coordinates ->
                                val bounds = coordinates.boundsInWindow()
                                val scrollOffset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f
                                val zeroBounds = bounds.translate(0f, scrollOffset)
                                if (listState.firstVisibleItemIndex == 0) collapseGeometry.expandedTitleAtZero = zeroBounds
                                if (profileTransition != null && transitionFingerprint != null) {
                                    val visualBounds = collapseGeometry.compactTitle?.let { compact ->
                                        if (collapse.value > 0f) lerpRect(zeroBounds, compact, collapse.value) else bounds
                                    } ?: bounds
                                    profileTransition.reportTitle(visualBounds, transitionFingerprint)
                                }
                            }
                            .semantics { heading() })
                }
                val statusSlot: @Composable () -> Unit = {
                    Box(
                        Modifier
                            .graphicsLayer {
                                alpha = expandedHeaderIdentityAlpha(collapse.value, collapseGeometry.overlayReady) *
                                    (profileTransition?.headerVisibility() ?: 1f)
                            }
                            .onGloballyPositioned { coordinates ->
                                val bounds = coordinates.boundsInWindow()
                                val scrollOffset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f
                                val zeroBounds = bounds.translate(0f, scrollOffset)
                                if (listState.firstVisibleItemIndex == 0) collapseGeometry.expandedStatusAtZero = zeroBounds
                                if (profileTransition != null && transitionFingerprint != null) {
                                    val visualBounds = collapseGeometry.compactStatus?.let { compact ->
                                        if (collapse.value > 0f) lerpRect(zeroBounds, compact, collapse.value) else bounds
                                    } ?: bounds
                                    profileTransition.reportStatus(visualBounds, transitionFingerprint)
                                }
                            }
                    ) {
                        ProfileSubtitle(info, lastSeenStyle)
                    }
                }
                val badgeSlot: @Composable () -> Unit = {
                    Box(Modifier.graphicsLayer {
                        alpha = expandedBadgesAlpha(collapse.value) * (profileTransition?.headerVisibility() ?: 1f)
                    }) {
                        ProfileBadges(info)
                    }
                }
                val actionSlot: (@Composable () -> Unit)? = if (!showChatReturnAction) null
                    else if (horizon) ({ ChatProfileHeroActions(info.kind, onBack, chatMuted, onToggleChatMute) })
                    else ({ ChatProfileReturnAction(info.kind, onClick = onBack) })
                val header = Modifier.fillMaxWidth().onSizeChanged { headerHeightPx = it.height }
                if (horizon) {
                    Column(header) {
                        ChatProfileFrame(
                            avatar = avatarSlot, title = if (fixedNarrowIdentity) ({}) else titleSlot,
                            status = statusSlot.takeUnless { fixedNarrowIdentity || compactStatus.isBlank() },
                            badges = badgeSlot.takeIf { info.isVerified || info.isPremium },
                            primaryAction = actionSlot, viewportHeight = viewportHeight,
                            profileAudioPlayback = profileAudioPlayback,
                            coverMotionPermitted = {
                                !parentCoverBlocked && !state.isLoading && state.error == null && activeTab == null &&
                                    viewing == null && collapse.value <= 0f &&
                                    profileTransition?.flightActive() != true && (profileTransition?.headerVisibility() ?: 1f) >= 1f
                            },
                        )
                        ChatProfileIntroDetails(intro)
                        if (info.canListMembers) ProfileMembersLink(info.memberCount, onMembers)
                        else if (!state.isLoading) ProfileMembersHidden()
                        // The optional details/management stay above the sticky tabs, not behind paged history.
                        if (tabs.isNotEmpty() && hasSecondaryInfo) {
                            ProfileDetailsLink(detailsExpanded) { detailsExpanded = !detailsExpanded }
                        }
                        if (hasSecondaryInfo && (tabs.isEmpty() || detailsExpanded)) {
                            if (canManage && onManage != null) GroupManagementEntry(info.kind, onManage)
                            if (onStatistics != null) GroupStatisticsEntry(onStatistics)
                            ProfileRowsCard(details, onOpenMessageEntity)
                            chatLibrary?.let { link -> ChatLibraryMusicRow(info.id, link.accountId) { link.onOpen(info.id) } }
                        }
                    }
                } else {
                    Column(
                        header.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        avatarSlot(112.dp)
                        Spacer(Modifier.height(16.dp))
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            titleSlot()
                            Spacer(Modifier.height(4.dp))
                            statusSlot()
                            badgeSlot()
                        }
                        if (actionSlot != null) {
                            Spacer(Modifier.height(14.dp))
                            actionSlot()
                        }
                    }
                }
            }
            if (tabs.isNotEmpty()) {
                stickyHeader(key = "tabs") {
                    ProfileAttachmentTabs(
                        kinds = tabs.map { it.kind }, selected = activeTab?.kind, counts = info.sharedCounts,
                        modifier = Modifier.background(palette.screen),
                        compact = compactChatProfileAttachments(viewportHeight),
                        horizonStyle = horizon,
                        onSelect = { kind ->
                            val tab = tabs.firstOrNull { it.kind == kind }
                            if (tab != null && activeTab != tab) {
                                selectedTab = tab
                                // Switch from deep in one tab without leaving the next tab offscreen.
                                scope.launch { if (listState.firstVisibleItemIndex >= tabsIndex) listState.scrollToItem(tabsIndex) }
                            }
                        },
                    )
                }
            }
            if (horizon && activeTab != null && window != null) {
                sharedItems(activeTab.kind, info.id, window, observeFile, downloadFile, confirmExport, onContentOpened,
                    onOpenMedia = { viewing = it }, onOpenMessage = openMessage, onRetry = { scope.launch { window.loadOlder() } },
                    access = attachments, autoDownloadFile = autoDownloadFile, onOpenMessageEntity = onOpenMessageEntity)
            }
            if (!horizon && (info.canListMembers || !state.isLoading || (hasDetails && tabs.isNotEmpty()) ||
                    onStatistics != null || canManage)
            ) item(key = "group_shortcuts") {
                Column {
                    if (info.canListMembers) ProfileMembersLink(info.memberCount, onMembers)
                    else if (!state.isLoading) ProfileMembersHidden()
                    if (hasDetails && tabs.isNotEmpty()) {
                        ProfileDetailsLink(detailsExpanded) { detailsExpanded = !detailsExpanded }
                    }
                    if (canManage && onManage != null) GroupManagementEntry(info.kind, onManage)
                    if (onStatistics != null) GroupStatisticsEntry(onStatistics)
                }
            }
            if (!horizon && hasDetails && (tabs.isEmpty() || detailsExpanded)) item(key = "group_details") {
                Column {
                    ProfileRowsCard(details, onOpenMessageEntity)
                    chatLibrary?.let { link -> ChatLibraryMusicRow(info.id, link.accountId) { link.onOpen(info.id) } }
                }
            }
            if (!horizon && activeTab != null && window != null) {
                sharedItems(activeTab.kind, info.id, window, observeFile, downloadFile, confirmExport, onContentOpened, onOpenMedia = { viewing = it }, onOpenMessage = openMessage, onRetry = { scope.launch { window.loadOlder() } }, access = attachments, autoDownloadFile = autoDownloadFile, onOpenMessageEntity = onOpenMessageEntity)
            }
        }
        }
    }
    val overlayActive by remember(collapse) { derivedStateOf { collapsingOverlayActive(collapse.value) } }
    if (!fixedNarrowIdentity && overlayActive && collapseGeometry.overlayReady &&
        (profileTransition == null || !profileTransition.flightActive())
    ) {
        ProfileCollapsingOverlay(
            collapse = { collapse.value },
            geometry = collapseGeometry,
            title = title,
            status = compactStatus,
            avatar = {
                TelegramAvatar(info.initials, palette.accent, 112.dp, info.photo, observeFile, downloadFile,
                    Modifier.clearAndSetSemantics {})
            }
        )
    }
    }
    SharedMediaViewer(media = windows.getValue(SharedMediaKind.Media), viewing = viewing, onViewing = { viewing = it },
        chatId = info.id,
        observeFile = observeFile, downloadFile = downloadFile, onOpenMessage = openMessage,
        confirmExport = confirmExport, messageRights = messageRights, forwardMessage = forwardMessage, chats = chats,
        onContentOpened = onContentOpened, autoDownloadFile = autoDownloadFile, access = attachments,
        loadForwardTopics = loadForwardTopics, forwardToTopic = forwardToTopic, recipientRepository = recipientRepository)
}

/** Entry point shown only when TDLib's canGetStatistics allowed the current admin to open stats. */
@Composable
private fun GroupStatisticsEntry(onClick: () -> Unit) {
    val palette = beyGramPalette()
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).heightIn(min = 48.dp)
    ) {
        Text(
            stringResource(R.string.group_statistics_title),
            color = palette.accentInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** Панель профиля группы. Делегирует общему [ProfileToolbar], чтобы компактная шапка совпадала с шапкой чата. */
@Composable
private fun GroupProfileToolbar(
    title: String, collapse: State<Float>,
    info: ProfileInfo, compactStatus: String,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit,
    collapseGeometry: ProfileCollapseGeometry,
    onBack: () -> Unit,
    onDelete: suspend () -> Result<Unit>, onDeleted: () -> Unit,
    profileTransition: com.beykus.beygram.ui.motion.ChatProfileHeaderTarget? = null,
    horizonTone: Color? = null,
    fixedProfileIdentity: Boolean = false,
) {
    val palette = beyGramPalette()
    ProfileToolbar(
        title = stringResource(R.string.profile_title_chat),
        onBack = onBack,
        collapse = collapse,
        compactTitle = title,
        compactStatus = compactStatus,
        compactAvatar = if (fixedProfileIdentity) null else ({
            TelegramAvatar(info.initials, palette.accent, 40.dp, info.photo, observeFile, downloadFile,
                Modifier.clearAndSetSemantics {})
        }),
        collapseGeometry = collapseGeometry,
        transition = profileTransition,
        horizonTone = horizonTone,
        fixedProfileIdentity = fixedProfileIdentity,
    ) {
        ChatInfoMenu(
            canBlock = false, canReport = false, isBlocked = false, canDelete = true,
            onSetBlocked = { Result.success(Unit) }, onReportSpam = { Result.success(Unit) },
            onDelete = onDelete, onDeleted = onDeleted
        )
    }
}

/** Вкладка вложений: сетка для «Медиа», строки для остальных. Пустая вкладка показывает загрузку, пустоту или ошибку. */
private fun LazyListScope.sharedItems(
    kind: SharedMediaKind, chatId: Long, window: SharedMediaWindow,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, confirmExport: suspend (Long) -> Boolean,
    onContentOpened: (Long) -> Unit, onOpenMedia: (Long) -> Unit, onOpenMessage: (Long) -> Unit, onRetry: () -> Unit,
    access: ProfileAttachmentAccess,
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null
) {
    // «Ссылки» бывают и в тексте, поэтому им вложение не нужно; остальные вкладки показывают только сообщения с вложением.
    val shown = window.messages.asReversed().filter { kind == SharedMediaKind.Links || it.media != null }
    if (shown.isEmpty()) {
        item(key = "status") {
            Box(Modifier.fillMaxWidth().height(SHARED_STATUS_HEIGHT), contentAlignment = Alignment.Center) { SharedMediaStatus(kind, window, onRetry) }
        }
        return
    }
    if (!access.allowsInline) {
        // No thumbnails, media actions, links or playback in an unauthorized profile preview.
        items(shown, key = { it.id }) { message ->
            ProfileRestrictedAttachmentRow(messageId = message.id, onOpenMessage = onOpenMessage)
        }
    } else if (kind == SharedMediaKind.Media) {
        items(shown.chunked(GRID_COLUMNS), key = { row -> row.first().id }) { row ->
            SharedMediaGridRow(row, access, observeFile, downloadFile, onOpenMedia, onOpenMessage)
        }
    } else {
        items(shown, key = { it.id }) { message ->
            if (kind == SharedMediaKind.Music) {
                message.media?.let { SharedMusicRow(chatId, shown, message, it, observeFile, downloadFile, onOpenMessage, autoDownloadFile, protectedContent = !access.allowsInline) }
            } else {
                SharedMediaRowItem(kind, chatId, message, observeFile, downloadFile, confirmExport, onContentOpened, onOpenMessage, onOpenMessageEntity, protectedContent = !access.allowsInline)
            }
        }
    }
    item(key = "footer") { SharedMediaFooter(window, onRetry) }
}

/** Ряд сетки «Медиа»: до трёх ячеек. Недостающие места заполняются пустыми весами, чтобы ячейки не растягивались. */
@Composable
private fun SharedMediaGridRow(
    row: List<ChatMessage>, access: ProfileAttachmentAccess,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit,
    onOpenMedia: (Long) -> Unit, onOpenMessage: (Long) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        row.forEach { message ->
            val media = message.media
            if (media != null && access.allowsInlineMessage(message)) {
                SharedMediaCell(media, observeFile, downloadFile, onClick = { onOpenMedia(message.id) }, modifier = Modifier.weight(1f))
            } else {
                Box(Modifier.weight(1f)) {
                    ProfileRestrictedAttachmentRow(messageId = message.id, onOpenMessage = onOpenMessage)
                }
            }
        }
        repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

