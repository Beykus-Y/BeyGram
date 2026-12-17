package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileMember
import com.beykus.beygram.domain.model.ProfileMemberRole
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.chat.authorColor
import com.beykus.beygram.ui.screens.chat.avatarColor
import kotlinx.coroutines.flow.StateFlow

/** Пометка рядом с именем участника. Текст выбирает интерфейс: строки живут в ресурсах. */
internal sealed interface MemberMark {
    /** Explicit TDLib staff status; a custom tag never replaces the visible role. */
    data class Staff(val isOwner: Boolean, val tag: String) : MemberMark

    /** Обычный участник с тегом. */
    data class Tag(val tag: String) : MemberMark
}

/** Пометка для участника; null, если у него нет ни роли, ни тега. */
internal fun memberMark(member: ProfileMember): MemberMark? = when (member.role) {
    ProfileMemberRole.Owner -> MemberMark.Staff(isOwner = true, tag = member.tag)
    ProfileMemberRole.Admin -> MemberMark.Staff(isOwner = false, tag = member.tag)
    ProfileMemberRole.Member -> member.tag.takeIf { it.isNotBlank() }?.let { MemberMark.Tag(it) }
}

/** Строка участника: аватар, имя, статус и пометка роли или тега. Нажатие открывает профиль участника. */
@Composable
internal fun MemberRow(
    member: ProfileMember,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onClick: () -> Unit
) {
    val palette = beyGramPalette()
    val dark = com.beykus.beygram.ui.theme.LocalBeyGramDarkTheme.current
    val avatarColor = member.accentColor?.avatarColor(dark)
        ?: Color(member.avatarColorArgb)
    val nameColor = member.accentColor?.authorColor(dark, palette.surface, palette.textPrimary)
        ?: palette.textPrimary
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) {}.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TelegramAvatar(member.initials, avatarColor, 48.dp, member.photo, observeFile, downloadFile, Modifier.clearAndSetSemantics {})
        Spacer(Modifier.width(14.dp))
        val mark = memberMark(member)
        val stacked = LocalDensity.current.fontScale >= 1.45f
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                member.name.ifBlank { stringResource(R.string.user_name_unknown) }, color = nameColor,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (member.isBot) Text(stringResource(R.string.presence_bot), color = palette.textSecondary, fontSize = 14.sp, maxLines = 1)
            else if (member.online) Text(stringResource(R.string.presence_online), color = palette.accent, fontSize = 14.sp, maxLines = 1)
            if (mark is MemberMark.Staff && mark.tag.isNotBlank()) {
                Text(mark.tag, color = palette.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (stacked && mark != null) MemberMarkPill(mark, stacked = true)
        }
        if (!stacked && mark != null) MemberMarkPill(mark, stacked = false)
    }
}

/** Таблетка с званием или тегом: владелец — залитая акцентом, администратор — мягкий акцент, тег участника — нейтральная. */
@Composable
private fun MemberMarkPill(mark: MemberMark, stacked: Boolean) {
    val palette = beyGramPalette()
    val (container, contentColor) = when {
        mark is MemberMark.Staff && mark.isOwner -> palette.accent to palette.onAccent
        mark is MemberMark.Staff -> palette.accentSoft to palette.accentInk
        else -> palette.surface2 to palette.textSecondary
    }
    val text = when (mark) {
        is MemberMark.Staff -> stringResource(if (mark.isOwner) R.string.profile_admin_owner else R.string.profile_admin_role)
        is MemberMark.Tag -> mark.tag
    }
    Text(
        text, color = contentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = if (stacked) 2 else 1, overflow = TextOverflow.Ellipsis,
        modifier = (if (stacked) Modifier else Modifier.padding(start = 8.dp).widthIn(max = 150.dp)).clip(RoundedCornerShape(16.dp)).background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
