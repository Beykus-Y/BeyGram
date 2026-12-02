package com.beykus.beygram.data.yandex

import org.json.JSONObject

/**
 * Confirmed Yandex account settings from `GET /account/settings` (`yamusic-rs/src/api.rs`).
 * Fields are nullable so unknown/omitted keys are never fabricated.
 */
internal data class YandexAccountSettings(
    val childModEnabled: Boolean? = null,
    val userMusicVisibility: String? = null,
)

internal fun parseAccountSettings(root: JSONObject): YandexAccountSettings {
    val result = root.result()
    val childMod = if (result.has("childModEnabled") && !result.isNull("childModEnabled")) {
        result.optBoolean("childModEnabled")
    } else {
        null
    }
    return YandexAccountSettings(
        childModEnabled = childMod,
        userMusicVisibility = result.optionalString("userMusicVisibility"),
    )
}
