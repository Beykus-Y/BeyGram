package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.beykus.beygram.ui.theme.SourceSans3

internal enum class KineticTypeface { Sans, Display, Serif, Mono, Cursive }

internal data class KineticTypeSpec(
    val typeface: KineticTypeface,
    val weight: FontWeight,
    val italic: Boolean = false,
    val trackingSp: Float = 0f,
) {
    val family: FontFamily
        get() = when (typeface) {
            KineticTypeface.Sans, KineticTypeface.Display -> SourceSans3
            KineticTypeface.Serif -> FontFamily.Serif
            KineticTypeface.Mono -> FontFamily.Monospace
            KineticTypeface.Cursive -> FontFamily.Cursive
        }

    val fontStyle: FontStyle
        get() = if (italic) FontStyle.Italic else FontStyle.Normal
}

/** A small, deterministic typographic direction for one lyric line. */
internal data class KineticSceneStyle(
    val main: KineticTypeSpec,
    val accent: KineticTypeSpec,
    val outlineWords: Boolean,
    val transition: KineticTransition,
) {
    companion object {
        val Default = KineticSceneStyle(
            main = KineticTypeSpec(KineticTypeface.Sans, FontWeight.Medium),
            accent = KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.4f),
            outlineWords = false,
            transition = KineticTransition.Crossfade,
        )
    }
}

private val MAIN_STYLES = listOf(
    KineticTypeSpec(KineticTypeface.Sans, FontWeight.Medium, trackingSp = -0.15f),
    KineticTypeSpec(KineticTypeface.Serif, FontWeight.Normal),
    KineticTypeSpec(KineticTypeface.Mono, FontWeight.Normal, trackingSp = -0.3f),
    KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.6f),
)

private val VERSE_ACCENTS = listOf(
    KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.5f),
    KineticTypeSpec(KineticTypeface.Serif, FontWeight.Bold, italic = true),
    KineticTypeSpec(KineticTypeface.Mono, FontWeight.Bold, trackingSp = -0.6f),
)

private val REFRAIN_ACCENTS = listOf(
    KineticTypeSpec(KineticTypeface.Cursive, FontWeight.Bold),
    KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.7f),
    KineticTypeSpec(KineticTypeface.Serif, FontWeight.Black, italic = true),
)

/**
 * Selects a stable typographic direction and a scene transition from the track/line seed.
 * The same seed always gives the same result, so a seek restores the same look.
 */
internal fun kineticSceneStyle(seed: Int, section: KineticSection): KineticSceneStyle {
    val main = MAIN_STYLES[Math.floorMod(seed, MAIN_STYLES.size)]
    val accents = if (section == KineticSection.Refrain) REFRAIN_ACCENTS else VERSE_ACCENTS
    var accent = accents[Math.floorMod(seed / 3, accents.size)]
    if (accent.typeface == main.typeface && accent.weight == main.weight) {
        accent = accents[(Math.floorMod(seed / 3, accents.size) + 1) % accents.size]
    }
    return KineticSceneStyle(
        main = main,
        accent = accent,
        outlineWords = Math.floorMod(seed / 5, 3) != 0,
        transition = KineticTransition.entries[Math.floorMod(seed, KineticTransition.entries.size)],
    )
}