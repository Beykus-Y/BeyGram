package com.beykus.beygram.ui.screens.chat

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val FLOATING_DATE_HIDE_DELAY_MS = 1500L

/**
 * Дата сообщения у верхнего края ленты: показывается во время прокрутки и гаснет через пару секунд после остановки.
 * День читается только из состояния списка, поэтому перерисовывается лишь при смене дня у верхнего сообщения.
 */
@Composable
internal fun FloatingMessageDate(listState: LazyListState, items: List<ChatMessageListItem>, modifier: Modifier = Modifier) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    // The pill is opaque, so the text always reads. On a light wallpaper the thin divider line vanishes into the photo,
    // so the edge gets the secondary text colour while a wallpaper is set.
    val design = LocalDesignSystem.current
    val glass = design.usesGlassPanels
    val onWallpaper = LocalChatWallpaper.current != ChatWallpaper.None
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) visible = true
            else {
                delay(FLOATING_DATE_HIDE_DELAY_MS)
                visible = false
            }
        }
    }
    val day by remember(items) { derivedStateOf { topVisibleDay(listState, items) } }
    val shownDay = day
    if (visible && shownDay != null) {
        val label = formatFloatingDay(context, shownDay, LocalDate.now(), stringResource(R.string.chat_date_today), stringResource(R.string.chat_date_yesterday))
        if (glass) {
            GlassPanel(
                design = design,
                tint = palette.surface,
                rim = palette.textSecondary,
                backdropBase = palette.screen,
                shape = RoundedCornerShape(50),
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(label, color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        } else {
            Text(
                label,
                color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = modifier.clip(RoundedCornerShape(50)).background(palette.surface)
                    .border(1.dp, if (onWallpaper) palette.textSecondary.copy(alpha = 0.6f) else palette.divider, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Timeline rows are newest-first. Attach each day label to the oldest visible row of that day,
 * without introducing new lazy-list indices (message jumps, read boundaries and paging keep their keys).
 * An incomplete oldest page must not claim that its first loaded message starts a day.
 */
internal fun chatDaySeparators(
    items: List<ChatMessageListItem>,
    showOldestDay: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
): Map<String, LocalDate> {
    val result = HashMap<String, LocalDate>()
    var olderDay: LocalDate? = null
    for (item in items.asReversed()) {
        val seconds = item.messages.minOfOrNull { it.dateSeconds } ?: continue
        if (seconds <= 0L) continue
        val day = Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate()
        if (olderDay != null && olderDay != day || olderDay == null && showOldestDay) {
            result[item.key] = day
        }
        olderDay = day
    }
    return result
}

@Composable
internal fun ChatHistoryDateSeparator(day: LocalDate) {
    val context = LocalContext.current
    val label = formatFloatingDay(
        context, day, LocalDate.now(), stringResource(R.string.chat_date_today), stringResource(R.string.chat_date_yesterday)
    )
    ChatEditorialDateLabel(label)
}

/** Matte, non-interactive date chapter; still a single readable label at large fonts. */
@Composable
internal fun ChatEditorialDateLabel(label: String) {
    val palette = beyGramPalette()
    val shape = styledShape(17.dp)
    val face = lerp(palette.surface.copy(alpha = 1f), palette.accent.copy(alpha = 1f), 0.07f)
    val ink = chatEditorialLegibleColor(palette.textPrimary, palette.textSecondary, face, 4.5f)
    val marker = chatEditorialLegibleColor(palette.accent, palette.textPrimary, face, 3f)
    val rail = palette.textSecondary.copy(alpha = if (LocalChatWallpaper.current == ChatWallpaper.None) 0.27f else 0.38f)
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        val withRails = maxWidth >= 310.dp && fontScale <= 1.3f
        Row(
            Modifier.widthIn(max = 360.dp).then(if (withRails) Modifier.fillMaxWidth(0.92f) else Modifier)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (withRails) {
                Spacer(Modifier.weight(1f).height(1.dp).background(rail))
                Spacer(Modifier.width(10.dp))
            }
            Row(
                Modifier.clip(shape).background(face).border(1.dp, marker.copy(alpha = 0.35f), shape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (withRails) {
                    // Pure decoration: no icon semantics and no additional focus stops.
                    Spacer(Modifier.size(5.dp).clip(RoundedCornerShape(percent = 50)).background(marker))
                    Spacer(Modifier.width(7.dp))
                }
                Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
            if (withRails) {
                Spacer(Modifier.width(10.dp))
                Spacer(Modifier.weight(1f).height(1.dp).background(rail))
            }
        }
    }
}

/** Лента перевёрнута: сообщения с большим индексом выше на экране, поэтому самый верхний видимый элемент — с максимальным индексом. */
private fun topVisibleDay(listState: LazyListState, items: List<ChatMessageListItem>): LocalDate? {
    if (items.isEmpty()) return null
    val topIndex = listState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: return null
    // Служебные строки над историей (загрузка, «ещё») идут после сообщений; дата там — самого старого загруженного сообщения.
    // Разделитель без сообщений пропускается: дата берётся у ближайшего сообщения ниже по ленте.
    val seconds = (topIndex.coerceAtMost(items.lastIndex) until items.size).firstNotNullOfOrNull { items[it].messages.firstOrNull()?.dateSeconds } ?: return null
    if (seconds <= 0L) return null
    return Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()
}

private fun formatFloatingDay(context: Context, day: LocalDate, today: LocalDate, todayLabel: String, yesterdayLabel: String): String {
    val zone = ZoneId.systemDefault()
    return when (day) {
        today -> todayLabel
        today.minusDays(1) -> yesterdayLabel
        else -> {
            val millis = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val yearFlag = if (day.year != today.year) DateUtils.FORMAT_SHOW_YEAR else 0
            DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or yearFlag)
        }
    }
}
