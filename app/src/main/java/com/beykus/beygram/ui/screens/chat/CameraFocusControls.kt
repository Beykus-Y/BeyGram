package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.data.media.cameraExposureProgressIndex
import com.beykus.beygram.data.media.cameraExposureProgressSteps
import kotlin.math.roundToInt

internal enum class CameraFocusStatus { Pending, Focused, Metered, Unfocused }

internal data class CameraFocusIndicator(val position: Offset, val request: Long, val status: CameraFocusStatus)
internal data class CameraExposure(val range: IntRange, val index: Int)
internal data class CameraExposureVerticalBounds(val minTopPx: Float, val maxTopPx: Float)

internal val CameraFocusRingSize = 52.dp

/**
 * The focus ring cannot be drawn past the viewport, so its centre moves inward near an edge. The
 * same centre must be used for metering; otherwise the locked area differs from the visible mark.
 */
internal fun cameraFocusRingCenter(
    position: Offset,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    ringSizePx: Float
): Offset {
    val half = ringSizePx / 2f
    val left = (position.x - half).coerceIn(0f, (viewportWidthPx - ringSizePx).coerceAtLeast(0f))
    val top = (position.y - half).coerceIn(0f, (viewportHeightPx - ringSizePx).coerceAtLeast(0f))
    return Offset(left + half, top + half)
}

/** Tap focus and the drawn ring share [cameraFocusRingCenter], including near viewport edges. */
internal fun Modifier.cameraFocusTap(key: Any?, onFocus: (Offset) -> Unit): Modifier = pointerInput(key) {
    val ringSizePx = CameraFocusRingSize.toPx()
    detectTapGestures { position ->
        onFocus(
            cameraFocusRingCenter(
                position,
                size.width.toFloat(),
                size.height.toFloat(),
                ringSizePx
            )
        )
    }
}

internal fun cameraExposureRailHeightPx(
    heightPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    bottomChromeTopPx: Float?,
    preferredHeightPx: Float,
    minimumHeightPx: Float,
    edgeGapPx: Float
): Float? {
    val measuredBottom = bottomChromeTopPx ?: return null
    if (preferredHeightPx < minimumHeightPx || minimumHeightPx <= 0f) return null
    val minTop = safeTopPx + edgeGapPx
    val availableBottom = minOf(heightPx - safeBottomPx, measuredBottom - edgeGapPx)
    val availableHeight = availableBottom - minTop
    return preferredHeightPx.coerceAtMost(availableHeight).takeIf { it >= minimumHeightPx }
}

internal fun cameraExposureForUi(
    exposure: CameraExposure?,
    settingsExpanded: Boolean,
    recordingOrStarting: Boolean
): CameraExposure? = exposure.takeIf { !settingsExpanded && !recordingOrStarting }

internal fun cameraExposureVerticalBounds(
    heightPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    bottomChromeTopPx: Float?,
    railHeightPx: Float,
    edgeGapPx: Float
): CameraExposureVerticalBounds? {
    val measuredBottom = bottomChromeTopPx ?: return null
    val minTop = safeTopPx + edgeGapPx
    val availableBottom = minOf(heightPx - safeBottomPx, measuredBottom - edgeGapPx)
    val maxTop = availableBottom - railHeightPx
    return if (maxTop >= minTop) CameraExposureVerticalBounds(minTop, maxTop) else null
}

internal fun cameraExposureRailLeftPx(
    focusXpx: Float,
    viewportWidthPx: Float,
    ringWidthPx: Float,
    railWidthPx: Float,
    gapPx: Float,
    safeLeftPx: Float,
    safeRightPx: Float
): Float? {
    val maxRingLeft = (viewportWidthPx - ringWidthPx).roundToInt().coerceAtLeast(0)
    val ringLeft = (focusXpx - ringWidthPx / 2f).roundToInt().coerceIn(0, maxRingLeft).toFloat()
    val right = ringLeft + ringWidthPx + gapPx
    val left = ringLeft - gapPx - railWidthPx
    return when {
        right >= safeLeftPx && right + railWidthPx <= viewportWidthPx - safeRightPx -> right
        left >= safeLeftPx && left + railWidthPx <= viewportWidthPx - safeRightPx -> left
        else -> null
    }
}

@Composable
internal fun CameraFocusControls(
    indicator: CameraFocusIndicator,
    exposure: CameraExposure?,
    onExposureChange: (Int) -> Unit,
    bottomChromeTopPx: Float? = null
) {
    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    val scale = remember(indicator.request) { Animatable(if (motion.isInstant) 1f else 1.24f) }
    LaunchedEffect(scale, motion) {
        if (motion.isInstant) scale.snapTo(1f)
        else scale.animateTo(1f, motion.animationSpec())
    }
    val statusText = stringResource(
        when (indicator.status) {
            CameraFocusStatus.Pending -> R.string.camera_focus_pending
            CameraFocusStatus.Focused -> R.string.camera_focus_locked
            CameraFocusStatus.Metered -> R.string.camera_focus_metered
            CameraFocusStatus.Unfocused -> R.string.camera_focus_failed
        }
    )
    val ringTint = if (indicator.status == CameraFocusStatus.Unfocused) {
        Color.White.copy(alpha = 0.6f)
    } else Color.White
    val ringSize = CameraFocusRingSize
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val safeTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
    val safeBottom = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
    val design = LocalDesignSystem.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        val viewportWidthPx = with(density) { width.toPx() }
        val viewportHeightPx = with(density) { height.toPx() }
        val ringWidthPx = with(density) { ringSize.toPx() }
        val ringCenter = cameraFocusRingCenter(
            indicator.position, viewportWidthPx, viewportHeightPx, ringWidthPx
        )
        Canvas(
            Modifier.absoluteOffset {
                val half = ringWidthPx / 2f
                IntOffset(
                    (ringCenter.x - half).roundToInt(),
                    (ringCenter.y - half).roundToInt()
                )
            }.size(ringSize).graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }.semantics { contentDescription = statusText }
        ) {
            val radius = CornerRadius(10.dp.toPx())
            drawRoundRect(Color.Black.copy(alpha = 0.48f), cornerRadius = radius, style = Stroke(4.dp.toPx()))
            drawRoundRect(ringTint, cornerRadius = radius, style = Stroke(2.dp.toPx()))
        }
        val railWidth = 48.dp
        val preferredRailHeightPx = with(density) { 148.dp.toPx() }
        val minimumRailHeightPx = with(density) { 104.dp.toPx() }
        val horizontalGap = with(density) { ringSize.toPx() / 2f + 10.dp.toPx() }
        val railWidthPx = with(density) { railWidth.toPx() }
        val safeTopPx = with(density) { safeTop.toPx() }
        val safeBottomPx = with(density) { safeBottom.toPx() }
        val safeLeftPx = WindowInsets.safeDrawing.getLeft(density, layoutDirection).toFloat()
        val safeRightPx = WindowInsets.safeDrawing.getRight(density, layoutDirection).toFloat()
        val horizontalLeftPx = cameraExposureRailLeftPx(
            ringCenter.x, viewportWidthPx, ringWidthPx, railWidthPx, horizontalGap,
            safeLeftPx, safeRightPx
        )
        val edgeGapPx = with(density) { 8.dp.toPx() }
        val railHeightPx = cameraExposureRailHeightPx(
            viewportHeightPx, safeTopPx, safeBottomPx, bottomChromeTopPx,
            preferredRailHeightPx, minimumRailHeightPx, edgeGapPx
        )
        val verticalBounds = railHeightPx?.let { railHeight ->
            cameraExposureVerticalBounds(
                viewportHeightPx, safeTopPx, safeBottomPx, bottomChromeTopPx, railHeight, edgeGapPx
            )
        }
        val canShowExposure = exposure != null && exposure.range.first < exposure.range.last &&
            width >= railWidth && railHeightPx != null && verticalBounds != null && horizontalLeftPx != null
        if (canShowExposure) {
            val railDescription = stringResource(R.string.camera_exposure)
            val railState = stringResource(R.string.camera_exposure_value, exposure.index)
            val resetDescription = stringResource(R.string.camera_exposure_reset)
            val railTestTag = "cameraExposureRailBounds"
            val railShape = styledShape(24.dp)
            val railHeight = with(density) { requireNotNull(railHeightPx).toDp() }
            val compactRail = railHeight < 120.dp
            val railSurface = MaterialTheme.colorScheme.surface
            val railRim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
            val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            val thumbColor = MaterialTheme.colorScheme.onSurface
            val accentColor = MaterialTheme.colorScheme.primary
            val railContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
                Column(
                    Modifier.width(railWidth).height(railHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    if (!compactRail) {
                        Icon(
                            Icons.Rounded.Brightness6,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                            modifier = Modifier.padding(top = 8.dp).size(18.dp)
                        )
                    }
                    val trackTop = with(density) { 12.dp.toPx() }
                    val trackBottom = with(density) { 12.dp.toPx() }
                    Box(
                        Modifier.width(railWidth).weight(1f)
                            .semantics {
                                contentDescription = railDescription
                                stateDescription = railState
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    exposure.index.toFloat(),
                                    exposure.range.first.toFloat()..exposure.range.last.toFloat(),
                                    cameraExposureProgressSteps(exposure.range)
                                )
                                setProgress { requested ->
                                    val value = cameraExposureProgressIndex(requested, exposure.range)
                                    if (value != null) onExposureChange(value)
                                    value != null
                                }
                            }
                            .pointerInput(exposure.range, trackTop, trackBottom) {
                                fun updateAt(y: Float) {
                                    val top = trackTop.coerceAtMost(size.height / 2f)
                                    val bottom = (size.height - trackBottom).coerceAtLeast(top)
                                    val fraction = ((bottom - y) / (bottom - top).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val span = exposure.range.last.toDouble() - exposure.range.first
                                    val value = exposure.range.first + fraction * span
                                    cameraExposureProgressIndex(value.toFloat(), exposure.range)?.let(onExposureChange)
                                }
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    updateAt(down.position.y)
                                    var pressed = true
                                    while (pressed) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (change.position != change.previousPosition) {
                                            change.consume()
                                            updateAt(change.position.y)
                                        }
                                        pressed = change.pressed
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.width(32.dp).fillMaxSize()) {
                            val centerX = size.width / 2f
                            val top = trackTop.coerceAtMost(size.height / 2f)
                            val bottom = (size.height - trackBottom).coerceAtLeast(top)
                            val fraction = ((exposure.index.toDouble() - exposure.range.first) /
                                (exposure.range.last.toDouble() - exposure.range.first)).toFloat()
                            val thumbY = bottom - fraction * (bottom - top)
                            val centerY = (top + bottom) / 2f
                            drawLine(trackColor, Offset(centerX, top), Offset(centerX, bottom), 3.dp.toPx(), StrokeCap.Round)
                            drawLine(accentColor, Offset(centerX, centerY), Offset(centerX, thumbY), 3.dp.toPx(), StrokeCap.Round)
                            drawCircle(thumbColor, 7.dp.toPx(), Offset(centerX, thumbY))
                            drawCircle(accentColor, 5.dp.toPx(), Offset(centerX, thumbY))
                        }
                    }
                    IconButton(
                        onClick = { onExposureChange(0.coerceIn(exposure.range)) },
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = resetDescription
                        }
                    ) {
                        Icon(
                            Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = thumbColor
                        )
                    }
                }
            }
            val positionModifier = Modifier.absoluteOffset {
                    val x = requireNotNull(horizontalLeftPx)
                    val bounds = requireNotNull(verticalBounds)
                    val y = (ringCenter.y - requireNotNull(railHeightPx) / 2f)
                        .coerceIn(bounds.minTopPx, bounds.maxTopPx)
                    IntOffset(x.roundToInt(), y.roundToInt())
                }
            if (design.style == DesignStyle.LiquidGlass) {
                GlassPanel(
                    design = design,
                    tint = railSurface,
                    rim = railRim,
                    backdropBase = Color.Black,
                    shape = railShape,
                    modifier = positionModifier.testTag(railTestTag),
                    content = railContent
                )
            } else {
                Box(
                    positionModifier.testTag(railTestTag).clip(railShape)
                        .background(railSurface.copy(alpha = 0.94f))
                        .border(1.dp, railRim, railShape),
                    content = railContent
                )
            }
        }
    }
}
