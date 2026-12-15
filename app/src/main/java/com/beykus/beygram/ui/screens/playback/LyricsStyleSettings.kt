package com.beykus.beygram.ui.screens.playback

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class LyricsVisualStyle { Editorial, Focus, Reading }

internal enum class LyricsMotionStyle { Smooth, Dynamic, Calm }

internal enum class LyricsTextSize { Compact, Normal, Large }

internal enum class LyricsAlignment { Start, Center }

internal data class LyricsStyleConfig(
    val visual: LyricsVisualStyle = LyricsVisualStyle.Editorial,
    val motion: LyricsMotionStyle = LyricsMotionStyle.Smooth,
    val size: LyricsTextSize = LyricsTextSize.Normal,
    val alignment: LyricsAlignment = LyricsAlignment.Start,
    val kineticAvailable: Boolean = false,
    val kineticSelected: Boolean = false,
    val kinetic: KineticMotionOptions = KineticMotionOptions(),
    val visualSceneCoverEnabled: Boolean = false,
)

/**
 * Lightweight, persistent display preferences for the full-height lyrics panel.
 * Stored in SharedPreferences so style changes apply immediately and survive restarts.
 */
internal object LyricsStyleStore {
    private const val PREFS_NAME = "beygram_lyrics_style"
    private const val KEY_VISUAL = "visual"
    private const val KEY_MOTION = "motion"
    private const val KEY_SIZE = "size"
    private const val KEY_ALIGNMENT = "alignment"
    private const val KEY_KINETIC_AVAILABLE = "kinetic_available"
    private const val KEY_KINETIC_SELECTED = "kinetic_selected"
    private const val KEY_VISUAL_SCENE_COVER = "kinetic_visual_scene_cover"

    private val lock = Any()
    @Volatile
    private var loaded = false
    private val _config = MutableStateFlow(LyricsStyleConfig())

    fun flow(context: Context): StateFlow<LyricsStyleConfig> {
        ensureLoaded(context)
        return _config.asStateFlow()
    }

    fun update(context: Context, transform: (LyricsStyleConfig) -> LyricsStyleConfig) {
        ensureLoaded(context)
        val next = synchronized(lock) {
            val updated = transform(_config.value)
            _config.value = updated
            updated
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VISUAL, next.visual.name)
            .putString(KEY_MOTION, next.motion.name)
            .putString(KEY_SIZE, next.size.name)
            .putString(KEY_ALIGNMENT, next.alignment.name)
            .putBoolean(KEY_KINETIC_AVAILABLE, next.kineticAvailable)
            .putBoolean(KEY_KINETIC_SELECTED, next.kineticSelected)
            .putBoolean(KEY_VISUAL_SCENE_COVER, next.visualSceneCoverEnabled)
            .putString("kinetic_direction", next.kinetic.direction.name)
            .putBoolean("kinetic_camera", next.kinetic.followCamera)
            .putBoolean("kinetic_cinema_camera", next.kinetic.cinemaCamera)
            .putBoolean("kinetic_music", next.kinetic.reactToMusic)
            .putBoolean("kinetic_reduce_motion", next.kinetic.reducedMotion)
            .putInt("kinetic_fps", next.kinetic.targetFps)
            .putBoolean("kinetic_power_saver", next.kinetic.powerSaver)
            .putBoolean("kinetic_diagnostics", next.kinetic.diagnostics)
            .apply()
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val visual = prefs.getString(KEY_VISUAL, null)
                ?.let { runCatching { LyricsVisualStyle.valueOf(it) }.getOrNull() }
                ?: LyricsVisualStyle.Editorial
            val motion = prefs.getString(KEY_MOTION, null)
                ?.let { runCatching { LyricsMotionStyle.valueOf(it) }.getOrNull() }
                ?: LyricsMotionStyle.Smooth
            val size = prefs.getString(KEY_SIZE, null)
                ?.let { runCatching { LyricsTextSize.valueOf(it) }.getOrNull() }
                ?: LyricsTextSize.Normal
            val alignment = prefs.getString(KEY_ALIGNMENT, null)
                ?.let { runCatching { LyricsAlignment.valueOf(it) }.getOrNull() }
                ?: LyricsAlignment.Start
            _config.value = LyricsStyleConfig(
                visual, motion, size, alignment,
                kineticAvailable = prefs.getBoolean(KEY_KINETIC_AVAILABLE, false),
                kineticSelected = prefs.getBoolean(KEY_KINETIC_SELECTED, false),
                visualSceneCoverEnabled = prefs.getBoolean(KEY_VISUAL_SCENE_COVER, false),
                kinetic = KineticMotionOptions(
                    direction = kineticDirectionFromPreference(prefs.getString("kinetic_direction", null)),
                    followCamera = prefs.getBoolean("kinetic_camera", false),
                    cinemaCamera = prefs.getBoolean("kinetic_cinema_camera", false),
                    reactToMusic = prefs.getBoolean("kinetic_music", false),
                    reducedMotion = prefs.getBoolean("kinetic_reduce_motion", false),
                    targetFps = if (prefs.getInt("kinetic_fps", 60) == 30) 30 else 60,
                    powerSaver = prefs.getBoolean("kinetic_power_saver", false),
                    diagnostics = prefs.getBoolean("kinetic_diagnostics", false),
                ),
            )
            loaded = true
        }
    }
}

@Composable
internal fun rememberLyricsStyleConfig(): LyricsStyleConfig {
    val context = LocalContext.current
    val flow = remember(context) { LyricsStyleStore.flow(context) }
    return flow.collectAsStateWithLifecycle().value
}
