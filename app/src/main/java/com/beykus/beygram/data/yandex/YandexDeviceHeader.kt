package com.beykus.beygram.data.yandex

/**
 * The `X-Yandex-Music-Device` value the official Android client sends with each request (#1287 comment 7318596979):
 * `os=Android; os_version=…; manufacturer=…; model=…; clid=…; uuid=…; display_size=…; dpi=…; device_id=…`.
 * [deviceId] is the install's persisted id, the same one sign-in sends (YandexSessionStore.deviceId), used for both
 * `uuid` and `device_id`. The fields are taken as given: the caller reads them from the device. `clid` is [YANDEX_CLID].
 */
internal fun yandexDeviceHeader(
    deviceId: String,
    manufacturer: String,
    model: String,
    osVersion: String,
    displaySize: String,
    dpi: Int,
    clid: String = YANDEX_CLID,
): String =
    "os=Android; os_version=$osVersion; manufacturer=$manufacturer; model=$model; clid=$clid; " +
        "uuid=$deviceId; display_size=$displaySize; dpi=$dpi; device_id=$deviceId"

/**
 * The `clid` value. "0" is the documented value for the DEV build and an unknown store (#1287 comment 7319504492). The Play
 * build's id is "google-play": change this one constant if the live check shows the server needs it.
 */
internal const val YANDEX_CLID = "0"
