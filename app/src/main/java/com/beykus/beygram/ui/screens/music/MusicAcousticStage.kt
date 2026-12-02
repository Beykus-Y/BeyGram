package com.beykus.beygram.ui.screens.music

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.playback.BgRhythmSignal
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val TAU_F: Float = (2.0 * PI).toFloat()
private const val TAG = "MusicAcousticStage"

internal enum class MusicAcousticRendererKind {
    AgslRuntimeShader,
    ProceduralCanvasFallback,
}

/**
 * AGSL shader for the Music 2.0 Acoustic Stage ("Моя волна" & atmospheric hero):
 * Renders an off-center luminous acoustic core with domain-warped harmonic interference rings,
 * iridescent caustic ribbons, micro-dither film grain, and a seamless vertical fade into [uCanvasColor].
 */
private val AcousticWaveAgslSource = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float uEnergy;
    uniform float uActive;
    uniform float uDark;
    uniform float4 uColorA;
    uniform float4 uColorB;
    uniform float4 uColorC;
    uniform float4 uCanvasColor;

    float hash21(float2 p) {
        p = fract(p * float2(123.34, 456.21));
        p += dot(p, p + 45.32);
        return fract(p.x * p.y);
    }

    half4 main(float2 fragCoord) {
        float2 res = max(uResolution, float2(1.0, 1.0));
        float2 uv = fragCoord / res;
        float aspect = res.x / res.y;

        // Off-center acoustic focal core on the upper-right so left/bottom typography stays high-contrast.
        float2 center = float2(0.76, 0.36);
        float2 delta = (uv - center) * float2(aspect, 1.0);
        float dist = length(delta);
        float angle = atan(delta.y, delta.x);

        float t = uTime * mix(0.45, 0.95, uActive);
        float energy = clamp(uEnergy, 0.0, 1.35);

        // Domain-warped organic polar distortion driven by time and BG Rhythm energy.
        float warp =
            sin(angle * 3.0 + t * 0.85 + dist * 4.2) * (0.042 + 0.022 * energy) +
            cos(angle * 5.0 - t * 1.15 - dist * 3.1) * (0.024 + 0.015 * energy) +
            sin(uv.x * 4.5 + uv.y * 3.2 - t * 0.6) * 0.028;

        float r = dist + warp;

        // Concentric harmonic acoustic rings with safe squared Gaussian falloff (never pow(neg, 2.0) -> NaN).
        float d1 = (r - 0.19) * 14.0;
        float d2 = (r - 0.34 - 0.02 * sin(t)) * 11.0;
        float d3 = (r - 0.51 + 0.02 * cos(t * 0.7)) * 8.5;
        float ring1 = exp(-d1 * d1);
        float ring2 = exp(-d2 * d2);
        float ring3 = exp(-d3 * d3);
        float rings = (ring1 * 0.90 + ring2 * 0.60 + ring3 * 0.38) * mix(0.38, 1.0, uActive);

        // Core volumetric aura + secondary drifting caustic lobe.
        float coreGlow = exp(-dist * dist * (4.6 - 1.0 * energy));
        float2 lobeCenter = float2(0.28 + 0.08 * sin(t * 0.45), 0.24 + 0.06 * cos(t * 0.35));
        float lobeDist = length((uv - lobeCenter) * float2(aspect, 1.0));
        float lobeGlow = exp(-lobeDist * lobeDist * 3.4) * 0.58;

        // Flowing caustic ribbon across the upper stage.
        float ribbonCoord = uv.y - 0.34 - 0.09 * sin(uv.x * 3.8 + t * 0.7) - 0.04 * cos(uv.x * 7.2 - t * 1.1);
        float ribbon = exp(-ribbonCoord * ribbonCoord * 36.0) * (0.40 + 0.45 * uActive);

        // Blend palette colors smoothly into an iridescent acoustic field (dark & light theme safe).
        float3 colA = uColorA.rgb;
        float3 colB = uColorB.rgb;
        float3 colC = uColorC.rgb;
        float3 baseBg = uCanvasColor.rgb;

        float strength = mix(0.46, 0.92, uActive) + energy * 0.22;
        float themeScale = mix(0.26, 0.78, uDark);

        float3 field = baseBg;
        field = mix(field, colB, clamp(lobeGlow * 0.48 * themeScale, 0.0, 0.55));
        field = mix(field, colA, clamp(coreGlow * 0.68 * strength * themeScale, 0.0, 0.78));
        field = mix(field, colC, clamp(ribbon * 0.38 * strength * themeScale, 0.0, 0.45));

        float3 ringTint = mix(colA, colC, 0.5 + 0.5 * sin(angle * 2.0 + t));
        float3 ringHighlight = mix(ringTint, float3(1.0), mix(0.0, 0.25, uDark));
        field = mix(field, ringHighlight, clamp(rings * 0.42 * themeScale, 0.0, 0.62));

        // Soft specular core bloom when active.
        float pin = exp(-dist * dist * 22.0) * (0.14 + 0.24 * uActive + 0.14 * energy);
        float3 pinColor = mix(colC, float3(1.0), 0.35);
        field = mix(field, pinColor, clamp(pin * themeScale, 0.0, 0.55));

        // Seamless vertical melt into palette.screen at the bottom edge.
        float bottomFade = smoothstep(0.54, 0.98, uv.y);
        field = mix(field, baseBg, bottomFade);

        // Micro-dither to prevent 8-bit gradient banding.
        float dither = (hash21(fragCoord) - 0.5) * (1.5 / 255.0);
        field = clamp(field + dither, 0.0, 1.0);

        return half4(half3(field), 1.0);
    }
""".trimIndent()

private val isRobolectricRuntime: Boolean by lazy {
    Build.FINGERPRINT.equals("robolectric", ignoreCase = true) ||
        Build.HARDWARE.equals("robolectric", ignoreCase = true)
}

private val acousticShaderCompiles: Boolean by lazy {
    if (isRobolectricRuntime || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@lazy false
    try {
        RuntimeShader(AcousticWaveAgslSource)
        true
    } catch (error: Throwable) {
        Log.w(TAG, "Acoustic AGSL shader failed to compile; using Canvas fallback", error)
        false
    }
}

internal fun currentAcousticRendererKind(): MusicAcousticRendererKind =
    if (acousticShaderCompiles) MusicAcousticRendererKind.AgslRuntimeShader
    else MusicAcousticRendererKind.ProceduralCanvasFallback

/**
 * Full-bleed atmospheric acoustic stage for "Моя волна" and Music 2.0 hero headers.
 * Uses a real AGSL [RuntimeShader] on API 33+ and a layered procedural Canvas fallback on older Android versions,
 * driven strictly in draw-phase with zero per-frame Compose recompositions.
 */
@Composable
internal fun MusicAcousticStage(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    canvasColor: Color,
    darkTheme: Boolean,
    active: Boolean,
    animate: Boolean,
    rhythmSignalProvider: () -> BgRhythmSignal = { IdleSignal },
    modifier: Modifier = Modifier,
    deterministicTimeSec: Float? = null,
    onRendererResolved: ((MusicAcousticRendererKind) -> Unit)? = null,
) {
    val mediaMotion = rememberMotionSpec(MotionToken.MediaExpand)
    val motionSpeed = LocalMotionSettings.current.speed
    val timeState = remember { mutableFloatStateOf(deterministicTimeSec ?: 0.8f) }
    val energyState = remember { mutableFloatStateOf(if (active) 0.25f else 0f) }

    LaunchedEffect(animate, active, mediaMotion.isInstant, deterministicTimeSec) {
        if (deterministicTimeSec != null) {
            timeState.floatValue = deterministicTimeSec
            val sig = rhythmSignalProvider()
            energyState.floatValue = if (sig.isActive) {
                (sig.phraseEnergy * 0.6f + sig.beatPulse * 0.4f + sig.downbeatPulse * 0.3f).coerceIn(0f, 1.3f)
            } else if (active) {
                0.28f
            } else {
                0f
            }
            return@LaunchedEffect
        }
        if (!animate || mediaMotion.isInstant) return@LaunchedEffect

        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    timeState.floatValue += dt * motionSpeed * (if (active) 1.0f else 0.42f)
                    val sig = rhythmSignalProvider()
                    val targetEnergy = when {
                        sig.isActive -> (sig.phraseEnergy * 0.6f + sig.beatPulse * 0.4f + sig.downbeatPulse * 0.3f)
                            .coerceIn(0f, 1.3f)
                        active -> 0.22f
                        else -> 0f
                    }
                    val lerpRate = (dt * 6.0f).coerceIn(0f, 1f)
                    energyState.floatValue += (targetEnergy - energyState.floatValue) * lerpRate
                }
                lastNanos = frameNanos
            }
        }
    }

    val useAgsl = remember { acousticShaderCompiles }
    val shader = remember(useAgsl) {
        if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                RuntimeShader(AcousticWaveAgslSource)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }
    onRendererResolved?.invoke(
        if (shader != null) MusicAcousticRendererKind.AgslRuntimeShader
        else MusicAcousticRendererKind.ProceduralCanvasFallback
    )

    val ribbonPath = remember { Path() }

    Box(
        modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val shaderBrush = if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ShaderBrush(shader)
            } else {
                null
            }

            val fallbackFade = Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.55f to Color.Transparent,
                0.98f to canvasColor,
                startY = 0f,
                endY = h,
            )

            onDrawBehind {
                val t = timeState.floatValue
                val energy = energyState.floatValue
                val activeMix = if (active) 1f else 0f

                if (shader != null && shaderBrush != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    shader.setFloatUniform("uResolution", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uEnergy", energy)
                    shader.setFloatUniform("uActive", activeMix)
                    shader.setFloatUniform("uDark", if (darkTheme) 1f else 0f)
                    shader.setFloatUniform("uColorA", primary.red, primary.green, primary.blue, primary.alpha)
                    shader.setFloatUniform("uColorB", secondary.red, secondary.green, secondary.blue, secondary.alpha)
                    shader.setFloatUniform("uColorC", tertiary.red, tertiary.green, tertiary.blue, tertiary.alpha)
                    shader.setFloatUniform("uCanvasColor", canvasColor.red, canvasColor.green, canvasColor.blue, 1f)
                    drawRect(brush = shaderBrush)
                } else {
                    drawProceduralAcousticFallback(
                        w = w,
                        h = h,
                        t = t,
                        energy = energy,
                        active = active,
                        darkTheme = darkTheme,
                        primary = primary,
                        secondary = secondary,
                        tertiary = tertiary,
                        canvasColor = canvasColor,
                        fadeBrush = fallbackFade,
                        ribbonPath = ribbonPath,
                    )
                }
            }
        }
    )
}

private fun DrawScope.drawProceduralAcousticFallback(
    w: Float,
    h: Float,
    t: Float,
    energy: Float,
    active: Boolean,
    darkTheme: Boolean,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    canvasColor: Color,
    fadeBrush: Brush,
    ribbonPath: Path,
) {
    drawRect(canvasColor)
    val themeGain = if (darkTheme) 1.0f else 0.72f
    val activeGain = if (active) 1.0f else 0.55f
    val focal = Offset(w * 0.76f, h * 0.36f)
    val lobe = Offset(
        w * (0.28f + 0.06f * sin(t * 0.45f)),
        h * (0.24f + 0.05f * cos(t * 0.35f))
    )
    val maxDim = max(w, h)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                secondary.copy(alpha = 0.42f * themeGain * activeGain),
                Color.Transparent,
            ),
            center = lobe,
            radius = maxDim * 0.58f,
        ),
        center = lobe,
        radius = maxDim * 0.58f,
    )

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                primary.copy(alpha = (0.58f + energy * 0.18f).coerceAtMost(0.85f) * themeGain * activeGain),
                tertiary.copy(alpha = 0.24f * themeGain * activeGain),
                Color.Transparent,
            ),
            center = focal,
            radius = maxDim * (0.54f + energy * 0.08f),
        ),
        center = focal,
        radius = maxDim * (0.54f + energy * 0.08f),
    )

    // Harmonic concentric acoustic rings around focal core.
    val minDim = min(w, h)
    val ringRadii = floatArrayOf(0.18f, 0.32f, 0.48f)
    for (i in ringRadii.indices) {
        val pulse = 1f + 0.04f * sin(t * (0.9f + 0.3f * i) + i * 1.4f) + energy * 0.05f
        val r = minDim * ringRadii[i] * pulse
        val ringAlpha = ((0.38f - i * 0.09f) * themeGain * activeGain).coerceIn(0f, 0.6f)
        drawCircle(
            color = (if (i % 2 == 0) tertiary else primary).copy(alpha = ringAlpha),
            radius = r,
            center = focal,
            style = Stroke(width = (1.6f - i * 0.25f).dp.toPx()),
        )
    }

    // Flowing caustic ribbon across the upper stage.
    ribbonPath.reset()
    val steps = 32
    for (s in 0..steps) {
        val frac = s / steps.toFloat()
        val x = w * frac
        val y = h * (0.34f + 0.08f * sin(frac * TAU_F * 0.9f + t * 0.7f) + 0.03f * cos(frac * TAU_F * 1.7f - t))
        if (s == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
    }
    drawPath(
        path = ribbonPath,
        color = tertiary.copy(alpha = (0.28f + energy * 0.16f).coerceAtMost(0.55f) * themeGain * activeGain),
        style = Stroke(width = 2.dp.toPx()),
    )

    drawRect(brush = fadeBrush)
}

private val IdleSignal = BgRhythmSignal()
