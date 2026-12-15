package com.beykus.beygram.ui.screens.archive

import androidx.activity.compose.BackHandler
import com.beykus.beygram.ui.components.topAppBarSurface
import com.beykus.beygram.ui.design.styledShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.beykus.beygram.ui.components.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ArchiveSettings
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.chats.ChatSwipeAction
import com.beykus.beygram.ui.screens.chats.ChatSwipeActionKind
import com.beykus.beygram.ui.screens.chats.showsUnreadIndicator
import com.beykus.beygram.ui.screens.chats.SwipeChatRow
import kotlinx.coroutines.flow.StateFlow
import com.beykus.beygram.ui.components.GlassScreenScaffold
import com.beykus.beygram.ui.components.screenChromeBar

/** Отдельный экран архива: архивные чаты в порядке Telegram, без закреплённых и фильтров. */
@Composable
fun ArchiveScreen(
    chats: List<ChatPreview>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onMarkRead: suspend (ChatPreview) -> Boolean,
    onUnarchive: suspend (ChatPreview) -> Boolean,
    onBack: () -> Unit,
    onChatClick: (ChatPreview) -> Unit,
    settings: ArchiveSettings,
    onSettingsChange: (ArchiveSettings) -> Unit
) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    val actionScope = rememberCoroutineScope()
    var openSwipeChatId by remember { mutableStateOf<Long?>(null) }
    val readAction = ChatSwipeAction(
        label = stringResource(R.string.archive_action_read), icon = Icons.Rounded.DoneAll, container = palette.surface2, content = palette.accentInk,
        enabled = true, kind = ChatSwipeActionKind.ReadUnread, perform = onMarkRead
    )
    val unarchiveAction = ChatSwipeAction(
        label = stringResource(R.string.archive_action_unarchive), icon = Icons.Rounded.Unarchive, container = palette.accent, content = palette.onAccent,
        enabled = true, kind = ChatSwipeActionKind.Archive, perform = onUnarchive
    )
    BackHandler(onBack = onBack)
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().background(palette.screen).windowInsetsPadding(WindowInsets.safeDrawing),
        toolbar = {
            Row(
                modifier = Modifier.fillMaxWidth().topAppBarSurface().screenChromeBar().padding(start = 8.dp, top = 6.dp, end = 20.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = context.getString(R.string.common_back) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.archive_title), color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    ) { chrome ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = chrome.top, bottom = 20.dp)) {
            if (chats.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.archive_empty),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 72.dp),
                        color = palette.textSecondary,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(chats, key = { it.id }) { chat ->
                    SwipeChatRow(
                        chat = chat,
                        observeFile = observeFile,
                        downloadFile = downloadFile,
                        openChatId = openSwipeChatId,
                        onOpenChange = { openSwipeChatId = it },
                        onClick = { onChatClick(chat) },
                        left = unarchiveAction,
                        right = readAction.copy(enabled = showsUnreadIndicator(chat)),
                        actionScope = actionScope
                    )
                }
            }
            item { ArchiveSettingsSection(settings, onSettingsChange) }
        }
    }
}

@Composable
private fun ArchiveSettingsSection(settings: ArchiveSettings, onChange: (ArchiveSettings) -> Unit) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).clip(styledShape(20.dp)).background(palette.surface).padding(vertical = 4.dp)) {
            ArchiveSwitchRow(stringResource(R.string.archive_setting_return_on_message), settings.returnOnNewMessage) { onChange(settings.copy(returnOnNewMessage = it)) }
            HorizontalDivider(color = palette.divider, modifier = Modifier.padding(start = 20.dp))
            ArchiveSwitchRow(stringResource(R.string.archive_setting_sound), settings.archiveSound) { onChange(settings.copy(archiveSound = it)) }
        }
        Text(stringResource(R.string.archive_settings_note), color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 36.dp, vertical = 4.dp))
    }
}

@Composable
private fun ArchiveSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = beyGramPalette()
    // The whole row is the switch, as in the settings lists: TalkBack gets one labelled stop and the label is tappable.
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = palette.textPrimary, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
