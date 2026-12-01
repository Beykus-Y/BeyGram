package com.beykus.beygram.playback

import com.beykus.beygram.domain.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackLaunchContextTest {

    @Test
    fun fromIsMobilePageCardLaunch() {
        assertEquals("mobile-album-track-default", PlaybackLaunchContext("album", "track").fromField())
        assertEquals("mobile-user_playlists-playlist-default", PlaybackLaunchContext("user_playlists", "playlist").fromField())
    }

    @Test
    fun aWaveUsesTheRadioPrefix() {
        assertEquals(
            "radio-mobile-wave_landing_screen-my_wave-default",
            PlaybackLaunchContext("wave_landing_screen", "my_wave", radio = true).fromField(),
        )
    }

    @Test
    fun anItemWithoutAContextHasNone() {
        val item = PlaybackItem(key = "k", kind = MediaKind.Audio, path = "", title = "t", durationSeconds = 1)
        assertNull(item.launchContext)
    }
}
