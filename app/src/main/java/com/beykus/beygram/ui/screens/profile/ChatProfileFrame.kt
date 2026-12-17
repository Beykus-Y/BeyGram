package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.styledShape

/** Measured in the actual detail pane, not the full Android window. Text and actions are never height-clamped. */
internal data class ChatProfileHorizonGeometry(val avatar: Dp, val artworkHeight: Dp, val sideInset: Dp)

internal fun compactChatProfileAttachments(viewportHeight: Dp?): Boolean =
    viewportHeight != null && viewportHeight < 480.dp

internal fun chatProfileHorizonGeometry(width: Dp, fontScale: Float, viewportHeight: Dp? = null): ChatProfileHorizonGeometry = when {
    compactChatProfileAttachments(viewportHeight) -> ChatProfileHorizonGeometry(88.dp, 62.dp, 12.dp)
    width < 360.dp || fontScale >= 1.3f -> ChatProfileHorizonGeometry(88.dp, 73.dp, 12.dp)
    width >= 480.dp -> ChatProfileHorizonGeometry(96.dp, 94.dp, 20.dp)
    else -> ChatProfileHorizonGeometry(92.dp, 84.dp, 16.dp)
}

/** Only a verified chat entry opts in; Settings My Profile, members and the photo experiment stay unchanged. */
internal fun useChatProfileHorizon(requested: Boolean, protectedContent: Boolean?, own: Boolean, photoScene: Boolean): Boolean =
    requested && protectedContent == false && !own && !photoScene

/**
 * One compact stage in the existing scroll owner. The cover is matte decoration, with no semantics,
 * button, or shared flight. Only the original slots report avatar, title and status anchors.
 */
@Composable
internal fun ChatProfileFrame(
    avatar: @Composable (Dp) -> Unit,
    title: @Composable () -> Unit,
    status: (@Composable () -> Unit)?,
    badges: (@Composable () -> Unit)?,
    primaryAction: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    viewportHeight: Dp? = null,
    onIdentityHeightPx: (Int) -> Unit = {},
) {
    val palette = beyGramPalette()
    val fontScale = LocalDensity.current.fontScale
    val matte = palette.surface.copy(alpha = 1f)
    val coverShape = styledShape(18.dp)
    val shelfShape = styledShape(16.dp)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val geometry = chatProfileHorizonGeometry(maxWidth, fontScale, viewportHeight)
        val short = compactChatProfileAttachments(viewportHeight)
        Column(
            Modifier.widthIn(max = 468.dp).fillMaxWidth()
                .padding(start = geometry.sideInset, end = geometry.sideInset, top = if (short) 2.dp else 6.dp, bottom = if (short) 6.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.fillMaxWidth().onSizeChanged { onIdentityHeightPx(it.height) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(geometry.avatar + 8.dp), contentAlignment = Alignment.Center) {
                    ChatProfileHorizonCover(
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(geometry.artworkHeight).clip(coverShape),
                        matte = matte, accent = palette.accent,
                    )
                    avatar(geometry.avatar)
                }
                Spacer(Modifier.height(3.dp))
                Column(
                    Modifier.widthIn(max = 384.dp).fillMaxWidth().background(matte, shelfShape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    title()
                    if (status != null) {
                        Spacer(Modifier.height(2.dp))
                        status()
                    }
                    if (badges != null) badges()
                }
            }
            if (primaryAction != null) {
                Spacer(Modifier.height(5.dp))
                primaryAction()
            }
        }
    }
}

@Composable
private fun ChatProfileHorizonCover(modifier: Modifier, matte: Color, accent: Color) {
    Box(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        // Points live in the detail pane. Art never follows/pushes the real identity or text.
        val upper = Path().apply {
            moveTo(-0.09f * w, 0.86f * h)
            cubicTo(0.13f * w, 0.15f * h, 0.45f * w, -0.07f * h, 0.64f * w, 0.23f * h)
            cubicTo(0.76f * w, 0.42f * h, 0.80f * w, 0.60f * h, 1.03f * w, 0.47f * h)
        }
        val lower = Path().apply {
            moveTo(0.26f * w, 0.97f * h)
            cubicTo(0.52f * w, 0.91f * h, 0.70f * w, 0.56f * h, 0.80f * w, 0.28f * h)
            cubicTo(0.87f * w, 0.08f * h, 0.95f * w, 0.04f * h, 1.09f * w, 0.11f * h)
        }
        val wash = Brush.verticalGradient(listOf(lerp(matte, accent, 0.15f), matte.copy(alpha = 0f)))
        val ribbon = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.08f)))
        val edge = Brush.horizontalGradient(listOf(accent.copy(alpha = 0f), accent.copy(alpha = 0.41f)))
        val band = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
        val line = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        onDrawBehind {
            drawRect(wash)
            drawPath(upper, ribbon, style = band)
            drawPath(lower, edge, style = line)
        }
    })
}
