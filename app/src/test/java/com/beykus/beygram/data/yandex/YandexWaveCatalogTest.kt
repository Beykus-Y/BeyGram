package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Synthetic answers only: the field layout is from the epic plan and is not yet checked against the live API. */
class YandexWaveCatalogTest {

    private val sample = JSONObject(
        """{"result":{"serializedSeed":"activity:work",
            "settingRestrictions":{
              "activity":{"name":"Занятие","possibleValues":[{"id":"work","name":"Работа","seed":"activity:work"},{"id":"","name":"no id"}]},
              "empty":{"name":"Пусто","possibleValues":[]},
              "broken":"not an object",
              "mood":{"possibleValues":[{"id":"calm"}]}
            }}}""",
    )

    @Test
    fun parsesUsableGroupsAndSkipsBrokenOnes() {
        val catalog = parseWaveCatalog(sample)!!
        assertEquals("activity:work", catalog.serializedSeed)
        assertEquals(listOf("activity", "mood"), catalog.groups.map { it.id })
        val activity = catalog.groups[0]
        assertEquals("Занятие", activity.title)
        assertEquals(listOf(YandexWaveSettingValue("work", "Работа", "activity:work")), activity.values)
        // A group without a name falls back to its key; a value without a name falls back to its id.
        assertEquals("mood", catalog.groups[1].title)
        assertEquals(YandexWaveSettingValue("calm", "calm", null), catalog.groups[1].values[0])
    }

    @Test
    fun jsonNullIsAbsentNotTheWordNull() {
        val root = JSONObject(
            """{"result":{"serializedSeed":null,
                "settingRestrictions":{"mood":{"name":null,"possibleValues":[
                  {"id":null,"name":"skipped"},
                  {"id":"calm","name":null,"seed":null}]}}}}""",
        )
        val catalog = parseWaveCatalog(root)!!
        assertNull(catalog.serializedSeed)
        assertEquals("mood", catalog.groups.single().title)
        assertEquals(listOf(YandexWaveSettingValue("calm", "calm", null)), catalog.groups.single().values)
    }

    @Test
    fun seedsFollowTheChosenValuesInGroupOrder() {
        val catalog = parseWaveCatalog(sample)!!
        assertEquals(listOf("activity:work"), catalog.seedsFor(mapOf("activity" to "work", "mood" to "missing")))
        assertEquals(emptyList<String>(), catalog.seedsFor(mapOf("activity" to "unknown")))
    }

    @Test
    fun missingRestrictionsAndBlocksIsNull() {
        assertNull(parseWaveCatalog(JSONObject("""{"result":{"serializedSeed":"x"}}""")))
    }

    @Test
    fun parsesBlocksContextsAndSerializedSeedWithUnspecified() {
        val root = JSONObject(
            """{"result":{
                "blocks":[{"type":"contexts","items":[
                  {"name":"В дороге","id":{"type":"activity","tag":"road-trip"},"fullImageUrl":"https://avatars/1"},
                  {"name":"Без тега","id":{"type":"activity"}}
                ]}],
                "settingRestrictions":{
                  "moodEnergy":{"name":"Настроение","possibleValues":[
                    {"name":"Любое","unspecified":true,"serializedSeed":"settingMoodEnergy:any"},
                    {"name":"Бодрое","serializedSeed":"settingMoodEnergy:active"}
                  ]}
                }}}""",
        )
        val catalog = parseWaveCatalog(root)!!
        assertEquals(listOf("contexts", "moodEnergy"), catalog.groups.map { it.id })
        assertEquals(listOf(YandexWaveSettingValue("activity:road-trip", "В дороге", "activity:road-trip", false)), catalog.groups[0].values)
        val moodValues = catalog.groups[1].values
        assertEquals(2, moodValues.size)
        assertEquals(true, moodValues[0].unspecified)
        assertNull(moodValues[0].seed)
        assertEquals("settingMoodEnergy:active", moodValues[1].seed)
        assertEquals(
            listOf("activity:road-trip", "settingMoodEnergy:active"),
            catalog.seedsFor(mapOf("contexts" to "activity:road-trip", "moodEnergy" to "settingMoodEnergy:active")),
        )
        assertEquals(
            listOf("В дороге", "Бодрое"),
            catalog.titlesFor(mapOf("contexts" to "activity:road-trip", "moodEnergy" to "settingMoodEnergy:active")),
        )
        assertEquals(
            emptyList<String>(),
            catalog.seedsFor(mapOf("moodEnergy" to "Любое")),
        )
    }

    @Test
    fun cacheIsolatesAccountsAndEvictsLeastRecentlyUsed() {
        val cache = YandexWaveCatalogCache(maxAccounts = 2)
        val a = YandexWaveCatalog(emptyList(), "a")
        val b = YandexWaveCatalog(emptyList(), "b")
        val c = YandexWaveCatalog(emptyList(), "c")
        cache.put("1", a)
        cache.put("2", b)
        assertEquals(a, cache.get("1")) // touch 1, so 2 becomes the eldest
        cache.put("3", c)
        assertNull(cache.get("2"))
        assertEquals(a, cache.get("1"))
        assertEquals(c, cache.get("3"))
        cache.remove("1")
        assertNull(cache.get("1"))
    }
}
