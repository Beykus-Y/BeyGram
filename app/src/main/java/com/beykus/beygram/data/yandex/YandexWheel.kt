package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject

/** The style the server gives control cards («Назад к привычному», «Встряхнуть»). They are not waves and never start one. */
internal const val YANDEX_WHEEL_CONTROL_STYLE = "CONTROL_ACCENT"

/**
 * One card of the wheel. Read from the contract (§5 of the PR-15 notes): [type] is `WAVE`, `ALBUM`, `SETTING` or
 * `PROMO_LINK` and the rest is taken from `data` by the same rules for every type. [seeds] are the card's own wave seeds
 * (a wave card starts from these, not from the request's seeds). [isArtistCover] marks a round artist avatar.
 */
internal data class YandexWheelItem(
    val type: String,
    val id: String,
    val style: String?,
    val title: String?,
    val description: String?,
    val seeds: List<String>,
    val coverUrl: String?,
    val isArtistCover: Boolean,
    val accentColor: String? = null,
) {
    /** A control card: filtered by its style, never by its name, and never started as a wave. */
    val isControl: Boolean get() = style == YANDEX_WHEEL_CONTROL_STYLE

    /** A wave card that can start a station: a `WAVE` item, not a control card, with at least one seed. */
    val isPlayableWave: Boolean get() = type == "WAVE" && !isControl && seeds.isNotEmpty()
}

/**
 * A wheel answer: its id (needed only for wheel feedback) and its cards in server order. An empty card list is a normal
 * answer that means «the wheel is empty», not an error.
 */
internal data class YandexWheel(val wheelId: String?, val items: List<YandexWheelItem>) {
    /** Cards a screen can show as waves: no control cards, only wave cards that have seeds. */
    val playableWaves: List<YandexWheelItem> get() = items.filter { it.isPlayableWave }
}

/**
 * Builds the `/wheel/new` body from the wave's seeds, with the `WAVE` context the reference client uses. The request
 * carries no feedback yet; feedback is a later step.
 */
internal fun wheelRequestBody(seeds: List<String>): JSONObject =
    JSONObject().put(
        "context",
        JSONObject()
            .put("type", "WAVE")
            .put("data", JSONObject().put("seeds", JSONArray(seeds))),
    )

/**
 * Reads a `/wheel/new` answer. A card whose type or id is missing is skipped; cards keep the server's order. A missing
 * items array is an empty wheel. Seeds are read from `data.wave.seeds`, the cover from `data.agent.cover.uri`, and the
 * artist flag from `data.agent.entity.type == "artist"`.
 */
internal fun parseWheel(root: JSONObject): YandexWheel {
    val result = root.result()
    val array = result.optJSONArray("items") ?: JSONArray()
    val items = (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)?.let { wheelItemOf(it) }
    }
    return YandexWheel(wheelId = result.optionalString("wheelId"), items = items)
}

private fun wheelItemOf(item: JSONObject): YandexWheelItem? {
    val type = item.optionalString("type") ?: return null
    val id = item.idOf("id") ?: return null
    val data = item.optJSONObject("data") ?: JSONObject()
    val wave = data.optJSONObject("wave")
    val agent = data.optJSONObject("agent")
    val seeds = wave?.optJSONArray("seeds")?.let { array ->
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotBlank() } }
    }.orEmpty()
    return YandexWheelItem(
        type = type,
        id = id,
        style = item.optionalString("style"),
        title = wave?.optionalString("name") ?: data.optionalString("title"),
        description = wave?.optionalString("description") ?: item.optionalString("description"),
        seeds = seeds,
        coverUrl = coverUrl(
            agent?.optJSONObject("cover")?.optionalString("uri") ?: data.optJSONObject("cover")?.optionalString("uri"),
        ),
        isArtistCover = agent?.optJSONObject("entity")?.optionalString("type") == "artist",
        accentColor = agent?.optJSONObject("cover")?.optionalString("color"),
    )
}

/** Builds the `POST /wheel/feedbacks` body for `VIEW` or `CLICK` events (#1287 comment 7319143840). */
internal fun wheelFeedbackBody(
    wheelId: String,
    eventType: String,
    itemType: String,
    itemId: String,
    position: Int,
    timestampMs: Long,
): JSONObject = JSONObject().put(
    "feedbacks",
    JSONArray().put(
        JSONObject()
            .put("wheelId", wheelId)
            .put("timestamp", timestampMs)
            .put("eventType", eventType)
            .put("item", JSONObject().put("type", itemType).put("id", itemId))
            .put("position", position),
    ),
)
