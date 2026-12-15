package com.beykus.beygram.data.yandex

import org.json.JSONObject

/**
 * One selectable value of a server setting group. [seed] is the seed the server asks for when the value is chosen;
 * a value without one (including [unspecified] default options) adds nothing to the radio.
 */
internal data class YandexWaveSettingValue(
    val id: String,
    val title: String,
    val seed: String?,
    val unspecified: Boolean = false,
)

/** One server-described group of «Моя волна» settings, with its possible values. */
internal data class YandexWaveSettingGroup(val id: String, val title: String, val values: List<YandexWaveSettingValue>)

/** The groups the server offers for the radio, plus the seed string it gives for the current choice, if any. */
internal data class YandexWaveCatalog(val groups: List<YandexWaveSettingGroup>, val serializedSeed: String?)

/** A non-blank string field, or null when the field is absent, JSON null, or blank (optString would give "null"). */
private fun JSONObject.textOrNull(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }

/**
 * Reads a `/rotor/wave/settings` answer: `blocks` (e.g. `type == "contexts"` with `id.{type,tag}`) and
 * `settingRestrictions` (`possibleValues` with `serializedSeed` / `seed` / `unspecified`). Skips broken or empty
 * groups and returns null when neither source yields a usable group.
 */
internal fun parseWaveCatalog(root: JSONObject): YandexWaveCatalog? {
    val result = root.result()
    val groups = mutableListOf<YandexWaveSettingGroup>()

    val blocks = result.optJSONArray("blocks")
    if (blocks != null) {
        for (i in 0 until blocks.length()) {
            val block = blocks.optJSONObject(i) ?: continue
            if (block.textOrNull("type") != "contexts") continue
            val items = block.optJSONArray("items") ?: continue
            val values = (0 until items.length()).mapNotNull { j ->
                val item = items.optJSONObject(j) ?: return@mapNotNull null
                val idObj = item.optJSONObject("id")
                val idType = idObj?.textOrNull("type")
                val idTag = idObj?.textOrNull("tag")
                val seed = if (idType != null && idTag != null) "$idType:$idTag" else item.textOrNull("serializedSeed") ?: item.textOrNull("seed")
                val id = seed ?: item.textOrNull("id") ?: return@mapNotNull null
                val title = item.textOrNull("name") ?: id
                YandexWaveSettingValue(id = id, title = title, seed = seed, unspecified = false)
            }
            if (values.isNotEmpty()) {
                groups += YandexWaveSettingGroup(
                    id = "contexts",
                    title = block.textOrNull("title") ?: "contexts",
                    values = values,
                )
            }
        }
    }

    val restrictions = result.optJSONObject("settingRestrictions")
    if (restrictions != null) {
        restrictions.keys().asSequence().sorted().mapNotNullTo(groups) { key ->
            val group = restrictions.optJSONObject(key) ?: return@mapNotNullTo null
            val possible = group.optJSONArray("possibleValues") ?: return@mapNotNullTo null
            val values = (0 until possible.length()).mapNotNull { index ->
                val value = possible.optJSONObject(index) ?: return@mapNotNull null
                val unspecified = value.optBoolean("unspecified", false)
                val rawSeed = value.textOrNull("serializedSeed") ?: value.textOrNull("seed")
                val id = value.textOrNull("id")
                    ?: value.textOrNull("value")
                    ?: rawSeed
                    ?: value.textOrNull("name")?.takeIf { unspecified }
                    ?: return@mapNotNull null
                YandexWaveSettingValue(
                    id = id,
                    title = value.textOrNull("name") ?: id,
                    seed = if (unspecified) null else rawSeed,
                    unspecified = unspecified,
                )
            }
            if (values.isEmpty()) {
                null
            } else {
                YandexWaveSettingGroup(id = key, title = group.textOrNull("name") ?: key, values = values)
            }
        }
    }

    if (groups.isEmpty() && restrictions == null) return null
    return YandexWaveCatalog(groups = groups, serializedSeed = result.textOrNull("serializedSeed"))
}

/** The seeds of the chosen server values (group id to value id), in group order. A value without a seed adds nothing. */
internal fun YandexWaveCatalog.seedsFor(choice: Map<String, String>): List<String> =
    groups.mapNotNull { group -> choice[group.id]?.let { id -> group.values.firstOrNull { it.id == id }?.seed } }

/** Human-readable titles of non-default chosen server values, in group order. */
internal fun YandexWaveCatalog.titlesFor(choice: Map<String, String>): List<String> =
    groups.mapNotNull { group ->
        val id = choice[group.id] ?: return@mapNotNull null
        val value = group.values.firstOrNull { it.id == id } ?: return@mapNotNull null
        if (value.unspecified || value.seed == null) null else value.title
    }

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
