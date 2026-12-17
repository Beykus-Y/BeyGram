package com.beykus.beygram.ui.screens.profile

import com.beykus.beygram.ui.design.panelFill
import com.beykus.beygram.ui.design.PanelFloor
import com.beykus.beygram.ui.design.HairlineEdge
import com.beykus.beygram.ui.design.signatureChrome
import android.content.Context
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.*
import com.beykus.beygram.ui.components.Button
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.TopBarVariant
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.flow.distinctUntilChanged
import com.beykus.beygram.ui.motion.collapsingOverlayActive
import com.beykus.beygram.ui.motion.collapsingTextCrossfade
import com.beykus.beygram.ui.motion.compactToolbarIdentityAlpha
import com.beykus.beygram.ui.motion.expandedBadgesAlpha
import com.beykus.beygram.ui.motion.expandedHeaderIdentityAlpha
import com.beykus.beygram.ui.motion.lerpRect
import com.beykus.beygram.ui.motion.staticToolbarTitleAlpha
import com.beykus.beygram.ui.motion.windowProgress
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.data.media.OutgoingMediaImporter
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.domain.model.*
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.accessibility.rememberSystemReducedMotion
import com.beykus.beygram.ui.components.*
import com.beykus.beygram.ui.screens.chat.LocalMediaImage
import com.beykus.beygram.ui.screens.chat.MediaViewer
import com.beykus.beygram.ui.screens.chat.MediaViewerItem
import com.beykus.beygram.ui.screens.chat.presenceText
import com.beykus.beygram.ui.screens.chat.rememberPresenceClock
import com.beykus.beygram.ui.text.resolve
import com.beykus.beygram.ui.text.userMessage
import com.beykus.beygram.ui.theme.LocalBeyGramDarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.R
import com.beykus.beygram.ui.screens.music.ChatLibraryLink
import com.beykus.beygram.ui.screens.music.ChatLibraryMusicRow
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ProfileScreen(
    state: ProfileState, isOwnProfile: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit,
    onBack: () -> Unit, onRefresh: () -> Unit, onEdit: () -> Unit,
    setPhoto: suspend (OutgoingMedia) -> Result<Unit>,
    lastSeenStyle: LastSeenStyle,
    accountId: String = "",
    loadProfilePhotos: suspend (Long, Int, Int) -> Result<ProfilePhotosPage> = { _, _, _ -> Result.failure(IllegalStateException("Profile photos unavailable")) },
    deleteMyProfilePhoto: suspend (Long) -> Result<Unit> = { Result.failure(IllegalStateException("Profile photo deletion unavailable")) },
    setPreviousProfilePhoto: suspend (Long) -> Result<Unit> = { Result.failure(IllegalStateException("Previous photo unavailable")) },
    onNotifications: () -> Unit = {}, onMembers: () -> Unit = {},
    onManage: (() -> Unit)? = null,
    onStatistics: (() -> Unit)? = null,
    onSetBlocked: suspend (Boolean) -> Result<Unit> = { Result.failure(IllegalStateException()) },
    onReportSpam: suspend () -> Result<Unit> = { Result.failure(IllegalStateException()) },
    onDelete: suspend () -> Result<Unit> = { Result.failure(IllegalStateException()) },
    onDeleted: () -> Unit = {}, onOpenLinkedChannel: (Long) -> Unit = {},
    hiddenTabs: List<MainTab> = emptyList(), onOpenTab: (MainTab) -> Unit = {},
    sharedMessages: (suspend (SharedMediaKind, Long, Boolean) -> Result<MessageSearchPage>)? = null,
    onOpenMessageEntity: ((MessageEntityLink) -> Unit)? = null,
    confirmExport: suspend (Long) -> Boolean = { false }, messageRights: suspend (Long) -> MessageCapabilities? = { null },
    forwardMessage: suspend (Long, Long) -> Result<Unit> = { _, _ -> Result.failure(IllegalStateException()) }, chats: List<ChatPreview> = emptyList(),
    onContentOpened: (Long) -> Unit = {}, onOpenMessage: (messageId: Long, forumTopicId: Long) -> Unit = { _, _ -> },
    onPremium: () -> Unit = {}, onStars: () -> Unit = {},
    onGifts: (profileId: Long, isSelf: Boolean, title: String) -> Unit = { _, _, _ -> },
    onSendGift: ((profileId: Long, title: String) -> Unit)? = null,
    /** Repository-backed automatic download for shared media and profile galleries. */
    autoDownloadFile: ((AutoDownloadRequest) -> Unit)? = null,
    /** Creates a device-specific E2E chat for a regular user; null hides the profile entry. */
    startSecretChat: (suspend (Long) -> Result<Long>)? = null,
    /** Null means the originating chat is not known yet; never opt into unrestricted profile surfaces from it. */
    protectedContent: Boolean? = null,
    onSecretChatOpened: (Long) -> Unit = {},
    /** The chat's library tracks, shown as a row when there are some. Null hides the row. */
    chatLibrary: ChatLibraryLink? = null,
    /** Own profile music: removes one track from the account list. Other profiles never call it. */
    removeProfileAudio: suspend (Int) -> Result<Unit> = { Result.failure(IllegalStateException("Profile music unavailable")) },
    /** Own profile music: moves one track to the first place of the account list. */
    moveProfileAudioToFront: suspend (Int) -> Result<Unit> = { Result.failure(IllegalStateException("Profile music unavailable")) },
    loadForwardTopics: (suspend (Long) -> Result<List<ForumTopic>?>)? = null,
    forwardToTopic: (suspend (Long, Long, Long) -> Result<Unit>)? = null,
    recipientRepository: TelegramRepository? = null,
    /** The shared-element transition back to the chat (#999); null keeps the plain navigation. */
    profileTransition: com.beykus.beygram.ui.motion.ChatProfileHeaderTarget? = null,
    profileGifts: List<com.beykus.beygram.domain.model.ReceivedGiftItem> = emptyList(),
    showChatReturnAction: Boolean = false,
    chatHorizonEnabled: Boolean = false,
    chatMuted: Boolean? = null,
    onToggleChatMute: (() -> Unit)? = null,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val attachments = ProfileAttachmentAccess.fromProtected(protectedContent)
    val loadingText = stringResource(R.string.a11y_state_loading)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importer = remember { OutgoingMediaImporter(context) }
    var showPhoto by rememberSaveable(accountId, state.info?.id) { mutableStateOf(false) }
    // Profile 2.0 C1 (#1138): experimental, off by default. A reveals the avatar's gallery directly.
    remember(context) { ProfileSceneSettings.load(context) }
    val sceneEnabled by ProfileSceneSettings.enabled.collectAsState()
    val sceneC = ProfileSceneSettings.variantFor(sceneEnabled) == ProfileVariant.C
    val scenePreset by ProfileSceneSettings.density.collectAsState()
    var pendingPhoto by rememberSaveable { mutableStateOf<OutgoingMedia?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var photoError by rememberSaveable { mutableStateOf<String?>(null) }
    var secretChatConfirm by rememberSaveable(accountId, state.info?.id) { mutableStateOf(false) }
    var secretChatBusy by remember(accountId, state.info?.id) { mutableStateOf(false) }
    var secretChatError by rememberSaveable(accountId, state.info?.id) { mutableStateOf<String?>(null) }
    val secretChatAvailable = canOfferProfileSecretChat(state.info, startSecretChat != null)
    val currentSecretOwner = rememberUpdatedState(state.info?.id?.takeIf { secretChatAvailable }?.let { accountId to it })
    val openSecretConfirmation: () -> Unit = {
        val peerId = state.info?.id
        if (!secretChatBusy && peerId != null && currentSecretOwner.value == (accountId to peerId)) {
            secretChatError = null
            secretChatConfirm = true
        }
    }
    LaunchedEffect(accountId, state.info?.id, secretChatAvailable) {
        if (!secretChatAvailable) {
            secretChatConfirm = false
            secretChatError = null
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            preparing = true; photoError = null
            try { pendingPhoto = replacePendingPhoto(pendingPhoto, { importer.prepare(uri, asDocument = false, squarePhoto = true) }, importer::discard) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { photoError = error.userMessage(context, R.string.profile_photo_prepare_failed) }
            finally { preparing = false }
        }
    }
    // Back from the profile flies the shared elements back to the chat header when the gesture or
    // the tap can drive the flight; otherwise it is the plain transition this screen always had.
    if (profileTransition == null) {
        BackHandler { if (!saving && !preparing) onBack() }
    } else {
        PredictiveBackHandler { progress ->
            // The photo editor keeps Back for itself exactly as before.
            if (saving || preparing) {
                progress.collect { }
                return@PredictiveBackHandler
            }
            if (profileTransition.beginBackGesture()) {
                try {
                    progress.collect { event -> profileTransition.updateBackGesture(event.progress) }
                    // The gesture committed: navigate exactly once and finish the flight.
                    profileTransition.commitBackGesture()
                } catch (cancelled: CancellationException) {
                    // The gesture was cancelled: the profile returns without a jump.
                    profileTransition.cancelBackGesture()
                }
            } else {
                // No usable geometry: collect as the contract requires, then navigate plainly.
                progress.collect { }
                onBack()
            }
        }
    }
    val groupInfo = state.info?.takeIf { it.kind == ProfileKind.Group }
    val activePlaybackAccount = LocalPlaybackAccountId.current
    val coverOwner = state.info
    val chatProfileTracks = remember(coverOwner, chatHorizonEnabled, protectedContent, showChatReturnAction, accountId, activePlaybackAccount) {
        if (accountId.isBlank() || accountId != activePlaybackAccount) emptyList()
        else coverOwner?.let { authorizedChatProfileMusic(it, chatHorizonEnabled && showChatReturnAction, protectedContent) }.orEmpty()
    }
    val coverFileIds = remember(chatProfileTracks) { chatProfileTracks.map { it.fileId } }
    val realCoverPlayback = if (coverOwner != null && profileCoverMayObserveAudio(
            routeAllowsMotion = useChatProfileHorizon(chatHorizonEnabled, protectedContent, isOwnProfile, sceneC && groupInfo == null),
            profileAccountId = accountId, currentAccountId = activePlaybackAccount,
            ownerId = coverOwner.id, loadedFileIds = coverFileIds,
        )
    ) {
        remember(accountId, coverOwner.id, coverFileIds) {
            profileCoverAudiblePlayback(PlaybackEngine.state, accountId, coverOwner.id, coverFileIds)
        }
    } else null
    val photo = state.info?.photo
    var photoExpanded by rememberSaveable(accountId, state.info?.id, photo?.photoId, sceneC) { mutableStateOf(false) }
    val inlineHistory = if (sceneC && groupInfo == null && photo != null && pendingPhoto == null) {
        key(accountId) {
            rememberProfilePhotoHistory(state.info.id, photo, active = photoExpanded || showPhoto, loadProfilePhotos)
        }
    } else null
    if (pendingPhoto == null && groupInfo != null) GroupProfileScreen(
        info = groupInfo, state = state, lastSeenStyle = lastSeenStyle, observeFile = observeFile, downloadFile = downloadFile,
        onBack = { if (!saving && !preparing) profileTransition?.back() ?: onBack() }, onRefresh = onRefresh, onAvatarClick = { showPhoto = true },
        onDelete = onDelete, onDeleted = onDeleted,
        onMembers = onMembers, onStatistics = onStatistics,
        sharedMessages = sharedMessages, confirmExport = confirmExport,
        messageRights = messageRights, forwardMessage = forwardMessage, chats = chats,
        onContentOpened = onContentOpened, onOpenMessage = onOpenMessage, onManage = onManage, autoDownloadFile = autoDownloadFile,
        chatLibrary = chatLibrary, onOpenMessageEntity = onOpenMessageEntity,
        loadForwardTopics = loadForwardTopics, forwardToTopic = forwardToTopic, recipientRepository = recipientRepository,
        profileTransition = profileTransition, showChatReturnAction = showChatReturnAction && !isOwnProfile,
        protectedContent = protectedContent, chatHorizonEnabled = chatHorizonEnabled && !isOwnProfile,
        chatMuted = chatMuted, onToggleChatMute = onToggleChatMute,
        profileAudioPlayback = realCoverPlayback,
        parentCoverBlocked = showPhoto || saving || preparing,
    ) else if (pendingPhoto == null) {
        // The identity block collapses with the real scroll offset: the avatar shrinks into the
        // compact toolbar identity and the title swaps in place of the static screen label (#999).
        val scrollState = rememberScrollState()
        var identityHeightPx by remember { mutableIntStateOf(0) }
        var detailViewportPx by remember { mutableIntStateOf(0) }
        var detailWidthPx by remember { mutableIntStateOf(0) }
        val detailDensity = LocalDensity.current
        val detailViewport = with(detailDensity) { detailViewportPx.takeIf { it > 0 }?.toDp() }
        val collapseGeometry = remember(state.info?.id) { ProfileCollapseGeometry() }
        val sceneHeights = remember(state.info?.id) { ProfileSceneHeights() }
        val sceneDensity = LocalDensity.current.density
        val sceneWindow = LocalWindowInfo.current.containerSize
        val sceneReduceMotion = rememberSystemReducedMotion()
        val scenePhoto = photo
        val stretch = remember(state.info?.id, sceneC) { ProfilePhotoStretchState() }

        val reveal = remember(state.info?.id, photo?.photoId, sceneC) { Animatable(if (photoExpanded) 1f else 0f) }
        val sceneFrame by remember(sceneC, sceneDensity, sceneWindow, scenePhoto, state.info?.id, sceneReduceMotion) {
            derivedStateOf {
                val compactAvatar = collapseGeometry.compactAvatar
                val compactTitle = collapseGeometry.compactTitle
                if (!sceneC || !sceneHeights.measured || compactAvatar == null || compactTitle == null) {
                    null
                } else {
                    val compactStatus = collapseGeometry.compactStatus ?: Rect(
                        compactTitle.left, compactTitle.bottom, compactTitle.left, compactTitle.bottom
                    )
                    val inputs = profileSceneScreenInputs(
                        density = sceneDensity,
                        windowWidthPx = sceneWindow.width.toFloat(),
                        windowHeightPx = sceneHeights.viewportHeightPx.toFloat(),
                        scrollPx = scrollState.value.toFloat(),
                        stageTopPx = sceneHeights.stageTopPx.toFloat(),
                        toolbarBottomPx = sceneHeights.toolbarBottomPx.toFloat(),
                        windowTopPx = sceneHeights.windowTopPx.toFloat(),
                        titleHeightPx = sceneHeights.titleHeightPx.toFloat(),
                        statusHeightPx = sceneHeights.statusHeightPx.toFloat(),
                        badgesHeightPx = sceneHeights.badgesHeightPx.toFloat(),
                        hasPhoto = scenePhoto != null,
                        reduceMotion = sceneReduceMotion,
                        compactAvatar = compactAvatar.toSceneRect(),
                        compactTitle = compactTitle.toSceneRect(),
                        compactStatus = compactStatus.toSceneRect(),
                        revealFraction = reveal.value
                    )
                    profileSceneFrame(inputs.copy(
                        contentLeftPx = sceneHeights.stageLeftPx.toFloat(),
                        contentRightPx = (sceneHeights.stageLeftPx + sceneHeights.stageWidthPx).toFloat(),
                        pullDownPx = stretch.distancePx
                    ))
                }
            }
        }
        val collapse = remember(sceneC, state.info?.id, sceneDensity, sceneWindow, scenePhoto, sceneReduceMotion) {
            derivedStateOf {
                if (sceneC) sceneFrame?.collapse ?: 0f
                else com.beykus.beygram.ui.motion.collapseFractionForScroll(scrollState.value, identityHeightPx)
            }
        }
        val revealAvailable by remember(sceneC, state.info?.id, sceneDensity, sceneWindow, scenePhoto, sceneReduceMotion) {
            derivedStateOf { sceneFrame?.revealEnabled == true }
        }
        val revealActive by remember(reveal) { derivedStateOf { reveal.value > 0f || photoExpanded } }
        var foldingPhoto by remember(reveal) { mutableStateOf(false) }
        val immersiveMix by remember(sceneC, revealAvailable, reveal, collapse) {
            derivedStateOf {
                if (sceneC && revealAvailable) (reveal.value * (1f - collapse.value)).coerceIn(0f, 1f)
                else 0f
            }
        }
        val canPullReveal by remember(sceneC, revealAvailable, foldingPhoto, showPhoto) {
            derivedStateOf { sceneC && revealAvailable && !foldingPhoto && !showPhoto }
        }
        val stretchConnection = rememberProfilePhotoStretch(
            state = stretch,
            reveal = reveal,
            scroll = scrollState,
            canReveal = canPullReveal,
            reduceMotion = sceneReduceMotion,
            revealDragPx = with(LocalDensity.current) { 180.dp.toPx() },
            maxDistancePx = with(LocalDensity.current) { 56.dp.toPx() },
            scope = scope,
            onSettled = { expanded -> photoExpanded = expanded }
        )
        suspend fun animateReveal(target: Float) {
            if (sceneReduceMotion) reveal.snapTo(target)
            else reveal.animateTo(target, tween(250))
        }
        fun closeProfilePhoto() {
            if (foldingPhoto) return
            foldingPhoto = true
            scope.launch {
                try {
                    if (scrollState.value > 0) {
                        if (sceneReduceMotion) scrollState.scrollTo(0)
                        else scrollState.animateScrollTo(0, tween(220))
                    }
                    animateReveal(0f)
                    photoExpanded = false
                    inlineHistory?.let { it.select(it.currentId) }
                } finally {
                    foldingPhoto = false
                }
            }
        }
        LaunchedEffect(revealAvailable, sceneHeights.measured) {
            if (sceneC && sceneHeights.measured && sceneFrame != null && !revealAvailable) {
                photoExpanded = false
                reveal.snapTo(0f)
            }
        }
        PredictiveBackHandler(enabled = sceneC && revealActive && !showPhoto) { progress ->
            val start = reveal.value
            try {
                progress.collect { event ->
                    if (!foldingPhoto && !sceneReduceMotion && scrollState.value == 0) {
                        reveal.snapTo(start * (1f - event.progress.coerceIn(0f, 1f)))
                    }
                }
                closeProfilePhoto()
            } catch (_: CancellationException) {
                if (!foldingPhoto && photoExpanded) scope.launch { animateReveal(1f) }
            }
        }
        val transitionTarget = profileTransition
        val transitionFingerprint = transitionTarget?.let {
            val container = LocalWindowInfo.current.containerSize
            val densityScale = LocalDensity.current.density
            remember(container, densityScale) {
                com.beykus.beygram.ui.motion.ChatProfileWindowFingerprint(container.width, container.height, densityScale)
            }
        }
        LaunchedEffect(transitionTarget, collapse) {
            if (transitionTarget == null) return@LaunchedEffect
            snapshotFlow { collapse.value > com.beykus.beygram.ui.motion.ProfileCollapsedSwitch }
                .distinctUntilChanged()
                .collect { transitionTarget.reportCollapsed(it) }
        }
        LaunchedEffect(sceneC, transitionTarget, transitionFingerprint) {
            if (!sceneC || transitionTarget == null || transitionFingerprint == null) return@LaunchedEffect
            snapshotFlow { sceneFrame?.avatarRect }.distinctUntilChanged().collect { rect ->
                if (rect != null) transitionTarget.reportAvatar(
                    Rect(rect.left, rect.top, rect.right, rect.bottom), transitionFingerprint
                )
            }
        }
        val pagingReady by remember(reveal, inlineHistory) {
            derivedStateOf { inlineHistory != null && revealAvailable && reveal.value == 1f && !foldingPhoto }
        }
        val photoPosition = inlineHistory?.takeIf { it.totalCount > 1 }?.let {
            stringResource(R.string.profile_gallery_position, it.selectedIndex + 1, it.totalCount)
        }
        val compactTitle = state.info?.profileTitleText()
        val compactStatus = state.info?.let { info -> info.profileSubtitleLine(lastSeenStyle) }
        val returnFromProfile: () -> Unit = {
            if (!saving && !preparing) {
                if (sceneC && revealActive) closeProfilePhoto()
                else profileTransition?.back() ?: onBack()
            }
        }
        val horizonLayout = state.info != null && useChatProfileHorizon(chatHorizonEnabled, protectedContent, isOwnProfile, sceneC)
        val paneWidth = with(detailDensity) { (detailWidthPx.takeIf { it > 0 } ?: sceneWindow.width).toDp() }
        val persistentName = horizonLayout && showChatReturnAction && state.info?.kind == ProfileKind.Person &&
            paneWidth < 360.dp && detailDensity.fontScale >= 1.5f
        val moveSecretToOverflow = horizonLayout && showChatReturnAction
        val toolbarComposable: @Composable () -> Unit = {
            val toolbarTint = if (sceneC) lerp(palette.textPrimary, Color.White, immersiveMix) else palette.textPrimary
            ProfileToolbar(
                if (isOwnProfile) stringResource(R.string.profile_title_own) else stringResource(R.string.profile_title_chat),
                returnFromProfile,
                collapse = if (state.info != null) collapse else null,
                compactTitle = compactTitle,
                compactStatus = compactStatus,
                compactAvatar = state.info?.let { info ->
                    {
                        if (sceneC) {
                            TelegramAvatar(
                                info.initials,
                                palette.accent,
                                40.dp,
                                info.photo,
                                observeFile,
                                downloadFile,
                                Modifier.clearAndSetSemantics {}
                            )
                        } else {
                            TelegramAvatar(
                                info.initials,
                                palette.accent,
                                40.dp,
                                info.photo,
                                observeFile,
                                downloadFile,
                                Modifier.clearAndSetSemantics {}
                            )
                        }
                    }
                },
                collapseGeometry = collapseGeometry,
                transition = profileTransition,
                immersiveFraction = if (sceneC) ({ immersiveMix }) else null,
                horizonTone = if (horizonLayout) chatProfileHeroTone(palette.screen, palette.accent) else null,
                persistentProfileHeading = persistentName,
            ) {
                if (!isOwnProfile) ChatInfoMenu(
                    canBlock = state.info?.kind in listOf(ProfileKind.Person, ProfileKind.Bot) && state.info?.isSelf != true,
                    canReport = state.info?.kind in listOf(ProfileKind.Person, ProfileKind.Bot) && state.info?.isSelf != true,
                    isBlocked = state.info?.isBlocked == true,
                    canDelete = true,
                    onSetBlocked = onSetBlocked,
                    onReportSpam = onReportSpam,
                    onDelete = onDelete,
                    onDeleted = onDeleted,
                    iconTint = toolbarTint,
                    plainSurface = moveSecretToOverflow,
                    onStartSecretChat = openSecretConfirmation.takeIf { moveSecretToOverflow && secretChatAvailable && !secretChatBusy },
                )
            }
        }
        Box(
            Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).windowInsetsPadding(chatProfilePaneInsets(horizonLayout))
                .onSizeChanged { detailViewportPx = it.height; detailWidthPx = it.width }
                .onGloballyPositioned { sceneHeights.windowTopPx = it.boundsInWindow().top.toInt() }
        ) {
        var toolbarHeightPx by remember { mutableIntStateOf(0) }
        val compareLegacyHorizonMusic = BuildConfig.DEBUG && LocalHorizonMusicLegacyComparison.current
        val scrollBody: @Composable () -> Unit = {
            state.info?.let { info ->
                val horizon = horizonLayout
                val heroGift = if (canOfferProfileHeroGift(info, horizon && showChatReturnAction) && onSendGift != null) {
                    { onSendGift.invoke(info.id, info.title) }
                } else null
                // A verified chat is the only UI route that promotes the music row. Settings/member
                // keeps its previous player; unknown/protected/blocked chat routes expose no track.
                val tracks = if (showChatReturnAction && !isOwnProfile) chatProfileTracks else info.profileAudios
                val inlineProfileMusic = horizon && showChatReturnAction && tracks.isNotEmpty() && !compareLegacyHorizonMusic
                val profileMusicSlot: @Composable (Boolean) -> Unit = { compact ->
                    ProfileMusicBar(
                        ownerId = info.id, tracks = tracks, own = isOwnProfile,
                        observeFile = observeFile, downloadFile = downloadFile, autoDownloadFile = autoDownloadFile,
                        removeTrack = removeProfileAudio, moveTrackToFront = moveProfileAudioToFront,
                        compact = compact, modifier = if (compact) Modifier.widthIn(max = 384.dp) else Modifier,
                    )
                }
                var horizonSection by rememberSaveable(accountId, info.id, protectedContent) {
                    mutableStateOf<SharedMediaKind?>(null)
                }
                val renderAttachments: @Composable (Boolean) -> Unit = { withTabs ->
                    if (sharedMessages != null && attachments != ProfileAttachmentAccess.Unknown) {
                        SharedMediaSection(
                            info.id, info.sharedCounts, sharedMessages, observeFile, downloadFile,
                            confirmExport, messageRights, forwardMessage, chats, onContentOpened, onOpenMessage,
                            autoDownloadFile = autoDownloadFile, access = attachments, onOpenMessageEntity = onOpenMessageEntity,
                            loadForwardTopics = loadForwardTopics, forwardToTopic = forwardToTopic, recipientRepository = recipientRepository,
                            showAttachmentTabs = withTabs,
                            selectedKind = if (withTabs) null else horizonSection,
                            onSelectKind = if (withTabs) null else ({ kind -> horizonSection = kind }),
                            compactAttachmentTabs = compactChatProfileAttachments(detailViewport),
                        )
                    }
                }
                val identityModifier = if (sceneC || horizon) {
                    Modifier.fillMaxWidth()
                } else Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
                Column(
                    identityModifier,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val avatarAtRest by remember { derivedStateOf { collapse.value <= 0f } }
                    val avatarSlot: @Composable (Dp) -> Unit = { avatarSize ->
                    if (sceneC) {
                        val expandedLabel = stringResource(R.string.a11y_profile_photo_expanded_state)
                        val closeLabel = stringResource(R.string.a11y_profile_photo_collapse)
                        val nextLabel = stringResource(R.string.profile_gallery_next)
                        val previousLabel = stringResource(R.string.profile_gallery_previous)
                        val direction = LocalLayoutDirection.current
                        val history = inlineHistory
                        val pagingGesture = if (pagingReady && history != null && history.window.photos.size > 1) {
                            Modifier.pointerInput(history, direction) {
                                val minimumSwipe = (size.width * 0.17f).coerceIn(32.dp.toPx(), 64.dp.toPx())
                                var distance = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { distance = 0f },
                                    onDragEnd = {
                                        val logical = if (direction == LayoutDirection.Ltr) -distance else distance
                                        when {
                                            logical >= minimumSwipe -> history.move(1)
                                            logical <= -minimumSwipe -> history.move(-1)
                                        }
                                    }
                                ) { _, change -> distance += change }
                            }
                        } else Modifier
                        Box(
                            (if (info.photo != null && avatarAtRest && profileTransition?.flightActive() != true) {
                                pagingGesture.clickable(role = Role.Button) {
                                    if (!reveal.isRunning && !foldingPhoto) {
                                        if (revealAvailable && !photoExpanded && scrollState.value == 0) {
                                            photoExpanded = true
                                            scope.launch { animateReveal(1f) }
                                        } else {
                                            showPhoto = true
                                        }
                                    }
                                }.semantics {
                                    contentDescription = context.getString(R.string.a11y_profile_photo_open)
                                    if (photoExpanded) {
                                        stateDescription = photoPosition?.let { "$expandedLabel. $it" } ?: expandedLabel
                                        customActions = buildList {
                                            if (pagingReady && history != null) {
                                                if (history.selectedIndex > 0) {
                                                    add(CustomAccessibilityAction(previousLabel) { history.move(-1) })
                                                }
                                                if (history.selectedIndex < history.window.photos.lastIndex) {
                                                    add(CustomAccessibilityAction(nextLabel) { history.move(1) })
                                                }
                                            }
                                            add(CustomAccessibilityAction(closeLabel) {
                                                closeProfilePhoto()
                                                true
                                            })
                                        }
                                    }
                                }
                            } else Modifier).onGloballyPositioned { coordinates ->
                                val origin = coordinates.positionInWindow()
                                collapseGeometry.expandedAvatarAtZero = Rect(
                                    origin.x,
                                    origin.y + scrollState.value,
                                    origin.x + coordinates.size.width,
                                    origin.y + scrollState.value + coordinates.size.height
                                )
                            }
                        )
                    } else {
                    // Only an avatar with a photo is a control; without one there is nothing to open and nothing to announce.
                    // While a flight or mid-scroll collapse carries the avatar it is invisible, so it must not be tappable either.
                    Box(
                        (if (info.photo != null && avatarAtRest && (profileTransition == null || !profileTransition.flightActive())) {
                            Modifier.clickable(role = Role.Button) { showPhoto = true }
                                .semantics {
                                    contentDescription = context.getString(R.string.a11y_profile_photo_open)
                                }
                        } else {
                            Modifier
                        }).graphicsLayer {
                            alpha = expandedHeaderIdentityAlpha(collapse.value, collapseGeometry.overlayReady) *
                                (profileTransition?.headerVisibility() ?: 1f)
                        }.onGloballyPositioned { coordinates ->
                            val bounds = coordinates.boundsInWindow()
                            val zeroBounds = bounds.translate(0f, scrollState.value.toFloat())
                            collapseGeometry.expandedAvatarAtZero = zeroBounds
                            if (profileTransition != null && transitionFingerprint != null && (!sceneC || sceneHeights.measured)) {
                                val visualBounds = collapseGeometry.compactAvatar?.let { compact ->
                                    if (collapse.value > 0f) lerpRect(zeroBounds, compact, collapse.value) else bounds
                                } ?: bounds
                                val drawn = if (persistentName && collapsingOverlayActive(collapse.value))
                                    narrowHorizonIdentityFrame(collapseGeometry, collapse.value)?.avatar else null
                                profileTransition.reportAvatar(drawn ?: visualBounds, transitionFingerprint)
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        TelegramAvatar(info.initials, palette.accent, avatarSize, info.photo, observeFile, downloadFile,
                            Modifier.clearAndSetSemantics {})
                    }
                    }
                    }
                    val titleSlot: @Composable () -> Unit = {
                        val titleColor = if (sceneC) lerp(palette.textPrimary, Color.White, immersiveMix) else palette.textPrimary
                        val verifiedColor = if (sceneC) lerp(palette.accent, Color.White, immersiveMix) else palette.accent
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                            .graphicsLayer {
                                alpha = expandedHeaderIdentityAlpha(collapse.value, collapseGeometry.overlayReady) *
                                    (profileTransition?.headerVisibility() ?: 1f)
                            }
                            .onGloballyPositioned { coordinates ->
                                val bounds = coordinates.boundsInWindow()
                                val zeroBounds = bounds.translate(0f, scrollState.value.toFloat())
                                collapseGeometry.expandedTitleAtZero = zeroBounds
                                if (profileTransition != null && transitionFingerprint != null && (!sceneC || sceneHeights.measured)) {
                                    val visualBounds = collapseGeometry.compactTitle?.let { compact ->
                                        if (collapse.value > 0f) lerpRect(zeroBounds, compact, collapse.value) else bounds
                                    } ?: bounds
                                    val drawn = if (persistentName && collapsingOverlayActive(collapse.value))
                                        narrowHorizonIdentityFrame(collapseGeometry, collapse.value)?.title else null
                                    profileTransition.reportTitle(drawn ?: visualBounds, transitionFingerprint)
                                }
                            }
                            .then(
                                if (persistentName) Modifier.clearAndSetSemantics {}
                                else Modifier.semantics(mergeDescendants = true) { heading() },
                            )
                        ) {
                            Text(
                                info.profileTitleText(),
                                color = titleColor,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (sceneC && info.isVerified) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = stringResource(R.string.profile_badge_verified),
                                    tint = verifiedColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (sceneC && info.isPremium) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = stringResource(R.string.profile_badge_premium),
                                    tint = verifiedColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    val statusSlot: @Composable () -> Unit = {
                        val statusColor = when {
                            sceneC -> lerp(palette.textSecondary, Color.White.copy(alpha = 0.88f), immersiveMix)
                            horizon && info.kind == ProfileKind.Person && !info.isSelf && info.status == ProfilePresence.Online -> palette.accentInk
                            else -> palette.textSecondary
                        }
                        Box(
                            Modifier
                                .graphicsLayer {
                                    alpha = expandedHeaderIdentityAlpha(collapse.value, collapseGeometry.overlayReady) *
                                        (profileTransition?.headerVisibility() ?: 1f)
                                }
                                .onGloballyPositioned { coordinates ->
                                    val bounds = coordinates.boundsInWindow()
                                    val zeroBounds = bounds.translate(0f, scrollState.value.toFloat())
                                    collapseGeometry.expandedStatusAtZero = zeroBounds
                                    if (profileTransition != null && transitionFingerprint != null && (!sceneC || sceneHeights.measured)) {
                                        val visualBounds = collapseGeometry.compactStatus?.let { compact ->
                                            if (collapse.value > 0f) lerpRect(zeroBounds, compact, collapse.value) else bounds
                                        } ?: bounds
                                        val drawn = if (persistentName && collapsingOverlayActive(collapse.value))
                                            narrowHorizonIdentityFrame(collapseGeometry, collapse.value)?.status else null
                                        profileTransition.reportStatus(drawn ?: visualBounds, transitionFingerprint)
                                    }
                                }
                        ) {
                            ProfileSubtitle(info, lastSeenStyle, textColor = statusColor)
                        }
                    }
                    val badgesSlot: @Composable () -> Unit = {
                        Box(Modifier.graphicsLayer {
                            alpha = expandedBadgesAlpha(collapse.value) * (profileTransition?.headerVisibility() ?: 1f)
                        }) {
                            ProfileBadges(info, includeVerified = !sceneC, includePremium = !sceneC)
                        }
                    }
                    if (sceneC) {
                        ProfileSceneStage(
                            heights = sceneHeights,
                            scrollPx = { scrollState.value.toFloat() },
                            hasPhoto = info.photo != null,
                            reveal = { reveal.value },
                            reduceMotion = sceneReduceMotion,
                            pullDownPx = { stretch.distancePx },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            avatarSlot(112.dp); titleSlot(); statusSlot(); badgesSlot()
                        }
                    } else if (horizon) {
                        val actionSlot: (@Composable () -> Unit)? = if (showChatReturnAction && !preparing && !saving) {
                            { ChatProfileHeroActions(info.kind, returnFromProfile, chatMuted, onToggleChatMute, heroGift) }
                        } else null
                        ChatProfileFrame(
                            avatar = avatarSlot, title = titleSlot,
                            status = statusSlot.takeUnless { compactStatus.isNullOrBlank() },
                            badges = badgesSlot.takeIf { info.isVerified || info.isPremium },
                            primaryAction = actionSlot, viewportHeight = detailViewport,
                            onIdentityHeightPx = { identityHeightPx = it },
                            profileAudioPlayback = realCoverPlayback,
                            coverMotionPermitted = {
                                !showPhoto && !secretChatConfirm && !saving && !preparing &&
                                    !state.isLoading && state.error == null && horizonSection == null && collapse.value <= 0f &&
                                    profileTransition?.flightActive() != true && (profileTransition?.headerVisibility() ?: 1f) >= 1f
                            },
                        )
                    } else {
                        Column(
                            Modifier.fillMaxWidth().onSizeChanged { identityHeightPx = it.height },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            avatarSlot(112.dp)
                            Spacer(Modifier.height(16.dp))
                            titleSlot()
                            if (!compactStatus.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                statusSlot()
                            }
                        }
                        if (info.isVerified || info.isPremium) {
                            badgesSlot()
                        }
                    }
                    if (inlineProfileMusic) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
                            profileMusicSlot(true)
                        }
                    }
                    if (horizon) ChatProfileIntroDetails(profileIntroRows(context, info))
                    if (horizon && sharedMessages != null) {
                        ProfileAttachmentTabs(
                            kinds = chatSharedKinds, selected = horizonSection, counts = info.sharedCounts,
                            onSelect = { horizonSection = it }, compact = compactChatProfileAttachments(detailViewport),
                            horizonStyle = true,
                        )
                        // The selected section opens just below the strip in the same scroll owner.
                        // With nothing selected this does not even create the paging host.
                        if (horizonSection != null) renderAttachments(false)
                    }
                    Column(
                        Modifier.fillMaxWidth().then(
                            if (sceneC) Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            else if (horizon) Modifier.padding(horizontal = 20.dp)
                            else Modifier
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                    if (!horizon && showChatReturnAction && !isOwnProfile) {
                        Spacer(Modifier.height(14.dp))
                        ChatProfileReturnAction(info.kind, enabled = !preparing && !saving, onClick = returnFromProfile)
                    }
                    if (!inlineProfileMusic && tracks.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        profileMusicSlot(false)
                    }
                    if (isOwnProfile) {
                        Spacer(Modifier.height(14.dp))
                        // Equal-width actions at normal font sizes; stack with full labels if the screen or text is large.
                        // Keep the complete action names in accessibility semantics even when compact labels are shown.
                        val editDescription = stringResource(R.string.profile_action_edit)
                        val photoDescription = stringResource(R.string.profile_action_change_photo)
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val horizontal = maxWidth >= 320.dp && LocalDensity.current.fontScale < 1.3f
                            // Edit is the primary action (accent fill); the photo change is the secondary one (neutral tonal).
                            // Both used to be accent-tinted, and a crimson accent made the tonal pair read as a destructive wine.
                            val editButton: @Composable (Modifier) -> Unit = { actionModifier ->
                                Button(
                                    onClick = onEdit,
                                    enabled = !state.isLoading && state.error == null && !saving && !preparing,
                                    shape = styledShape(14.dp),
                                    modifier = actionModifier.heightIn(min = 48.dp).semantics { contentDescription = editDescription },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                                ) {
                                    Text(
                                        if (horizontal) stringResource(R.string.profile_action_edit_short) else editDescription,
                                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            val changePhotoButton: @Composable (Modifier) -> Unit = { actionModifier ->
                                FilledTonalButton(
                                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    enabled = !saving && !preparing,
                                    shape = styledShape(14.dp),
                                    modifier = actionModifier.heightIn(min = 48.dp).semantics { contentDescription = photoDescription },
                                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = palette.surface2, contentColor = palette.textPrimary)
                                ) {
                                    Text(
                                        if (preparing) stringResource(R.string.profile_photo_preparing)
                                        else if (horizontal) stringResource(R.string.profile_action_change_photo_short)
                                        else photoDescription,
                                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            if (horizontal) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    editButton(Modifier.weight(1f))
                                    changePhotoButton(Modifier.weight(1f))
                                }
                            } else {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    editButton(Modifier.fillMaxWidth())
                                    changePhotoButton(Modifier.fillMaxWidth())
                                }
                            }
                        }
                    } else if (!horizon && info.ownIdentityKnown && !info.isSelf &&
                        (info.kind == ProfileKind.Person || info.kind == ProfileKind.Secret)
                    ) {
                        Spacer(Modifier.height(14.dp))
                        FilledTonalButton(
                            onClick = { onSendGift?.invoke(info.id, info.title) ?: onGifts(info.id, false, info.title) },
                            shape = styledShape(14.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (showChatReturnAction) palette.surface2 else palette.accentSoft,
                                contentColor = if (showChatReturnAction) palette.textPrimary else palette.accentInk,
                            )
                        ) {
                            Icon(Icons.Rounded.CardGiftcard, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.profile_monetization_gifts_send), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!moveSecretToOverflow && secretChatAvailable) {
                        TextButton(
                            onClick = openSecretConfirmation,
                            enabled = !secretChatBusy
                        ) {
                            Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp), tint = palette.accent)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.secret_chat_start_from_profile), color = palette.accentInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    }
                }
                if (isOwnProfile) ProfileMonetizationLinks(
                    onPremium = onPremium,
                    onStars = onStars,
                    onGifts = { onGifts(info.id, true, info.title) }
                )
                if (profileGifts.isNotEmpty() && info.kind != ProfileKind.Group && (isOwnProfile || !info.isSelf)) {
                    ProvideGiftFileAccess(GiftFileAccess(observeFile, downloadFile)) {
                        ProfileGiftsShowcase(
                            gifts = profileGifts,
                            onOpenAllGifts = { onGifts(info.id, isOwnProfile, info.title) }
                        )
                    }
                }
                ProfileRowsCard(profileRows(context, info, withSharedCounts = sharedMessages == null, includeIntro = !horizon), onOpenMessageEntity)
                if (onManage != null && info.groupAdmin?.canManageAnything == true) {
                    GroupManagementEntry(info.kind, onManage)
                }
                if (info.personalChatId > 0L) {
                    TextButton(onClick = { onOpenLinkedChannel(info.personalChatId) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text(buildString {
                            append(stringResource(R.string.feature_linked_channel))
                            if (info.personalChatTitle.isNotBlank()) {
                                append(": ")
                                append(info.personalChatTitle)
                            }
                        }, color = palette.accentInk)
                    }
                }
                if (info.canListMembers) ProfileMembersLink(info.memberCount, onMembers)
                chatLibrary?.let { link -> ChatLibraryMusicRow(info.id, link.accountId) { link.onOpen(info.id) } }
                if (!horizon && sharedMessages != null && attachments != ProfileAttachmentAccess.Unknown) renderAttachments(true)
            }
            // Hidden tabs are local navigation, not profile data. Keep their escape hatch available
            // when the profile is still loading or when its network refresh could not fill in info.
            if (isOwnProfile && hiddenTabs.isNotEmpty()) HiddenTabsSection(hiddenTabs, onOpenTab)
            // A settings-style row in its own card, not a bare accent link that reads as a section header.
            if (isOwnProfile && state.info != null) Column(Modifier.profileCardSurface().padding(vertical = 4.dp)) {
                ProfileLinkRow(Icons.Rounded.Notifications, stringResource(R.string.profile_notifications), onNotifications)
            }
            // The first read has no profile yet; a spinner says so, where a blank page would look finished.
            if (state.info == null && state.isLoading) Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = loadingText }, color = palette.accent)
            }
            if (state.info == null && !state.isLoading && state.error == null) Text(stringResource(R.string.profile_info_not_loaded), color = palette.textSecondary, modifier = Modifier.padding(24.dp))
            photoError?.let { Text(it, color = palette.danger, modifier = Modifier.padding(20.dp).errorAnnouncement()) }
                }
        if (sceneC) {
            state.info?.let { info ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .layout { measurable, constraints ->
                            val heightPx = (sceneFrame?.stageBottomPx
                                ?: (toolbarHeightPx + sceneHeights.stageHeightPx).toFloat())
                                .roundToInt()
                                .coerceAtLeast(0)
                            val placeable = measurable.measure(
                                constraints.copy(minHeight = heightPx, maxHeight = heightPx)
                            )
                            layout(placeable.width, heightPx) {
                                placeable.place(0, 0)
                            }
                        }
                        .profileSceneCover(
                            palette = palette,
                            accentTheme = info.profileAccentTheme,
                            density = scenePreset,
                            collapse = { collapse.value },
                            reveal = { if (revealAvailable) reveal.value else 0f },
                            reduceMotion = sceneReduceMotion
                        )
                )
                val adjacentPhotos = if (pagingReady && inlineHistory != null) {
                    listOfNotNull(
                        inlineHistory.window.photos.getOrNull(inlineHistory.selectedIndex - 1),
                        inlineHistory.window.photos.getOrNull(inlineHistory.selectedIndex + 1)
                    ).map { AvatarPhoto(it.smallFileId, it.bigFileId, it.photoId) }
                } else emptyList()
                ProfileSceneAvatarLayer(
                    initials = info.initials,
                    color = palette.accent,
                    photo = inlineHistory?.selected?.takeIf { revealActive }?.let {
                        AvatarPhoto(it.smallFileId, it.bigFileId, it.photoId)
                    } ?: info.photo,
                    frame = { sceneFrame },
                    reveal = { if (revealAvailable) reveal.value else 0f },
                    visibility = {
                        val base = if (profileTransition?.flightActive() == true) 0f
                        else profileTransition?.headerVisibility() ?: 1f
                        base * (1f - windowProgress(collapse.value, 0.80f, 0.96f))
                    },
                    loadLargePhoto = revealActive && revealAvailable,
                    observeFile = observeFile,
                    downloadFile = downloadFile,
                    surfaceFadeColor = palette.screen,
                    photoCount = if (pagingReady && (inlineHistory?.totalCount ?: 0) > 1) inlineHistory!!.totalCount else 0,
                    photoIndex = inlineHistory?.selectedIndex ?: 0,
                    accountId = accountId,
                    profileId = info.id,
                    adjacentPhotos = adjacentPhotos,
                    modifier = Modifier.matchParentSize()
                )
            }
            // Fixed viewport: this node does not scroll, so its size is the full profile viewport height.
            Column(
                Modifier.fillMaxSize().nestedScroll(stretchConnection).onGloballyPositioned {
                    sceneHeights.viewportHeightPx = it.size.height
                }
            ) {
                Column(Modifier.fillMaxWidth().verticalScroll(scrollState).padding(bottom = 28.dp)) {
                    // The content is at least the viewport plus the stage travel, so short profiles can still reach full collapse.
                    val topOffsetDp = with(LocalDensity.current) { toolbarHeightPx.toDp() } + 12.dp
                    Column(Modifier.fillMaxWidth().heightIn(min = with(LocalDensity.current) {
                        profileSceneMinContentHeightPx(
                            sceneHeights.viewportHeightPx.toFloat(),
                            (sceneHeights.stageHeightPx + sceneHeights.stageTopPx - sceneHeights.toolbarBottomPx).toFloat()
                        ).toDp()
                    })) {
                        Spacer(Modifier.height(topOffsetDp))
                        if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = loadingText })
                        state.error?.let { ProfileLoadError(it.resolve(), state.isLoading, onRefresh) }
                        scrollBody()
                    }
                }
            }
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .onGloballyPositioned { sceneHeights.toolbarBottomPx = it.boundsInWindow().bottom.toInt() }
                    .onSizeChanged { toolbarHeightPx = it.height }
            ) {
                toolbarComposable()
            }
            state.info?.let { info ->
                if (profileGifts.isNotEmpty() && info.kind != ProfileKind.Group && info.kind != ProfileKind.Channel &&
                    (isOwnProfile || !info.isSelf)
                ) {
                    ProvideGiftFileAccess(GiftFileAccess(observeFile, downloadFile)) {
                        ProfileHeaderPinnedGifts(
                            gifts = profileGifts,
                            emojiStatusUpgradedGiftId = info.emojiStatusUpgradedGiftId,
                            frame = { sceneFrame },
                            reveal = { if (revealAvailable) reveal.value else 0f },
                            preset = scenePreset,
                            reduceMotion = sceneReduceMotion,
                            stageTopLocalPx = (sceneHeights.stageTopPx - sceneHeights.windowTopPx).toFloat().coerceAtLeast(0f),
                            toolbarBottomLocalPx = (sceneHeights.toolbarBottomPx - sceneHeights.windowTopPx).toFloat().coerceAtLeast(0f),
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                toolbarComposable()
                if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = loadingText })
                state.error?.let { ProfileLoadError(it.resolve(), state.isLoading, onRefresh) }
                Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(bottom = 28.dp)) {
                    scrollBody()
                }
            }
        }
        state.info?.let { info ->
            val overlayActive by remember(collapse) { derivedStateOf { collapsingOverlayActive(collapse.value) } }
            if (overlayActive && collapseGeometry.overlayReady &&
                (profileTransition == null || !profileTransition.flightActive())
            ) {
                ProfileCollapsingOverlay(
                    collapse = { collapse.value },
                    geometry = collapseGeometry,
                    title = info.profileTitleText(),
                    status = compactStatus.orEmpty(),
                    singleTitle = sceneC,
                    preferCompactOverlayTitle = persistentName,
                    avatar = if (sceneC) null else ({
                        TelegramAvatar(info.initials, palette.accent, 112.dp, info.photo, observeFile, downloadFile,
                            Modifier.clearAndSetSemantics {})
                    })
                )
            }
        }
        }
    }
    // Profile photo ids are distinct from message ids. History loads only after the avatar is tapped.
    if (showPhoto && photo != null) key(state.info?.id, photo.photoId, photo.bigFileId) {
        ProfilePhotoGallery(
            profileId = state.info?.id ?: 0L, avatar = photo, own = isOwnProfile,
            observeFile = observeFile, downloadFile = downloadFile, loadPhotos = loadProfilePhotos,
            deletePhoto = deleteMyProfilePhoto, setAsMain = setPreviousProfilePhoto,
            onChanged = onRefresh, onClose = { showPhoto = false },
            autoDownloadFile = autoDownloadFile,
            sharedHistory = inlineHistory
        )
    }
    pendingPhoto?.let { selected ->
        fun discard() { if (!saving) { pendingPhoto = null; scope.launch { importer.discard(selected) } } }
        BackHandler(onBack = ::discard)
        Column(Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).windowInsetsPadding(WindowInsets.safeDrawing)) {
            ProfileToolbar(stringResource(R.string.profile_photo_new_title), ::discard)
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                LocalMediaImage(selected.path, Modifier.size(240.dp).clip(CircleShape))
                Text(stringResource(R.string.profile_photo_preview_hint), color = palette.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                TextButton(enabled = !saving, onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(stringResource(R.string.profile_photo_pick_other), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                if (saving) CircularProgressIndicator(Modifier.padding(top = 8.dp).size(24.dp), color = palette.accent)
                photoError?.let { Text(it, color = palette.danger, modifier = Modifier.padding(top = 12.dp).errorAnnouncement()) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = ::discard, enabled = !saving, shape = styledShape(16.dp), modifier = Modifier.weight(1f).height(50.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = palette.accentSoft, contentColor = palette.accentInk)) { Text(stringResource(R.string.common_cancel), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                Button(enabled = !saving, shape = styledShape(16.dp), modifier = Modifier.weight(1f).height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent), onClick = { scope.launch {
                        saving = true; photoError = null
                        try {
                            val result = setPhoto(selected)
                            if (result.isSuccess) pendingPhoto = null
                            else photoError = result.exceptionOrNull().userMessage(context, R.string.profile_photo_update_failed)
                        } finally { saving = false }
                    } }) { Text(if (saving) stringResource(R.string.common_saving) else stringResource(R.string.profile_photo_set), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
    state.info?.takeIf { secretChatConfirm && secretChatAvailable }?.let { info ->
        // The error and the progress bar sit under the message, inside the dialog's own scroll area.
        val statusContent: @Composable () -> Unit = {
            secretChatError?.let {
                Text(it, color = palette.danger, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp).errorAnnouncement())
            }
            if (secretChatBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp), color = palette.accent)
        }
        BeyGramDialog(
            onDismissRequest = { if (!secretChatBusy) { secretChatConfirm = false; secretChatError = null } },
            title = stringResource(R.string.secret_chat_start_title),
            message = stringResource(R.string.secret_chat_start_message),
            content = if (secretChatError != null || secretChatBusy) statusContent else null,
            confirmText = stringResource(R.string.secret_chat_start_confirm),
            confirmEnabled = !secretChatBusy,
            onConfirm = {
                val create = startSecretChat ?: return@BeyGramDialog
                val requestedOwner = accountId to info.id
                if (secretChatBusy || currentSecretOwner.value != requestedOwner) return@BeyGramDialog
                scope.launch {
                    if (secretChatBusy || currentSecretOwner.value != requestedOwner) return@launch
                    secretChatBusy = true
                    secretChatError = null
                    try {
                        create(info.id)
                            .onSuccess { chatId ->
                                if (currentSecretOwner.value == requestedOwner) {
                                    secretChatConfirm = false
                                    onSecretChatOpened(chatId)
                                }
                            }
                            .onFailure {
                                if (currentSecretOwner.value == requestedOwner) {
                                    secretChatError = it.userMessage(context, R.string.secret_chat_create_failed)
                                }
                            }
                    } finally {
                        secretChatBusy = false
                    }
                }
            },
            dismissText = stringResource(R.string.common_cancel),
            dismissEnabled = !secretChatBusy,
            onDismiss = { secretChatConfirm = false; secretChatError = null }
        )
    }
}

/**
 * A failed profile refresh must not hide information already in the state.
 * The error is separate from photo upload/import failures.
 */
@Composable
internal fun ProfileLoadError(message: String, loading: Boolean, onRetry: () -> Unit) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).errorAnnouncement(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(message, color = palette.danger, fontSize = 14.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry, enabled = !loading, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.common_retry))
        }
    }
}

@Composable internal fun ProfileSubtitle(
    info: ProfileInfo,
    lastSeenStyle: LastSeenStyle,
    textColor: Color = beyGramPalette().textSecondary
) {
    // Тик времени перерисовывает только подпись, а не весь экран профиля.
    val now by rememberPresenceClock(info.status is ProfilePresence.LastSeen)
    Text(info.subtitle(lastSeenStyle, now), color = textColor, fontSize = 14.sp, textAlign = TextAlign.Center)
}

/** The presence line for the compact toolbar identity (#999); the text the big subtitle shows. */
@Composable
internal fun ProfileInfo.profileSubtitleLine(lastSeenStyle: LastSeenStyle): String =
    subtitle(lastSeenStyle, System.currentTimeMillis())

/** The name a profile shows: the server's title, or the placeholder that tells a deleted account from a nameless one. */
@Composable
private fun ProfileInfo.profileTitleText(): String =
    title.ifBlank { stringResource(if (status is ProfilePresence.DeletedAccount) R.string.deleted_account_name else R.string.user_name_unknown) }

@Composable internal fun ProfileInfo.subtitle(lastSeenStyle: LastSeenStyle, nowMillis: Long): String = when (kind) {
    ProfileKind.Group -> memberCount?.let { count ->
        onlineMemberCount?.let { stringResource(R.string.profile_group_members_online_count, count, it) } ?: stringResource(R.string.profile_group_members_count, count)
    } ?: stringResource(R.string.profile_type_group)
    ProfileKind.Channel -> memberCount?.let { stringResource(R.string.profile_channel_subscribers_count, it) } ?: stringResource(R.string.profile_type_channel)
    ProfileKind.Secret -> stringResource(R.string.profile_secret_chat_status, status?.let { presenceText(it, lastSeenStyle, nowMillis).resolve() }.orEmpty())
    ProfileKind.Bot -> stringResource(R.string.profile_type_bot)
    ProfileKind.Person -> if (isSelf) stringResource(R.string.profile_own_account_telegram) else status?.let { presenceText(it, lastSeenStyle, nowMillis).resolve() }.orEmpty()
}

/** Подготавливает новое фото и удаляет прежнее. Если подготовка падает, прежнее фото не трогаем. */
internal suspend fun <T : Any> replacePendingPhoto(previous: T?, prepare: suspend () -> T, discard: suspend (T) -> Unit): T {
    val next = prepare()
    previous?.let { discard(it) }
    return next
}

/** День рождения для строки профиля; год показываем, только если аккаунт его указал. Null, если дата не сходится с календарём. */
internal fun birthdayText(birthday: ProfileBirthday, locale: Locale): String? = runCatching {
    if (birthday.year == null) MonthDay.of(birthday.month, birthday.day).format(DateTimeFormatter.ofPattern("d MMMM", locale))
    else LocalDate.of(birthday.year, birthday.month, birthday.day).format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
}.getOrNull()

/** Строки карточки профиля. Счётчики медиа входят сюда, только если под профилем нет вкладок с ними. */
internal fun profileRows(context: Context, info: ProfileInfo, withSharedCounts: Boolean, includeIntro: Boolean = true): List<ProfileDetailRow> = buildList {
    fun add(row: Pair<String, String>) { add(ProfileDetailRow(row.first, row.second)) }
    if (includeIntro) profilePhoneRow(context, info)?.let { this@buildList.add(it) }
    val names = info.publicUsernames()
    names.firstOrNull()?.let { add(ProfileDetailRow(context.getString(R.string.profile_username), usernames = listOf(it))) }
    if (names.size > 1) add(ProfileDetailRow(context.getString(R.string.profile_username_also), usernames = names.drop(1)))
    if (includeIntro) profileAboutRow(context, info)?.let { this@buildList.add(it) }
    info.birthday?.let { birthdayText(it, Locale.getDefault()) }?.let { add(context.getString(R.string.profile_row_birthday) to it) }
    if (info.address.isNotBlank()) add(context.getString(R.string.profile_row_address) to info.address)
    info.businessHours?.let { businessHoursText(context, it) }?.let { add(context.getString(R.string.profile_hours_title) to it) }
    info.commonGroupCount?.let { add(context.getString(R.string.profile_row_common_groups) to it.toString()) }
    if (info.inviteLink.isNotBlank()) add(context.getString(R.string.profile_row_invite_link) to info.inviteLink)
    // The public header carries group/subscriber counts and the Bot/Secret distinction.
    if (info.isSelf) add(context.getString(R.string.profile_row_type) to context.getString(R.string.profile_type_own_account))
    // Со вкладками счётчики стоят в заголовках; без них (профиль участника) остаются строками карточки.
    if (withSharedCounts) info.sharedCounts?.let { counts ->
        counts.media?.let { add(context.getString(R.string.profile_shared_media) to it.toString()) }
        counts.files?.let { add(context.getString(R.string.profile_shared_files) to it.toString()) }
        counts.links?.let { add(context.getString(R.string.profile_shared_links) to it.toString()) }
        counts.voice?.let { add(context.getString(R.string.profile_shared_voice) to it.toString()) }
    }
}

private fun profilePhoneRow(context: Context, info: ProfileInfo): ProfileDetailRow? =
    info.phone.takeIf(String::isNotBlank)?.let {
        ProfileDetailRow(context.getString(R.string.profile_row_phone), "+${it.removePrefix("+")}")
    }

private fun profileAboutRow(context: Context, info: ProfileInfo): ProfileDetailRow? =
    info.bio.takeIf(String::isNotBlank)?.let {
        val label = if (info.kind == ProfileKind.Group || info.kind == ProfileKind.Channel)
            R.string.profile_row_description else R.string.profile_about_me
        ProfileDetailRow(context.getString(label), it)
    }

/** Move, do not duplicate or enrich, the server-visible phone and about lines. */
internal fun profileIntroRows(context: Context, info: ProfileInfo): List<ProfileDetailRow> =
    listOfNotNull(profileAboutRow(context, info), profilePhoneRow(context, info))

internal fun canOfferProfileSecretChat(info: ProfileInfo?, hasHandler: Boolean): Boolean =
    hasHandler && info != null && info.kind == ProfileKind.Person && !info.isSelf &&
        SecretChatEligibility.canStart(
            userId = info.id,
            isSelf = info.isSelf,
            isBot = info.status is ProfilePresence.Bot,
            isDeleted = info.status is ProfilePresence.DeletedAccount,
        )

internal fun canOfferProfileHeroGift(info: ProfileInfo, verifiedHero: Boolean): Boolean =
    verifiedHero && info.kind == ProfileKind.Person && info.ownIdentityKnown && !info.isSelf &&
        !info.isBlocked && info.status != ProfilePresence.Bot && info.status != ProfilePresence.DeletedAccount

@Composable
internal fun ChatProfileHeroActions(
    kind: ProfileKind,
    onChat: () -> Unit,
    muted: Boolean?,
    onToggleMute: (() -> Unit)?,
    onGift: (() -> Unit)? = null,
) {
    val channel = kind == ProfileKind.Channel
    val chat = stringResource(if (channel) R.string.profile_type_channel else R.string.chat_unknown_title)
    val returnLabel = stringResource(if (channel) R.string.profile_action_return_channel else R.string.profile_action_return_chat)
    val sound = stringResource(R.string.chat_settings_sound)
    val soundAction = stringResource(if (muted == true) R.string.feature_unmute_chat else R.string.feature_mute_chat)
    val mutedState = if (muted == true) stringResource(R.string.a11y_chat_muted) else null
    val gift = stringResource(R.string.service_gift)
    ChatProfileQuickActions(buildList {
        add(ChatProfileQuickAction(chat, Icons.Rounded.Forum, onChat, spokenAction = returnLabel))
        if (muted != null && onToggleMute != null) {
            add(ChatProfileQuickAction(
                sound, if (muted) Icons.Rounded.NotificationsOff else Icons.Rounded.Notifications, onToggleMute,
                tag = "chat_profile_sound", spokenAction = soundAction, checked = !muted, spokenState = mutedState,
            ))
        }
        if (onGift != null) add(ChatProfileQuickAction(gift, Icons.Rounded.CardGiftcard, onGift, tag = "chat_profile_gift"))
    })
}

@Composable
internal fun ChatProfileIntroDetails(rows: List<ProfileDetailRow>) {
    if (rows.isEmpty()) return
    val palette = beyGramPalette()
    val style = LocalDesignSystem.current.style
    val frosted = usesHorizonFrostedMaterial()
    val infoShape = styledShape(14.dp)
    val elevation = profileInlineChrome(style, LocalBeyGramDarkTheme.current).dayElevation
    val summaryLines = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    val surface = when {
        frosted -> Modifier.horizonFrostedSurface(16.dp)
        style == DesignStyle.Material2 -> Modifier
            .then(if (elevation > 0.dp) Modifier.shadow(elevation, infoShape, clip = false) else Modifier)
            .clip(infoShape).background(palette.surface)
        style == DesignStyle.Material3 -> Modifier.clip(infoShape).background(palette.surface2)
        else -> Modifier
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 468.dp).fillMaxWidth().then(surface)) {
            for ((index, row) in rows.withIndex()) {
                if (index > 0) HorizontalDivider(
                    thickness = 0.5.dp,
                    color = if (frosted) Color.White.copy(alpha = 0.08f) else palette.divider,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                var expanded by rememberSaveable(row.label, row.value) { mutableStateOf(false) }
                var truncated by remember(row.label, row.value, summaryLines) { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(row.label, color = palette.accentInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    SelectionContainer {
                        Text(
                            row.value, color = palette.textPrimary, fontSize = 15.sp, lineHeight = 20.sp,
                            maxLines = if (expanded) Int.MAX_VALUE else summaryLines,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow },
                        )
                    }
                    if (truncated || expanded) {
                        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(if (expanded) R.string.music_show_less else R.string.search_show_more))
                        }
                    }
                }
            }
        }
    }
}

/** Карточка строк профиля: подпись над значением, разделители между строками. */
@Composable
internal fun ProfileRowsCard(rows: List<ProfileDetailRow>, onOpenUsername: ((MessageEntityLink) -> Unit)? = null) {
    if (rows.isEmpty()) return
    val palette = beyGramPalette()
    Column(Modifier.profileCardSurface().padding(vertical = 4.dp)) {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = palette.divider, modifier = Modifier.padding(start = 20.dp))
            if (row.usernames.isNotEmpty()) ProfileUsernameRow(row, onOpenUsername)
            else InfoRow(row.label, row.value)
        }
    }
}

/** Значки подтверждения и Premium под названием. */
@Composable
internal fun ProfileBadges(info: ProfileInfo, includeVerified: Boolean = true, includePremium: Boolean = true) {
    val palette = beyGramPalette()
    val items = listOfNotNull(
        if (includeVerified && info.isVerified) stringResource(R.string.profile_badge_verified) else null,
        if (includePremium && info.isPremium) stringResource(R.string.profile_badge_premium) else null
    )
    if (items.isNotEmpty()) Text(
        items.joinToString(" · "),
        color = palette.accentInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
    )
}

/** One header style for every profile section: small semibold capitals in the secondary text colour. */
@Composable
internal fun ProfileSectionHeader(title: String) {
    Text(
        title.uppercase(),
        color = beyGramPalette().textSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp).semantics { heading() }
    )
}

/** Points of entry to the read-only monetization screens; they never buy anything by themselves. */
@Composable
private fun ProfileMonetizationLinks(onPremium: () -> Unit, onStars: () -> Unit, onGifts: () -> Unit) {
    val palette = beyGramPalette()
    ProfileSectionHeader(stringResource(R.string.profile_monetization_header))
    Column(
        Modifier.profileCardSurface()
            .padding(vertical = 4.dp)
    ) {
        ProfileLinkRow(Icons.Rounded.WorkspacePremium, stringResource(R.string.profile_monetization_premium), onPremium)
        HorizontalDivider(color = palette.divider, modifier = Modifier.padding(start = ProfileLinkDividerInset))
        ProfileLinkRow(Icons.Rounded.Star, stringResource(R.string.profile_monetization_stars), onStars)
        HorizontalDivider(color = palette.divider, modifier = Modifier.padding(start = ProfileLinkDividerInset))
        ProfileLinkRow(Icons.Rounded.CardGiftcard, stringResource(R.string.profile_monetization_gifts_own), onGifts)
    }
}

/** Where a divider of a profile link card starts: under the label, past the icon. */
private val ProfileLinkDividerInset = 52.dp

/**
 * A tappable row of a profile card, drawn like a settings row: the icon takes [settingsIconTint], so the profile and
 * the settings lists use one rule for their icons, and the label takes the primary text colour.
 */
@Composable
private fun ProfileLinkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = settingsIconTint(), modifier = Modifier.size(22.dp))
        Text(label, color = palette.textPrimary, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(start = 14.dp))
        Icon(Icons.Rounded.ChevronRight, null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun InfoRow(label: String, value: String) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}) {
        Text(label, color = palette.accentInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        SelectionContainer { Text(value, color = palette.textPrimary, fontSize = 16.sp, lineHeight = 22.sp) }
    }
}

/** Разделы, скрытые из нижнего меню, открываются отсюда так же, как с панели. */
@Composable
private fun HiddenTabsSection(hiddenTabs: List<MainTab>, onOpenTab: (MainTab) -> Unit) {
    val palette = beyGramPalette()
    ProfileSectionHeader(stringResource(R.string.profile_hidden_tabs_header))
    Column(Modifier.profileCardSurface().padding(vertical = 4.dp)) {
        hiddenTabs.forEachIndexed { index, tab ->
            if (index > 0) HorizontalDivider(color = palette.divider, modifier = Modifier.padding(start = 56.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onOpenTab(tab) }.padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(tab.icon, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(tab.title, color = palette.textPrimary, fontSize = 16.sp)
                    Text(stringResource(R.string.profile_hidden_tab_hint), color = palette.textSecondary, fontSize = 12.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Stable
internal class ProfileCollapseGeometry {
    var expandedAvatarAtZero by mutableStateOf<Rect?>(null)
    var expandedTitleAtZero by mutableStateOf<Rect?>(null)
    var expandedStatusAtZero by mutableStateOf<Rect?>(null)
    var compactAvatar by mutableStateOf<Rect?>(null)
    var compactTitle by mutableStateOf<Rect?>(null)
    var compactStatus by mutableStateOf<Rect?>(null)

    val overlayReady: Boolean
        get() = expandedAvatarAtZero != null && compactAvatar != null
}

internal data class NarrowHorizonIdentityFrame(
    val avatar: Rect,
    val title: Rect,
    val status: Rect?,
    val titleScale: Float,
    val statusScale: Float,
)

/**
 * The expanded portrait is above the text and the compact portrait is beside it.
 * Move/shrink sideways first, keeping the expanded vertical gap; only then rise in the
 * nonintersecting compact columns. Both halves are driven by the existing scroll clock.
 */
internal fun narrowHorizonIdentityFrame(
    bounds: ProfileCollapseGeometry,
    collapse: Float,
): NarrowHorizonIdentityFrame? {
    val avStart = bounds.expandedAvatarAtZero ?: return null
    val avEnd = bounds.compactAvatar ?: return null
    val nameStart = bounds.expandedTitleAtZero ?: return null
    val nameEnd = bounds.compactTitle ?: return null
    fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    fun mix(start: Float, end: Float, at: Float): Float = start + (end - start) * at
    val split = 0.46f
    val lateral = ease(collapse / split)
    val rise = ease((collapse - split) / (1f - split))
    val avatarLeft = mix(avStart.left, avEnd.left, lateral)
    val avatarTop = mix(avStart.top, avEnd.top, rise)
    val avatarBounds = Rect(
        avatarLeft,
        avatarTop,
        avatarLeft + mix(avStart.width, avEnd.width, lateral),
        avatarTop + mix(avStart.height, avEnd.height, lateral),
    )
    // The moving one-line title is a scaled compact layout, so its height can differ
    // slightly from the measured expanded glyph box at 200%. Reserve the status lane.
    val maxTitleScale = if (nameEnd.height > 0f) bounds.expandedStatusAtZero?.let {
        ((it.top - nameStart.top) / nameEnd.height).coerceAtLeast(1f)
    } else null
    val startTitleScale = minOf(26f / 17f, maxTitleScale ?: Float.POSITIVE_INFINITY)
    val titleScale = mix(startTitleScale, 1f, lateral)
    val titleLeft = mix(nameStart.center.x - nameEnd.width * startTitleScale / 2f, nameEnd.left, lateral)
    val titleTop = mix(nameStart.top, nameEnd.top, rise)
    val titleBounds = Rect(titleLeft, titleTop, titleLeft + nameEnd.width * titleScale, titleTop + nameEnd.height * titleScale)
    val statusScale = mix(1f, 13f / 14f, lateral)
    val statusBounds = bounds.expandedStatusAtZero?.let { start ->
        bounds.compactStatus?.let { end ->
            val left = mix(start.left, end.left, lateral)
            val top = mix(start.top, end.top, rise)
            val scaleFromCompact = (14f / 13f) * statusScale
            Rect(left, top, left + end.width * scaleFromCompact, top + end.height * scaleFromCompact)
        }
    }
    return NarrowHorizonIdentityFrame(avatarBounds, titleBounds, statusBounds, titleScale, statusScale)
}

/**
 * Single scroll-driven collapsing identity layer (#999): moves the avatar, name and status
 * smoothly between the centered expanded header and the compact two-line toolbar without
 * clipping by the scroll container or duplicating elements at intermediate scroll offsets.
 */
@Composable
internal fun ProfileCollapsingOverlay(
    collapse: () -> Float,
    geometry: ProfileCollapseGeometry,
    title: String,
    status: String,
    singleTitle: Boolean = false,
    preferCompactOverlayTitle: Boolean = false,
    avatar: (@Composable () -> Unit)?
) {
    val palette = beyGramPalette()
    val density = LocalDensity.current
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val expandedAvatar = geometry.expandedAvatarAtZero
    val compactAvatar = geometry.compactAvatar
    val expandedTitle = geometry.expandedTitleAtZero
    val compactTitle = geometry.compactTitle
    val expandedStatus = geometry.expandedStatusAtZero
    val compactStatus = geometry.compactStatus
    val narrowFrame by remember(preferCompactOverlayTitle, geometry, collapse) {
        derivedStateOf { if (preferCompactOverlayTitle) narrowHorizonIdentityFrame(geometry, collapse()) else null }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOrigin = it.positionInWindow() }
            .clearAndSetSemantics {}
    ) {
        if (avatar != null && expandedAvatar != null && compactAvatar != null) {
            val avatarLayoutPx = with(density) { 112.dp.toPx() }
            Box(
                Modifier
                    .graphicsLayer {
                        val c = collapse()
                        val current = narrowFrame?.avatar ?: lerpRect(expandedAvatar, compactAvatar, c)
                        translationX = current.left - overlayOrigin.x
                        translationY = current.top - overlayOrigin.y
                        scaleX = current.width / avatarLayoutPx
                        scaleY = current.height / avatarLayoutPx
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .size(112.dp)
            ) {
                avatar()
            }
        }
        if (expandedTitle != null && compactTitle != null && title.isNotBlank()) {
            val expandedWidthDp = with(density) { expandedTitle.width.toDp() }
            val compactWidthDp = with(density) { compactTitle.width.toDp() }
            if (!preferCompactOverlayTitle) Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(expandedWidthDp)
                    .graphicsLayer {
                        val c = collapse()
                        val crossfade = if (singleTitle) 0f else collapsingTextCrossfade(c)
                        val scale = 1f + (17f / 26f - 1f) * c
                        translationX = expandedTitle.left + (compactTitle.left - expandedTitle.left) * c - overlayOrigin.x
                        translationY = expandedTitle.top + (compactTitle.top - expandedTitle.top) * c - overlayOrigin.y
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - crossfade
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            )
            if (!singleTitle || preferCompactOverlayTitle) {
                // In the narrow high-font profile the ellipsizing compact variant is the only
                // moving name. Using its existing bounds avoids overprinting the expanded variant.
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = compactWidthDp)
                        .graphicsLayer {
                            val c = collapse()
                            val crossfade = if (preferCompactOverlayTitle) 1f else collapsingTextCrossfade(c)
                            val frame = narrowFrame
                            val scale = frame?.titleScale ?: (26f / 17f + (1f - 26f / 17f) * c)
                            val startLeft = expandedTitle.center.x - (compactTitle.width * (26f / 17f)) / 2f
                            translationX = (frame?.title?.left ?: (startLeft + (compactTitle.left - startLeft) * c)) - overlayOrigin.x
                            translationY = (frame?.title?.top ?: (expandedTitle.top + (compactTitle.top - expandedTitle.top) * c)) - overlayOrigin.y
                            scaleX = scale
                            scaleY = scale
                            alpha = crossfade
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                )
            }
        }
        if (expandedStatus != null && compactStatus != null && status.isNotBlank()) {
            val statusWidthDp = with(density) {
                if (singleTitle) maxOf(expandedStatus.width, compactStatus.width * (14f / 13f)).toDp()
                else compactStatus.width.toDp() * (14f / 13f)
            }
            Text(
                text = status,
                color = palette.textSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = statusWidthDp)
                    .graphicsLayer {
                        val c = collapse()
                        val frame = narrowFrame
                        val scale = frame?.statusScale ?: (1f + (13f / 14f - 1f) * c)
                        translationX = (frame?.status?.left ?: (expandedStatus.left + (compactStatus.left - expandedStatus.left) * c)) - overlayOrigin.x
                        translationY = (frame?.status?.top ?: (expandedStatus.top + (compactStatus.top - expandedStatus.top) * c)) - overlayOrigin.y
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            )
        }
    }
}

@Composable
internal fun ProfileToolbar(
    title: String, onBack: () -> Unit,
    /** The live collapse of the identity header; null keeps the static-only toolbar. */
    collapse: State<Float>? = null,
    /** The identity that replaces the static title once the header has collapsed. */
    compactTitle: String? = null,
    compactStatus: String? = null,
    compactAvatar: (@Composable () -> Unit)? = null,
    /** Shared geometry holder for the scroll-driven collapsing overlay (#999). */
    collapseGeometry: ProfileCollapseGeometry? = null,
    /** The shared-element transition back to the chat (#999); reports the compact identity bounds. */
    transition: com.beykus.beygram.ui.motion.ChatProfileHeaderTarget? = null,
    /** 0 = opaque standard toolbar, 1 = transparent toolbar overlaid on immersive full-bleed cover. */
    immersiveFraction: (() -> Float)? = null,
    /** Same route-local color as the top of the profile cover; never sets window colors. */
    horizonTone: Color? = null,
    persistentProfileHeading: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val density = LocalDensity.current
    val transitionFingerprint = transition?.let {
        val container = LocalWindowInfo.current.containerSize
        val densityScale = density.density
        remember(container, densityScale) {
            com.beykus.beygram.ui.motion.ChatProfileWindowFingerprint(container.width, container.height, densityScale)
        }
    }
    val container = Modifier.fillMaxWidth().then(
        // On the shared glass pane of a screen the pane is the material: the bar adds no fill of its own, only the
        // layout of its row. Every other style keeps the surface it has always painted.
        if (LocalScreenChromeOnGlass.current) Modifier else when (design.components.topBar) {
            TopBarVariant.Elevated -> Modifier.topAppBarSurface()
            TopBarVariant.Glass -> Modifier
                .background(design.surfaces.panelFill(palette.surface, PanelFloor.Card))
            TopBarVariant.Signature -> Modifier.signatureChrome(palette.screen, palette.divider, HairlineEdge.Bottom)
            TopBarVariant.Flat -> Modifier
        }
    )
    val collapseValue = collapse
    val staticShown by remember(collapseValue) {
        derivedStateOf { (collapseValue?.value ?: 0f) < 0.30f }
    }
    val compactSemanticsShown by remember(collapseValue, collapseGeometry) {
        derivedStateOf {
            collapseValue != null &&
                compactToolbarIdentityAlpha(collapseValue.value, collapseGeometry?.overlayReady == true) > 0f
        }
    }
    val im = (immersiveFraction?.invoke() ?: 0f).coerceIn(0f, 1f)
    val iconColor = lerp(palette.textPrimary, Color.White, im)
    val heroToolbar = if (horizonTone == null) Modifier else Modifier
        .drawBehind {
            drawRect(lerp(horizonTone, palette.screen, windowProgress(collapseValue?.value ?: 0f, 0f, 0.65f)))
        }
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
    Box(Modifier.fillMaxWidth().then(heroToolbar)) {
        Box(Modifier.matchParentSize().graphicsLayer {
            alpha = if (horizonTone == null) 1f - im else windowProgress(collapseValue?.value ?: 0f, 0.20f, 0.72f)
        }.then(container))
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), tint = iconColor) }
            if (collapseValue != null && compactTitle != null && compactAvatar != null) {
                // One title slot: the static label ("Chat Info") fades out before the collapsing
                // identity enters, and the compact two-line ChatTopBar-style identity is always
                // measured in place so bounds are ready from frame 1 without layout jumps.
                // A fixed semantics owner does not disappear or move focus when the drawn identity
                // transfers between the expanded header, its overlay and the compact toolbar.
                val headingSemantics = if (persistentProfileHeading) Modifier.semantics {
                    heading()
                    contentDescription = compactTitle
                } else Modifier
                val visualTitleSemantics = if (persistentProfileHeading) Modifier.clearAndSetSemantics {}
                    else Modifier.semantics { heading() }
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).then(headingSemantics),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (staticShown) Text(
                        title,
                        color = iconColor,
                    fontSize = if (design.style == DesignStyle.Default) 18.sp else 19.sp,
                    fontWeight = when (design.style) {
                        DesignStyle.Material2 -> FontWeight.Medium
                        DesignStyle.Material3 -> FontWeight.Medium
                        else -> FontWeight.SemiBold
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .graphicsLayer {
                            val c = collapseValue.value
                            alpha = staticToolbarTitleAlpha(c)
                            translationY = -with(density) { 6.dp.toPx() } * windowProgress(c, 0f, 0.30f)
                        }
                        .then(visualTitleSemantics)
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        // While the compact identity is invisible (header still expanded), keep it
                        // out of the accessibility tree so TalkBack does not read a hidden heading.
                        .then(if (compactSemanticsShown) Modifier else Modifier.clearAndSetSemantics {})
                        .graphicsLayer {
                            alpha = compactToolbarIdentityAlpha(collapseValue.value, collapseGeometry?.overlayReady == true) *
                                (transition?.toolbarVisibility() ?: 1f)
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.onGloballyPositioned { coordinates ->
                            val bounds = coordinates.boundsInWindow()
                            collapseGeometry?.compactAvatar = bounds
                            if (transition != null && transitionFingerprint != null) {
                                transition.reportToolbarAvatar(bounds, transitionFingerprint)
                            }
                        }
                    ) {
                        compactAvatar()
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            compactTitle,
                            color = palette.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .onGloballyPositioned { coordinates ->
                                    val bounds = coordinates.boundsInWindow()
                                    collapseGeometry?.compactTitle = bounds
                                    if (transition != null && transitionFingerprint != null) {
                                        transition.reportToolbarTitle(bounds, transitionFingerprint)
                                    }
                                }
                                .then(visualTitleSemantics)
                        )
                        if (!compactStatus.isNullOrBlank()) {
                            Text(
                                compactStatus,
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.onGloballyPositioned { coordinates ->
                                    val bounds = coordinates.boundsInWindow()
                                    collapseGeometry?.compactStatus = bounds
                                    if (transition != null && transitionFingerprint != null) {
                                        transition.reportToolbarStatus(bounds, transitionFingerprint)
                                    }
                                }
                            )
                        }
                    }
                }
            }
            actions()
        } else {
            Text(
                title,
                color = iconColor,
                fontSize = if (design.style == DesignStyle.Default) 18.sp else 19.sp,
                fontWeight = when (design.style) {
                    DesignStyle.Material2 -> FontWeight.Medium
                    DesignStyle.Material3 -> FontWeight.Medium
                    else -> FontWeight.SemiBold
                },
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            actions()
        }
        }
    }
}

@Composable
fun EditProfileScreen(info: ProfileInfo, bioLimit: Int, onBack: () -> Unit, save: suspend (ProfileEdit) -> Result<Unit>) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var first by rememberSaveable(info.id) { mutableStateOf(info.firstName) }
    var last by rememberSaveable(info.id) { mutableStateOf(info.lastName) }
    var username by rememberSaveable(info.id) { mutableStateOf(info.username) }
    var bio by rememberSaveable(info.id) { mutableStateOf(info.bio) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val changed = first.trim() != info.firstName || last.trim() != info.lastName || username.trim().removePrefix("@") != info.username || bio != info.bio
    val bioCount = bio.codePointCount(0, bio.length)
    fun back() { if (!saving) { if (changed && !discard) discard = true else onBack() } }
    BackHandler(onBack = ::back)
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
        toolbar = {
        ProfileToolbar(stringResource(R.string.profile_title_own), ::back) {
            TextButton(enabled = !saving && changed && first.isNotBlank() && bioCount <= bioLimit, onClick = { scope.launch {
                discard = false
                saving = true; error = null
                try {
                    val result = save(ProfileEdit(first, last, username, bio))
                    if (result.isSuccess) onBack()
                    else error = result.exceptionOrNull().userMessage(context, R.string.profile_save_failed) + "\n" + context.getString(R.string.profile_save_partial_hint)
                } finally { saving = false }
            } }) { Text(if (saving) stringResource(R.string.common_saving) else stringResource(R.string.common_save)) }
        }
        if (saving) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent)
        if (discard) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).glassCard(design, palette.warningSurface, palette.textSecondary, styledShape(16.dp)).errorAnnouncement().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.profile_unsaved_changes), color = palette.warningText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text(stringResource(R.string.profile_discard_changes), color = palette.warningText, fontWeight = FontWeight.SemiBold) }
        }
        }
    ) { chrome ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(chrome.top))
            OutlinedTextField(first, { first = it.take(64) }, label = { Text(stringResource(R.string.profile_first_name)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), shape = styledShape(14.dp), colors = beyGramTextFieldColors())
            OutlinedTextField(last, { last = it.take(64) }, label = { Text(stringResource(R.string.profile_last_name)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), shape = styledShape(14.dp), colors = beyGramTextFieldColors())
            OutlinedTextField(username, { username = it.removePrefix("@").take(32) }, label = { Text(stringResource(R.string.profile_username)) }, prefix = { Text("@") }, supportingText = { Text(stringResource(R.string.profile_username_hint)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), shape = styledShape(14.dp), colors = beyGramTextFieldColors())
            OutlinedTextField(bio, { bio = it }, label = { Text(stringResource(R.string.profile_about_me)) }, supportingText = { Text(stringResource(R.string.profile_bio_counter, bioCount, bioLimit)) }, isError = bioCount > bioLimit, minLines = 3, maxLines = 6, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), shape = styledShape(14.dp), colors = beyGramTextFieldColors())
            Text(stringResource(R.string.profile_save_hint), color = palette.textSecondary, fontSize = 13.sp)
            error?.let { Text(it, color = palette.danger, modifier = Modifier.errorAnnouncement()) }
        }
    }
}
