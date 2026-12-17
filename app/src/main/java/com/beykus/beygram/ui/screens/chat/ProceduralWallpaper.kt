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
    val motif = preset.motif
    val lagoon = motif == WallpaperMotif.Lagoon
    val light = preset.patternInk(dark)
    val edge = when (motif) {
        WallpaperMotif.Lagoon -> if (dark) 0xFF0368B5 else 0xFF258FC5
        WallpaperMotif.Prism -> if (dark) 0xFF647CF5 else 0xFF87A4E8
        WallpaperMotif.DeepField -> if (dark) 0xFF5B41C3 else 0xFF9C7BD8
        else -> if (dark) 0xFFC46CEF else 0xFFAF6DE2
    }.toInt()
    val slider = intensity.coerceIn(0, ChatWallpaper.MAX_PATTERN_INTENSITY) /
        ChatWallpaper.MAX_PATTERN_INTENSITY.toFloat()
    val amount = slider * (1.55f - .55f * slider)
    val hardware = LocalView.current.isHardwareAccelerated
    val renderer: WallpaperFrame? = remember(preset, dark, oled, hardware) {
        if (Build.VERSION.SDK_INT >= 33 && hardware) {
            // OEM compiler rejection must never block opening a conversation.
            runCatching { ShaderFrame(colors, light, edge, motif, oled) }.getOrNull()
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
        val upper = when (motif) {
            WallpaperMotif.Prism -> pool(light, .88f, .32f)
            WallpaperMotif.DeepField -> pool(light, .34f, .69f)
            else -> pool(light, .14f, if (lagoon) .18f else .38f)
        }
        val lower = when (motif) {
            WallpaperMotif.Prism -> pool(edge, .12f, .68f)
            WallpaperMotif.DeepField -> pool(edge, .66f, .32f)
            else -> pool(edge, .88f, if (lagoon) .76f else .63f)
        }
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
    colors: List<Int>, light: Int, edge: Int, motif: WallpaperMotif, oled: Boolean
) : WallpaperFrame {
    private val source = when (motif) {
        WallpaperMotif.Prism -> PRISM_AGSL
        WallpaperMotif.DeepField -> DEEP_FIELD_AGSL
        else -> WALLPAPER_AGSL
    }
    private val program = RuntimeShader(source).apply {
        setColorUniform("topColor", colors[0])
        setColorUniform("midColor", colors[1])
        setColorUniform("lowColor", colors[2])
        setColorUniform("lightColor", light)
        setColorUniform("edgeColor", edge)
        if (source == WALLPAPER_AGSL) setFloatUniform("ocean", if (motif == WallpaperMotif.Lagoon) 1f else 0f)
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
    float f = sin(27.0*x + 10.0*bend + t);
    float ribEnvelope = 0.14 + 0.10*sin(7.5*x - 1.1*t);
    float ribs = 0.86 + ribEnvelope*f * (0.50 + 0.50*sin(9.0*x + 1.2*t));
    float veil = smoothstep(-0.39, -0.04, d) * (1.0 - smoothstep(-0.04, 0.028, d));
    float lip = 1.0 - smoothstep(0.0, 0.037, abs(d));
    return veil * ribs * 0.78 + lip * 0.22;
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
        float x = p.x + 0.095*sin(1.1*t + p.y*1.6);
        float arc = x + 0.29*p.y;
        float reach = smoothstep(-0.65,-0.16,arc) * (1.0-0.26*smoothstep(0.20,0.61,arc));
        float sail = uv.y - 0.47 + 0.26*p.x - 0.085*sin(4.5*x + 1.2*t);
        a = curtain(arc,sail,t) * (0.20+0.80*reach);
        float echo = curtain(-x*0.77 + 0.31,uv.y - 0.74 - 0.17*p.x,-0.67*t+1.6);
        b = echo * (0.15+0.25*smoothstep(0.11,0.47,-p.x));
        b += 0.19*a*(0.5+0.5*sin(6.7*arc-t));
        // Fixed star positions; gently modulate only the sparse points around the dominant veil.
        float2 grid = p * 13.0;
        float2 cell = floor(grid);
        float2 jitter = fract(sin(float2(dot(cell,float2(8.7,17.1)),dot(cell,float2(41.8,12.2)))) * 217.1);
        float2 offset = fract(grid) - 0.15 - jitter*0.7;
        float d2 = dot(offset,offset);
        float star = step(0.64,jitter.x) * (1.0 - smoothstep(0.0,0.004,d2));
        float shimmer = 0.33 + 0.13*sin(1.8*t + 16.0*jitter.y);
        base = mix(base, half3(1.0), half(strength * (1.0-0.60*oled) * star * shimmer));
    } else {
        // Broad rolling crests compress towards the distant edge; sharp caustics are localized
        // inside one asymmetrical pool, not repeated at equal strength across the viewport.
        float depth = 1.0 / (0.70 + 0.69*uv.y);
        float2 q = p * float2(3.2,4.4) * depth;
        float roll = sin(q.y + 0.55*sin(q.x + 0.62*t) + 0.70*t);
        float cross = cos(1.59*q.x + 0.64*q.y - 0.87*t);
        float crest = abs(roll + 0.23*cross);
        float2 offset = float2((p.x + 0.34 - 0.08*sin(t))*1.89, (uv.y-0.34+0.05*cos(t))*2.35);
        float pool = 1.0 - smoothstep(0.05,1.08,dot(offset,offset));
        float diffuse = 1.0-smoothstep(0.05,0.66,crest);
        float glint = (1.0-smoothstep(0.012,0.16,crest)) * smoothstep(-0.13,0.67,cross);
        float curled = abs(roll + 0.58*cos(2.2*q.x - 0.44*q.y + 0.77*t));
        float lace = (1.0-smoothstep(0.011,0.17,curled)) * smoothstep(0.13,0.74,pool);
        float2 rimPool = float2((p.x-0.40)*2.8,(uv.y-0.78)*3.1);
        float edgeLight = (1.0-smoothstep(0.0,0.78,dot(rimPool,rimPool))) * smoothstep(0.10,0.42,p.x);
        float rimWave = 1.0 - smoothstep(0.022,0.14,abs(roll-0.24));
        a = diffuse*(0.12+0.36*pool) + glint*pool*0.39 + 0.31*lace + 0.18*edgeLight*rimWave;
        b = smoothstep(-0.25,0.88,roll)*(0.28+0.16*cross) + 0.13*(1.0-pool);
    }
    float power = strength * (1.0-0.60*oled);
    half3 rgb = mix(base, lightColor.rgb, half(power * a));
    rgb = mix(rgb, edgeColor.rgb, half(power * b));
    return half4(rgb, 1.0);
}
"""
