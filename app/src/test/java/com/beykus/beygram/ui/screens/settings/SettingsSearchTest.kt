package com.beykus.beygram.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test fun blankQueryKeepsEveryEntry() {
        val entries = listOf(
            entry("notifications", "Уведомления", "звонки"),
            entry("privacy", "Приватность", "видимость"),
        )
        assertEquals(entries, filterSettingsSearch(entries, "   "))
    }

    @Test fun searchIsCaseInsensitiveAndIgnoresOuterWhitespace() {
        val entries = listOf(entry("privacy", "Приватность"))
        assertEquals(listOf("privacy"), filterSettingsSearch(entries, "  ПРИВАТНОСТЬ ").map { it.value })
    }

    @Test fun searchMatchesKeywordsBeyondTheVisibleTitle() {
        val entries = listOf(
            entry("appearance", "Оформление", "тема", "тёмная тема"),
            entry("storage", "Память и кэш", "хранилище"),
        )
        assertEquals(listOf("appearance"), filterSettingsSearch(entries, "тема").map { it.value })
    }

    @Test fun everyWordMustMatch() {
        val entries = listOf(
            entry("appearance", "Оформление", "тема", "шрифт"),
            entry("privacy", "Приватность", "видимость"),
        )
        assertEquals(emptyList<String>(), filterSettingsSearch(entries, "тема видимость").map { it.value })
        assertEquals(listOf("appearance"), filterSettingsSearch(entries, "тема шрифт").map { it.value })
    }

    @Test fun accentsGermanSharpSAndRussianYoAreFolded() {
        val entries = listOf(
            entry("cafe", "Café"),
            entry("street", "Straße"),
            entry("more", "Ещё"),
        )
        assertEquals(listOf("cafe"), filterSettingsSearch(entries, "cafe").map { it.value })
        assertEquals(listOf("street"), filterSettingsSearch(entries, "strasse").map { it.value })
        assertEquals(listOf("more"), filterSettingsSearch(entries, "еще").map { it.value })
    }

    @Test fun punctuationAndHyphensActAsWordBreaks() {
        val entries = listOf(entry("auto", "Автозагрузка"))
        assertEquals(listOf("auto"), filterSettingsSearch(entries, "авто-загрузка").map { it.value })
    }

    @Test fun unknownQueryReturnsNoEntries() {
        assertTrue(filterSettingsSearch(listOf(entry("privacy", "Приватность")), "музыка").isEmpty())
    }

    @Test fun communicationHubNameFindsEveryCommunicationDestination() {
        val indexed = SettingsItem.entries.map { item ->
            SettingsSearchEntry(
                value = item,
                title = item.name,
                keywords = item.keywords,
                section = if (item.page == SettingsPage.Communication) "Общение" else "",
            )
        }
        assertEquals(
            SettingsItem.entries.filter { it.page == SettingsPage.Communication }.toSet(),
            filterSettingsSearch(indexed, "общение").map { it.value }.toSet(),
        )
    }

    @Test fun hubNameIsAFallbackForLocalizedSectionNames() {
        val entries = listOf(
            SettingsSearchEntry(value = "alpha", title = "Alpha", section = "Kommunikation"),
            SettingsSearchEntry(value = "beta", title = "Beta", section = "Kommunikation"),
            SettingsSearchEntry(value = "gamma", title = "Gamma", section = "Daten"),
        )
        assertEquals(
            listOf("alpha", "beta"),
            filterSettingsSearch(entries, "kommunikation").map { it.value },
        )
    }

    @Test fun localizedDictationQueriesFindTheExistingBgSpeechDestination() {
        val indexed = SettingsItem.entries.map { item ->
            SettingsSearchEntry(item, if (item == SettingsItem.Speech) "BG Speech" else item.name, item.keywords)
        }
        listOf("диктовка", "голосовой ввод", "voice typing", "Spracheingabe", "dictado", "dictee").forEach { query ->
            assertEquals(query, listOf(SettingsItem.Speech), filterSettingsSearch(indexed, query).map { it.value })
        }
    }

    @Test fun everyDestinationBelongsToAHubAndEveryHubHasDestinations() {
        SettingsItem.entries.forEach { item ->
            assertNotEquals("${item.name} must not live on the root", SettingsPage.Root, item.page)
        }
        SettingsPage.entries.filter { it != SettingsPage.Root }.forEach { page ->
            assertTrue("${page.name} has no destinations", SettingsItem.entries.any { it.page == page })
        }
    }

    private fun entry(value: String, title: String, vararg keywords: String) =
        SettingsSearchEntry(value = value, title = title, keywords = keywords.toList())
}
