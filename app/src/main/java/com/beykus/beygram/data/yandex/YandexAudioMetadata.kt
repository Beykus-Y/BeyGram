package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAudioMetadata
import com.beykus.beygram.data.music.provider.ProviderAudioOrigin
import com.beykus.beygram.data.music.provider.ProviderFadeWindow
import org.json.JSONObject

/**
 * Reads the audio parameters of a track object: `r128.i`/`r128.tp`, `fade` and, when present, `mixFade`. Values outside
 * the plausible range are dropped rather than shown or used. Nothing is invented for a missing field.
 */
internal fun parseAudioMetadata(track: JSONObject, origin: ProviderAudioOrigin): ProviderAudioMetadata? {
    val r128 = track.optJSONObject("r128")
    val metadata = ProviderAudioMetadata(
        integratedLufs = r128?.numberOrNull("i")?.takeIf { it in MIN_LUFS..MAX_LUFS },
        truePeakDb = r128?.numberOrNull("tp")?.takeIf { it in MIN_TRUE_PEAK..MAX_TRUE_PEAK },
        fade = parseFadeWindow(track.optJSONObject("fade")),
        mixFade = parseFadeWindow(track.optJSONObject("mixFade")),
        origin = origin,
    )
    return metadata.takeUnless { it.isEmpty }
}

/**
 * Adds the Rotor parameters of one sequence entry (`bpm`, `energy`, `mixFade`) to [metadata]. `mixFade` is duplicated
 * in the track object and in `trackParameters`; the entry value wins when both exist. The result keeps its catalog
 * values (loudness, true peak, fade) and is marked [ProviderAudioOrigin.ROTOR] when any Rotor value was taken.
 */
internal fun mergeRotorParameters(metadata: ProviderAudioMetadata?, parameters: JSONObject?): ProviderAudioMetadata? {
    if (parameters == null) return metadata
    val bpm = parameters.numberOrNull("bpm")?.takeIf { it in ProviderAudioMetadata.MIN_BPM..ProviderAudioMetadata.MAX_BPM }
    val energy = parameters.numberOrNull("energy")?.takeIf { it in 0.0..1.0 }
    if (bpm == null && energy == null && parameters.optJSONObject("mixFade") == null) return metadata
    val mixFade = parseFadeWindow(parameters.optJSONObject("mixFade")) ?: metadata?.mixFade
    val merged = (metadata ?: ProviderAudioMetadata()).copy(
        bpm = bpm ?: metadata?.bpm,
        energy = energy ?: metadata?.energy,
        mixFade = mixFade,
        origin = ProviderAudioOrigin.ROTOR,
    )
    return merged.takeUnless { it.isEmpty }
}

/** A fade window of four optional second values; a negative or non-finite value is dropped. */
internal fun parseFadeWindow(obj: JSONObject?): ProviderFadeWindow? {
    if (obj == null) return null
    val window = ProviderFadeWindow(
        inStart = obj.numberOrNull("inStart")?.takeIf(::validSeconds),
        inStop = obj.numberOrNull("inStop")?.takeIf(::validSeconds),
        outStart = obj.numberOrNull("outStart")?.takeIf(::validSeconds),
        outStop = obj.numberOrNull("outStop")?.takeIf(::validSeconds),
    )
    return window.takeUnless { it.isEmpty }
}

/** A JSON number or numeric string as a finite Double; JSON null, booleans and broken text give null. */
private fun JSONObject.numberOrNull(key: String): Double? = when (val value = opt(key)) {
    is Number -> value.toDouble().takeIf { it.isFinite() }
    is String -> value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    else -> null
}

private fun validSeconds(value: Double): Boolean = value.isFinite() && value in 0.0..MAX_SECONDS

private const val MIN_LUFS = -70.0
private const val MAX_LUFS = 10.0
private const val MIN_TRUE_PEAK = -40.0
private const val MAX_TRUE_PEAK = 12.0
private const val MAX_SECONDS = 86_400.0