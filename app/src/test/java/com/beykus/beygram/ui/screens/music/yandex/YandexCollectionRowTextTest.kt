package com.beykus.beygram.ui.screens.music.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.yandex.YandexCollectionItem
import com.beykus.beygram.data.yandex.YandexLandingBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YandexCollectionRowTextTest {

    @Test
    fun albumShowsTitleAndArtists() {
        val album = ProviderAlbum(
            id = "11", title = "Альбом", artists = listOf("A", "B"), year = null, trackCount = 3, coverUrl = null,
        )
        assertEquals(
            YandexCollectionRowText("Альбом", "A, B"),
            collectionRowText(YandexCollectionItem.Album(album)),
        )
    }

    @Test
    fun playlistShowsOwnerNameAndPersonalPlaylistHasNoSubtitle() {
        val playlist = ProviderPlaylist(
            kind = "21", title = "Плейлист", trackCount = 5, coverUrl = null, isOwn = false, ownerName = "Кто-то",
        )
        assertEquals(
            YandexCollectionRowText("Плейлист", "Кто-то"),
            collectionRowText(YandexCollectionItem.Playlist(playlist)),
        )
        assertEquals(
            YandexCollectionRowText("Плейлист", null),
            collectionRowText(YandexCollectionItem.PersonalPlaylist(playlist, "playlistOfTheDay", null)),
        )
    }

    @Test
    fun artistAndMixShowTheirNames() {
        assertEquals(
            YandexCollectionRowText("Артист", null),
            collectionRowText(YandexCollectionItem.Artist("7", "Артист", null)),
        )
        assertEquals(
            YandexCollectionRowText("Осень", null),
            collectionRowText(YandexCollectionItem.Mix("m1", "Осень", null)),
        )
    }

    @Test
    fun unknownItemsAreNotShown() {
        assertNull(collectionRowText(YandexCollectionItem.Unknown("menu_item")))
    }

    @Test
    fun onlyLandingAddressesOpenACollection() {
        assertEquals("/landing/block/chart", YandexLandingBlock("CHART", "c", null, "/landing/block/chart").collectionSource())
        assertEquals("/landing-blocks/new-playlists", YandexLandingBlock("T", "t", null, "/landing-blocks/new-playlists").collectionSource())
        assertNull(YandexLandingBlock("T", "t", null, "/landing/skeleton/main/tabs").collectionSource())
        assertNull(YandexLandingBlock("T", "t", null, "https://example.com/x").collectionSource())
        assertNull(YandexLandingBlock("T", "t", null, null).collectionSource())
    }
}
