package com.beykus.beygram.ui.screens.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.platform.LocalContext
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.AnimationItem
import com.beykus.beygram.domain.model.AnimationPage
import com.beykus.beygram.domain.model.StickerItem
import com.beykus.beygram.domain.model.StickerSearchPage
import com.beykus.beygram.domain.model.StickerSetContent
import com.beykus.beygram.domain.model.StickerSetSummary
import com.beykus.beygram.domain.model.StickerShelfVersions
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect

/**
 * Owns the picker's loaded state (stickers, emoji sets, GIFs, search and pack contents) and its retry counters. The
 * fields are the same `MutableState` objects the composable used to declare inline, created under the same `remember`
 * keys, so their lifetime and reset behaviour are unchanged. [StickerPanel] reads them through local delegates.
 */
internal class StickerPanelState(

    val recentState: MutableState<PickerLoad<List<StickerItem>>>,
    val recentLoadedVersion: MutableState<Long?>,
    val recentRetry: MutableIntState,
    val favoritesState: MutableState<PickerLoad<List<StickerItem>>>,
    val favoritesLoadedVersion: MutableState<Long?>,
    val favoritesRetry: MutableIntState,
    val setsState: MutableState<PickerLoad<List<StickerSetSummary>>>,
    val setsLoadedVersion: MutableState<Long?>,
    val setsRetry: MutableIntState,
    val packContents: SnapshotStateMap<Long, PickerLoad<StickerSetContent>>,
    val packState: MutableState<PickerLoad<StickerSetContent>>,
    val packRetry: MutableIntState,
    val stickerSearchState: MutableState<PickerLoad<StickerSearchPage>>,
    val stickerSearchRetry: MutableIntState,
    val stickerSearchLoadingMore: MutableState<Boolean>,
    val stickerSearchMoreError: MutableState<String?>,
    val gifRecentState: MutableState<PickerLoad<AnimationPage>>,
    val gifRecentRetry: MutableIntState,
    val gifRecentLoadedRetry: MutableIntState,
    val gifRecentLoadedConversation: MutableState<ConversationRepository?>,
    val gifRecentGeneration: MutableIntState,
    val gifRecentLoadingMore: MutableState<Boolean>,
    val gifRecentMoreError: MutableState<String?>,
    val gifSavedState: MutableState<PickerLoad<List<AnimationItem>>>,
    val gifSavedRetry: MutableIntState,
    val gifSavedLoadedRetry: MutableIntState,
    val gifSavedLoadedVersion: MutableState<Long>,
    val gifSavedLoadedConversation: MutableState<ConversationRepository?>,
    val gifSearchState: MutableState<PickerLoad<AnimationPage>>,
    val gifSearchRetry: MutableIntState,
    val gifSearchLoadingMore: MutableState<Boolean>,
    val gifSearchMoreError: MutableState<String?>,
    val premium: MutableState<Boolean?>,
    val notice: MutableState<String?>,
    val favoriteBusyKeys: MutableState<Set<String>>,
    val searchGeneration: MutableIntState,
    val overlay: MutableState<StickerPanelOverlay?>,
)


/** Creates the picker state. The `remember` keys and their order are the ones the composable used before. */
@Composable
internal fun rememberStickerPanelState(conversation: ConversationRepository, accountId: String): StickerPanelState {
    val cachedRecentStickers = remember(accountId, conversation) {
        MediaPickerSessionCache.getRecentStickers(accountId, conversation)
    }
    val recentState = remember(accountId, conversation) {
        mutableStateOf<PickerLoad<List<StickerItem>>>(
            cachedRecentStickers?.let { PickerLoad.Ready(it.value) } ?: PickerLoad.Loading
        )
    }
    val recentLoadedVersion = remember(accountId, conversation) {
        mutableStateOf(cachedRecentStickers?.version)
    }
    val recentRetry = remember { mutableIntStateOf(0) }
    val cachedFavoriteStickers = remember(accountId, conversation) {
        MediaPickerSessionCache.getFavoriteStickers(accountId, conversation)
    }
    val favoritesState = remember(accountId, conversation) {
        mutableStateOf<PickerLoad<List<StickerItem>>>(
            cachedFavoriteStickers?.let { PickerLoad.Ready(it.value) } ?: PickerLoad.Loading
        )
    }
    val favoritesLoadedVersion = remember(accountId, conversation) {
        mutableStateOf(cachedFavoriteStickers?.version)
    }
    val favoritesRetry = remember { mutableIntStateOf(0) }
    val cachedSets = remember(accountId, conversation) {
        MediaPickerSessionCache.getInstalledStickerSets(accountId, conversation)
    }
    val setsState = remember(accountId, conversation) {
        mutableStateOf<PickerLoad<List<StickerSetSummary>>>(
            cachedSets?.let { PickerLoad.Ready(it.value) } ?: PickerLoad.Loading
        )
    }
    val setsLoadedVersion = remember(accountId, conversation) {
        mutableStateOf(cachedSets?.version)
    }
    val setsRetry = remember { mutableIntStateOf(0) }
    val packContents = remember(accountId, conversation) {
        androidx.compose.runtime.mutableStateMapOf<Long, PickerLoad<StickerSetContent>>().apply {
            MediaPickerSessionCache.snapshotStickerPacks(accountId, conversation).forEach { (id, pack) ->
                put(id, PickerLoad.Ready(pack))
            }
        }
    }
    val packState = remember { mutableStateOf<PickerLoad<StickerSetContent>>(PickerLoad.Loading) }
    val packRetry = remember { mutableIntStateOf(0) }
    val stickerSearchState = remember { mutableStateOf<PickerLoad<StickerSearchPage>>(PickerLoad.Ready(StickerSearchPage())) }
    val stickerSearchRetry = remember { mutableIntStateOf(0) }
    val stickerSearchLoadingMore = remember { mutableStateOf(false) }
    val stickerSearchMoreError = remember { mutableStateOf<String?>(null) }
    val cachedGifRecent = remember(accountId, conversation) {
        MediaPickerSessionCache.getGifRecent(accountId, conversation)
    }
    val gifRecentState = remember(accountId, conversation) {
        mutableStateOf<PickerLoad<AnimationPage>>(
            cachedGifRecent?.let { PickerLoad.Ready(it) } ?: PickerLoad.Loading
        )
    }
    val gifRecentRetry = remember { mutableIntStateOf(0) }
    val gifRecentLoadedRetry = remember(accountId, conversation) {
        mutableIntStateOf(if (cachedGifRecent != null) 0 else -1)
    }
    val gifRecentLoadedConversation = remember(accountId, conversation) {
        mutableStateOf<ConversationRepository?>(if (cachedGifRecent != null) conversation else null)
    }
    val gifRecentGeneration = remember { mutableIntStateOf(0) }
    val gifRecentLoadingMore = remember { mutableStateOf(false) }
    val gifRecentMoreError = remember { mutableStateOf<String?>(null) }
    val cachedGifSaved = remember(accountId, conversation) {
        MediaPickerSessionCache.getGifSaved(accountId, conversation)
    }
    val gifSavedState = remember(accountId, conversation) {
        mutableStateOf<PickerLoad<List<AnimationItem>>>(
            cachedGifSaved?.let { PickerLoad.Ready(it.value) } ?: PickerLoad.Loading
        )
    }
    val gifSavedRetry = remember { mutableIntStateOf(0) }
    val gifSavedLoadedRetry = remember(accountId, conversation) {
        mutableIntStateOf(if (cachedGifSaved != null) 0 else -1)
    }
    val gifSavedLoadedVersion = remember(accountId, conversation) {
        mutableStateOf(cachedGifSaved?.version ?: -1L)
    }
    val gifSavedLoadedConversation = remember(accountId, conversation) {
        mutableStateOf<ConversationRepository?>(if (cachedGifSaved != null) conversation else null)
    }
    val gifSearchState = remember { mutableStateOf<PickerLoad<AnimationPage>>(PickerLoad.Ready(AnimationPage())) }
    val gifSearchRetry = remember { mutableIntStateOf(0) }
    val gifSearchLoadingMore = remember { mutableStateOf(false) }
    val gifSearchMoreError = remember { mutableStateOf<String?>(null) }
    val premium = remember(accountId, conversation) {
        mutableStateOf(MediaPickerSessionCache.getIsPremium(accountId, conversation))
    }
    val notice = remember { mutableStateOf<String?>(null) }
    val favoriteBusyKeys = remember { mutableStateOf<Set<String>>(emptySet()) }
    val searchGeneration = remember { mutableIntStateOf(0) }
    val overlay = remember { mutableStateOf<StickerPanelOverlay?>(null) }
    return StickerPanelState(
        recentState = recentState,
        recentLoadedVersion = recentLoadedVersion,
        recentRetry = recentRetry,
        favoritesState = favoritesState,
        favoritesLoadedVersion = favoritesLoadedVersion,
        favoritesRetry = favoritesRetry,
        setsState = setsState,
        setsLoadedVersion = setsLoadedVersion,
        setsRetry = setsRetry,
        packContents = packContents,
        packState = packState,
        packRetry = packRetry,
        stickerSearchState = stickerSearchState,
        stickerSearchRetry = stickerSearchRetry,
        stickerSearchLoadingMore = stickerSearchLoadingMore,
        stickerSearchMoreError = stickerSearchMoreError,
        gifRecentState = gifRecentState,
        gifRecentRetry = gifRecentRetry,
        gifRecentLoadedRetry = gifRecentLoadedRetry,
        gifRecentLoadedConversation = gifRecentLoadedConversation,
        gifRecentGeneration = gifRecentGeneration,
        gifRecentLoadingMore = gifRecentLoadingMore,
        gifRecentMoreError = gifRecentMoreError,
        gifSavedState = gifSavedState,
        gifSavedRetry = gifSavedRetry,
        gifSavedLoadedRetry = gifSavedLoadedRetry,
        gifSavedLoadedVersion = gifSavedLoadedVersion,
        gifSavedLoadedConversation = gifSavedLoadedConversation,
        gifSearchState = gifSearchState,
        gifSearchRetry = gifSearchRetry,
        gifSearchLoadingMore = gifSearchLoadingMore,
        gifSearchMoreError = gifSearchMoreError,
        premium = premium,
        notice = notice,
        favoriteBusyKeys = favoriteBusyKeys,
        searchGeneration = searchGeneration,
        overlay = overlay,
    )
}

/** Recent, favorites and installed-set loads, the premium state and the conversation reset. Runs before the emoji restore. */
@Composable
internal fun StickerPanelLoadsA(
    st: StickerPanelState,
    conversation: ConversationRepository,
    accountId: String,
    view: StickerPanelView,
    shelfVersions: StickerShelfVersions,
) {
    val context = LocalContext.current
    var recentState by st.recentState
    var recentLoadedVersion by st.recentLoadedVersion
    var recentRetry by st.recentRetry
    var favoritesState by st.favoritesState
    var favoritesLoadedVersion by st.favoritesLoadedVersion
    var favoritesRetry by st.favoritesRetry
    var setsState by st.setsState
    var setsLoadedVersion by st.setsLoadedVersion
    var setsRetry by st.setsRetry
    var premium by st.premium
    var notice by st.notice
    var overlay by st.overlay
    var favoriteBusyKeys by st.favoriteBusyKeys
    LaunchedEffect(conversation) {
        notice = null
        overlay = null
        favoriteBusyKeys = emptySet()
    }
    LaunchedEffect(conversation, view.tab, recentRetry, shelfVersions.recentStickers) {
        if (view.tab != StickerPanelTab.Stickers) return@LaunchedEffect
        val targetVersion = shelfVersions.recentStickers
        if (recentRetry == 0 && recentLoadedVersion == targetVersion && recentState is PickerLoad.Ready) {
            return@LaunchedEffect
        }
        recentState = recentState.beginRefresh()
        conversation.recentStickers().fold(
            onSuccess = {
                val deduped = it.distinctBy { sticker -> sticker.key }
                recentState = PickerLoad.Ready(deduped)
                recentLoadedVersion = targetVersion
                MediaPickerSessionCache.putRecentStickers(accountId, conversation, deduped, targetVersion)
            },
            onFailure = {
                val msg = it.userMessage(context, R.string.sticker_panel_load_failed)
                if (recentState is PickerLoad.Ready) notice = msg else recentState = PickerLoad.Failed(msg)
            }
        )
    }
    LaunchedEffect(conversation, view.tab, favoritesRetry, shelfVersions.favoriteStickers) {
        if (view.tab != StickerPanelTab.Stickers) return@LaunchedEffect
        val targetVersion = shelfVersions.favoriteStickers
        if (favoritesRetry == 0 && favoritesLoadedVersion == targetVersion && favoritesState is PickerLoad.Ready) {
            return@LaunchedEffect
        }
        favoritesState = favoritesState.beginRefresh()
        conversation.favoriteStickers().fold(
            onSuccess = {
                val deduped = it.distinctBy { sticker -> sticker.key }
                favoritesState = PickerLoad.Ready(deduped)
                favoritesLoadedVersion = targetVersion
                MediaPickerSessionCache.putFavoriteStickers(accountId, conversation, deduped, targetVersion)
            },
            onFailure = {
                val msg = it.userMessage(context, R.string.sticker_panel_load_failed)
                if (favoritesState is PickerLoad.Ready) notice = msg else favoritesState = PickerLoad.Failed(msg)
            }
        )
    }
    LaunchedEffect(conversation, view.tab, setsRetry, shelfVersions.stickerPacks) {
        if (view.tab != StickerPanelTab.Stickers) return@LaunchedEffect
        val targetVersion = shelfVersions.stickerPacks
        if (setsRetry == 0 && setsLoadedVersion == targetVersion && setsState is PickerLoad.Ready) {
            return@LaunchedEffect
        }
        setsState = setsState.beginRefresh()
        conversation.installedStickerSets().fold(
            onSuccess = {
                setsState = PickerLoad.Ready(it)
                setsLoadedVersion = targetVersion
                MediaPickerSessionCache.putInstalledStickerSets(accountId, conversation, it, targetVersion)
            },
            onFailure = {
                val msg = it.userMessage(context, R.string.sticker_panel_load_failed)
                if (setsState is PickerLoad.Ready) notice = msg else setsState = PickerLoad.Failed(msg)
            }
        )
    }
    LaunchedEffect(conversation) {
        // The one-shot resolves the state even before the profile screen has loaded it; the flow then keeps locked
        // marks correct when Premium is bought or expires in another client.
        if (premium == null) {
            conversation.isPremiumAccount().onSuccess {
                premium = it
                MediaPickerSessionCache.putIsPremium(accountId, conversation, it)
            }
        }
        conversation.observeIsPremium().collect { observed ->
            if (observed != null) {
                premium = observed
                MediaPickerSessionCache.putIsPremium(accountId, conversation, observed)
            }
        }
    }
}

/** Pack contents, GIF recent/saved loads, and the sticker and GIF search with paging. Keys and order as before. */
@Composable
internal fun StickerPanelLoadsB(
    st: StickerPanelState,
    conversation: ConversationRepository,
    accountId: String,
    view: StickerPanelView,
    shelfVersions: StickerShelfVersions,
) {
    val context = LocalContext.current
    var packState by st.packState
    var packRetry by st.packRetry
    var gifRecentState by st.gifRecentState
    var gifRecentRetry by st.gifRecentRetry
    var gifRecentLoadedRetry by st.gifRecentLoadedRetry
    var gifRecentLoadedConversation by st.gifRecentLoadedConversation
    var gifRecentGeneration by st.gifRecentGeneration
    var gifRecentLoadingMore by st.gifRecentLoadingMore
    var gifRecentMoreError by st.gifRecentMoreError
    var gifSavedState by st.gifSavedState
    var gifSavedRetry by st.gifSavedRetry
    var gifSavedLoadedRetry by st.gifSavedLoadedRetry
    var gifSavedLoadedVersion by st.gifSavedLoadedVersion
    var gifSavedLoadedConversation by st.gifSavedLoadedConversation
    var stickerSearchState by st.stickerSearchState
    var stickerSearchRetry by st.stickerSearchRetry
    var stickerSearchLoadingMore by st.stickerSearchLoadingMore
    var stickerSearchMoreError by st.stickerSearchMoreError
    var gifSearchState by st.gifSearchState
    var gifSearchRetry by st.gifSearchRetry
    var gifSearchLoadingMore by st.gifSearchLoadingMore
    var gifSearchMoreError by st.gifSearchMoreError
    var searchGeneration by st.searchGeneration
    var notice by st.notice
    val packContents = st.packContents
    LaunchedEffect(conversation, view.selectedSetId, packRetry) {
        val setId = view.selectedSetId ?: return@LaunchedEffect
        val cachedPack = if (packRetry == 0) {
            (packContents[setId] as? PickerLoad.Ready)?.value
                ?: MediaPickerSessionCache.getStickerPack(accountId, conversation, setId)
        } else null
        if (cachedPack != null) {
            packState = PickerLoad.Ready(cachedPack)
            packContents[setId] = PickerLoad.Ready(cachedPack)
            return@LaunchedEffect
        }
        if (packState.readyValue()?.id != setId) {
            packState = PickerLoad.Loading
        }
        conversation.stickerSet(setId).fold(
            onSuccess = {
                val clean = it.copy(stickers = it.stickers.distinctBy { sticker -> sticker.key })
                packState = PickerLoad.Ready(clean)
                packContents[setId] = PickerLoad.Ready(clean)
                MediaPickerSessionCache.putStickerPack(accountId, conversation, clean)
            },
            onFailure = {
                val msg = it.userMessage(context, R.string.sticker_panel_load_failed)
                if (packState.readyValue()?.id == setId) notice = msg else packState = PickerLoad.Failed(msg)
            }
        )
    }
    LaunchedEffect(conversation, view.tab, gifRecentRetry) {
        if (view.tab != StickerPanelTab.Gifs) return@LaunchedEffect
        if (gifRecentLoadedRetry == gifRecentRetry && gifRecentLoadedConversation === conversation && gifRecentState.readyValue() != null) return@LaunchedEffect
        gifRecentGeneration++
        gifRecentLoadingMore = false
        gifRecentMoreError = null
        gifRecentState = PickerLoad.Loading
        conversation.recentAnimations().fold(
            onSuccess = {
                val page = it.copy(animations = it.animations.distinctBy { animation -> animation.key })
                gifRecentState = PickerLoad.Ready(page)
                gifRecentLoadedRetry = gifRecentRetry
                gifRecentLoadedConversation = conversation
                MediaPickerSessionCache.putGifRecent(accountId, conversation, page)
            },
            onFailure = { gifRecentState = PickerLoad.Failed(it.userMessage(context, R.string.gif_panel_load_failed)) }
        )
    }
    LaunchedEffect(conversation, view.tab, gifSavedRetry, shelfVersions.savedAnimations) {
        if (view.tab != StickerPanelTab.Gifs) return@LaunchedEffect
        val savedVersion = shelfVersions.savedAnimations
        if (gifSavedLoadedRetry == gifSavedRetry && gifSavedLoadedVersion == savedVersion &&
            gifSavedLoadedConversation === conversation && gifSavedState.readyValue() != null
        ) return@LaunchedEffect
        gifSavedState = PickerLoad.Loading
        conversation.savedAnimations().fold(
            onSuccess = {
                val deduped = it.distinctBy { animation -> animation.key }
                gifSavedState = PickerLoad.Ready(deduped)
                gifSavedLoadedRetry = gifSavedRetry
                gifSavedLoadedVersion = savedVersion
                gifSavedLoadedConversation = conversation
                MediaPickerSessionCache.putGifSaved(accountId, conversation, deduped, savedVersion)
            },
            onFailure = { gifSavedState = PickerLoad.Failed(it.userMessage(context, R.string.gif_panel_load_failed)) }
        )
    }
    LaunchedEffect(conversation, view.query, view.tab, stickerSearchRetry, gifSearchRetry) {
        val needle = view.query.trim()
        searchGeneration++
        stickerSearchLoadingMore = false
        gifSearchLoadingMore = false
        stickerSearchMoreError = null
        gifSearchMoreError = null
        stickerSearchState = PickerLoad.Ready(StickerSearchPage())
        gifSearchState = PickerLoad.Ready(AnimationPage())
        if (needle.isEmpty()) return@LaunchedEffect
        stickerSearchState = PickerLoad.Loading
        gifSearchState = PickerLoad.Loading
        delay(SEARCH_DEBOUNCE_MS)
        when (view.tab) {
            StickerPanelTab.Emoji -> Unit
            StickerPanelTab.Stickers -> conversation.searchStickers(needle, 0).fold(
                onSuccess = { stickerSearchState = PickerLoad.Ready(it.copy(stickers = it.stickers.distinctBy { sticker -> sticker.key })) },
                onFailure = { stickerSearchState = PickerLoad.Failed(it.userMessage(context, R.string.sticker_panel_load_failed)) }
            )
            StickerPanelTab.Gifs -> conversation.searchAnimations(needle).fold(
                onSuccess = { gifSearchState = PickerLoad.Ready(it.copy(animations = it.animations.distinctBy { animation -> animation.key })) },
                onFailure = { gifSearchState = PickerLoad.Failed(it.userMessage(context, R.string.gif_panel_load_failed)) }
            )
        }
    }
}

