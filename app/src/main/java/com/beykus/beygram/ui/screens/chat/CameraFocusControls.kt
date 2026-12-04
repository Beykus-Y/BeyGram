package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.res.stringResource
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
import kotlin.math.roundToInt

internal enum class CameraFocusStatus { Pending, Focused, Metered, Unfocused }

internal data class CameraFocusIndicator(val position: Offset, val request: Long, val status: CameraFocusStatus)
internal data class CameraExposure(val range: IntRange, val index: Int)

@Composable
internal fun CameraFocusControls(
    indicator: CameraFocusIndicator,
    exposure: CameraExposure?,
    onExposureChange: (Int) -> Unit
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
    val ringSize = 52.dp
    val density = LocalDensity.current
    val safeTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
    val safeBottom = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
    val design = LocalDesignSystem.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        Canvas(
            Modifier.absoluteOffset {
                val half = ringSize.toPx() / 2f
                IntOffset(
                    (indicator.position.x - half).roundToInt().coerceIn(0, (width - ringSize).roundToPx().coerceAtLeast(0)),
                    (indicator.position.y - half).roundToInt().coerceIn(0, (height - ringSize).roundToPx().coerceAtLeast(0))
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
        if (exposure != null && exposure.range.first < exposure.range.last) {
            val railWidth = 48.dp
            val railHeight = 148.dp
            val horizontalGap = with(density) { ringSize.toPx() / 2f + 10.dp.toPx() }
            val verticalGap = with(density) { 8.dp.toPx() }
            val safeTopPx = with(density) { safeTop.toPx() } + verticalGap
            // This overlay is hidden while the secondary settings surface is open. Keep the focus rail clear
            // of the persistent lower mode/zoom/shutter chrome and of system gesture navigation.
            val bottomChrome = with(density) { 196.dp.toPx() }
            val minY = safeTopPx
            val maxY = with(density) {
                (height.toPx() - safeBottom.toPx() - bottomChrome - railHeight.toPx()).coerceAtLeast(minY)
            }
            val railDescription = stringResource(R.string.camera_exposure)
            val railState = stringResource(R.string.camera_exposure_value, exposure.index)
            val resetDescription = stringResource(R.string.camera_exposure_reset)
            val railShape = styledShape(24.dp)
            val railSurface = MaterialTheme.colorScheme.surface
            val railRim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
            val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            val thumbColor = MaterialTheme.colorScheme.onSurface
            val accentColor = MaterialTheme.colorScheme.primary
            val railContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
                Column(
                    Modifier.width(railWidth).height(railHeight)
                        .semantics {
                            contentDescription = railDescription
                            stateDescription = railState
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                exposure.index.toFloat(),
                                exposure.range.first.toFloat()..exposure.range.last.toFloat(),
                                (exposure.range.last - exposure.range.first - 1).coerceAtLeast(0)
                            )
                            setProgress { requested ->
                                onExposureChange(requested.roundToInt().coerceIn(exposure.range))
                                true
                            }
                        }
                        .pointerInput(exposure.range, railHeight) {
                            fun updateAt(y: Float) {
                                val fraction = (1f - y / size.height.toFloat()).coerceIn(0f, 1f)
                                val value = exposure.range.first + fraction * (exposure.range.last - exposure.range.first)
                                onExposureChange(value.roundToInt())
                            }
                            detectVerticalDragGestures(
                                onDragStart = { updateAt(it.y) },
                                onVerticalDrag = { change, _ ->
                                    change.consume()
                                    updateAt(change.position.y)
                                }
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    Icon(
                        Icons.Rounded.Brightness6,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                        modifier = Modifier.padding(top = 8.dp).size(18.dp)
                    )
                    Canvas(Modifier.width(32.dp).weight(1f).padding(vertical = 7.dp)) {
                        val centerX = size.width / 2f
                        val top = 4.dp.toPx()
                        val bottom = size.height - top
                        val fraction = (exposure.index - exposure.range.first).toFloat() /
                            (exposure.range.last - exposure.range.first).toFloat()
                        val thumbY = bottom - fraction * (bottom - top)
                        val centerY = (top + bottom) / 2f
                        drawLine(
                            trackColor,
                            Offset(centerX, top), Offset(centerX, bottom), 3.dp.toPx(), StrokeCap.Round
                        )
                        drawLine(
                            accentColor,
                            Offset(centerX, centerY), Offset(centerX, thumbY), 3.dp.toPx(), StrokeCap.Round
                        )
                        drawCircle(thumbColor, 7.dp.toPx(), Offset(centerX, thumbY))
                        drawCircle(accentColor, 5.dp.toPx(), Offset(centerX, thumbY))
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
                    val widthPx = railWidth.toPx()
                    val right = indicator.position.x + horizontalGap
                    val left = indicator.position.x - horizontalGap - widthPx
                    val viewportWidth = width.toPx()
                    val maxX = (viewportWidth - widthPx).coerceAtLeast(0f)
                    val x = when {
                        right + widthPx <= viewportWidth -> right
                        left >= 0f -> left
                        else -> (indicator.position.x + horizontalGap).coerceIn(0f, maxX)
                    }.coerceIn(0f, maxX)
                    val y = (indicator.position.y - railHeight.toPx() / 2f).coerceIn(minY, maxY)
                    IntOffset(x.roundToInt(), y.roundToInt())
                }
            if (design.style == DesignStyle.LiquidGlass) {
                GlassPanel(
                    design = design,
                    tint = railSurface,
                    rim = railRim,
                    backdropBase = Color.Black,
                    shape = railShape,
                    modifier = positionModifier,
                    content = railContent
                )
            } else {
                Box(
                    positionModifier.clip(railShape)
                        .background(railSurface.copy(alpha = 0.94f))
                        .border(1.dp, railRim, railShape),
                    content = railContent
                )
            }
        }
    }
}
