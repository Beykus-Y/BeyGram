package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.SharedCounts
import com.beykus.beygram.domain.model.SharedMediaKind
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape

/** Only a known ordinary chat may use this secondary, standalone media surface. */
internal enum class ProfileAttachmentAccess {
    Ordinary, Protected, Unknown;

    val allowsInline: Boolean get() = this == Ordinary

    companion object {
        fun fromProtected(isProtected: Boolean?): ProfileAttachmentAccess = when (isProtected) {
            false -> Ordinary
            true -> Protected
            null -> Unknown
        }
    }
}

internal fun ProfileAttachmentAccess.allowsInlineMessage(message: ChatMessage): Boolean =
    allowsInline && !message.isViewOnce && message.media?.let { !it.isSecret && !it.isSecretChat } == true

@Composable
internal fun ProfileAttachmentTabs(
    kinds: List<SharedMediaKind>,
    selected: SharedMediaKind?,
    counts: SharedCounts?,
    onSelect: (SharedMediaKind) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    horizonStyle: Boolean = false,
) {
    if (kinds.isEmpty()) return
    val scale = LocalDensity.current.fontScale
    val outlined = horizonStyle && LocalDesignSystem.current.style == DesignStyle.LiquidGlass
    val frosted = horizonStyle && usesHorizonFrostedMaterial()
    val primary = listOf(SharedMediaKind.Media, SharedMediaKind.Files, SharedMediaKind.Links).filter { it in kinds }
    val secondary = kinds.filterNot { it in primary }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 0.dp else 7.dp)) {
        if (compact || maxWidth < 272.dp || scale > 1.30f) {
            ProfileAttachmentSelector(kinds, selected, counts, onSelect)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (primary.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        primary.forEach { kind ->
                            val current = kind == selected
                            val palette = beyGramPalette()
                            val shape = styledShape(14.dp)
                            val fill = when {
                                !outlined -> if (current) palette.accentSoft else palette.surface2
                                current -> palette.accentSoft.copy(alpha = 0.56f)
                                else -> Color.Transparent
                            }
                            // Horizon decor only: leave popup, compact selector and non-Glass tiles exactly as before.
                            val surface = if (frosted) Modifier.horizonFrostedSurface(14.dp, palette.accent.takeIf { current })
                                else Modifier.clip(shape).background(fill).then(
                                    if (outlined) Modifier.border(1.dp, profileGlassRim(palette.divider, palette.accent), shape)
                                    else Modifier,
                                )
                            Column(
                                Modifier.weight(1f).heightIn(min = 60.dp).then(surface)
                                    .selectable(current, role = Role.Tab) { onSelect(kind) }
                                    .testTag(attachmentTabTag(kind)).padding(horizontal = 4.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(kind.profileIcon(), null, Modifier.size(16.dp),
                                    tint = if (current) palette.accentInk else palette.accent)
                                Text(stringResource(kind.profileTitleRes()), color = if (current) palette.accentInk else palette.textPrimary,
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                counts?.countOf(kind)?.let {
                                    Text(it.toString(), color = if (frosted) palette.textPrimary.copy(alpha = 0.65f) else palette.textSecondary,
                                        fontSize = if (frosted) 13.sp else 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if (secondary.isNotEmpty()) {
                    ProfileAttachmentSelector(secondary, selected?.takeIf { it in secondary }, counts, onSelect, secondaryOnly = true)
                }
            }
        }
    }
}

@Composable
private fun ProfileAttachmentSelector(
    kinds: List<SharedMediaKind>,
    selected: SharedMediaKind?,
    counts: SharedCounts?,
    onSelect: (SharedMediaKind) -> Unit,
    secondaryOnly: Boolean = false,
) {
    var expanded by remember(kinds) { mutableStateOf(false) }
    val label = when {
        selected != null -> stringResource(selected.profileTitleRes())
        secondaryOnly -> stringResource(R.string.profile_sections_more)
        else -> stringResource(R.string.profile_sections_title)
    }
    val palette = beyGramPalette()
    Box(Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag(if (secondaryOnly) "chat_profile_attachment_more" else "chat_profile_attachment_selector"),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f).padding(end = 8.dp), color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Icon(Icons.Rounded.ExpandMore, null, tint = palette.textSecondary)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            kinds.forEach { kind ->
                val count = counts?.countOf(kind)
                val trailing: (@Composable () -> Unit)? = if (count == null) null else ({
                    Text(count.toString(), color = palette.textSecondary, maxLines = 1)
                })
                DropdownMenuItem(
                    text = { Text(stringResource(kind.profileTitleRes()), color = if (kind == selected) palette.accentInk else palette.textPrimary) },
                    leadingIcon = { Icon(kind.profileIcon(), null, tint = palette.accent) },
                    trailingIcon = trailing,
                    onClick = { expanded = false; onSelect(kind) },
                    modifier = Modifier.testTag(attachmentTabTag(kind)),
                )
            }
        }
    }
}

/** No file names, URLs, thumbnail hooks, viewing or outside actions on a restricted profile row. */
@Composable
internal fun ProfileRestrictedAttachmentRow(messageId: Long, onOpenMessage: (Long) -> Unit) {
    val palette = beyGramPalette()
    TextButton(onClick = { onOpenMessage(messageId) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat_profile_attachment_restricted")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp), tint = palette.textSecondary)
            Text(stringResource(R.string.profile_sections_open_in_chat), color = palette.textPrimary, fontSize = 13.sp,
                modifier = Modifier.weight(1f))
        }
    }
}

private fun attachmentTabTag(kind: SharedMediaKind) = "chat_profile_attachment_" + kind.name.lowercase()

private fun SharedMediaKind.profileTitleRes() = when (this) {
    SharedMediaKind.Media -> R.string.profile_shared_media
    SharedMediaKind.Files -> R.string.profile_shared_files
    SharedMediaKind.Links -> R.string.profile_shared_links
    SharedMediaKind.Voice -> R.string.profile_shared_voice
    SharedMediaKind.Music -> R.string.profile_shared_music
}

private fun SharedMediaKind.profileIcon() = when (this) {
    SharedMediaKind.Media -> Icons.Rounded.Image
    SharedMediaKind.Files -> Icons.Rounded.InsertDriveFile
    SharedMediaKind.Links -> Icons.Rounded.Link
    SharedMediaKind.Voice -> Icons.Rounded.Mic
    SharedMediaKind.Music -> Icons.Rounded.MusicNote
}
