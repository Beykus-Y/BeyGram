package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64

/**
 * One seed the radio answered with: [type] as the service names it (`q2v`, `genre`, ...) and [value] without the
 * `type:` prefix. [tag] is the same value in the answer and is kept only for diagnostics.
 */
internal data class YandexWaveSeedRef(val type: String, val value: String, val tag: String? = null)

/** The wave the service built for a session: its name and editorial description, when the answer has them. */
internal data class YandexWaveInfo(
    val name: String?,
    val description: String?,
    val type: String?,
    val stationId: String?,
)

/**
 * Q2V («Люмен») seed: arbitrary UTF-8 text as protobuf field 1 (tag `0x0A`, varint byte length, then the text),
 * Base64 with padding, prefixed with `q2v:`. This is the wire format confirmed in Lumen Lab V4 (RESEARCH.md, P2).
 *
 * The seed only carries the listener's words; the service decides what to make of them. Nothing here promises a
 * filter or an exact genre, and an empty or blank prompt is not a seed.
 */
internal object YandexQ2v {
    const val PREFIX = "q2v:"

    /** Longest prompt the composer lets through, in characters. Keeps a single seed well below request limits. */
    const val MAX_PROMPT_CHARS = 300

    /** The seed for [prompt], or null for a blank prompt. Surrounding whitespace is not part of the text. */
    fun seed(prompt: String): String? {
        val text = prompt.trim()
        if (text.isEmpty()) return null
        val data = text.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(data.size + 6)
        out.write(FIELD_ONE_TAG)
        var size = data.size
        while (size >= 0x80) {
            out.write((size and 0x7F) or 0x80)
            size = size ushr 7
        }
        out.write(size)
        out.write(data)
        return PREFIX + Base64.getEncoder().encodeToString(out.toByteArray())
    }

    /** The text inside [seed], or null when it is not a well-formed Q2V seed. Used by diagnostics and tests. */
    fun decode(seed: String): String? {
        if (!seed.startsWith(PREFIX)) return null
        val raw = try {
            Base64.getDecoder().decode(seed.removePrefix(PREFIX))
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (raw.isEmpty() || raw[0] != FIELD_ONE_TAG.toByte()) return null
        var size = 0
        var index = 1
        var shift = 0
        while (index < raw.size && shift < 35) {
            val byte = raw[index].toInt() and 0xFF
            size = size or ((byte and 0x7F) shl shift)
            index += 1
            shift += 7
            if (byte < 0x80) {
                if (raw.size - index != size || size == 0) return null
                return try {
                    String(raw, index, size, Charsets.UTF_8)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
        return null
    }

    private const val FIELD_ONE_TAG = 0x0A
}

/** Reads `acceptedSeeds` (a single object or an array) from a Rotor answer. Unknown shapes give an empty list. */
internal fun parseWaveSeeds(root: JSONObject): List<YandexWaveSeedRef> {
    val result = root.result()
    val single = result.optJSONObject("acceptedSeeds")
    if (single != null) return listOfNotNull(parseWaveSeed(single))
    val array: JSONArray = result.optJSONArray("acceptedSeeds") ?: return emptyList()
    return (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::parseWaveSeed) }
}

/** Reads `descriptionSeed`, the seed the service chose as the wave's description. */
internal fun parseWaveDescriptionSeed(root: JSONObject): YandexWaveSeedRef? =
    root.result().optJSONObject("descriptionSeed")?.let(::parseWaveSeed)

/** Reads the `wave` object of a Rotor answer: name, description, type and station id. */
internal fun parseWaveInfo(root: JSONObject): YandexWaveInfo? {
    val wave = root.result().optJSONObject("wave") ?: return null
    fun text(key: String): String? = (wave.opt(key) as? String)?.takeIf { it.isNotBlank() }
    return YandexWaveInfo(
        name = text("name"),
        description = text("description"),
        type = text("type"),
        stationId = text("stationId"),
    )
}

private fun parseWaveSeed(obj: JSONObject): YandexWaveSeedRef? {
    val type = (obj.opt("type") as? String)?.takeIf { it.isNotBlank() } ?: return null
    val value = (obj.opt("value") as? String)?.takeIf { it.isNotBlank() } ?: return null
    val tag = (obj.opt("tag") as? String)?.takeIf { it.isNotBlank() }
    return YandexWaveSeedRef(type = type, value = value, tag = tag)
}

/** True when the service accepted a Q2V seed with [value] (the Base64 part without the prefix). */
internal fun List<YandexWaveSeedRef>.acceptsQ2v(value: String): Boolean =
    any { it.type.equals(Q2V_TYPE, ignoreCase = true) && it.value == value }

/**
 * True when [batch] confirms [seed]: the accepted seeds contain it, the description seed is it, or the wave's station
 * id is exactly that seed. A wave built from anything else (a fallback, the personal wave) does not confirm an
 * arbitrary prompt.
 */
internal fun YandexWaveBatch.confirmsSeed(seed: String): Boolean {
    val value = seed.removePrefix(YandexQ2v.PREFIX)
    val description = descriptionSeed
    return acceptedSeeds.acceptsQ2v(value) ||
        (description != null && description.type.equals(Q2V_TYPE, ignoreCase = true) && description.value == value) ||
        wave?.stationId == seed
}

private const val Q2V_TYPE = "q2v"