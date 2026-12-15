package com.beykus.beygram.ui.screens.chats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.ContactPreview
import com.beykus.beygram.domain.model.GlobalChatType
import com.beykus.beygram.domain.model.GlobalSearchFilter
import com.beykus.beygram.domain.model.GlobalSearchPage
import com.beykus.beygram.domain.model.GlobalSearchPeriod
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.SharedMediaKind
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.domain.search.GlobalSearchChatScope
import com.beykus.beygram.domain.search.GlobalSearchChatTarget
import com.beykus.beygram.domain.search.GlobalSearchRequest
import com.beykus.beygram.domain.search.GlobalSearchResultSource
import com.beykus.beygram.domain.search.GlobalSearchSection
import com.beykus.beygram.domain.search.appendDistinctBy
import com.beykus.beygram.domain.search.isStaleGlobalSearchRequest
import com.beykus.beygram.domain.search.mergeGlobalChatResults
import com.beykus.beygram.domain.search.mergeGlobalContactResults
import com.beykus.beygram.domain.search.openTarget
import com.beykus.beygram.domain.search.parseGlobalSearchQuery
import com.beykus.beygram.ui.accessibility.accessibleDescription
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.Avatar
import com.beykus.beygram.ui.components.ChatAvatar
import com.beykus.beygram.ui.components.SearchField
import com.beykus.beygram.ui.components.StyledListDivider
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.design.ChipSelectionTone
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.design.groupCardShape
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.screens.profile.ProfileToolbar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import com.beykus.beygram.ui.components.GlassScreenScaffold

private const val SEARCH_DEBOUNCE_MILLIS = 400L

/**
 * Message filters only narrow the message source. They stay hidden in Chats and People, where they do not change the
 * results and would make an unfiltered list look filtered.
 */
internal fun searchFiltersApplyTo(category: GlobalSearchCategory): Boolean = when (category) {
    GlobalSearchCategory.All, GlobalSearchCategory.Messages, GlobalSearchCategory.Media -> true
    GlobalSearchCategory.Chats, GlobalSearchCategory.People -> false
}

/** Rows of one section in the All view. The rest of the section is one tap away, under «Показать все». */
private const val SEARCH_ALL_PREVIEW_ROWS = 3

/** A row divider starts where the text does: the row padding, the 42 dp avatar and its 12 dp gap. */
private val SearchRowDividerInset = 70.dp

/** How much accent the Signature ink chip carries; the same share as the chat list's ink folder. */
private const val SEARCH_INK_ACCENT_SHARE = 0.18f

/**
 * Unified global search: local/server chats and contacts, public chats, then message hits.
 * Each source owns its loading/error/paging state and every request is guarded by the query and
 * session generation, so a late answer from an old query/account never reaches the screen.
 *
 * The presentation is one results card in the active style (its group-card shape and surface), with sections that show
 * their count once they have settled. The All view previews each section and offers «Показать все», which switches to
 * that section's category without starting a new request.
 */
@Composable
fun GlobalSearchScreen(
    initialQuery: String,
    conversation: ConversationRepository,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onOpenChat: (ChatPreview) -> Unit,
    onOpenProfile: (Long) -> Unit,
    onOpenPublicChat: (ChatPreview) -> Unit,
    onOpenMessage: (chatId: Long, forumTopicId: Long, messageId: Long) -> Unit,
    onBack: () -> Unit,
    connectionState: TelegramConnectionState = TelegramConnectionState.Connected,
    recentChats: List<ChatPreview> = emptyList(),
    session: GlobalSearchSession = remember { GlobalSearchSession(initialQuery) }
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentLocale = context.resources.configuration.locales[0]
    val dateFormat = remember(currentLocale) { DateFormat.getDateInstance(DateFormat.MEDIUM, currentLocale) }
    var query by session.query
    // The one field accepts @name, plain names and t.me links. Only the public lookups use the
    // normalized text; message search still matches exactly what the user typed.
    val parsedQuery = remember(query) { parseGlobalSearchQuery(query) }
    val category = session.category.value
    var filtersExpanded by session.filtersExpanded
    val showChats = category == GlobalSearchCategory.All || category == GlobalSearchCategory.Chats
    val showPeople = category == GlobalSearchCategory.All || category == GlobalSearchCategory.People
    val showMessages = category == GlobalSearchCategory.All || category == GlobalSearchCategory.Messages ||
        category == GlobalSearchCategory.Media
    val offline = connectionState == TelegramConnectionState.WaitingForNetwork
    var filter by session.filter
    var hits by session.hits
    var chatContexts by session.chatContexts
    var nextOffset by session.nextOffset
    var loadingMore by session.loadingMore
    var moreFailed by session.moreFailed
    var pagingJob by session.pagingJob
    var searching by session.searching
    var failed by session.failed
    var retryVersion by session.retryVersion
    val generation = session.generation.value
    // A completed source is only rendered for the query/generation that produced it. This prevents
    // a single frame with old rows after the query changes and before the debounced source clears.
    val chatItems = session.chats.items.value
        .takeIf { session.chats.completedQuery == query && session.chats.completedGeneration == generation }
        .orEmpty()
    val contactItems = session.contacts.items.value
        .takeIf { session.contacts.completedQuery == query && session.contacts.completedGeneration == generation }
        .orEmpty()
    val publicChatItems = session.publicChats.items.value
        .takeIf { session.publicChats.completedQuery == query && session.publicChats.completedGeneration == generation }
        .orEmpty()
    val shownPublicChats = when (category) {
        GlobalSearchCategory.People -> publicChatItems.filter { !it.isGroup && !it.isChannel }
        GlobalSearchCategory.Chats -> publicChatItems.filter { it.isGroup || it.isChannel }
        else -> publicChatItems
    }
    // Immediate cached results while TDLib search sources are still debouncing or offline.
    // Server results are merged by chat ID, so the same chat is never shown twice.
    val localChatItems = remember(query, parsedQuery, recentChats, chatItems) {
        if (query.isBlank()) emptyList() else
            (recentChats.filter {
                parsedQuery.publicText.isNotBlank() && it.title.contains(parsedQuery.publicText, ignoreCase = true)
            } + chatItems)
                .distinctBy { it.id }
    }
    val displayedLocalChats = if (category == GlobalSearchCategory.People)
        localChatItems.filter { !it.isGroup && !it.isChannel } else localChatItems
    val visibleHits = hits.takeIf {
        session.completedRequest == (query to filter) && session.completedGeneration == generation
    }.orEmpty().filterNot { chatContexts[it.chatId]?.isSecret == true }
    BackHandler(onBack = onBack)

    // Presentation only: the filters themselves are the same values the search reads.
    val inAll = category == GlobalSearchCategory.All
    val categoryListState = rememberLazyListState()
    // The Media category implies the media kind, so that kind is not listed as a filter the user chose.
    val impliedKind = if (category == GlobalSearchCategory.Media) SharedMediaKind.Media else null
    val appliedKind = filter.kind?.takeIf { it != impliedKind }
    val activeFilterCount = listOf(
        appliedKind,
        filter.chatType,
        filter.period.takeIf { it != GlobalSearchPeriod.Any }
    ).count { it != null }
    val filterBarVisible = query.isNotBlank() && searchFiltersApplyTo(category)
    val appliedFilterSummary = listOfNotNull(
        appliedKind?.let { stringResource(kindLabel(it)) },
        filter.chatType?.let { stringResource(chatTypeLabel(it)) },
        filter.period.takeIf { it != GlobalSearchPeriod.Any }?.let { stringResource(periodLabel(it)) }
    ).joinToString(" · ")

    // Message filters and offset paging are unchanged; only the request guard was extended to the
    // session generation so account switches cannot publish an old page.
    LaunchedEffect(query, filter, retryVersion, generation) {
        pagingJob?.cancel()
        pagingJob = null
        loadingMore = false
        moreFailed = false
        val requestedQuery = query
        val requestedFilter = filter
        val requestedGeneration = generation
        val request = requestedQuery to requestedFilter
        val completed = session.completedRequest == request && session.completedGeneration == requestedGeneration
        if (completed && !failed) return@LaunchedEffect
        if (!completed) {
            hits = emptyList()
            chatContexts = emptyMap()
            nextOffset = ""
        }
        failed = false
        if (requestedQuery.isBlank()) {
            searching = false
            return@LaunchedEffect
        }
        val isCurrent = {
            !isStaleGlobalSearchRequest(
                GlobalSearchRequest(requestedQuery, requestedGeneration),
                query,
                session.generation.value
            ) && filter == requestedFilter
        }
        searching = true
        try {
            delay(SEARCH_DEBOUNCE_MILLIS)
            if (!isCurrent()) return@LaunchedEffect
            conversation.searchGlobalMessages(requestedQuery, "", requestedFilter)
                .onSuccess { page ->
                    if (isCurrent()) {
                        hits = page.messages
                        chatContexts = page.chats
                        nextOffset = page.nextOffset
                    }
                }
                .onFailure { if (isCurrent()) failed = true }
            if (isCurrent()) {
                session.completedRequest = request
                session.completedGeneration = requestedGeneration
            }
        } finally {
            if (isCurrent()) searching = false
        }
    }

    LaunchedEffect(query, generation, session.chats.retryVersion.value) {
        searchGlobalSource(
            requestQuery = query,
            searchText = parsedQuery.publicText,
            generation = generation,
            source = session.chats,
            currentQuery = { query },
            currentGeneration = { session.generation.value },
            merge = ::mergeGlobalChatResults,
            search = { text, limit -> conversation.searchGlobalChats(text, limit) }
        )
    }
    LaunchedEffect(query, generation, session.contacts.retryVersion.value) {
        searchGlobalSource(
            requestQuery = query,
            searchText = parsedQuery.publicText,
            generation = generation,
            source = session.contacts,
            currentQuery = { query },
            currentGeneration = { session.generation.value },
            merge = ::mergeGlobalContactResults,
            search = { text, limit -> conversation.searchGlobalContacts(text, limit) }
        )
    }
    LaunchedEffect(query, generation, session.publicChats.retryVersion.value) {
        searchGlobalSource(
            requestQuery = query,
            searchText = parsedQuery.publicText,
            generation = generation,
            source = session.publicChats,
            currentQuery = { query },
            currentGeneration = { session.generation.value },
            merge = ::mergeGlobalChatResults,
            search = { text, _ -> conversation.searchGlobalPublicChats(text) }
        )
    }

    fun <T> loadMore(
        source: GlobalSearchSource<T>,
        searchText: String,
        search: suspend (String, Int) -> Result<GlobalSearchPage<T>>,
        merge: (List<T>, List<T>) -> List<T>
    ) {
        if (!source.canLoadMore()) return
        val requestedQuery = query
        val requestedSearchText = searchText
        val requestedGeneration = session.generation.value
        val requestedLimit = source.nextLimit()
        val isCurrent = {
            !isStaleGlobalSearchRequest(
                GlobalSearchRequest(requestedQuery, requestedGeneration),
                query,
                session.generation.value
            )
        }
        source.loadingMore.value = true
        source.moreFailed.value = false
        source.moreJob?.cancel()
        source.moreJob = scope.launch {
            try {
                search(requestedSearchText, requestedLimit)
                    .onSuccess { page ->
                        if (isCurrent()) {
                            source.items.value = merge(source.items.value, page.items)
                            source.limit.value = requestedLimit
                            source.hasMore.value = maxOf(page.totalCount, source.items.value.size) > requestedLimit &&
                                source.nextLimit() > requestedLimit
                        }
                    }
                    .onFailure { if (isCurrent()) source.moreFailed.value = true }
            } finally {
                if (isCurrent()) source.loadingMore.value = false
            }
        }
    }

    // The same paging as before (same query, filter and generation guard), now shared by the list and the All preview.
    fun loadMoreMessages() {
        if (loadingMore) return
        loadingMore = true
        moreFailed = false
        val requestedQuery = query
        val requestedFilter = filter
        val requestedGeneration = session.generation.value
        val requestedOffset = nextOffset
        val isCurrent = {
            query == requestedQuery &&
                filter == requestedFilter &&
                session.generation.value == requestedGeneration
        }
        pagingJob?.cancel()
        pagingJob = scope.launch {
            try {
                conversation.searchGlobalMessages(requestedQuery, requestedOffset, requestedFilter)
                    .onSuccess { page ->
                        if (isCurrent()) {
                            hits = appendDistinctBy(hits, page.messages) { it.chatId to it.id }
                            chatContexts = chatContexts + page.chats
                            nextOffset = page.nextOffset
                        }
                    }
                    .onFailure { if (isCurrent()) moreFailed = true }
            } finally {
                if (isCurrent()) loadingMore = false
            }
        }
    }

    // «Показать все» only changes the category: the query, the filter and the sources stay as they are.
    fun showAll(target: GlobalSearchCategory) {
        session.category.value = target
        scope.launch { session.listState.scrollToItem(0) }
    }

    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        toolbar = {
            ProfileToolbar(stringResource(R.string.global_search_title), onBack)
        }
    ) { chrome ->
        Spacer(Modifier.height(chrome.top))
        SearchField(
            query = query,
            onChange = { updated ->
                query = updated
                scope.launch { session.listState.scrollToItem(0) }
            },
            placeholder = stringResource(R.string.chats_search_placeholder)
        )
        SearchChips(
            options = GlobalSearchCategory.entries.filter { it != GlobalSearchCategory.All }
                .map { it to stringResource(searchCategoryLabel(it)) },
            selected = category.takeIf { it != GlobalSearchCategory.All },
            all = stringResource(R.string.global_search_category_all),
            onSelect = { next ->
                val selected = next ?: GlobalSearchCategory.All
                session.category.value = selected
                if (selected == GlobalSearchCategory.Media && filter.kind == null) {
                    filter = filter.copy(kind = SharedMediaKind.Media)
                }
                scope.launch { session.listState.scrollToItem(0) }
            },
            state = categoryListState
        )
        if (filterBarVisible) {
            // The toggle, the applied filters and their reset stay visible together, so a filter that still narrows
            // the results is never hidden behind a collapsed panel.
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The toggle may shrink at large font scales; the reset keeps its own width beside it.
                Box(Modifier.weight(1f, fill = false)) {
                    TextButton(
                        onClick = { filtersExpanded = !filtersExpanded },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.accentInk, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.global_search_filters) +
                                if (activeFilterCount > 0) " · $activeFilterCount" else "",
                            color = palette.accentInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            if (filtersExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.accentInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (activeFilterCount > 0) {
                    TextButton(
                        onClick = { filter = GlobalSearchFilter(kind = impliedKind) },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(stringResource(R.string.search_filter_reset), fontSize = 14.sp)
                    }
                }
            }
            if (activeFilterCount > 0 && appliedFilterSummary.isNotEmpty()) {
                Text(
                    appliedFilterSummary,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
                )
            }
            if (filtersExpanded) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SearchChips(
                        options = SharedMediaKind.entries.map { it to stringResource(kindLabel(it)) },
                        selected = filter.kind,
                        all = stringResource(R.string.global_search_filter_all_types),
                        onSelect = { filter = filter.copy(kind = it) }
                    )
                    SearchChips(
                        options = GlobalChatType.entries.map { it to stringResource(chatTypeLabel(it)) },
                        selected = filter.chatType,
                        all = stringResource(R.string.global_search_filter_all_chats),
                        onSelect = { filter = filter.copy(chatType = it) }
                    )
                    SearchChips(
                        options = GlobalSearchPeriod.entries.filter { it != GlobalSearchPeriod.Any }
                            .map { it to stringResource(periodLabel(it)) },
                        selected = filter.period.takeIf { it != GlobalSearchPeriod.Any },
                        all = stringResource(R.string.global_search_filter_any_period),
                        onSelect = { filter = filter.copy(period = it ?: GlobalSearchPeriod.Any) }
                    )
                }
            }
        }
        if (offline) {
            Row(
                Modifier.fillMaxWidth()
                    .background(palette.warningSurface)
                    .errorAnnouncement()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = palette.warningText, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.global_search_offline),
                    color = palette.warningText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        // The whole result list is one group card, as the contacts and calls lists are. Its rows carry no card of their own.
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
                .glassCard(design, groupSurfaceColor(), palette.textSecondary, groupCardShape())
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = session.listState,
                // The results card already sits below the toolbar and the query controls; only the card's own
                // inner padding belongs here. Adding chrome.top again left a toolbar-high blank strip under glass.
                contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp)
            ) {
                if (query.isBlank()) {
                    item("recent-heading") {
                        SearchSectionHeader(
                            title = stringResource(R.string.global_search_recent),
                            count = null,
                            loading = false
                        )
                    }
                    if (recentChats.isEmpty()) {
                        item("search-help") {
                            Text(
                                stringResource(R.string.global_search_idle),
                                color = palette.textSecondary,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    } else {
                        val recent = recentChats.take(12)
                        itemsIndexed(recent, key = { _, chat -> "recent:${chat.id}" }) { index, chat ->
                            GlobalChatRow(chat, GlobalSearchChatScope.Local, observeFile, downloadFile) {
                                openSearchChat(chat, GlobalSearchChatScope.Local, onOpenChat, onOpenPublicChat)
                            }
                            if (index < recent.lastIndex) StyledListDivider(startIndent = SearchRowDividerInset)
                        }
                    }
                } else {
                    if (showChats || showPeople) {
                        val chatsLoading = session.chats.searching.value
                        val chatsFailed = session.chats.failed.value
                        val chatsMore = displayedLocalChats.size > SEARCH_ALL_PREVIEW_ROWS || session.chats.canLoadMore()
                        val chatRows = if (inAll) displayedLocalChats.take(SEARCH_ALL_PREVIEW_ROWS) else displayedLocalChats
                        item("chats-header") {
                            SearchSectionHeader(
                                title = stringResource(sectionTitleRes(GlobalSearchResultSource.LocalChat)),
                                count = sectionCount(displayedLocalChats.size, chatsLoading, chatsFailed),
                                loading = chatsLoading && displayedLocalChats.isNotEmpty()
                            )
                        }
                        itemsIndexed(chatRows, key = { _, chat -> "chat:${chat.id}" }) { index, chat ->
                            GlobalChatRow(chat, GlobalSearchChatScope.Local, observeFile, downloadFile) {
                                openSearchChat(chat, GlobalSearchChatScope.Local, onOpenChat, onOpenPublicChat)
                            }
                            if (index < chatRows.lastIndex) StyledListDivider(startIndent = SearchRowDividerInset)
                        }
                        if (displayedLocalChats.isEmpty() || chatsFailed) {
                            item("chats-state") {
                                SearchSourceState(
                                    loading = chatsLoading,
                                    failed = chatsFailed,
                                    offline = offline,
                                    emptyText = stringResource(R.string.global_search_section_empty_chats),
                                    failedText = stringResource(R.string.global_search_source_failed, stringResource(R.string.global_search_section_chats)),
                                    onRetry = { session.chats.retryVersion.value++ }
                                )
                            }
                        }
                        if (displayedLocalChats.isNotEmpty()) {
                            if (inAll) {
                                if (chatsMore) item("chats-all") { SearchShowAllRow(onClick = { showAll(GlobalSearchCategory.Chats) }) }
                            } else if (session.chats.canLoadMore()) {
                                item("chats-more") {
                                    SearchMoreRow(
                                        loading = session.chats.loadingMore.value,
                                        failed = session.chats.moreFailed.value,
                                        onClick = { loadMore(session.chats, parsedQuery.publicText, conversation::searchGlobalChats, ::mergeGlobalChatResults) }
                                    )
                                }
                            }
                        }
                    }
                    if (showPeople) {
                        val contactsLoading = session.contacts.searching.value
                        val contactsFailed = session.contacts.failed.value
                        val contactsMore = contactItems.size > SEARCH_ALL_PREVIEW_ROWS || session.contacts.canLoadMore()
                        val contactRows = if (inAll) contactItems.take(SEARCH_ALL_PREVIEW_ROWS) else contactItems
                        item("contacts-header") {
                            SearchSectionHeader(
                                title = stringResource(sectionTitleRes(GlobalSearchResultSource.LocalContact)),
                                count = sectionCount(contactItems.size, contactsLoading, contactsFailed),
                                loading = contactsLoading && contactItems.isNotEmpty()
                            )
                        }
                        itemsIndexed(contactRows, key = { _, contact -> "contact:${contact.userId}" }) { index, contact ->
                            GlobalContactRow(contact, observeFile, downloadFile) { onOpenProfile(contact.userId) }
                            if (index < contactRows.lastIndex) StyledListDivider(startIndent = SearchRowDividerInset)
                        }
                        if (contactItems.isEmpty() || contactsFailed) {
                            item("contacts-state") {
                                SearchSourceState(
                                    loading = contactsLoading,
                                    failed = contactsFailed,
                                    offline = offline,
                                    emptyText = stringResource(R.string.global_search_section_empty_contacts),
                                    failedText = stringResource(R.string.global_search_source_failed, stringResource(R.string.global_search_section_contacts)),
                                    onRetry = { session.contacts.retryVersion.value++ }
                                )
                            }
                        }
                        if (contactItems.isNotEmpty()) {
                            if (inAll) {
                                if (contactsMore) item("contacts-all") { SearchShowAllRow(onClick = { showAll(GlobalSearchCategory.People) }) }
                            } else if (session.contacts.canLoadMore()) {
                                item("contacts-more") {
                                    SearchMoreRow(
                                        loading = session.contacts.loadingMore.value,
                                        failed = session.contacts.moreFailed.value,
                                        onClick = { loadMore(session.contacts, parsedQuery.publicText, conversation::searchGlobalContacts, ::mergeGlobalContactResults) }
                                    )
                                }
                            }
                        }
                    }
                    if (showChats || showPeople) {
                        val publicLoading = session.publicChats.searching.value
                        val publicFailed = session.publicChats.failed.value
                        item("public-header") {
                            SearchSectionHeader(
                                title = stringResource(sectionTitleRes(GlobalSearchResultSource.PublicResult)),
                                count = sectionCount(shownPublicChats.size, publicLoading, publicFailed),
                                loading = publicLoading && shownPublicChats.isNotEmpty()
                            )
                        }
                        itemsIndexed(shownPublicChats, key = { _, chat -> "public:${chat.id}" }) { index, chat ->
                            GlobalChatRow(chat, GlobalSearchChatScope.Public, observeFile, downloadFile) {
                                openSearchChat(chat, GlobalSearchChatScope.Public, onOpenChat, onOpenPublicChat)
                            }
                            if (index < shownPublicChats.lastIndex) StyledListDivider(startIndent = SearchRowDividerInset)
                        }
                        if (shownPublicChats.isEmpty() || publicFailed) {
                            item("public-state") {
                                SearchSourceState(
                                    loading = publicLoading,
                                    failed = publicFailed,
                                    offline = offline,
                                    emptyText = stringResource(R.string.global_search_section_empty_public),
                                    failedText = stringResource(R.string.global_search_source_failed, stringResource(R.string.global_search_section_public)),
                                    onRetry = { session.publicChats.retryVersion.value++ }
                                )
                            }
                        }
                    }
                    if (showMessages) {
                        val messageRows = if (inAll) visibleHits.take(SEARCH_ALL_PREVIEW_ROWS) else visibleHits
                        val messagesMore = visibleHits.size > SEARCH_ALL_PREVIEW_ROWS || nextOffset.isNotEmpty()
                        item("messages-header") {
                            SearchSectionHeader(
                                title = stringResource(
                                    if (category == GlobalSearchCategory.Media) R.string.global_search_category_media
                                    else R.string.global_search_section_messages
                                ),
                                count = sectionCount(visibleHits.size, searching, failed),
                                loading = searching && visibleHits.isNotEmpty()
                            )
                        }
                        itemsIndexed(messageRows, key = { _, message -> "message:${message.chatId}:${message.id}" }) { index, message ->
                            GlobalMessageRow(
                                message = message,
                                query = query,
                                chat = chatContexts[message.chatId],
                                dateFormat = dateFormat,
                                observeFile = observeFile,
                                downloadFile = downloadFile,
                                onClick = { onOpenMessage(message.chatId, message.forumTopicId, message.id) }
                            )
                            if (index < messageRows.lastIndex) StyledListDivider(startIndent = SearchRowDividerInset)
                        }
                        if (visibleHits.isEmpty() || failed) {
                            item("messages-state") {
                                SearchSourceState(
                                    loading = searching,
                                    failed = failed,
                                    offline = offline,
                                    emptyText = stringResource(R.string.global_search_empty),
                                    failedText = stringResource(R.string.global_search_failed),
                                    onRetry = { retryVersion++ }
                                )
                            }
                        }
                        if (visibleHits.isNotEmpty()) {
                            if (inAll) {
                                if (messagesMore) item("messages-all") { SearchShowAllRow(onClick = { showAll(GlobalSearchCategory.Messages) }) }
                            } else if (nextOffset.isNotEmpty()) {
                                item("messages-more") {
                                    SearchMoreRow(loading = loadingMore, failed = moreFailed, onClick = { loadMoreMessages() })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Runs one independent source. A source keeps its result through Chat → Back; the query/generation
 * pair is the stale-request guard and also invalidates a late answer after an account switch.
 */
private suspend fun <T> searchGlobalSource(
    requestQuery: String,
    searchText: String,
    generation: Long,
    source: GlobalSearchSource<T>,
    currentQuery: () -> String,
    currentGeneration: () -> Long,
    merge: (List<T>, List<T>) -> List<T>,
    search: suspend (String, Int) -> Result<GlobalSearchPage<T>>
) {
    val isCurrent = {
        !isStaleGlobalSearchRequest(
            GlobalSearchRequest(requestQuery, generation),
            currentQuery(),
            currentGeneration()
        )
    }
    if (source.completedQuery == requestQuery && source.completedGeneration == generation && !source.failed.value) return
    if (source.completedQuery != requestQuery || source.completedGeneration != generation) source.clearForNewQuery()
    source.moreJob?.cancel()
    source.moreJob = null
    source.loadingMore.value = false
    source.failed.value = false
    if (requestQuery.isBlank()) {
        source.searching.value = false
        return
    }
    source.searching.value = true
    try {
        delay(SEARCH_DEBOUNCE_MILLIS)
        if (!isCurrent()) return
        search(searchText, source.limit.value)
            .onSuccess { page ->
                if (isCurrent()) {
                    source.items.value = merge(source.items.value, page.items)
                    source.hasMore.value = maxOf(page.totalCount, source.items.value.size) > source.limit.value &&
                        source.nextLimit() > source.limit.value
                }
            }
            .onFailure { if (isCurrent()) source.failed.value = true }
        if (isCurrent()) {
            source.completedQuery = requestQuery
            source.completedGeneration = generation
        }
    } finally {
        if (isCurrent()) source.searching.value = false
    }
}

/**
 * A section shows its count once it has rows or has settled. While its request is still running and it is empty, the
 * header carries no count, so no stack of «0» headers appears before the answers arrive.
 */
private fun sectionCount(size: Int, loading: Boolean, failed: Boolean): Int? =
    if (size > 0 || (!loading && !failed)) size else null

/**
 * The heading of one result section: its title, the count once the section has rows or has settled, and a spinner while
 * the source runs with rows on screen. Its actions are rows of their own (retry in the state line, «Показать все» in the
 * footer), so the heading never squeezes its title at large font scales.
 */
@Composable
internal fun SearchSectionHeader(title: String, count: Int?, loading: Boolean) {
    val palette = beyGramPalette()
    val main = LocalDesignSystem.current.mainScreen
    val label = if (count == null) title else stringResource(R.string.global_search_section_count, title, count)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (main.sectionLabelUppercase) label.uppercase() else label,
            color = palette.textSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = main.sectionLabelTracking,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.padding(start = 8.dp).size(16.dp),
                color = palette.accent,
                strokeWidth = 1.5.dp
            )
        }
    }
}

/**
 * What a section shows instead of rows, or after a failure: a spinner while it runs, its offline or failure line with a
 * retry (not while offline), or its empty line. It is text inside the results card, never a panel of its own, so the
 * other sections stay in view.
 */
@Composable
private fun SearchSourceState(
    loading: Boolean,
    failed: Boolean,
    offline: Boolean,
    emptyText: String,
    failedText: String,
    onRetry: () -> Unit
) {
    val palette = beyGramPalette()
    val text = when {
        loading -> stringResource(R.string.global_search_loading)
        failed && offline -> stringResource(R.string.global_search_source_offline)
        failed -> failedText
        else -> emptyText
    }
    val isFailure = failed && !loading
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = palette.accent, strokeWidth = 1.5.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            color = if (isFailure) palette.warningText else palette.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f).then(if (isFailure) Modifier.errorAnnouncement() else Modifier)
        )
        if (isFailure && !offline) {
            TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.common_retry), fontSize = 13.sp)
            }
        }
    }
}

/** The «Показать ещё» row under a section in its own category. It names the wait while the next page loads. */
@Composable
private fun SearchMoreRow(loading: Boolean, failed: Boolean, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        TextButton(
            enabled = !loading,
            onClick = onClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(if (loading) R.string.global_search_loading else R.string.global_search_more))
        }
        if (failed) {
            Text(
                stringResource(R.string.global_search_more_failed),
                color = palette.warningText,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).errorAnnouncement()
            )
        }
    }
}

/** «Показать все» at the foot of a previewed section. It only switches to that section's category. */
@Composable
private fun SearchShowAllRow(onClick: () -> Unit) {
    val palette = beyGramPalette()
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
    ) {
        Text(stringResource(R.string.global_search_show_all), color = palette.accentInk)
    }
}

/**
 * Keeps the tap target tied to the row's source: a public row always goes through the explicit
 * open/join path, while a locally known chat opens directly.
 */
private fun openSearchChat(
    chat: ChatPreview,
    scope: GlobalSearchChatScope,
    onOpenChat: (ChatPreview) -> Unit,
    onOpenPublicChat: (ChatPreview) -> Unit
) {
    when (scope.openTarget(chat.id)) {
        is GlobalSearchChatTarget.Local -> onOpenChat(chat)
        is GlobalSearchChatTarget.Public -> onOpenPublicChat(chat)
    }
}

/**
 * A chat row. A public result is the only row that is not one of the account's chats, so it carries the globe and the
 * scope word; a local chat shows only its type. Neither pretends to be the other.
 */
@Composable
private fun GlobalChatRow(
    chat: ChatPreview,
    scope: GlobalSearchChatScope,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onClick: () -> Unit
) {
    val palette = beyGramPalette()
    val isPublic = scope == GlobalSearchChatScope.Public
    val typeLabel = if (isPublic && !chat.isGroup && !chat.isChannel) {
        stringResource(R.string.global_search_chat_person_or_bot)
    } else {
        stringResource(chatTypeLabel(chat))
    }
    val subtitle = if (isPublic) {
        "${stringResource(R.string.global_search_scope_public)} · $typeLabel"
    } else {
        typeLabel
    }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleDescription(chat.title, subtitle)
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChatAvatar(chat, 42.dp, observeFile, downloadFile)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                chat.title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (isPublic) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = palette.accentInk, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    subtitle,
                    color = if (isPublic) palette.accentInk else palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (isPublic) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun GlobalContactRow(
    contact: ContactPreview,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onClick: () -> Unit
) {
    val palette = beyGramPalette()
    val title = contact.title.ifBlank { stringResource(R.string.user_name_unknown) }
    val kindText = stringResource(if (contact.isBot) R.string.global_search_scope_bot else R.string.global_search_scope_contact)
    val subtitle = if (contact.subtitle.isBlank()) kindText else "$kindText · ${contact.subtitle}"
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleDescription(title, kindText, contact.subtitle)
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TelegramAvatar(
            contact.initials,
            Color(contact.avatarColorArgb),
            42.dp,
            contact.photo,
            observeFile,
            downloadFile
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * A message hit, read top to bottom as: the source chat, its author and chat type, the media kind when there is one, the
 * matching text with the query highlighted, and the date.
 */
@Composable
private fun GlobalMessageRow(
    message: ChatMessage,
    query: String,
    chat: ChatPreview?,
    dateFormat: DateFormat,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onClick: () -> Unit
) {
    val palette = beyGramPalette()
    val title = chat?.title ?: stringResource(R.string.global_search_chat_unknown)
    val preview = message.text.ifBlank {
        if (message.media != null) stringResource(R.string.global_search_attachment) else ""
    }
    val date = if (message.dateSeconds > 0) dateFormat.format(Date(message.dateSeconds * 1000L)) else ""
    val timestamp = listOf(date, message.time).filter { it.isNotBlank() }.joinToString(" · ")
    val chatType = chat?.let { stringResource(chatTypeLabel(it)) }
    val mediaLabel = message.media?.let { stringResource(mediaKindLabel(it.kind)) }
    val source: AnnotatedString = buildAnnotatedString {
        if (message.senderName.isNotBlank()) {
            withStyle(SpanStyle(color = palette.accentInk)) { append(message.senderName) }
        }
        if (chatType != null) {
            if (message.senderName.isNotBlank()) append(" · ")
            withStyle(SpanStyle(color = palette.textSecondary)) { append(chatType) }
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleDescription(title, message.senderName, chatType, mediaLabel, preview, timestamp)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (chat != null) {
            ChatAvatar(chat, 42.dp, observeFile, downloadFile)
        } else {
            Avatar("?", palette.accent, 42.dp)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (source.text.isNotEmpty()) {
                Text(source, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (mediaLabel != null) {
                Text(
                    mediaLabel,
                    color = palette.accentInk,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (preview.isNotBlank()) {
                Text(
                    highlightedSearchPreview(preview, query, palette.accentInk),
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (timestamp.isNotBlank()) {
                Text(
                    timestamp,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/**
 * One row of category or filter chips. The first chip is «all» (null); a selected chip is scrolled into view, so a
 * category opened from the All view or from TalkBack is never off-screen at 320 dp.
 */
@Composable
private fun <T> SearchChips(
    options: List<Pair<T, String>>,
    selected: T?,
    all: String,
    onSelect: (T?) -> Unit,
    state: LazyListState = rememberLazyListState()
) {
    val selectedIndex = if (selected == null) 0 else options.indexOfFirst { it.first == selected } + 1
    LaunchedEffect(selectedIndex) { state.animateScrollToItem(selectedIndex) }
    LazyRow(
        Modifier.fillMaxWidth(),
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item("all") { SearchFilterChip(title = all, selected = selected == null, onClick = { onSelect(null) }) }
        items(options) { (option, label) ->
            SearchFilterChip(title = label, selected = selected == option, onClick = { onSelect(option) })
        }
    }
}

/**
 * One chip. Its selection is drawn with the active style's own tone and radius: a filled accent, a tonal container with
 * an accent label, an accent rule, a Material 3 outline with a check, or the ink of Signature. The touch target is 48 dp
 * around the smaller chip.
 */
@Composable
private fun SearchFilterChip(title: String, selected: Boolean, onClick: () -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val main = design.mainScreen
    val tone = main.chipSelection
    val shape = styledShape(main.chipRadius)
    val container = when (tone) {
        ChipSelectionTone.Underlined -> palette.surface2
        ChipSelectionTone.Ink -> if (selected) lerp(palette.textPrimary, palette.accent, SEARCH_INK_ACCENT_SHARE) else Color.Transparent
        ChipSelectionTone.Filter -> if (selected) palette.accentSoft else Color.Transparent
        ChipSelectionTone.Tonal -> when {
            selected -> palette.accentSoft
            // On glass a surface2 chip would be the pane's own colour, so the unselected chip is a sunken wash instead.
            design.usesGlassPanels -> palette.textPrimary.copy(alpha = 0.08f)
            else -> palette.surface2
        }
        ChipSelectionTone.Filled -> if (selected) palette.accent else palette.surface2
    }
    val label = when (tone) {
        ChipSelectionTone.Ink -> if (selected) palette.screen else palette.textSecondary
        ChipSelectionTone.Filled -> if (selected) palette.onAccent else palette.textPrimary
        ChipSelectionTone.Tonal, ChipSelectionTone.Underlined -> if (selected) palette.accentInk else palette.textPrimary
        ChipSelectionTone.Filter -> if (selected) palette.accentInk else palette.textSecondary
    }
    val outlined = tone == ChipSelectionTone.Filter && !selected
    Box(
        Modifier.heightIn(min = 48.dp)
            .clip(shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.heightIn(min = 36.dp)
                    .clip(shape)
                    .then(if (outlined) Modifier.border(1.dp, palette.divider, shape) else Modifier)
                    .background(container)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tone == ChipSelectionTone.Filter && selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = label, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    title,
                    color = label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (tone == ChipSelectionTone.Underlined) {
                // The rule is always laid out, so the row of chips never shifts when the selection moves.
                Box(
                    Modifier.padding(top = 2.dp).height(2.dp).width(if (selected) 28.dp else 0.dp)
                        .background(if (selected) palette.accent else Color.Transparent)
                )
            }
        }
    }
}

/** Highlight actual text matches without touching TDLib's message bodies or exposing hidden content. */
internal fun highlightedSearchPreview(preview: String, query: String, accent: Color): AnnotatedString {
    val needle = query.trim()
    if (needle.isEmpty()) return AnnotatedString(preview)
    return buildAnnotatedString {
        var cursor = 0
        while (cursor < preview.length) {
            val found = preview.indexOf(needle, cursor, ignoreCase = true)
            if (found < 0) break
            append(preview.substring(cursor, found))
            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
                append(preview.substring(found, found + needle.length))
            }
            cursor = found + needle.length
        }
        append(preview.substring(cursor))
    }
}

private fun searchCategoryLabel(category: GlobalSearchCategory): Int = when (category) {
    GlobalSearchCategory.All -> R.string.global_search_category_all
    GlobalSearchCategory.Chats -> R.string.global_search_section_chats
    GlobalSearchCategory.Messages -> R.string.global_search_section_messages
    GlobalSearchCategory.Media -> R.string.global_search_category_media
    GlobalSearchCategory.People -> R.string.global_search_category_people
}

private fun mediaKindLabel(kind: MediaKind): Int = when (kind) {
    MediaKind.Photo -> R.string.global_search_result_photo
    MediaKind.Video -> R.string.global_search_result_video
    MediaKind.Animation -> R.string.global_search_result_animation
    MediaKind.Sticker -> R.string.global_search_result_sticker
    MediaKind.Audio -> R.string.global_search_result_audio
    MediaKind.Document -> R.string.global_search_result_document
    MediaKind.Voice -> R.string.global_search_result_voice
    MediaKind.VideoNote -> R.string.global_search_result_video_note
}

private fun sectionTitleRes(source: GlobalSearchResultSource): Int = when (source.section) {
    GlobalSearchSection.Chats -> R.string.global_search_section_chats
    GlobalSearchSection.PeopleAndBots -> R.string.global_search_section_contacts
    GlobalSearchSection.PublicResults -> R.string.global_search_section_public
    GlobalSearchSection.GlobalMessages -> R.string.global_search_section_messages
}

private fun chatTypeLabel(chat: ChatPreview): Int = when {
    chat.isChannel -> R.string.global_search_chat_channel
    chat.isGroup -> R.string.global_search_chat_group
    else -> R.string.global_search_chat_private
}

private fun kindLabel(kind: SharedMediaKind): Int = when (kind) {
    SharedMediaKind.Media -> R.string.global_search_filter_media
    SharedMediaKind.Files -> R.string.global_search_filter_files
    SharedMediaKind.Links -> R.string.global_search_filter_links
    SharedMediaKind.Voice -> R.string.global_search_filter_voice
    SharedMediaKind.Music -> R.string.global_search_filter_music
}

private fun chatTypeLabel(type: GlobalChatType): Int = when (type) {
    GlobalChatType.Private -> R.string.global_search_filter_private
    GlobalChatType.Group -> R.string.global_search_filter_group
    GlobalChatType.Channel -> R.string.global_search_filter_channel
}

private fun periodLabel(period: GlobalSearchPeriod): Int = when (period) {
    GlobalSearchPeriod.Any -> R.string.global_search_filter_any_period
    GlobalSearchPeriod.Week -> R.string.global_search_filter_week
    GlobalSearchPeriod.Month -> R.string.global_search_filter_month
}
