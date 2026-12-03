package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject

/** Fields observed in the official Android client's multivibe room DTO. Values with undocumented types stay opaque. */
internal data class YandexMultivibeRoom(
    val id: String,
    val name: String?,
    val owner: Any?,
    val members: List<YandexMultivibeMember>,
    val wave: YandexMultivibeWave?,
    val status: String?,
)

internal data class YandexMultivibeMember(
    val uid: String?, val name: String?, val cover: String?, val status: String?,
)

internal data class YandexMultivibeWave(
    val name: String?, val description: String?, val seeds: JSONArray?, val type: String?,
) {
    /** Rotor accepts only explicit nonblank string seeds; unknown shapes are never coerced or guessed. */
    fun rotorSeedsOrNull(): List<String>? {
        val values = seeds ?: return null
        val parsed = (0 until values.length()).map { values.opt(it) }
        if (parsed.isEmpty() || parsed.any { it !is String || it.isBlank() }) return null
        return parsed.filterIsInstance<String>()
    }
}

internal fun parseYandexMultivibeRoom(json: JSONObject): YandexMultivibeRoom? {
    val id = json.optScalarString("id")?.takeIf { it.isNotBlank() } ?: return null
    val membersJson = json.optJSONArray("members")
    val members = if (membersJson == null) emptyList() else (0 until membersJson.length()).mapNotNull { index ->
        val member = membersJson.optJSONObject(index) ?: return@mapNotNull null
        YandexMultivibeMember(
            uid = member.optScalarString("uid"), name = member.optString("name").takeIf(String::isNotBlank),
            cover = member.optString("cover").takeIf(String::isNotBlank), status = member.optString("status").takeIf(String::isNotBlank),
        )
    }
    val waveJson = json.optJSONObject("wave")
    val wave = waveJson?.let {
        YandexMultivibeWave(
            name = it.optString("name").takeIf(String::isNotBlank),
            description = it.optString("description").takeIf(String::isNotBlank),
            seeds = it.optJSONArray("seeds"), type = it.optString("type").takeIf(String::isNotBlank),
        )
    }
    return YandexMultivibeRoom(
        id = id, name = json.optString("name").takeIf(String::isNotBlank),
        owner = json.opt("owner")?.takeUnless { it == JSONObject.NULL }, members = members,
        wave = wave, status = json.optString("status").takeIf(String::isNotBlank),
    )
}

private fun JSONObject.optScalarString(key: String): String? = when (val value = opt(key)) {
    null, JSONObject.NULL -> null
    is String -> value
    is Number -> value.toString()
    else -> null
}
