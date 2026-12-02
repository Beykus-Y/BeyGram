package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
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
        if (exposure != null) {
            val panelWidth = width.coerceAtMost(176.dp)
            val label = stringResource(R.string.camera_exposure)
            Row(
                Modifier.absoluteOffset {
                    val panel = panelWidth.roundToPx()
                    val gap = 34.dp.toPx()
                    val panelHeight = 48.dp.toPx()
                    val right = indicator.position.x + gap
                    val left = indicator.position.x - gap - panel
                    val viewportWidth = width.toPx()
                    val maxY = (height.toPx() - panelHeight).coerceAtLeast(0f)
                    val x: Float
                    val y: Float
                    when {
                        right + panel <= viewportWidth -> {
                            x = right
                            y = indicator.position.y - panelHeight / 2f
                        }
                        left >= 0f -> {
                            x = left
                            y = indicator.position.y - panelHeight / 2f
                        }
                        else -> {
                            x = (indicator.position.x - panel / 2f).coerceIn(0f, (viewportWidth - panel).coerceAtLeast(0f))
                            val below = indicator.position.y + gap
                            y = if (below <= maxY) below else indicator.position.y - gap - panelHeight
                        }
                    }
                    IntOffset(x.roundToInt(), y.coerceIn(0f, maxY).roundToInt())
                }.width(panelWidth).background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(24.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Slider(
                    value = exposure.index.toFloat(),
                    onValueChange = { onExposureChange(it.roundToInt()) },
                    valueRange = exposure.range.first.toFloat()..exposure.range.last.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White, activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier.weight(1f).semantics { contentDescription = label }
                )
                IconButton(onClick = { onExposureChange(0) }) {
                    Icon(Icons.Rounded.RestartAlt, stringResource(R.string.camera_exposure_reset), tint = Color.White)
                }
            }
        }
    }
}
