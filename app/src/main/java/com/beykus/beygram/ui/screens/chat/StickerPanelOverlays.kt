package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.ui.design.styledShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import com.beykus.beygram.ui.components.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.rememberBeyGramSheetState
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.AnimationItem
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.StickerFileFormat
import com.beykus.beygram.domain.model.StickerItem
import com.beykus.beygram.domain.model.StickerSetSummary
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.flow.StateFlow

internal sealed interface StickerPanelOverlay {
    data class Sticker(val item: StickerItem) : StickerPanelOverlay
    data class Gif(val item: AnimationItem) : StickerPanelOverlay
    data class Pack(val summary: StickerSetSummary) : StickerPanelOverlay
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StickerPanelOverlayContent(
    overlay: StickerPanelOverlay,
    packTitle: String?,
    sending: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    favoriteKeys: Set<String>,
    favoriteBusyKeys: Set<String>,
    savedGifs: Set<String>?,
    savingGifKeys: Set<String>,
    onSetSavedGif: (AnimationItem, Boolean) -> Unit,
    regularPackOrder: List<Long>,
    dynamicOrder: Boolean,
    onPackOrder: () -> Unit,
    reorderingStickers: Boolean,
    reorderStickers: (List<Long>) -> Unit,
    premium: Boolean?,
    onDismiss: () -> Unit,
    onSendSticker: (StickerItem) -> Unit,
    onStickerOptions: (StickerItem) -> Unit,
    onToggleFavorite: (StickerItem, Boolean) -> Unit,
    onSendAnimation: (AnimationItem) -> Unit,
    onAttachAnimation: (AnimationItem) -> Unit,
    onOpenPack: (Long) -> Unit
) {
    val palette = beyGramPalette()
    val sheetState = rememberBeyGramSheetState(skipPartiallyExpanded = true)
    BeyGramSheet(onDismissRequest = onDismiss, sheetState = sheetState, scrollableContent = false) {
        when (overlay) {
            is StickerPanelOverlay.Sticker -> StickerPreviewContent(
                item = overlay.item,
                packTitle = packTitle,
                sending = sending,
                observeFile = observeFile,
                downloadFile = downloadFile,
                canSend = !(overlay.item.premium && premium == false),
                isFavorite = overlay.item.key in favoriteKeys,
                favoriteBusy = overlay.item.key in favoriteBusyKeys,
                onSend = { onSendSticker(overlay.item) },
                onOptions = { onStickerOptions(overlay.item) },
                onToggleFavorite = { onToggleFavorite(overlay.item, !(overlay.item.key in favoriteKeys)) },
                onOpenPack = { onOpenPack(overlay.item.setId) }
            )
            is StickerPanelOverlay.Gif -> GifPreviewContent(
                item = overlay.item,
                sending = sending,
                observeFile = observeFile,
                downloadFile = downloadFile,
                onSend = { onSendAnimation(overlay.item) },
                onAttach = { onAttachAnimation(overlay.item) },
                saved = savedGifs?.contains(overlay.item.key),
                saving = overlay.item.key in savingGifKeys,
                onSetSaved = { onSetSavedGif(overlay.item, it) }
            )
            is StickerPanelOverlay.Pack -> PackPreviewContent(
                summary = overlay.summary,
                observeFile = observeFile,
                downloadFile = downloadFile,
                onOpen = { onOpenPack(overlay.summary.id) },
                dynamicOrder = dynamicOrder,
                onPackOrder = onPackOrder,
                orderButtons = {
                    if (!dynamicOrder) {
                        PickerPackOrderButtons(regularPackOrder, overlay.summary.id, reorderingStickers, reorderStickers)
                    }
                }
            )
        }
    }
}

@Composable
private fun StickerPreviewContent(
    item: StickerItem,
    packTitle: String?,
    sending: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    canSend: Boolean,
    isFavorite: Boolean,
    favoriteBusy: Boolean,
    onSend: () -> Unit,
    onOptions: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenPack: () -> Unit
) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 24.dp)
    ) {
        Text(
            stringResource(R.string.sticker_panel_preview_title),
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )
        val emoji = item.emoji.ifBlank { stringResource(R.string.sticker_panel_sticker_label) }
        Text(emoji, color = palette.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 240.dp)
                .clip(styledShape(18.dp)).background(palette.surface2.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            StickerPanelArtwork(
                item = item,
                modifier = Modifier.fillMaxSize().padding(14.dp),
                observeFile = observeFile,
                downloadFile = downloadFile,
                maxDimension = 512
            )
        }
        Spacer(Modifier.height(10.dp))
        val format = stickerFormatLabel(item.format)
        val dimensions = if (item.width > 0 && item.height > 0) {
            stringResource(R.string.sticker_panel_dimensions, item.width, item.height)
        } else null
        Text(
            listOfNotNull(format, dimensions).joinToString(" Р’В· "),
            color = palette.textSecondary,
            fontSize = 12.sp
        )
        if (!packTitle.isNullOrBlank()) {
            Text(
                packTitle,
                color = palette.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!canSend) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.sticker_panel_premium_locked),
                color = palette.danger,
                fontSize = 12.sp,
                modifier = Modifier.errorAnnouncement()
            )
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onSend,
            enabled = canSend && !sending,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                disabledContainerColor = palette.surface2,
                disabledContentColor = palette.textSecondary
            )
        ) { Text(stringResource(R.string.common_send)) }
        TextButton(
            onClick = onOptions,
            enabled = canSend && !sending,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.sticker_panel_options))
        }
        TextButton(
            onClick = onToggleFavorite,
            enabled = !favoriteBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(
                if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    if (isFavorite) R.string.sticker_panel_favorite_remove else R.string.sticker_panel_favorite_add
                )
            )
        }
        if (item.setId != 0L) {
            TextButton(
                onClick = onOpenPack,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Animation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sticker_panel_open_pack))
            }
        }
    }
}

@Composable
private fun GifPreviewContent(
    item: AnimationItem,
    sending: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit,
    saved: Boolean?,
    saving: Boolean,
    onSetSaved: (Boolean) -> Unit
) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 24.dp)
    ) {
        Text(
            stringResource(R.string.gif_panel_preview_title),
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )
        item.fileName.takeIf { it.isNotBlank() }?.let {
            Text(it, color = palette.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth().height(200.dp).clip(styledShape(18.dp)).background(palette.surface2),
            contentAlignment = Alignment.Center
        ) {
            GifPanelArtwork(item, Modifier.fillMaxSize(), observeFile, downloadFile)
        }
        Spacer(Modifier.height(10.dp))
        val dimensions = if (item.width > 0 && item.height > 0) {
            stringResource(R.string.sticker_panel_dimensions, item.width, item.height)
        } else null
        val duration = item.durationSeconds.takeIf { it > 0 }?.let { stringResource(R.string.gif_panel_duration, it) }
        Text(
            listOfNotNull(duration, dimensions).joinToString(" Р’В· "),
            color = palette.textSecondary,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onSend,
            enabled = !sending,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                disabledContainerColor = palette.surface2,
                disabledContentColor = palette.textSecondary
            )
        ) { Text(stringResource(R.string.gif_panel_send)) }
        TextButton(
            onClick = onAttach,
            enabled = !sending,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.gif_panel_add_caption)) }
        if (saved != null) {
            TextButton(
                onClick = { onSetSaved(!saved) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(stringResource(if (saved) R.string.gif_panel_remove_saved else R.string.gif_panel_save))
            }
        }
    }
}

@Composable
private fun PackPreviewContent(
    summary: StickerSetSummary,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onOpen: () -> Unit,
    dynamicOrder: Boolean,
    onPackOrder: () -> Unit,
    orderButtons: @Composable () -> Unit
) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.sticker_panel_pack_menu),
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth()
        )
        if (!dynamicOrder) Row { orderButtons() }
        TextButton(
            onClick = onPackOrder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.pack_order_settings))
        }
        Spacer(Modifier.height(12.dp))
        val cover = summary.cover
        if (cover != null) {
            StickerPanelArtwork(
                item = cover,
                modifier = Modifier.size(96.dp).clip(styledShape(20.dp)),
                observeFile = observeFile,
                downloadFile = downloadFile,
                maxDimension = 256
            )
        } else {
            Box(
                Modifier.size(96.dp).clip(styledShape(20.dp)).background(palette.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(summary.title.take(1), color = palette.accentInk, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            summary.title,
            color = palette.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        if (summary.size > 0) {
            Text(
                stringResource(R.string.sticker_panel_pack_size, summary.size),
                color = palette.textSecondary,
                fontSize = 12.sp
            )
        }
        if (summary.isOfficial || summary.isInstalled) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (summary.isOfficial) InfoBadge(stringResource(R.string.sticker_panel_pack_official))
                if (summary.isInstalled) InfoBadge(stringResource(R.string.sticker_panel_pack_installed))
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
        ) { Text(stringResource(R.string.sticker_panel_open_pack)) }
    }
}

@Composable
private fun InfoBadge(text: String) {
    val palette = beyGramPalette()
    Text(
        text,
        color = palette.accentInk,
        fontSize = 11.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(palette.accentSoft)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun stickerFormatLabel(format: StickerFileFormat): String = stringResource(
    when (format) {
        StickerFileFormat.Webp -> R.string.sticker_panel_format_static
        StickerFileFormat.Tgs -> R.string.sticker_panel_format_animated
        StickerFileFormat.Webm -> R.string.sticker_panel_format_video
    }
)
