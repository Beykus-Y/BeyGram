package com.beykus.beygram.ui.screens.calls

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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.CallHistoryPage
import com.beykus.beygram.domain.model.CallRecord
import com.beykus.beygram.domain.model.CallStatus
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.BeyGramPalette
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.design.groupCardShape
import com.beykus.beygram.ui.components.listRowTitleWeight
import com.beykus.beygram.ui.components.StyledListDivider
import com.beykus.beygram.ui.components.MainTabLayout
import com.beykus.beygram.ui.components.MainTabTitle
import com.beykus.beygram.ui.components.LocalNavigationDock
import com.beykus.beygram.ui.components.scrollClearance
import com.beykus.beygram.ui.components.mainTabInsets
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** История звонков только для чтения; пока вызовы не поддерживаются, не показываем кнопку действия. */
@Composable
fun CallsScreen(
    loadCalls: suspend (offset: String) -> Result<CallHistoryPage>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    accountId: String = "legacy"
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val dockInset = LocalNavigationDock.current.scrollClearance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state: CallsScreenState = viewModel(key = "calls:$accountId")
    val calls = state.calls
    val nextOffset = state.nextOffset
    var loading by remember(accountId) { mutableStateOf(true) }
    var failure by remember(accountId) { mutableStateOf<CallHistoryLoadFailure?>(null) }

    fun load(offset: String) {
        scope.launch {
            loading = true
            failure = null
            loadCalls(offset)
                .onSuccess { page ->
                    if (offset.isEmpty()) state.replaceFirstPage(page) else state.appendPage(page)
                }
                .onFailure {
                    failure = CallHistoryLoadFailure(offset, it.userMessage(context, R.string.calls_load_failed))
                }
            loading = false
        }
    }
    LaunchedEffect(accountId) { load("") }

    // The same screen and group surfaces as Settings: the glass style gets its glow, the others the plain screen colour.
    MainTabLayout(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).mainTabInsets(),
        header = {
            MainTabTitle(
                stringResource(R.string.calls_title),
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
            )
        }
    ) { headerInset ->
        if (loading) {
            Spacer(Modifier.height(headerInset))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent)
        }
        val topInset = if (loading) 0.dp else headerInset
        val currentFailure = failure
        when {
            calls.isEmpty() && loading -> Spacer(Modifier.weight(1f))
            calls.isEmpty() && currentFailure != null -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(top = topInset).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    currentFailure.message, modifier = Modifier.errorAnnouncement(),
                    color = palette.danger, textAlign = TextAlign.Center
                )
                TextButton(onClick = { load(currentFailure.offset) }) { Text(stringResource(R.string.common_retry)) }
            }
            calls.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(top = topInset).padding(24.dp), contentAlignment = Alignment.Center) {
                // A page can contain no displayable calls without being the end of the history.
                if (nextOffset.isNotEmpty()) {
                    TextButton(onClick = { load(nextOffset) }) { Text(stringResource(R.string.calls_show_more)) }
                } else {
                    Text(stringResource(R.string.calls_empty), color = palette.textSecondary)
                }
            }
            else -> Box(
                // The history is one group card, as a settings list is; the rows inside carry no glass of their own.
                Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = if (dockInset > 0.dp) 0.dp else 16.dp)
                    .glassCard(design, groupSurfaceColor(), palette.textSecondary, groupCardShape())
            ) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp + topInset, bottom = 4.dp + dockInset)) {
                    items(calls, key = { "${it.chatId}:${it.messageId}" }) { call ->
                        CallRow(call, observeFile, downloadFile)
                        StyledListDivider()
                    }
                    if (currentFailure != null) {
                        item {
                            Text(
                                currentFailure.message,
                                color = palette.danger,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).errorAnnouncement()
                            )
                            TextButton(onClick = { load(currentFailure.offset) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.common_retry))
                            }
                        }
                    } else if (nextOffset.isNotEmpty()) item {
                        TextButton(onClick = { load(nextOffset) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                            Text(if (loading) stringResource(R.string.calls_loading) else stringResource(R.string.calls_show_more))
                        }
                    }
                }
            }
        }
    }
}

private data class CallHistoryLoadFailure(val offset: String, val message: String)

@Composable
private fun CallRow(call: CallRecord, observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit) {
    val palette = beyGramPalette()
    val missed = call.status == CallStatus.Missed
    val tone = call.statusTone(palette)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        TelegramAvatar(call.initials, Color(call.avatarColorArgb), 48.dp, call.photo, observeFile, downloadFile)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                call.title.ifBlank { stringResource(R.string.call_title_unknown) }, color = if (missed) palette.danger else palette.textPrimary, fontSize = 16.sp,
                fontWeight = listRowTitleWeight, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(call.directionIcon(), null, tint = tone, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(call.summary(), color = tone, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            formatCallDate(call.dateSeconds),
            color = palette.textSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable private fun CallRecord.summary(): String {
    val kind = if (isVideo) stringResource(R.string.calls_kind_video) else stringResource(R.string.calls_kind_call)
    val direction = if (isOutgoing) stringResource(R.string.calls_direction_outgoing) else stringResource(R.string.calls_direction_incoming)
    return when (status) {
        CallStatus.Answered -> listOf(direction, kind, formatDuration(durationSeconds)).joinToString(" · ")
        CallStatus.Missed -> stringResource(R.string.calls_summary_missed, kind)
        CallStatus.Declined -> stringResource(R.string.calls_summary_declined, kind)
        CallStatus.NoAnswer -> stringResource(R.string.calls_summary_no_answer, direction)
    }
}

private fun CallRecord.directionIcon(): ImageVector = when (status) {
    CallStatus.Answered -> if (isOutgoing) Icons.Rounded.CallMade else Icons.Rounded.CallReceived
    CallStatus.Missed -> Icons.Rounded.CallMissed
    CallStatus.Declined -> Icons.Rounded.CallEnd
    CallStatus.NoAnswer -> if (isOutgoing) Icons.Rounded.CallMade else Icons.Rounded.CallReceived
}

/**
 * The semantic colour of a call's status: a missed or declined call is an error, an answered incoming call is positive
 * and the rest is neutral. The direction icon and the summary of a row share it, and the words say the same without it.
 */
private fun CallRecord.statusTone(palette: BeyGramPalette): Color = when (status) {
    CallStatus.Missed, CallStatus.Declined -> palette.danger
    CallStatus.NoAnswer -> if (isOutgoing) palette.textSecondary else palette.danger
    CallStatus.Answered -> if (isOutgoing) palette.textSecondary else palette.successText
}

private fun formatDuration(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val secs = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, secs) else "%d:%02d".format(minutes, secs)
}

/** Сегодняшние звонки показываем со временем, остальные — с датой. */
private fun formatCallDate(seconds: Long): String {
    val date = Date(seconds * 1000)
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { time = date }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val format = if (sameDay) DateFormat.getTimeInstance(DateFormat.SHORT) else DateFormat.getDateInstance(DateFormat.SHORT)
    return format.format(date)
}
