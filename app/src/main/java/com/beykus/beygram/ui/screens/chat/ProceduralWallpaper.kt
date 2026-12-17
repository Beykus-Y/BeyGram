package com.beykus.beygram.ui.screens.chat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.WallpaperMotif
import com.beykus.beygram.data.appearance.WallpaperPresetSpec
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionCategory
import com.beykus.beygram.ui.motion.rememberAutoplayEligible
import com.beykus.beygram.ui.theme.LocalBeyGramTokens
import kotlinx.coroutines.delay

/**
 * No texture, media player, offscreen surface or bitmap readback. Only this draw layer observes
 * time, never the chat composition or message list. Thumbnails deliberately have no animation job.
 */
@Composable
internal fun ProceduralWallpaper(
    preset: WallpaperPresetSpec,
    intensity: Int,
    animate: Boolean,
    modifier: Modifier
) {
    val bg = LocalBeyGramTokens.current.bg
    val oled = bg == Color.Black
    val dark = bg.luminance() < 0.25f
    val colors = remember(preset, dark, oled) { preset.colors(dark, oled) }
    val lagoon = preset.motif == WallpaperMotif.Lagoon
    val light = preset.patternInk(dark)
    val edge = when {
        lagoon -> if (dark) 0xFF0368B5 else 0xFF258FC5
        else -> if (dark) 0xFFC46CEF else 0xFFAF6DE2
    }.toInt()
    val slider = intensity.coerceIn(0, ChatWallpaper.MAX_PATTERN_INTENSITY) /
        ChatWallpaper.MAX_PATTERN_INTENSITY.toFloat()
    val amount = slider * (1.55f - .55f * slider)
    val hardware = LocalView.current.isHardwareAccelerated
    val renderer: WallpaperFrame? = remember(preset, dark, oled, hardware) {
        if (Build.VERSION.SDK_INT >= 33 && hardware) {
            // OEM compiler rejection must never block opening a conversation.
            runCatching { ShaderFrame(colors, light, edge, lagoon, oled) }.getOrNull()
        } else null
    }
    val clock = remember(preset) { mutableFloatStateOf(0f) }
    val motion = LocalMotionSettings.current
    val moving = animate && renderer != null && amount > 0f && motion.intensityPercent > 0 && !savingPower()
    val gate = if (moving) rememberAutoplayEligible(category = MotionCategory.Chats) else null
    if (gate?.eligible?.value == true && LocalWindowInfo.current.isWindowFocused) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, clock, motion.speed) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var last = withFrameNanos { it }
                while (true) {
                    // At most 24 updates/s. No catch-up motion after an interrupted frame or resume.
                    delay(42)
                    val now = withFrameNanos { it }
                    val seconds = ((now - last) / 1e9f).coerceIn(0f, .1f)
                    clock.floatValue += seconds * .24f / motion.speed.coerceIn(.5f, 2f)
                    last = now
                }
            }
        }
    }

    Spacer(modifier.then(gate?.modifier ?: Modifier).graphicsLayer().drawWithCache {
        // A deterministic still alternative, including API 29–32, screenshots on a software
        // canvas and devices that reject the shader. No emulation of a frame loop on CPU.
        val base = Brush.verticalGradient(colors.map { Color(it) })
        fun pool(tint: Int, x: Float, y: Float) = Brush.radialGradient(
            listOf(Color(tint), Color(tint).copy(alpha = 0f)),
            Offset(size.width * x, size.height * y), (size.minDimension * .72f).coerceAtLeast(1f)
        )
        val upper = pool(light, .14f, if (lagoon) .18f else .38f)
        val lower = pool(edge, .88f, if (lagoon) .76f else .63f)
        onDrawBehind {
            if (size.minDimension <= 0f) return@onDrawBehind
            val canvas = drawContext.canvas.nativeCanvas
            if (renderer != null && canvas.isHardwareAccelerated) {
                renderer.draw(canvas, size.width, size.height, clock.floatValue, amount)
            } else {
                drawRect(base)
                val opacity = amount * if (oled) .16f else .55f
                drawRect(upper, alpha = opacity)
                drawRect(lower, alpha = opacity)
            }
        }
    })
}

@Composable
private fun savingPower(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val saver = remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saver.value = power?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        saver.value = power?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saver.value
}

// Do not expose an API 33 class in the signatures resolved by old Android runtimes.
private interface WallpaperFrame {
    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, t: Float, amount: Float)
}

@RequiresApi(33)
private class ShaderFrame(
    colors: List<Int>, light: Int, edge: Int, lagoon: Boolean, oled: Boolean
) : WallpaperFrame {
    private val program = RuntimeShader(WALLPAPER_AGSL).apply {
        setColorUniform("topColor", colors[0])
        setColorUniform("midColor", colors[1])
        setColorUniform("lowColor", colors[2])
        setColorUniform("lightColor", light)
        setColorUniform("edgeColor", edge)
        setFloatUniform("ocean", if (lagoon) 1f else 0f)
        setFloatUniform("oled", if (oled) 1f else 0f)
    }
    private val paint = Paint().apply { shader = program }
    private var w = 0f
    private var h = 0f
    private var previousAmount = -1f

    override fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, t: Float, amount: Float) {
        if (w != width || h != height) {
            program.setFloatUniform("extent", width, height)
            w = width
            h = height
        }
        if (previousAmount != amount) {
            program.setFloatUniform("strength", amount)
            previousAmount = amount
        }
        program.setFloatUniform("time", t)
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

internal const val WALLPAPER_AGSL = """
uniform float2 extent;
uniform float time;
uniform float strength;
uniform float ocean;
uniform float oled;
layout(color) uniform half4 topColor;
layout(color) uniform half4 midColor;
layout(color) uniform half4 lowColor;
layout(color) uniform half4 lightColor;
layout(color) uniform half4 edgeColor;

// A scalloped lower edge blooms upwards in vertical fibres, like a curtain of aurora.
float curtain(float x, float y, float t) {
    float bend = 0.095 * sin(4.4*x + 1.7*t) + 0.030 * sin(10.0*x - 2.3*t);
    float d = y + bend + 0.018 * sin(17.0*x + 2.0*t);
    float ribs = 0.78 + 0.13*sin(45.0*x + 8.0*bend + t) + 0.09*sin(78.0*x - 3.0*t);
    float veil = smoothstep(-0.31, -0.02, d) * (1.0 - smoothstep(-0.02, 0.018, d));
    float lip = 1.0 - smoothstep(0.0, 0.032, abs(d));
    return veil * ribs * 0.69 + lip * 0.31;
}

half4 main(float2 pixel) {
    float2 uv = pixel / extent;
    float2 p = (pixel - extent * 0.5) / min(extent.x, extent.y);
    float t = time;
    half3 base = mix(topColor.rgb, midColor.rgb, smoothstep(0.0, 0.58, uv.y));
    base = mix(base, lowColor.rgb, smoothstep(0.53, 1.0, uv.y));
    float a = 0.0;
    float b = 0.0;
    if (ocean < 0.5) {
        float x = p.x + 0.08*sin(t + p.y);
        a = curtain(x, uv.y - 0.34 + 0.18*p.x, t);
        b = curtain(-x*0.83 + 0.4, uv.y - 0.74 - 0.24*p.x, -0.74*t + 1.0);
        // Fixed star positions; the clock changes their light, never their coordinates.
        float2 grid = p * 13.0;
        float2 cell = floor(grid);
        float2 jitter = fract(sin(float2(dot(cell,float2(8.7,17.1)),dot(cell,float2(41.8,12.2)))) * 217.1);
        float2 offset = fract(grid) - 0.15 - jitter*0.7;
        float d2 = dot(offset,offset);
        float star = step(0.64,jitter.x) * (1.0 - smoothstep(0.0,0.004,d2));
        float shimmer = 0.5 + 0.26*sin(2.2*t + 16.0*jitter.y);
        base = mix(base, half3(1.0), half(strength * star * shimmer));
    } else {
        // Cross two refracted wave families. The thin caustics drift independently of their pools.
        float2 q = p * 5.4;
        q += 0.60*sin(q.yx * 1.3 + float2(t,-t)) + 0.36*cos(q + float2(-1.6*t, 1.2*t));
        float r = sin(q.x + q.y*0.74 + t) + 0.64*cos(q.y*1.7 - 1.4*t);
        float s = cos(q.x*1.4 - q.y - 1.1*t) + 0.68*sin(q.x + 1.6*t);
        float c = min(abs(r), abs(s));
        a = 0.46*(1.0 - smoothstep(0.0,0.43,c)) + 0.36*(1.0 - smoothstep(0.0,0.09,c));
        b = smoothstep(0.2,1.7,r*s) * 0.78;
    }
    float power = strength * (1.0-0.60*oled);
    half3 rgb = mix(base, lightColor.rgb, half(power * a));
    rgb = mix(rgb, edgeColor.rgb, half(power * b));
    return half4(rgb, 1.0);
}
"""
