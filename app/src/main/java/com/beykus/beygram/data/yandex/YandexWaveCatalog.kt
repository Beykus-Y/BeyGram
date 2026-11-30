package com.beykus.beygram.data.yandex

import org.json.JSONObject

/**
 * One selectable value of a server setting group. [seed] is the seed the server asks for when the value is chosen;
 * a value without one adds nothing to the radio.
 */
internal data class YandexWaveSettingValue(val id: String, val title: String, val seed: String?)

/** One server-described group of «Моя волна» settings, with its possible values. */
internal data class YandexWaveSettingGroup(val id: String, val title: String, val values: List<YandexWaveSettingValue>)

/** The groups the server offers for the radio, plus the seed string it gives for the current choice, if any. */
internal data class YandexWaveCatalog(val groups: List<YandexWaveSettingGroup>, val serializedSeed: String?)

/**
 * Reads a `/rotor/wave/settings` answer. Field names follow the epic plan (`settingRestrictions`, `possibleValues`,
 * `serializedSeed`); they are not yet checked against the live API, so the parser only keeps what it can read fully.
 * A group without usable values is skipped, and a missing `settingRestrictions` object gives null (ServiceChanged).
 */
/** A non-blank string field, or null when the field is absent, JSON null, or blank (optString would give "null"). */
private fun JSONObject.textOrNull(key: String): String? =
    if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

internal fun parseWaveCatalog(root: JSONObject): YandexWaveCatalog? {
    val result = root.result()
    val restrictions = result.optJSONObject("settingRestrictions") ?: return null
    val groups = restrictions.keys().asSequence().sorted().mapNotNull { key ->
        val group = restrictions.optJSONObject(key) ?: return@mapNotNull null
        val possible = group.optJSONArray("possibleValues") ?: return@mapNotNull null
        val values = (0 until possible.length()).mapNotNull { index ->
            val value = possible.optJSONObject(index) ?: return@mapNotNull null
            val id = value.textOrNull("id") ?: return@mapNotNull null
            YandexWaveSettingValue(
                id = id,
                title = value.textOrNull("name") ?: id,
                seed = value.textOrNull("seed"),
            )
        }
        if (values.isEmpty()) {
            null
        } else {
            YandexWaveSettingGroup(id = key, title = group.textOrNull("name") ?: key, values = values)
        }
    }.toList()
    return YandexWaveCatalog(groups = groups, serializedSeed = result.textOrNull("serializedSeed"))
}

/** The seeds of the chosen server values (group id to value id), in group order. A value without a seed adds nothing. */
internal fun YandexWaveCatalog.seedsFor(choice: Map<String, String>): List<String> =
    groups.mapNotNull { group -> choice[group.id]?.let { id -> group.values.firstOrNull { it.id == id }?.seed } }

/**
 * The last good catalog per account, bounded to [maxAccounts] entries (least recently used goes first). Keyed by the
 * account uid, so one account never reads another's groups. In memory only: a restart fetches again.
 */
internal class YandexWaveCatalogCache(private val maxAccounts: Int = MAX_ACCOUNTS) {
    private val entries = object : LinkedHashMap<String, YandexWaveCatalog>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YandexWaveCatalog>?): Boolean =
            size > maxAccounts
    }

    @Synchronized
    fun get(uid: String): YandexWaveCatalog? = entries[uid]

    @Synchronized
    fun put(uid: String, catalog: YandexWaveCatalog) {
        entries[uid] = catalog
    }

    @Synchronized
    fun remove(uid: String) {
        entries.remove(uid)
    }

    /** Forgets every account, for a sign-out or an account change. */
    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val MAX_ACCOUNTS = 4
    }
}
