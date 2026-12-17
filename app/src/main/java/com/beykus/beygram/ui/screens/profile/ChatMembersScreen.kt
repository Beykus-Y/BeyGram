package com.beykus.beygram.ui.screens.profile

import androidx.activity.compose.BackHandler
import com.beykus.beygram.ui.design.styledShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ChatMembersPage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileMember
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.*
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.beykus.beygram.ui.components.GlassScreenScaffold
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

private const val MEMBERS_PAGE = 50
/** Сколько строк до конца списка запускают загрузку следующей страницы. */
private const val MEMBERS_PREFETCH = 10

/** Полный список участников: страницы подгружаются по мере прокрутки. Нажатие на участника открывает его профиль. */
@Composable
fun ChatMembersScreen(
    loadPage: suspend (offset: Int, limit: Int) -> Result<ChatMembersPage>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onBack: () -> Unit,
    canListMembers: Boolean = true,
) {
    val palette = beyGramPalette()
    if (!canListMembers) {
        BackHandler(onBack = onBack)
        GlassScreenScaffold(
            modifier = Modifier.fillMaxSize().background(palette.screen).windowInsetsPadding(WindowInsets.safeDrawing),
            toolbar = { ProfileToolbar(stringResource(R.string.profile_members_title), onBack) },
        ) { chrome ->
            Spacer(Modifier.height(chrome.top))
            ProfileMembersHidden()
        }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var members by remember { mutableStateOf<List<ProfileMember>>(emptyList()) }
    var total by remember { mutableStateOf<Int?>(null) }
    var nextOffset by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val hasMore = total?.let { nextOffset < it } ?: false
    fun loadNext() {
        if (loading || total?.let { nextOffset >= it } == true) return
        loading = true
        error = null
        scope.launch {
            loadPage(nextOffset, MEMBERS_PAGE)
                .onSuccess { page ->
                    members = (members + page.members).distinctBy(ProfileMember::userId)
                    nextOffset += page.fetched
                    // Пустая страница означает конец списка, даже если TDLib назвал другое число.
                    total = if (page.fetched == 0) nextOffset else page.total
                }
                .onFailure { error = it.userMessage(context, R.string.profile_members_load_failed) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { loadNext() }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull { it.key is Long }?.index }.collect { last ->
            if (error == null && last != null && last >= members.size - MEMBERS_PREFETCH) loadNext()
        }
    }
    BackHandler(onBack = onBack)
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().background(palette.screen).windowInsetsPadding(WindowInsets.safeDrawing),
        toolbar = {
            ProfileToolbar(stringResource(R.string.profile_members_title), onBack)
        }
    ) { chrome ->
        Spacer(Modifier.height(chrome.top))
        total?.let { count -> Text(stringResource(R.string.profile_group_members_count, count), color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 36.dp, vertical = 2.dp)) }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent)
        error?.let { message ->
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(message, color = palette.danger, modifier = Modifier.errorAnnouncement())
                TextButton(onClick = ::loadNext) { Text(stringResource(R.string.common_retry), fontWeight = FontWeight.SemiBold) }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(styledShape(20.dp)).background(palette.surface),
            state = listState, contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            itemsIndexed(members, key = { _, member -> member.userId }) { index, member ->
                if (index > 0) HorizontalDivider(color = palette.divider, modifier = Modifier.padding(start = 82.dp))
                MemberRow(member, observeFile, downloadFile) { onOpenUser(member.userId) }
            }
            if (members.isEmpty() && total != null && !loading && error == null && !hasMore) item(key = "empty") {
                Text(
                    stringResource(R.string.profile_members_empty),
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
            if (hasMore && !loading && error == null) item(key = "more") {
                TextButton(
                    onClick = ::loadNext,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("profile_members_load_more"),
                ) { Text(stringResource(R.string.profile_members_load_more)) }
            }
        }
    }
}
