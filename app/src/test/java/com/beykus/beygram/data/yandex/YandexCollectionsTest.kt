package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic answers in the contract's shape (§4 of the PR-14 notes); not yet checked against the live API. */
class YandexCollectionsTest {

    private val api = YandexApi(YandexHttp())

    @Test
    fun readsEachKnownItemTypeAndKeepsUnknownOnes() {
        val block = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"title":"Подборка","items":[
                  {"type":"album_item","data":{"album":{"id":11,"title":"Альбом","artists":[{"name":"A"}],"year":2020,"trackCount":3,"coverUri":"avatars/x/%%"},"releaseDate":"2026-01-01"}},
                  {"type":"playlist_item","data":{"playlist":{"kind":"21","title":"Плейлист","trackCount":5,"owner":{"uid":"99","login":"u"}},"description":"d"}},
                  {"type":"artist_item","data":{"artist":{"id":7,"name":"Артист","cover":{"uri":"avatars/a/%%"}}}},
                  {"type":"menu_item","data":{"title":"пункт"}}
                ]}}""",
            ),
            uid = "99",
            limit = 10,
        )
        assertEquals("Подборка", block.title)
        assertEquals(4, block.items.size)
        val album = (block.items[0] as YandexCollectionItem.Album).album
        assertEquals("11", album.id)
        assertEquals(listOf("A"), album.artists)
        val playlist = (block.items[1] as YandexCollectionItem.Playlist).playlist
        assertEquals("21", playlist.kind)
        assertTrue(playlist.isOwn)
        val artist = block.items[2] as YandexCollectionItem.Artist
        assertEquals("7", artist.id)
        assertEquals("Артист", artist.name)
        assertEquals(YandexCollectionItem.Unknown("menu_item"), block.items[3])
    }

    @Test
    fun personalPlaylistKeepsTypeAndFromFields() {
        val block = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"items":[{"type":"personal_playlist_item","data":{
                  "playlist":{"kind":"5","title":"Плейлист дня","trackCount":1,"owner":{"uid":"1"}},
                  "playlist_type":"playlistOfTheDay","id_for_from":"playlist_of_the_day","notify":true}}]}}""",
            ),
            uid = "1",
            limit = 10,
        )
        val item = block.items.single() as YandexCollectionItem.PersonalPlaylist
        assertEquals("5", item.playlist.kind)
        assertEquals("playlistOfTheDay", item.playlistType)
        assertEquals("playlist_of_the_day", item.idForFrom)
    }

    @Test
    fun mixCoversReadBothObjectAndStringShapes() {
        val objectCover = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"items":[{"type":"mix_card_item","data":{"id":"m1","title":"Осень",
                  "covers":[{"uri":"avatars/m/%%"}]}}]}}""",
            ),
            uid = "1",
            limit = 10,
        ).items.single() as YandexCollectionItem.Mix
        val stringCover = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"items":[{"type":"mix_card_item","data":{"id":"m2","title":"Зима",
                  "covers":["avatars/n/%%"]}}]}}""",
            ),
            uid = "1",
            limit = 10,
        ).items.single() as YandexCollectionItem.Mix
        assertEquals("m1", objectCover.id)
        assertEquals("Осень", objectCover.title)
        assertTrue(objectCover.coverUrl != null)
        assertEquals("m2", stringCover.id)
        assertTrue(stringCover.coverUrl != null)
    }

    @Test
    fun itemsThatFailTheirOwnParserAreSkipped() {
        val block = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"items":[
                  {"type":"album_item","data":{"album":{"title":"no id"}}},
                  {"type":"album_item"},
                  {"data":{"title":"no type"}},
                  {"type":"artist_item","data":{"artist":{"id":8}}}
                ]}}""",
            ),
            uid = "1",
            limit = 10,
        )
        assertTrue(block.items.isEmpty())
    }

    @Test
    fun parsesChartTracksAndWavesBlocks() {
        val chartBlock = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"title":"Чарт","chart":{"tracks":[
                  {"track":{"id":101,"title":"Hit","available":true,"artists":[{"name":"Singer"}],"albums":[{"id":5,"title":"A"}]},"chart":{"position":1}}
                ]}}}""",
            ),
            uid = "1",
            limit = 10,
        )
        val chartItem = chartBlock.items.single() as YandexCollectionItem.ChartTrack
        assertEquals(1, chartItem.position)
        assertEquals("Hit", chartItem.track.title)

        val wavesBlock = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"waves":[{"title":"По настроению","items":[
                  {"title":"Весёлая","header":"Моя волна","stationId":"mood:happy","backgroundImageUrl":"avatars/w/%%"}
                ]}]}}""",
            ),
            uid = "1",
            limit = 10,
        )
        val waveItem = wavesBlock.items.single() as YandexCollectionItem.Wave
        assertEquals("mood:happy", waveItem.stationId)
        assertEquals("Весёлая", waveItem.title)
    }

    @Test
    fun missingItemsIsAnEmptyBlockAndLimitCapsTheList() {
        val empty = api.parseCollectionEntities(JSONObject("""{"result":{"title":"Пусто"}}"""), uid = "1", limit = 10)
        assertEquals("Пусто", empty.title)
        assertTrue(empty.items.isEmpty())

        val capped = api.parseCollectionEntities(
            JSONObject(
                """{"result":{"items":[
                  {"type":"menu_item"},{"type":"menu_item"},{"type":"menu_item"}
                ]}}""",
            ),
            uid = "1",
            limit = 2,
        )
        assertEquals(2, capped.items.size)
        assertTrue(api.parseCollectionEntities(JSONObject("{}"), uid = "1", limit = -1).items.isEmpty())
    }

    @Test
    fun collectionLimitVisitsInvalidBeforeValidAndKeepsUnknownWithoutReadingTheTail() {
        val items = CountingArray(
            """[
                {"type":"album_item","data":{"album":{"title":"broken"}}},
                {"type":"artist_item","data":{"artist":{"id":7,"name":"first"}}},
                {"type":"menu_item"},
                {"type":"artist_item","data":{"artist":{"id":8,"name":"unneeded"}}}
            ]""",
        )
        val root = JSONObject().put("result", JSONObject().put("items", items))

        assertEquals(emptyList<YandexCollectionItem>(), api.parseCollectionEntities(root, "1", 0).items)
        assertEquals(0, items.visits)
        assertEquals(
            listOf(YandexCollectionItem.Artist("7", "first", null), YandexCollectionItem.Unknown("menu_item")),
            api.parseCollectionEntities(root, "1", 2).items,
        )
        assertEquals(3, items.visits)
    }

    @Test
    fun newReleasesStopAfterTheFirstParsedAlbumAndSkipMalformedOnes() {
        val items = CountingArray(
            """[
                {"album":{"title":"broken"}},
                {"album":{"id":21,"title":"first"}},
                {"album":{"id":22,"title":"unneeded"}}
            ]""",
        )
        val root = JSONObject().put("result", JSONObject().put("newReleases", items))

        assertTrue(api.parseNewReleases(root, -1).isEmpty())
        assertEquals(0, items.visits)
        assertEquals("21", api.parseNewReleases(root, 1).single().id)
        assertEquals(2, items.visits)
    }

    @Test
    fun groupedWavesDoNotInspectLaterGroupsAfterTheLimit() {
        val groups = CountingArray(
            """[
                {"items":[{"title":"broken"},{"stationId":"s1","header":"first"}]},
                {"items":[{"stationId":"s2","title":"unneeded"}]}
            ]""",
        )
        val root = JSONObject().put("result", JSONObject().put("waves", groups))

        val first = api.parseCollectionEntities(root, "1", 1).items.single() as YandexCollectionItem.Wave
        assertEquals("s1", first.stationId)
        assertEquals("first", first.title)
        assertEquals(1, groups.visits)
    }

    private class CountingArray(json: String) : JSONArray(json) {
        var visits: Int = 0
            private set

        override fun optJSONObject(index: Int): JSONObject? {
            visits++
            return super.optJSONObject(index)
        }
    }

    @Test
    fun newReleasesReadAlbumsAndSkipBrokenEntries() {
        val albums: List<ProviderAlbum> = api.parseNewReleases(
            JSONObject(
                """{"result":{"newReleases":[
                  {"cover":{"uri":"avatars/x/%%"},"artists":[{"id":1,"name":"A"}],
                   "album":{"id":21,"title":"Новый","artists":[{"name":"A"}],"year":2026}},
                  {"artists":[{"id":2,"name":"B"}]}
                ]}}""",
            ),
            limit = 10,
        )
        assertEquals(1, albums.size)
        assertEquals("21", albums.single().id)
        assertEquals("Новый", albums.single().title)
        assertNull(api.parseNewReleases(JSONObject("{}"), limit = 10).firstOrNull())
    }
}
