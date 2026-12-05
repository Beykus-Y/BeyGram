package com.beykus.beygram.ui.screens.chat

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.components.BeyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "DictationGlassContour"

private val DictationContourShaderSource = """
    uniform float2 uResolution;
    uniform float uRadius;
    uniform float uEnergy;
    uniform float4 uAccent;
    uniform float4 uHighlight;

    half4 main(float2 p) {
        float2 halfSize = uResolution * 0.5;
        float2 q = abs(p - halfSize) - (halfSize - float2(uRadius));
        float distance = length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - uRadius;
        float rim = exp(-abs(distance) / 1.35);

        // One small specular arc slides around the edge only as the real PCM level changes.
        float angle = atan(p.y - halfSize.y, p.x - halfSize.x) * 0.15915494 + 0.5;
        float glintDistance = abs(fract(angle - uEnergy * 0.22) - 0.5);
        float glint = exp(-glintDistance * glintDistance * 920.0);
        float energy = clamp(uEnergy, 0.0, 1.0);
        float alpha = rim * (0.10 + energy * 0.28 + glint * energy * 0.34);
        half3 rgb = mix(half3(uAccent.rgb), half3(uHighlight.rgb), half(glint * energy));
        return half4(rgb * half(alpha), half(alpha));
    }
""".trimIndent()

/**
 * Adds a one-pixel sound-reactive rim without changing measurement or pointer/semantics behavior. This modifier is
 * requested only by the Liquid Glass dictation surface; it has no clock or frame loop and redraws with PCM state.
 */
@Composable
internal fun rememberDictationGlassContour(
    phase: DictationPhase,
    level: Float,
    palette: BeyGramPalette,
    corner: Dp,
): Modifier {
    val design = LocalDesignSystem.current
    if (design.style != DesignStyle.LiquidGlass) return Modifier

    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    val motionOff = motion.isInstant || !LocalMotionSettings.current.enabled || LocalSystemReducedMotion.current
    val signalTarget = dictationContourSignalTarget(phase, level, motionOff)
    val easedSignal = if (motionOff) {
        0f
    } else {
        val animated by animateFloatAsState(
            targetValue = signalTarget,
            animationSpec = motion.animationSpec(),
            label = "dictation_glass_pcm_glow",
        )
        animated
    }
    var shader by remember { mutableStateOf<RuntimeShader?>(null) }
    var shaderCreationAttempted by remember { mutableStateOf(false) }
    if (!shaderCreationAttempted && dictationContourShouldCreateShader(Build.VERSION.SDK_INT, motionOff)) {
        // Compile once after composition, and do not even create an AGSL object while motion is disabled.
        SideEffect {
            shader = createDictationContourShader()
            shaderCreationAttempted = true
        }
    }
    val shaderBrush = remember(shader) { shader?.let(::ShaderBrush) }
    val shaderGate = remember {
        DictationContourShaderGate { error ->
            Log.w(TAG, "Dictation rim shader failed during draw; using static Canvas rim", error)
        }
    }
    val baseColor = palette.accent
    val highlightColor = androidx.compose.ui.graphics.lerp(baseColor, Color.White, 0.62f)
    val energy = dictationContourEnergy(easedSignal, motionOff)

    return remember(shader, shaderBrush, shaderGate, baseColor, highlightColor, energy, motionOff, corner) {
        Modifier.drawWithCache {
            val inset = 1.dp.toPx()
            val strokeWidth = 1.4.dp.toPx()
            val drawSize = Size((size.width - inset * 2).coerceAtLeast(1f), (size.height - inset * 2).coerceAtLeast(1f))
            val drawCorner = (corner.toPx() - inset).coerceAtLeast(0f)
            val fallback = Brush.sweepGradient(
                listOf(baseColor.copy(alpha = 0.50f), highlightColor.copy(alpha = 0.92f), baseColor.copy(alpha = 0.42f)),
                center = Offset(size.width / 2f, size.height / 2f),
            )
            onDrawWithContent {
                drawContent()
                val position = Offset(inset, inset)
                val radius = CornerRadius(drawCorner, drawCorner)
                val activeShader = shader
                val activeBrush = shaderBrush
                // Always paint the static Canvas rim first. It remains available after shader construction or draw failure.
                drawDictationContourFrame(
                    gate = shaderGate,
                    drawCanvasRim = {
                        drawRoundRect(
                            brush = fallback,
                            topLeft = position,
                            size = drawSize,
                            cornerRadius = radius,
                            alpha = (0.30f + energy * 0.42f).coerceIn(0.30f, 0.72f),
                            style = Stroke(strokeWidth),
                        )
                    },
                    drawShader = if (!motionOff && activeShader != null && activeBrush != null) {
                        {
                            activeShader.setFloatUniform("uResolution", drawSize.width, drawSize.height)
                            activeShader.setFloatUniform("uRadius", drawCorner)
                            activeShader.setFloatUniform("uEnergy", energy)
                            activeShader.setFloatUniform("uAccent", baseColor.red, baseColor.green, baseColor.blue, baseColor.alpha)
                            activeShader.setFloatUniform(
                                "uHighlight", highlightColor.red, highlightColor.green, highlightColor.blue, highlightColor.alpha,
                            )
                            drawRoundRect(
                                brush = activeBrush,
                                topLeft = position,
                                size = drawSize,
                                cornerRadius = radius,
                            )
                        }
                    } else null,
                )
            }
        }
    }
}

/** Remembers a draw-time shader failure for this composable lifetime and reports it only once. */
internal class DictationContourShaderGate(
    private val onFailure: (RuntimeException) -> Unit,
) {
    private val failed = AtomicBoolean(false)

    val isEnabled: Boolean get() = !failed.get()

    fun draw(block: () -> Unit) {
        if (!isEnabled) return
        try {
            block()
        } catch (error: RuntimeException) {
            if (failed.compareAndSet(false, true)) onFailure(error)
        }
    }
}

/** Canvas is intentionally drawn first on every frame, even after a shader has been quarantined. */
internal fun drawDictationContourFrame(
    gate: DictationContourShaderGate,
    drawCanvasRim: () -> Unit,
    drawShader: (() -> Unit)?,
) {
    drawCanvasRim()
    drawShader?.let(gate::draw)
}

internal fun dictationContourSignalTarget(phase: DictationPhase, level: Float, motionOff: Boolean): Float =
    if (motionOff || phase != DictationPhase.Listening) 0f else level.coerceIn(0f, 1f)

internal fun dictationContourEnergy(level: Float, motionOff: Boolean): Float =
    if (motionOff) 0f else level.coerceIn(0f, 1f)

internal fun dictationContourShouldCreateShader(apiLevel: Int, motionOff: Boolean): Boolean =
    dictationContourSupportsRuntimeShader(apiLevel) && !motionOff

internal fun createDictationContourShader(): RuntimeShader? {
    if (!dictationContourSupportsRuntimeShader(Build.VERSION.SDK_INT)) return null
    return try {
        RuntimeShader(DictationContourShaderSource)
    } catch (error: RuntimeException) {
        Log.w(TAG, "Dictation rim AGSL unavailable; using static Canvas rim", error)
        null
    }
}

internal fun dictationContourSupportsRuntimeShader(apiLevel: Int): Boolean = apiLevel >= Build.VERSION_CODES.TIRAMISU
