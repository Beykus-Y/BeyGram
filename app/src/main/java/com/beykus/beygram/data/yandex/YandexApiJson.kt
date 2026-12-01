package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject

/** The `result` object of a response, or the response itself when it has none. */
internal fun JSONObject.result(): JSONObject = optJSONObject("result") ?: this

internal fun JSONObject.resultArray(): JSONArray = optJSONArray("result") ?: JSONArray()

/**
 * A non-blank string field, or null when it is absent, JSON null or blank. Unlike optString, a JSON null gives null,
 * not the text "null".
 */
internal fun JSONObject.optionalString(name: String): String? =
    if (has(name) && !isNull(name)) optString(name).takeIf { it.isNotBlank() } else null

internal fun JSONObject.idOf(name: String): String? =
    if (has(name) && !isNull(name)) opt(name).toString().takeIf { it.isNotBlank() } else null

internal fun coverUrl(raw: String?): String? =
    raw?.takeIf { it.isNotBlank() }?.let { "https://" + it.replace("%%", "200x200") }


/**
 * Reads the account from an /account/status body. The subscription flag is looked for under the keys the
 * official client has been seen to use; any of them set to true counts as a subscription.
 */
internal fun parseAccountStatus(root: JSONObject): YandexAccount? {
    val result = root.optJSONObject("result") ?: root
    val account = result.optJSONObject("account") ?: return null
    val uid = if (account.has("uid") && !account.isNull("uid")) {
        account.opt("uid").toString().takeIf { it.isNotBlank() }
    } else {
        null
    } ?: return null
    val name = account.optString("displayName").ifBlank { account.optString("login") }
    val plus = result.optJSONObject("plus")
    val subscription = result.optJSONObject("subscription")
    val hasPlus = listOf(
        plus?.optBoolean("has_plus") == true,
        plus?.optBoolean("hasPlus") == true,
        subscription?.optBoolean("has_plus") == true,
        subscription?.optBoolean("hasPlus") == true,
        result.optBoolean("has_plus") == true,
        account.optBoolean("has_plus") == true,
    ).any { it }
    return YandexAccount(uid = uid, displayName = name, hasPlus = hasPlus, plusSummary = plusSummary(result))
}

/** Keys whose short, plain string values help diagnose a refusal (error codes, status words). */
private val SHOWN_STRING_KEYS = setOf("error", "errorCode", "code", "status", "type", "message")

/**
 * Key names of a response and the types of its values, one level into "result". Only the short string values of
 * [SHOWN_STRING_KEYS] are shown, and only plain words; anything that could carry a token is dropped.
 */
internal fun shapeSummary(root: JSONObject): String {
    val parts = mutableListOf<String>()
    fun describe(prefix: String, obj: JSONObject) {
        for (key in obj.keys().asSequence().sorted()) {
            val value = obj.opt(key)
            val shown = when (value) {
                is Boolean, is Number -> value.toString()
                is JSONObject -> "object"
                is JSONArray -> "array(${value.length()})"
                null, JSONObject.NULL -> "null"
                is String -> stringShape(key, value)
                else -> "other"
            }
            parts += "$prefix$key=$shown"
        }
    }
    describe("", root)
    root.optJSONObject("result")?.let { describe("result.", it) }
    return parts.joinToString(", ")
}

private fun stringShape(key: String, value: String): String {
    val plain = value.length <= 60 && Regex("[\\p{L}\\p{N} _.:-]+").matches(value)
    val safe = plain && listOf("oauth", "bearer", "token", "sign").none { value.contains(it, ignoreCase = true) }
    return if (key in SHOWN_STRING_KEYS && safe) "\"$value\"" else "string"
}

/**
 * Key names and scalar values of the subscription-related objects, with no names, ids, tokens or other
 * strings. Logged in DEV to compare the service's answer with the flag the app derived.
 */
internal fun plusSummary(result: JSONObject): String {
    val parts = mutableListOf<String>()
    for (section in listOf("plus", "subscription")) {
        val obj = result.optJSONObject(section)
        if (obj == null) {
            parts += "$section=absent"
            continue
        }
        for (key in obj.keys().asSequence().sorted()) {
            val value = obj.opt(key)
            val shown = when (value) {
                is Boolean, is Number -> value.toString()
                is JSONObject -> "object"
                is JSONArray -> "array(${value.length()})"
                null, JSONObject.NULL -> "null"
                else -> "string"
            }
            parts += "$section.$key=$shown"
        }
    }
    return parts.joinToString(", ")
}

private val ALLOWED_CANVAS_DIAG_KEYS = setOf(
    "backgroundVideoUri",
    "backgroundVideoId",
    "videoUri",
    "videoUrl",
    "coverVideoUri",
    "motionCover",
    "canvas",
)

/**
 * Redacted summary of video/canvas/motion fields seen on track objects in a Yandex API response.
 * Reports only aggregated counts and allowlisted key value types (never scalar values, arbitrary key names,
 * URLs, hostnames, paths, tokens, or track ids).
 */
internal fun trackCanvasShapeSummary(tracks: JSONArray): String? {
    var checked = 0
    var withBackgroundVideoUri = 0
    var httpsCount = 0
    var mp4Count = 0
    var otherVideoKeys = 0
    val allowlistedTypes = sortedMapOf<String, String>()
    for (index in 0 until tracks.length()) {
        val track = tracks.optJSONObject(index) ?: continue
        checked += 1
        val bgUri = track.opt("backgroundVideoUri") as? String
        if (!bgUri.isNullOrBlank()) {
            withBackgroundVideoUri += 1
            if (bgUri.startsWith("https://", ignoreCase = true)) httpsCount += 1
            val beforeQuery = bgUri.substringBefore('?')
            if (beforeQuery.endsWith(".mp4", ignoreCase = true)) mp4Count += 1
        }
        for (key in track.keys()) {
            if (key == "backgroundVideoUri") continue
            val lower = key.lowercase()
            if ("video" !in lower && "canvas" !in lower && "motion" !in lower) continue
            if (key !in ALLOWED_CANVAS_DIAG_KEYS) {
                otherVideoKeys += 1
                continue
            }
            val value = track.opt(key)
            val type = when (value) {
                is Boolean -> "boolean"
                is Number -> "number"
                is JSONObject -> "object"
                is JSONArray -> "array"
                null, JSONObject.NULL -> "null"
                is String -> if (value.isBlank()) "blank" else "string"
                else -> "other"
            }
            allowlistedTypes.putIfAbsent(key, type)
        }
    }
    if (checked == 0) return null
    val parts = mutableListOf(
        "canvas.checked=$checked",
        "backgroundVideoUri=$withBackgroundVideoUri",
    )
    if (withBackgroundVideoUri > 0) {
        parts += "scheme.https=$httpsCount"
        parts += "ext.mp4=$mp4Count"
    }
    if (allowlistedTypes.isNotEmpty()) {
        parts += "keys=[${allowlistedTypes.entries.joinToString(", ") { "${it.key}=${it.value}" }}]"
    }
    if (otherVideoKeys > 0) {
        parts += "otherVideoKeys=$otherVideoKeys"
    }
    return parts.joinToString("; ")
}

/** Ids in `result.library.tracks`, in the order the service returns them. */
internal fun parseLibraryTrackIds(root: JSONObject): List<String> {
    val tracks = root.result().optJSONObject("library")?.optJSONArray("tracks") ?: JSONArray()
    return (0 until tracks.length()).mapNotNull { tracks.optJSONObject(it)?.idOf("id") }
}
