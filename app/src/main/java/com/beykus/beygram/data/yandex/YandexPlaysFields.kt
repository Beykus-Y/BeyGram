package com.beykus.beygram.data.yandex

import kotlin.random.Random

/**
 * The `from` field of a listening report, built as the official Android client builds it (#1287 comment 7318596979):
 * `mobile-<page>-<card>-<launchAction>`. The server takes any value of that shape, but a report without `from` is dropped.
 */
internal object YandexPlaysFrom {
    fun mobile(page: String, card: String, launch: String = "default"): String = "mobile-$page-$card-$launch"
}

/**
 * A new `addTracksToPlayerTime` for one listen: 16 digits, a dash and the unix time in seconds. Every report of one
 * `playId` (start, pause, finish) carries the value generated at the start. The field is optional on the server side.
 */
internal fun newAddTracksToPlayerTime(nowSeconds: Long, random: Random = Random.Default): String =
    (1..16).joinToString("") { random.nextInt(10).toString() } + "-" + nowSeconds
