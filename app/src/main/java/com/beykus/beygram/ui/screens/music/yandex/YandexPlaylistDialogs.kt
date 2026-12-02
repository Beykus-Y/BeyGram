package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.Switch
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork

@Composable
internal fun YandexCreatePlaylistDialog(
    onConfirm: (title: String, description: String, isPublic: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = beyGramPalette()
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(false) }
    BeyGramDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.yandex_playlist_create_title),
        content = {
            PlaylistFieldsContent(
                title = title,
                onTitleChange = { title = it },
                description = description,
                onDescriptionChange = { description = it },
                isPublic = isPublic,
                onPublicChange = { isPublic = it },
                textColor = palette.textPrimary,
            )
        },
        confirmText = stringResource(R.string.yandex_playlist_create_confirm),
        confirmEnabled = title.isNotBlank(),
        onConfirm = { onConfirm(title.trim(), description.trim(), isPublic) },
        dismissText = stringResource(R.string.yandex_playlist_cancel),
        onDismiss = onDismiss,
    )
}

@Composable
internal fun YandexEditPlaylistDialog(
    initialTitle: String,
    initialDescription: String,
    initialPublic: Boolean,
    onConfirm: (title: String, description: String, isPublic: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = beyGramPalette()
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }
    var isPublic by remember(initialPublic) { mutableStateOf(initialPublic) }
    BeyGramDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.yandex_playlist_edit_title),
        content = {
            PlaylistFieldsContent(
                title = title,
                onTitleChange = { title = it },
                description = description,
                onDescriptionChange = { description = it },
                isPublic = isPublic,
                onPublicChange = { isPublic = it },
                textColor = palette.textPrimary,
            )
        },
        confirmText = stringResource(R.string.yandex_playlist_save),
        confirmEnabled = title.isNotBlank(),
        onConfirm = { onConfirm(title.trim(), description.trim(), isPublic) },
        dismissText = stringResource(R.string.yandex_playlist_cancel),
        onDismiss = onDismiss,
    )
}

@Composable
private fun PlaylistFieldsContent(
    title: String,
    onTitleChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit,
    isPublic: Boolean,
    onPublicChange: (Boolean) -> Unit,
    textColor: androidx.compose.ui.graphics.Color,
) {
    val palette = beyGramPalette()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary,
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.divider,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = palette.textSecondary,
        cursorColor = palette.accent,
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.yandex_playlist_name_hint)) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text(stringResource(R.string.yandex_playlist_description_hint)) },
            maxLines = 3,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.yandex_playlist_public), color = textColor, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(checked = isPublic, onCheckedChange = onPublicChange)
        }
    }
}

@Composable
internal fun YandexDeletePlaylistDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    BeyGramDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.yandex_playlist_delete_title),
        message = stringResource(R.string.yandex_playlist_delete_confirm_body, title),
        confirmText = stringResource(R.string.yandex_playlist_delete_action),
        destructive = true,
        onConfirm = onConfirm,
        dismissText = stringResource(R.string.yandex_playlist_cancel),
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexAddToPlaylistDialog(
    playlists: List<ProviderPlaylist>,
    onPick: (ProviderPlaylist) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = beyGramPalette()
    BeyGramSheet(onDismissRequest = onDismiss, scrollableContent = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.yandex_playlist_add_track_title),
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            if (playlists.isEmpty()) {
                MusicEmptyText(stringResource(R.string.yandex_playlist_none_owned))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                    items(playlists, key = { "${it.ownerUid}:${it.kind}" }) { playlist ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(playlist) }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TrackArtwork(
                                artworkPath = rememberProviderCover(playlist.coverUrl),
                                audioPath = null,
                                modifier = Modifier.size(44.dp),
                                background = palette.accentSoft,
                                tint = palette.accentInk,
                                symbolSize = 20.dp,
                                cornerRadius = 10.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    playlist.title,
                                    color = palette.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    pluralStringResource(R.plurals.music_track_count, playlist.trackCount, playlist.trackCount),
                                    color = palette.textSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
