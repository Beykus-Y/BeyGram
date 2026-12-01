package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Test

class YandexDeviceHeaderTest {

    @Test
    fun headerHasTheOfficialFieldsInOrderWithTheInstallId() {
        val header = yandexDeviceHeader(
            deviceId = "0f8e7d6c-5b4a-4321-9abc-def012345678",
            manufacturer = "Google",
            model = "Pixel 8",
            osVersion = "15",
            displaySize = "1080x2400",
            dpi = 420,
        )
        assertEquals(
            "os=Android; os_version=15; manufacturer=Google; model=Pixel 8; clid=0; " +
                "uuid=0f8e7d6c-5b4a-4321-9abc-def012345678; display_size=1080x2400; dpi=420; " +
                "device_id=0f8e7d6c-5b4a-4321-9abc-def012345678",
            header,
        )
    }
}
