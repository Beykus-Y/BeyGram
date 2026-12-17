package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.ui.screens.playback.MusicSearchSource
import com.beykus.beygram.ui.screens.playback.initialMusicSearchSource
import com.beykus.beygram.ui.screens.playback.musicSearchSources
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicProviderRoutingTest {
    @Test fun telegramAlwaysRemainsSelectable() {
        for (hasYandex in listOf(false, true)) for (hasSoundCloud in listOf(false, true)) {
            assertEquals(MusicHomeSource.Telegram, MusicHomeSource.Telegram.whenAvailable(hasYandex, hasSoundCloud))
        }
    }

    @Test fun unavailableProviderNeverSelectsAnotherProvider() {
        assertEquals(MusicHomeSource.Telegram, MusicHomeSource.Provider.whenAvailable(false, true))
        assertEquals(MusicHomeSource.Telegram, MusicHomeSource.SoundCloud.whenAvailable(true, false))
        assertEquals(MusicHomeSource.SoundCloud, MusicHomeSource.SoundCloud.whenAvailable(true, true))
        assertEquals(MusicHomeSource.Provider, MusicHomeSource.Provider.whenAvailable(true, true))
    }

    @Test fun searchStartsInTheSourceTheUserCameFrom() {
        val all = musicSearchSources(hasProvider = true, hasSoundCloud = true)
        assertEquals(MusicSearchSource.SoundCloud, initialMusicSearchSource(MusicHomeSource.SoundCloud, all))
        assertEquals(MusicSearchSource.Provider, initialMusicSearchSource(MusicHomeSource.Provider, all))
        assertEquals(MusicSearchSource.Chats, initialMusicSearchSource(MusicHomeSource.Telegram, all))
        assertEquals(MusicSearchSource.All, initialMusicSearchSource(null, all))
        assertEquals(MusicSearchSource.All,
            initialMusicSearchSource(MusicHomeSource.SoundCloud, musicSearchSources(hasProvider = true)))
    }
}
