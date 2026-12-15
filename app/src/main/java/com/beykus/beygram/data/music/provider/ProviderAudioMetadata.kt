package com.beykus.beygram.data.music.provider

/** Where the audio parameters of a track came from, so a value is never trusted beyond its source. */
enum class ProviderAudioOrigin {
    /** No parameters; the local analyzer is the only source. */
    NONE,

    /** Catalog track object: loudness, true peak and fade are possible there; tempo and energy are not. */
    CATALOG,

    /** A Rotor wave answer: tempo, energy and mix fades are possible there. */
    ROTOR,
}

/**
 * A fade window in seconds, as the server reports it: the audible start and stop of the descending (out) or
 * ascending (in) gain. Any of the four values may be missing; nothing is inferred for a missing one.
 */
data class ProviderFadeWindow(
    val inStart: Double? = null,
    val inStop: Double? = null,
    val outStart: Double? = null,
    val outStop: Double? = null,
) {
    val isEmpty: Boolean
        get() = inStart == null && inStop == null && outStart == null && outStop == null
}

/**
 * Optional audio parameters a provider knows about a track. Every field is nullable and stays null when the server
 * did not report it or reported a value outside the plausible range; [origin] says what kind of answer carried them.
 *
 * Semantics differ from the local analysis on purpose: [energy] is the provider's own scale (for Yandex it is a wave
 * mood parameter, not RMS) and is kept only as a hint. [truePeakDb] is a true peak; a sample peak is never stored here.
 * [bpm] is a catalog annotation, not a beat grid: the local analyzer keeps phase, downbeats and confidence.
 */
data class ProviderAudioMetadata(
    val bpm: Double? = null,
    val energy: Double? = null,
    /** Integrated loudness, LUFS (Yandex `r128.i`). */
    val integratedLufs: Double? = null,
    /** True peak, dBTP (Yandex `r128.tp`). */
    val truePeakDb: Double? = null,
    /** Short technical fade at the very start and end of the file. */
    val fade: ProviderFadeWindow? = null,
    /** Planned mix windows; for Yandex only a Rotor answer carries them. */
    val mixFade: ProviderFadeWindow? = null,
    val origin: ProviderAudioOrigin = ProviderAudioOrigin.NONE,
) {
    val isEmpty: Boolean
        get() = bpm == null && energy == null && integratedLufs == null && truePeakDb == null &&
            (fade == null || fade.isEmpty) && (mixFade == null || mixFade.isEmpty)

    /** The tempo prior for the local search, or null when the value cannot be trusted. */
    val tempoPrior: Double? get() = bpm?.takeIf { it.isFinite() && it in MIN_BPM..MAX_BPM }

    companion object {
        /** Plausible tempo range of a musical track; outside it the server value is ignored. */
        const val MIN_BPM = 20.0
        const val MAX_BPM = 400.0

        /** How wide the local tempo search stays around a valid server BPM, as a fraction. */
        const val TEMPO_PRIOR_SPREAD = 0.03
    }
}