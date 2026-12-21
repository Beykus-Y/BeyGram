package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.theme.LocalBeyGramDarkTheme
import com.beykus.beygram.ui.theme.LocalBeyGramTokens

internal fun profileAmoledGlassControls(style: DesignStyle, dark: Boolean, background: Color): Boolean =
    style == DesignStyle.LiquidGlass && dark && background == Color.Black

@Composable
internal fun usesHorizonFrostedMaterial(): Boolean =
    profileAmoledGlassControls(LocalDesignSystem.current.style, LocalBeyGramDarkTheme.current, LocalBeyGramTokens.current.bg)

/**
 * Static, profile-local material. True black stays between surfaces; one cached height-based
 * fill and rim make the controls legible without a backdrop capture, blur, or refraction.
 */
internal fun Modifier.horizonFrostedSurface(radius: Dp, selectedAccent: Color? = null): Modifier =
    clip(RoundedCornerShape(radius)).drawWithCache {
        val corner = radius.toPx().coerceAtMost(size.minDimension / 2f)
        val line = 0.75.dp.toPx()
        val inset = line / 2f
        val graphite = Color(0xFF141419)
        val base = selectedAccent?.let { lerp(graphite, it, 0.075f) } ?: graphite
        val fill = Brush.verticalGradient(0f to lerp(base, Color.White, 0.08f), 1f to lerp(base, Color.White, 0.03f))
        val rim = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.18f),
            0.54f to Color.White.copy(alpha = 0.06f),
            1f to Color.White.copy(alpha = 0.02f),
        )
        onDrawBehind {
            drawRoundRect(fill, cornerRadius = CornerRadius(corner))
            if (size.minDimension > line) drawRoundRect(
                rim,
                topLeft = Offset(inset, inset),
                size = Size(size.width - line, size.height - line),
                cornerRadius = CornerRadius((corner - inset).coerceAtLeast(0f)),
                style = Stroke(line),
            )
        }
    }
