package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.WallpaperMotif
import com.beykus.beygram.data.appearance.WallpaperPresetSpec
import com.beykus.beygram.ui.theme.LocalBeyGramTokens

/** The same artwork fits a picker tile, an entire chat or the opening illustration.
 * No bitmap, network dependency or frame clock. Cache geometry at the target size. */
@Composable
internal fun ScenicWallpaper(preset: WallpaperPresetSpec, intensity: Int, modifier: Modifier) {
    val background = LocalBeyGramTokens.current.bg
    val black = background == Color.Black
    val dark = background.luminance() < 0.25f
    val alpine = preset.motif == WallpaperMotif.Alpine
    val colors = preset.colors(dark, black).map { Color(it) }
    val amount = intensity.coerceIn(0, ChatWallpaper.MAX_PATTERN_INTENSITY) /
        ChatWallpaper.MAX_PATTERN_INTENSITY.toFloat()
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val unit = size.minDimension
        val sky = Brush.verticalGradient(colors)
        val ink = Color(preset.patternInk(dark))
        val sun = Offset(.68f * w, .36f * h)
        val halo = Brush.radialGradient(
            listOf(Color(0xFFFFC989).copy(alpha = .8f * amount), Color.Transparent),
            center = sun, radius = (unit * .5f).coerceAtLeast(1f)
        )
        val layers = if (alpine) listOf(
            floatArrayOf(0f,.45f, .14f,.38f, .19f,.42f, .26f,.39f, .53f,.52f, .75f,.41f, .83f,.46f, 1f,.35f),
            floatArrayOf(0f,.54f, .13f,.46f, .21f,.49f, .39f,.35f, .54f,.46f, .58f,.45f, .73f,.56f, 1f,.49f),
            floatArrayOf(0f,.51f, .11f,.54f, .16f,.53f, .42f,.65f, .51f,.64f, .79f,.50f, .88f,.51f, 1f,.44f),
            floatArrayOf(0f,.56f, .19f,.60f, .29f,.65f, .51f,.69f, .67f,.75f, .90f,.64f, 1f,.63f)
        ).map { ridge ->
            Path().apply {
                // Close outside the viewport: the AMOLED outline must not frame the chat.
                val bleed = unit * .01f
                moveTo(-bleed, h + bleed)
                lineTo(-bleed, h * ridge[1])
                for (i in ridge.indices step 2) lineTo(w * ridge[i], h * ridge[i + 1])
                lineTo(w + bleed, h * ridge.last())
                lineTo(w + bleed, h + bleed)
                close()
            }
        } else emptyList()
        // Two asymmetric groups of fir trees frame the foreground, clear of the wordmark.
        // Build once per size; keep the AMOLED variant as linework over pure black.
        val pines = if (!alpine || black) null else Path().apply {
            moveTo(0f, .8f * h)
            lineTo(.44f * w, h)
            lineTo(0f, h)
            close()
            moveTo(w, .8f * h)
            lineTo(w, h)
            lineTo(.60f * w, h)
            close()
            for (i in 0..28) {
                val edge = (i % 15) / 15f
                val x = w * if (i < 15) .39f * edge else 1f - .35f * edge
                val ground = h * (.82f + .16f * edge)
                val height = (.06f + (i * 13 % 9) * .014f) * unit
                val top = ground - height
                moveTo(x, top)
                for (tier in 1..3) {
                    val y = top + height * (.15f + tier * .28f)
                    val half = height * (.06f + .045f * tier)
                    lineTo(x + half, y)
                    lineTo(x + half * .46f, y - .025f * height)
                }
                lineTo(x + .05f * height, h)
                lineTo(x - .05f * height, h)
                for (tier in 3 downTo 1) {
                    val y = top + height * (.15f + tier * .28f)
                    val half = height * (.06f + .045f * tier)
                    lineTo(x - half * .46f, y - .025f * height)
                    lineTo(x - half, y)
                }
                close()
            }
        }
        val ribbons = if (alpine) emptyList() else List(30) { i ->
            val t = i / 29f
            Path().apply {
                moveTo(-.1f * w, (.1f + .66f * t) * h)
                cubicTo(.32f * w, (.06f + .93f * t) * h,
                    .58f * w, (.95f - .84f * t) * h, 1.1f * w, (.77f - .55f * t) * h)
            }
        }
        val ribbon = Brush.linearGradient(listOf(ink, if (dark) Color(0xFF9B99FF) else Color(0xFF278D8E), ink))
        val stars = List(25) { i ->
            Offset(w * ((19 + i * 41) % 97) / 97f, h * ((12 + i * 23) % 31) / 100f)
        }
        val ridgeInk = if (dark && !black) Color(0xFF211F43) else ink
        onDrawBehind {
            drawRect(sky)
            if (amount > 0f && unit > 0f) {
                if (alpine) {
                    if (!black) drawRect(halo)
                    drawCircle(Color(0xFFFFF1CC), unit * .11f, sun, alpha = amount)
                    if (dark) stars.forEachIndexed { index, p ->
                        drawCircle(Color.White, unit * (if (index % 5 == 0) .0035f else .0017f), p, alpha = amount)
                    }
                    layers.forEachIndexed { index, path ->
                        // Occlude the sun and more distant ridges even on a black canvas.
                        if (black) drawPath(path, Color.Black)
                        else drawPath(path, ridgeInk, alpha = (.21f + .13f * index) * amount)
                        if (black || dark) drawPath(path, ink, alpha = amount * (if (black) .49f else .23f),
                            style = Stroke(unit * .002f))
                    }
                    if (pines != null) drawPath(pines, Color(0xFF060822), alpha = amount * (if (dark) .65f else .45f))
                } else {
                    ribbons.forEachIndexed { index, path ->
                        drawPath(path, ribbon, alpha = amount * (if (index % 5 == 0) .58f else .25f),
                            style = Stroke(unit * (.0013f + .0007f * (index % 5))))
                    }
                }
            }
        }
    })
}
