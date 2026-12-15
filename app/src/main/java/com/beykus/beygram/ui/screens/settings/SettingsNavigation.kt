package com.beykus.beygram.ui.screens.settings

import java.text.Normalizer
import java.util.Locale

/**
 * The task-oriented pages of the settings root. The root stays short; every existing destination keeps its own
 * [com.beykus.beygram.navigation.AppRoute], so deep links and restored routes are unchanged.
 */
internal enum class SettingsPage {
    Root,
    Communication,
    AppearanceSound,
    PrivacyAccount,
    DataNetwork,
    UpdatesHelp,
}

/**
 * A single destination in the settings tree. [page] is the hub that contains it and [keywords] adds localized
 * synonyms that are not part of the visible title. The enum order is the visual order inside every hub.
 */
internal enum class SettingsItem(val page: SettingsPage, val keywords: List<String>) {
    Notifications(
        SettingsPage.Communication,
        listOf("уведомления", "звонки", "звук", "вибрация", "упоминания", "notifications", "calls", "sound", "vibration"),
    ),
    TriggerWords(
        SettingsPage.Communication,
        listOf("триггеры", "слова", "упоминания", "trigger", "words", "mentions"),
    ),
    Stories(
        SettingsPage.Communication,
        listOf("истории", "сторис", "чаты", "stories", "chats"),
    ),
    VideoMessages(
        SettingsPage.Communication,
        listOf("видеосообщения", "кружки", "видео", "video", "messages", "notes"),
    ),
    Language(
        SettingsPage.AppearanceSound,
        listOf("язык", "перевод", "language", "translation", "sprache"),
    ),
    Navigation(
        SettingsPage.AppearanceSound,
        listOf("навигация", "вкладки", "нижняя панель", "navigation", "tabs", "dock"),
    ),
    Appearance(
        SettingsPage.AppearanceSound,
        listOf(
            "тема", "темная тема", "светлая тема", "оформление", "внешний вид", "шрифт", "размер текста",
            "theme", "appearance", "dark", "light", "font",
        ),
    ),
    Equalizer(
        SettingsPage.AppearanceSound,
        listOf("эквалайзер", "звук", "equalizer", "sound", "audio"),
    ),
    Music(
        SettingsPage.AppearanceSound,
        listOf("музыка", "библиотека", "music", "library"),
    ),
    AccountSecurity(
        SettingsPage.PrivacyAccount,
        listOf(
            "аккаунт", "безопасность", "пароль", "вход", "удаление аккаунта",
            "account", "security", "password", "login",
        ),
    ),
    AppLock(
        SettingsPage.PrivacyAccount,
        listOf("блокировка", "приложение", "отпечаток", "app", "lock", "biometrics", "fingerprint"),
    ),
    Privacy(
        SettingsPage.PrivacyAccount,
        listOf("приватность", "конфиденциальность", "кто видит", "privacy", "security"),
    ),
    LastSeen(
        SettingsPage.PrivacyAccount,
        listOf("последний визит", "последняя активность", "last", "seen", "activity"),
    ),
    Sessions(
        SettingsPage.PrivacyAccount,
        listOf("сеансы", "устройства", "активные сеансы", "sessions", "devices"),
    ),
    SecondaryAccounts(
        SettingsPage.PrivacyAccount,
        listOf("аккаунты", "telegram", "добавить аккаунт", "смена аккаунта", "accounts", "switch"),
    ),
    Storage(
        SettingsPage.DataNetwork,
        listOf("память", "кэш", "хранилище", "очистка", "данные", "storage", "cache", "memory"),
    ),
    AutoDownload(
        SettingsPage.DataNetwork,
        listOf("автозагрузка", "загрузки", "auto", "download", "downloads"),
    ),
    Proxy(
        SettingsPage.DataNetwork,
        listOf("прокси", "vpn", "сеть", "proxy", "network", "connection"),
    ),
    Speech(
        SettingsPage.DataNetwork,
        listOf(
            "речь", "распознавание", "расшифровка", "диктовка", "голосовой ввод",
            "speech", "recognition", "transcription", "dictation", "voice typing",
            "Diktat", "Spracheingabe", "dictado", "dictée", "saisie vocale",
        ),
    ),
    Updates(
        SettingsPage.UpdatesHelp,
        listOf("обновления", "версия", "updates", "version"),
    ),
    Diagnostics(
        SettingsPage.UpdatesHelp,
        listOf("диагностика", "логи", "проблема", "diagnostics", "logs", "report"),
    ),
    Experiments(
        SettingsPage.UpdatesHelp,
        listOf("эксперименты", "бета", "функции", "experiments", "beta", "features"),
    ),
}

/** One indexed settings row. [value] is the destination; [title] and [section] are already localized by the screen. */
internal data class SettingsSearchEntry<T>(
    val value: T,
    val title: String,
    val keywords: List<String> = emptyList(),
    val section: String = "",
)

/**
 * Case- and diacritic-insensitive settings search. Every word in [query] must match the title or a keyword. When a
 * query matches no row directly, it is matched against the hub name, so "Kommunikation" in German or "Données" in
 * French still finds the whole hub without adding every localized hub name as a keyword. A query may also
 * combine the hub and row names, but only when neither already provides a result.
 */
internal fun <T> filterSettingsSearch(
    entries: List<SettingsSearchEntry<T>>,
    query: String,
): List<SettingsSearchEntry<T>> {
    val terms = normalizeSettingsSearchText(query).split(' ').filter { it.isNotEmpty() }
    if (terms.isEmpty()) return entries
    fun matchesRow(entry: SettingsSearchEntry<T>, includeSection: Boolean): Boolean {
        val haystack = normalizeSettingsSearchText(
            buildString {
                append(entry.title)
                if (includeSection) {
                    append(' ')
                    append(entry.section)
                }
                entry.keywords.forEach { keyword ->
                    append(' ')
                    append(keyword)
                }
            }
        )
        return terms.all { term -> haystack.contains(term) }
    }

    val direct = entries.filter { matchesRow(it, includeSection = false) }
    if (direct.isNotEmpty()) return direct
    // Preserve the existing hub browsing behavior for pure hub names.
    val hub = entries.filter { entry ->
        val section = normalizeSettingsSearchText(entry.section)
        terms.all { term -> section.contains(term) }
    }
    if (hub.isNotEmpty()) return hub
    return entries.filter { matchesRow(it, includeSection = true) }
}

/**
 * Folds away accents, German ß and the Russian ё/е distinction, and treats punctuation as a word break so
 * "авто-загрузка" and "автозагрузка" both match. The function is pure and covered by JVM tests.
 */
internal fun normalizeSettingsSearchText(value: String): String {
    val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
    val withoutMarks = buildString(decomposed.length) {
        decomposed.forEach { character ->
            if (Character.getType(character) != Character.NON_SPACING_MARK.toInt()) append(character)
        }
    }
    return buildString(withoutMarks.length) {
        withoutMarks.lowercase(Locale.ROOT).forEach { character ->
            when {
                character == 'ß' -> append("ss")
                character == 'ё' -> append('е')
                character.isLetterOrDigit() -> append(character)
                else -> append(' ')
            }
        }
    }.trim().replace(WHITESPACE, " ")
}

private val WHITESPACE = Regex("\\s+")
