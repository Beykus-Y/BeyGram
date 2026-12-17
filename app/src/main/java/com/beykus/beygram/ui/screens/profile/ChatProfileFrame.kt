package com.beykus.beygram.ui.screens.profile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RuntimeShader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.components.LocalBeyGramModalHost
import com.beykus.beygram.ui.components.LocalSameWindowPopoverHost
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.motion.AutoplayVisibility
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionCategory
import com.beykus.beygram.ui.motion.MotionSettings
import com.beykus.beygram.ui.motion.rememberAutoplayEligible
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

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

/** Keep cutouts and the navigation bar. The toolbar itself owns/consumes the top system inset. */
@Composable
internal fun chatProfilePaneInsets(horizon: Boolean): WindowInsets =
    if (horizon) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    else WindowInsets.safeDrawing

internal fun chatProfileHeroTone(screen: Color, accent: Color): Color = lerp(screen, accent, 0.13f)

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
    // The host knows its in-window overlays and flights. Missing proof means a static cover.
    coverMotionPermitted: (() -> Boolean)? = null,
    profileAudioPlayback: Flow<Boolean>? = null,
) {
    val palette = beyGramPalette()
    val fontScale = LocalDensity.current.fontScale
    val matte = palette.screen
    val top = chatProfileHeroTone(matte, palette.accent)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val geometry = chatProfileHorizonGeometry(maxWidth, fontScale, viewportHeight)
        val short = compactChatProfileAttachments(viewportHeight)
        Column(
            Modifier.fillMaxWidth().padding(bottom = if (short) 6.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.fillMaxWidth().onSizeChanged { onIdentityHeightPx(it.height) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(geometry.artworkHeight + geometry.avatar / 2),
                    contentAlignment = Alignment.BottomCenter) {
                    ChatProfileHorizonCover(
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(geometry.artworkHeight).clipToBounds(),
                        matte = matte, top = top, accent = palette.accent, coverMotionPermitted = coverMotionPermitted,
                        profileAudioPlayback = profileAudioPlayback,
                    )
                    avatar(geometry.avatar)
                }
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier.widthIn(max = 468.dp).fillMaxWidth().padding(horizontal = geometry.sideInset),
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
                Spacer(Modifier.height(10.dp))
                Box(Modifier.widthIn(max = 468.dp).fillMaxWidth().padding(horizontal = geometry.sideInset)) {
                    primaryAction()
                }
            }
        }
    }
}

@Composable
private fun ChatProfileHorizonCover(
    modifier: Modifier,
    matte: Color,
    top: Color,
    accent: Color,
    coverMotionPermitted: (() -> Boolean)?,
    profileAudioPlayback: Flow<Boolean>?,
) {
    val permit = rememberUpdatedState(coverMotionPermitted)
    val modal = LocalBeyGramModalHost.current
    val popover = LocalSameWindowPopoverHost.current
    // Coverings inside this activity window do not change Android focus. Reuse the app's two
    // existing overlay owners as well as the profile's own scroll/flight/overlay guard.
    val hostPermitted by remember(modal, popover) {
        derivedStateOf { permit.value?.invoke() == true && modal?.isOpen != true && popover?.active == null }
    }
    val motion = LocalMotionSettings.current
    val reducedMotion = LocalSystemReducedMotion.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val view = LocalView.current
    val sdk = Build.VERSION.SDK_INT
    val hardware = view.isHardwareAccelerated
    val platformSupported = sdk >= 33 && hardware
    val saver = if (platformSupported && hostPermitted && profileAudioPlayback != null) profileHorizonPowerSaver() else true
    val watchPermitted = profileAudioPlayback != null &&
        profileCoverMotionAllowed(sdk, hardware, hostPermitted, focused, saver, reducedMotion, motion, profileAudioPlaying = true)
    val autoplay = if (watchPermitted) rememberAutoplayEligible(category = MotionCategory.Chats) else null
    val visible = autoplay?.eligible?.value == true
    val attempt = remember(platformSupported, accent) { mutableStateOf(false) }
    val rendererState = remember(platformSupported, accent) { mutableStateOf<ProfileCoverGlow?>(null) }
    val drawFailed = remember(platformSupported, accent) { mutableStateOf(false) }
    val profileAudioPlaying = if (watchPermitted && visible && !drawFailed.value &&
        (!attempt.value || rendererState.value != null) && profileAudioPlayback != null
    ) {
        profileCoverPlayingWhileResumed(profileAudioPlayback)
    } else false
    val potentiallyActive = profileAudioPlaying && watchPermitted && visible && !drawFailed.value
    if (potentiallyActive && !attempt.value) {
        LaunchedEffect(platformSupported, accent) {
            attempt.value = true
            rendererState.value = runCatching { Api33ProfileCoverGlow(accent.toArgb()) }.getOrNull()
        }
    }
    val renderer = rendererState.value
    val phase = remember { mutableFloatStateOf(0f) }
    if (potentiallyActive && visible && renderer != null && !drawFailed.value) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, renderer, motion.speed) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    var previous = withFrameNanos { it }
                    while (true) {
                        delay(PROFILE_COVER_FRAME_DELAY_MILLIS)
                        val now = withFrameNanos { it }
                        phase.floatValue = advanceProfileCoverPhase(phase.floatValue, now - previous, motion.speed)
                        previous = now
                    }
                } finally {
                    phase.floatValue = 0f
                }
            }
        }
    }

    val animatedRenderer = if (potentiallyActive && visible && !drawFailed.value) renderer else null
    val glowStrength = 0.18f * (motion.intensityPercent / 100f).coerceIn(0f, 1f)
    // The entirely static art does not allocate the optional animated draw layer.
    val glowLayer = if (animatedRenderer != null) Modifier.graphicsLayer() else Modifier
    Box(modifier.then(autoplay?.modifier ?: Modifier).then(glowLayer).drawWithCache {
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
        val wash = Brush.verticalGradient(0f to top, 0.68f to lerp(matte, accent, 0.22f), 1f to matte)
        // Stretch horizontally only: the transparent ellipse dies strictly before both vertical seams.
        val atmosphereCenter = Offset(0.23f * w, 0.53f * h)
        val atmosphereRadius = maxOf(1f, 0.43f * h)
        val atmosphere = Brush.radialGradient(
            0f to accent.copy(alpha = 0.27f), 0.46f to accent.copy(alpha = 0.09f), 1f to Color.Transparent,
            center = atmosphereCenter, radius = atmosphereRadius,
        )
        val ribbon = Brush.horizontalGradient(0f to Color.Transparent, 0.23f to accent.copy(alpha = 0.26f),
            0.60f to accent.copy(alpha = 0.10f), 1f to Color.Transparent)
        val edge = Brush.horizontalGradient(0f to Color.Transparent, 0.72f to Color.Transparent,
            1f to accent.copy(alpha = 0.37f))
        val band = Stroke(width = 13.dp.toPx(), cap = StrokeCap.Round)
        val line = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round)
        // Android paths are the very same painted arcs as the static fallback, not another layout.
        val upperStroke = if (animatedRenderer != null) upper.asAndroidPath() else null
        val lowerStroke = if (animatedRenderer != null) lower.asAndroidPath() else null
        var drawFailedThisCache = false
        onDrawBehind {
            drawRect(wash)
            if (h > 3f) scale(
                scaleX = maxOf(1f, (0.57f * w) / atmosphereRadius), scaleY = 1f, pivot = atmosphereCenter,
            ) {
                drawCircle(atmosphere, radius = atmosphereRadius, center = atmosphereCenter)
            }
            drawPath(upper, ribbon, style = band)
            drawPath(lower, edge, style = line)
            if (animatedRenderer != null && !drawFailedThisCache && upperStroke != null && lowerStroke != null &&
                size.minDimension > 0f
            ) {
                val native = drawContext.canvas.nativeCanvas
                val at = phase.floatValue
                if (native.isHardwareAccelerated && at > 0f) {
                    try {
                        animatedRenderer.draw(native, upperStroke, lowerStroke, w, h, at, glowStrength, band.width, line.width)
                    } catch (_: RuntimeException) {
                        // Never retry an OEM draw failure from its frame callback.
                        drawFailedThisCache = true
                        view.post { drawFailed.value = true }
                    }
                }
            }
        }
    })
}

@Composable
private fun profileCoverPlayingWhileResumed(playback: Flow<Boolean>): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playing = remember(lifecycle, playback) { mutableStateOf(false) }
    LaunchedEffect(lifecycle, playback) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Drop old true immediately when visibility/lifecycle/ownership is cancelled.
            try {
                playback.collect { playing.value = it }
            } finally {
                playing.value = false
            }
        }
    }
    return playing.value
}

internal fun profileCoverMayObserveAudio(
    routeAllowsMotion: Boolean, profileAccountId: String, currentAccountId: String,
    ownerId: Long, loadedFileIds: Collection<Int>,
): Boolean = routeAllowsMotion && profileAccountId.isNotBlank() && profileAccountId == currentAccountId &&
    ownerId != 0L && loadedFileIds.any { it > 0 }

internal const val PROFILE_COVER_FRAME_DELAY_MILLIS = 70L

internal fun profileCoverMotionAllowed(
    sdk: Int, hardware: Boolean, permitted: Boolean, focused: Boolean, saver: Boolean,
    reducedMotion: Boolean, motion: MotionSettings, profileAudioPlaying: Boolean,
): Boolean = sdk >= 33 && hardware && permitted && focused && !saver && profileAudioPlaying &&
    motion.intensityPercent > 0 && AutoplayVisibility.motionAllows(motion, reducedMotion, MotionCategory.Chats)

/**
 * The optional cover consumes only whether a currently loaded track of this owner and account is
 * playing. The existing profile projection uses the engine's audible state, not its Play intent or
 * progress (which also excludes buffering and suspended focus). This adapter never starts playback,
 * inspects audio, or accesses a file. An eligible host may collect its one Boolean with lifecycle.
 */
internal fun profileCoverAudiblePlayback(
    playback: Flow<PlaybackState>,
    accountId: String,
    ownerId: Long,
    loadedFileIds: Collection<Int>,
): Flow<Boolean> {
    if (accountId.isBlank() || ownerId == 0L) return flowOf(false)
    val exactKeys = loadedFileIds.asSequence().filter { it > 0 }
        .map { profileAudioPlaybackKey(accountId, ownerId, it) }.toSet()
    if (exactKeys.isEmpty()) return flowOf(false)
    return profileMusicPlaybackView(playback, exactKeys).map { it.playing }.distinctUntilChanged()
}

internal fun advanceProfileCoverPhase(phase: Float, elapsedNanos: Long, speed: Float): Float {
    val seconds = (elapsedNanos / 1e9f).coerceIn(0f, 0.10f)
    val cycleSeconds = 9f * speed.coerceIn(0.5f, 2f)
    return (phase + seconds / cycleSeconds) % 1f
}

@Composable
private fun profileHorizonPowerSaver(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val saver = remember(power) { mutableStateOf(true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saver.value = power?.isPowerSaveMode != false
            }
        }
        val watched = runCatching {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.isSuccess
        // If battery-saver changes cannot be tracked, stay on the static cover.
        saver.value = !watched || power?.isPowerSaveMode != false
        onDispose { if (watched) context.unregisterReceiver(receiver) }
    }
    return saver.value
}

private interface ProfileCoverGlow {
    fun draw(
        canvas: AndroidCanvas, upper: AndroidPath, lower: AndroidPath, w: Float, h: Float,
        phase: Float, strength: Float, band: Float, line: Float,
    )
}

// API-33 class is isolated from every signature and render path accessed on Android 10–12.
@RequiresApi(33)
private class Api33ProfileCoverGlow(accent: Int) : ProfileCoverGlow {
    private val shader = RuntimeShader(PROFILE_HORIZON_GLOW).apply { setColorUniform("tint", accent) }
    private val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        shader = this@Api33ProfileCoverGlow.shader
    }

    override fun draw(
        canvas: AndroidCanvas, upper: AndroidPath, lower: AndroidPath, w: Float, h: Float,
        phase: Float, strength: Float, band: Float, line: Float,
    ) {
        shader.setFloatUniform("extent", w, h)
        shader.setFloatUniform("phase", phase)
        shader.setFloatUniform("strength", strength)
        paint.strokeWidth = band * 0.93f
        canvas.drawPath(upper, paint)
        paint.strokeWidth = line * 1.05f
        canvas.drawPath(lower, paint)
    }
}

private const val PROFILE_HORIZON_GLOW = """
uniform float2 extent;
uniform float phase;
uniform float strength;
layout(color) uniform half4 tint;

half4 main(float2 pixel) {
    float2 uv = pixel / max(extent, float2(1.0));
    // The neutral phase at 0/1 is identical to the static cover; a single slow
    // split glint drifts along the two existing arc strokes, not the avatar or text.
    float air = 6.28318530718 * phase;
    float envelope = (1.0 - cos(air)) * 0.5;
    float center = 0.50 + 0.39 * sin(air - 1.0);
    float d = uv.x + 0.24 * (uv.y - 0.5) - center;
    float glint = exp(-44.0 * d * d);
    float a = strength * envelope * glint;
    return half4(tint.rgb * a, a);
}
"""
