package com.beykus.beygram.data.yandex

/**
 * The `X-Yandex-Music-Device` value the official Android client sends with each request (#1287 comment 7318596979):
 * `os=Android; os_version=…; manufacturer=…; model=…; clid=…; uuid=…; display_size=…; dpi=…; device_id=…`.
 * [deviceId] is the install's persisted id, the same one sign-in sends (YandexSessionStore.deviceId), used for both
 * `uuid` and `device_id`. The fields are taken as given: the caller reads them from the device. `clid` is 0 until its
 * official value is known.
 */
internal fun yandexDeviceHeader(
    deviceId: String,
    manufacturer: String,
    model: String,
    osVersion: String,
    displaySize: String,
    dpi: Int,
    clid: String = "0",
): String =
    "os=Android; os_version=$osVersion; manufacturer=$manufacturer; model=$model; clid=$clid; " +
        "uuid=$deviceId; display_size=$displaySize; dpi=$dpi; device_id=$deviceId"
