package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.BubbleStyle
import com.beykus.beygram.data.appearance.ListDensity
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MessageSendState
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.DesignBubbleGeometry

/** Отступ плашки времени от края фото, когда время стоит поверх него. */
private val OverlayInset = 6.dp

/**
 * Размеры пузырей и отступы списка сообщений. [Default] — вид, который BeyGram всегда имел.
 * [LocalBubbleMetrics] несёт значения, которые действуют сейчас: тема меняет числа, код отрисовки остаётся прежним.
 */
internal data class BubbleMetrics(
    /** Радиус трёх углов пузыря, которые не у хвоста. */
    val cornerRadius: Dp = 20.dp,
    /** Радиус угла у хвоста: внизу, со стороны отправителя. */
    val tailRadius: Dp = 6.dp,
    /** Расстояние от пузыря до краёв чата с обеих сторон. */
    val sideInset: Dp = 14.dp,
    /** Отступ текста внутри пузыря слева и справа. */
    val textInset: Dp = 12.dp,
    /** Отступ текста внутри пузыря сверху. */
    val textTopInset: Dp = 8.dp,
    /** Промежуток между соседними элементами списка сообщений. */
    val itemSpacing: Dp = 8.dp,
    /** Отступ над первым и под последним элементом списка сообщений. */
    val listPadding: Dp = 16.dp,
    /** Радиус скруглённой цитаты ответа внутри пузыря. */
    val replyRadius: Dp = 12.dp,
    /** Отступ сверху у текста под кружком видео. */
    val circleTopInset: Dp = 4.dp
)

internal val LocalBubbleMetrics = compositionLocalOf { BubbleMetrics() }

/** Форма пузыря. Хвост внизу со стороны отправителя: справа у исходящих, слева у входящих. */
internal fun bubbleShape(outgoing: Boolean, metrics: BubbleMetrics): RoundedCornerShape {
    val corner = metrics.cornerRadius
    val tail = metrics.tailRadius
    return if (outgoing) RoundedCornerShape(corner, corner, tail, corner) else RoundedCornerShape(corner, corner, corner, tail)
}

/**
 * Размеры для выбранной формы пузырей, плотности и радиуса. Скруглённые пузыри при комфортной плотности дают прежний вид.
 * [cornerRadiusDp] — радиус, выбранный в редакторе; null оставляет радиус формы.
 * [geometry] — форма, которую задаёт выбранный стиль интерфейса; null сохраняет прежние размеры BeyGram.
 * Форма пузыря, плотность и явный радиус пользователя по-прежнему применяются поверх неё.
 */
internal fun bubbleMetricsFor(
    style: BubbleStyle,
    density: ListDensity,
    cornerRadiusDp: Int? = null,
    geometry: DesignBubbleGeometry? = null
): BubbleMetrics {
    val shaped = if (geometry == null) {
        when (style) {
            BubbleStyle.Rounded -> BubbleMetrics()
            BubbleStyle.Soft -> BubbleMetrics(cornerRadius = 14.dp, tailRadius = 4.dp, replyRadius = 9.dp)
            BubbleStyle.Square -> BubbleMetrics(cornerRadius = 8.dp, tailRadius = 2.dp, replyRadius = 4.dp)
        }
    } else {
        val base = BubbleMetrics(
            cornerRadius = geometry.cornerRadius,
            tailRadius = geometry.tailRadius,
            replyRadius = geometry.replyRadius,
            textInset = geometry.textInset,
            textTopInset = geometry.textTopInset
        )
        when (style) {
            BubbleStyle.Rounded -> base
            BubbleStyle.Soft -> base.copy(
                cornerRadius = (base.cornerRadius - 6.dp).coerceAtLeast(4.dp),
                tailRadius = (base.tailRadius - 2.dp).coerceAtLeast(2.dp),
                replyRadius = (base.replyRadius - 3.dp).coerceAtLeast(4.dp)
            )
            BubbleStyle.Square -> base.copy(
                cornerRadius = minOf(base.cornerRadius, 8.dp),
                tailRadius = 2.dp,
                replyRadius = minOf(base.replyRadius, 4.dp)
            )
        }
    }
    val cornered = if (cornerRadiusDp != null) shaped.copy(cornerRadius = cornerRadiusDp.dp) else shaped
    return when (density) {
        ListDensity.Compact -> cornered.copy(itemSpacing = 4.dp, listPadding = 8.dp)
        ListDensity.Comfortable -> cornered
        ListDensity.Spacious -> cornered.copy(itemSpacing = 12.dp, listPadding = 20.dp)
    }
}

/**
 * Пузырь из трёх частей: [body] — содержимое сверху, [meta] — время и статус в правом нижнем углу,
 * [footer] — кнопки под пузырём. Ширина пузыря — по самой широкой части, поэтому время всегда у правого края.
 * При [overlayMeta] время кладётся поверх нижнего правого угла [body], а не отдельной строкой.
 * [bottomBar] — полоса во всю ширину пузыря под временем (например, «Комментарии» у поста канала): пузырь не уже
 * её подписи, а сама полоса растягивается до ширины пузыря.
 */
@Composable
internal fun BubbleLayout(
    modifier: Modifier,
    overlayMeta: Boolean,
    inlineMeta: Boolean = false,
    body: @Composable () -> Unit,
    meta: @Composable () -> Unit,
    footer: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {}
) {
    // Каждая часть обёрнута в Box, чтобы пустая часть всё равно давала одно измеряемое место.
    Layout(content = { Box { body() }; Box { meta() }; Box { footer() }; Box { bottomBar() } }, modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bodyPlaceable = measurables[0].measure(loose)
        val metaPlaceable = measurables[1].measure(loose)
        val footerPlaceable = measurables[2].measure(loose)
        // Полоса сама не растягивает пузырь до максимума, но и не даёт ему стать уже своей подписи.
        val barWidth = measurables[3].maxIntrinsicWidth(loose.maxHeight)
        val placeInline = inlineMeta && !overlayMeta &&
            bubbleMetaFitsBesideBody(bodyPlaceable.width, metaPlaceable.width, loose.maxWidth)
        val contentWidth = if (placeInline) bodyPlaceable.width + metaPlaceable.width else maxOf(bodyPlaceable.width, metaPlaceable.width)
        val width = maxOf(contentWidth, footerPlaceable.width, barWidth).coerceIn(constraints.minWidth, constraints.maxWidth)
        val barPlaceable = measurables[3].measure(Constraints(minWidth = 0, maxWidth = width, minHeight = 0, maxHeight = loose.maxHeight))
        val inset = OverlayInset.roundToPx()
        // Bottom-edge alignment made the small time label appear vertically detached from
        // the message text on some fonts and font scales. Align propagated LAST text baselines
        // where available, and reserve the actual combined height for any status icons.
        val lastBodyBaseline = bodyPlaceable[LastBaseline]
        val lastMetaBaseline = metaPlaceable[LastBaseline]
        val baselineDelta = if (lastBodyBaseline != AlignmentLine.Unspecified &&
            lastMetaBaseline != AlignmentLine.Unspecified
        ) lastBodyBaseline - lastMetaBaseline else null
        val metaTop = when {
            overlayMeta -> bodyPlaceable.height - metaPlaceable.height - inset
            placeInline -> inlineMetadataTop(bodyPlaceable.height, metaPlaceable.height, baselineDelta)
            else -> bodyPlaceable.height
        }
        val barTop = when {
            overlayMeta -> bodyPlaceable.height
            placeInline -> maxOf(bodyPlaceable.height, metaTop + metaPlaceable.height)
            else -> bodyPlaceable.height + metaPlaceable.height
        }
        val naturalFooterTop = barTop + barPlaceable.height
        val contentHeight = naturalFooterTop + footerPlaceable.height
        val height = maxOf(contentHeight, constraints.minHeight)
        val footerTop = height - footerPlaceable.height
        val metaLeft = width - metaPlaceable.width - (if (overlayMeta) inset else 0)
        layout(width, height) {
            bodyPlaceable.placeRelative(0, 0)
            metaPlaceable.placeRelative(metaLeft, metaTop)
            barPlaceable.placeRelative(0, barTop)
            footerPlaceable.placeRelative(0, footerTop)
        }
    }
}

/** Safe width check for compact text timestamps. A wide or empty child keeps the separate metadata row. */
internal fun bubbleMetaFitsBesideBody(bodyWidth: Int, metaWidth: Int, maxWidth: Int): Boolean =
    bodyWidth > 0 && metaWidth > 0 && bodyWidth <= maxWidth && metaWidth <= maxWidth - bodyWidth

/** Keep the time's text baseline aligned with the message, with a safe bottom-edge fallback. */
internal fun inlineMetadataTop(bodyHeight: Int, metaHeight: Int, baselineDelta: Int?): Int =
    (baselineDelta ?: (bodyHeight - metaHeight)).coerceAtLeast(0)

/** Время, статус отправки и кнопка повтора. При [overlay] — белым на тёмной плашке поверх фото. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BubbleMeta(
    message: ChatMessage,
    isRead: Boolean,
    retryAvailable: Boolean,
    overlay: Boolean,
    onRetry: () -> Unit,
    inline: Boolean = false,
    /** Opens the earlier texts that Chat Memory kept; the versions link shows only when the message has some and this is set. */
    onShowVersions: (() -> Unit)? = null,
    /** How many earlier texts the link counts; an album passes the member that kept them. */
    versionCount: Int = message.memory?.versionCount ?: 0,
    /** Confirmed TDLib connection state, used only to label queued outgoing messages while offline. */
    connectionState: TelegramConnectionState = TelegramConnectionState.Connected,
    /** Opens compact failure details (reason, retry, copy, discard) for a failed outgoing message. */
    onShowFailureDetails: (() -> Unit)? = null,
    insideTextInsets: Boolean = false,
    compactDocument: Boolean = false,
) {
    val palette = beyGramPalette()
    val failed = message.sendState == MessageSendState.Failed
    val waitingOffline = message.isOutgoing && message.sendState == MessageSendState.Sending &&
        (connectionState == TelegramConnectionState.WaitingForNetwork || connectionState == TelegramConnectionState.Connecting)
    val status = when {
        message.isOutgoing && failed -> " · " + stringResource(R.string.chat_status_not_sent)
        waitingOffline -> " · " + stringResource(R.string.chat_status_waiting_network)
        else -> ""
    }
    val nominalBackground =
        (if (message.isOutgoing) palette.outgoingBubble else palette.incomingBubble).compositeOver(palette.screen)
    val preferredText = if (failed) palette.warningText else palette.messageTime
    val textColor = if (overlay) Color.White else remember(preferredText, palette.textPrimary, nominalBackground) {
        chatEditorialLegibleColor(preferredText, palette.textPrimary, nominalBackground, 4.5f)
    }
    val readColor = if (overlay) Color.White else remember(palette.accent, palette.textPrimary, nominalBackground) {
        chatEditorialLegibleColor(palette.accent, palette.textPrimary, nominalBackground, 3f)
    }
    val modifier = when {
        overlay -> Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
        insideTextInsets -> Modifier.padding(bottom = 4.dp)
        inline -> Modifier.padding(start = 4.dp, end = 8.dp, bottom = 4.dp)
        compactDocument -> Modifier.padding(start = 12.dp, end = 12.dp, bottom = 5.dp)
        else -> Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
    }
    // Chat Memory marks: a kept deletion and a lost attachment. Empty for every message that Chat Memory did not keep.
    val memory = message.memory
    val memoryLabels = listOfNotNull(
        if (memory?.deletedAtMillis != null) stringResource(R.string.chat_memory_deleted) else null,
        if (memory?.attachmentNotKept == true) stringResource(R.string.chat_memory_attachment_not_kept) else null
    )
    val memoryPrefix = if (memoryLabels.isEmpty()) "" else memoryLabels.joinToString(" · ") + " · "
    Column(modifier) {
        val statusIcon = @Composable {
            if (message.isOutgoing && message.sendState == MessageSendState.Sending) {
                Spacer(Modifier.width(3.dp))
                Icon(
                    Icons.Rounded.Schedule,
                    if (waitingOffline) stringResource(R.string.chat_status_waiting_network) else stringResource(R.string.chat_sending_description),
                    tint = textColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (message.isOutgoing && message.sendState == MessageSendState.Sent) {
                Spacer(Modifier.width(3.dp))
                Icon(if (isRead) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                    if (isRead) stringResource(R.string.chat_read_description) else stringResource(R.string.chat_sent_description),
                    tint = readColor, modifier = Modifier.size(16.dp))
            }
        }
        val timeWithIcon = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (message.isOutgoing && failed) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = stringResource(R.string.chat_status_not_sent),
                        tint = textColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                }
                // Let the fixed-size trailing status measure first. An edited or offline label at
                // large font sizes can otherwise consume the entire row and squeeze the icon away.
                val reserveTrailingStatus = message.isOutgoing &&
                    (message.sendState == MessageSendState.Sent || message.sendState == MessageSendState.Sending)
                Text(
                    memoryPrefix + (if (message.isEdited) stringResource(R.string.chat_edited) + " · " else "") + message.time + status,
                    color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = if (reserveTrailingStatus) Modifier.weight(1f, fill = false) else Modifier,
                )
                statusIcon()
            }
        }
        if (inline) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                timeWithIcon()
                if (retryAvailable) Text(" · " + stringResource(R.string.chat_retry_send), color = textColor, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onRetry))
                if (message.isOutgoing && failed && onShowFailureDetails != null) {
                    Text(" · " + stringResource(R.string.chat_send_failure_details), color = textColor, fontSize = 12.sp,
                        modifier = Modifier.clickable(onClick = onShowFailureDetails))
                }
            }
        } else {
            FlowRow(
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(Modifier.align(Alignment.CenterVertically)) { timeWithIcon() }
                if (retryAvailable) Text(" · " + stringResource(R.string.chat_retry_send), color = textColor, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterVertically).clickable(onClick = onRetry))
                if (message.isOutgoing && failed && onShowFailureDetails != null) {
                    Text(" · " + stringResource(R.string.chat_send_failure_details), color = textColor, fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterVertically).clickable(onClick = onShowFailureDetails))
                }
            }
        }
        // The link has a line of its own, so a long time or label can never squeeze it out at a large font size.
        if (versionCount > 0 && onShowVersions != null) Text(stringResource(R.string.chat_memory_versions_count, versionCount),
            color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable(onClick = onShowVersions))
    }
}
