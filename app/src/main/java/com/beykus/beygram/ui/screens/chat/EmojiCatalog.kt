package com.beykus.beygram.ui.screens.chat

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.ui.graphics.vector.ImageVector
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.RecentEmojiHistory

/** How many recently used emoji the Emoji tab keeps. */
internal const val RECENT_EMOJI_LIMIT = 32

/** How many recently used custom emoji the dock keeps. */
internal const val RECENT_CUSTOM_EMOJI_LIMIT = 36

/** Id of the Recent section, whose emoji come from the stored list rather than from the catalog. */
internal const val RECENT_EMOJI_GROUP_ID = "recent"

/** One section of the Emoji tab: its header, its strip button and the emoji listed under it. */
internal data class EmojiGroup(
    val id: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val emoji: List<String>
)

/**
 * Standard Unicode emoji grouped like the system keyboards. Emoji are content rather than UI text, so they stay in code and
 * only the group titles are string resources. Skin-tone variants and emoji newer than Emoji 11 are left out, so every glyph
 * renders on the Android versions this app supports.
 */
internal object EmojiCatalog {
    val groups: List<EmojiGroup> = listOf(
        EmojiGroup(
            id = "smileys",
            titleRes = R.string.emoji_category_smileys,
            icon = Icons.Rounded.SentimentSatisfied,
            emoji = listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "🙃",
                "😉", "😊", "😇", "🥰", "😍", "🤩", "😘", "😋", "😜", "🤪",
                "😝", "🤑", "🤗", "🤭", "🤫", "🤔", "🤐", "🤨", "😐", "😑",
                "😶", "😏", "😒", "🙄", "😬", "😌", "😔", "😴", "😷", "🤒",
                "🤢", "🤮", "🥵", "🥶", "🥴", "😵", "🤯", "🤠", "🥳", "😎",
                "🤓", "🧐", "😕", "😟", "😮", "😲", "😳", "🥺", "😢", "😭",
                "😱", "😡", "😠", "🤬", "😈", "💀", "💩", "🤡", "👻", "👽",
                "👾", "🤖", "😺", "😸", "😹", "😻", "😼", "😿", "❤️", "🧡",
                "💛", "💚", "💙", "💜", "🖤", "💘", "💔", "💕", "👋", "🤚",
                "✋", "👌", "✌️", "🤞", "🤟", "🤘", "👍", "👎", "👏", "🙏",
                "👶", "🧒", "👨", "👩", "🧑", "👴", "👵", "🎅"
            )
        ),
        EmojiGroup(
            id = "animals",
            titleRes = R.string.emoji_category_animals,
            icon = Icons.Rounded.Pets,
            emoji = listOf(
                "🐵", "🐒", "🦍", "🐶", "🐕", "🐩", "🐺", "🦊", "🦝", "🐱",
                "🐈", "🦁", "🐯", "🐅", "🐆", "🐴", "🐎", "🦄", "🦓", "🦌",
                "🐮", "🐂", "🐷", "🐑", "🐐", "🐘", "🐭", "🐹", "🐰", "🐇",
                "🦔", "🐻", "🐨", "🐼", "🐔", "🐓", "🐣", "🐤", "🐥", "🐦",
                "🐧", "🦅", "🦆", "🦉", "🦜", "🦚", "🐸", "🐊", "🐢", "🦎",
                "🐍", "🐲", "🐉", "🦖", "🐳", "🐋", "🐬", "🐟", "🐠", "🐙",
                "🐌", "🦋", "🐛", "🐜", "🐝", "🐞", "💐", "🌸", "💮", "🌹",
                "🌺", "🌻", "🌼", "🌷", "🌱", "🌲", "🌳", "🌴", "🌵", "🌿",
                "🍀", "🍁", "🍄", "🌾"
            )
        ),
        EmojiGroup(
            id = "food",
            titleRes = R.string.emoji_category_food,
            icon = Icons.Rounded.Restaurant,
            emoji = listOf(
                "🍇", "🍈", "🍉", "🍊", "🍋", "🍌", "🍍", "🥭", "🍎", "🍏",
                "🍐", "🍑", "🍒", "🍓", "🥝", "🥥", "🍅", "🥑", "🍆", "🥔",
                "🥕", "🌽", "🥒", "🥬", "🥦", "🏺", "🥜", "🌰", "🍞",
                "🥐", "🥖", "🥨", "🥯", "🥞", "🍽️", "🧀", "🍖", "🍗", "🥩",
                "🥓", "🍔", "🍟", "🍕", "🌭", "🥪", "🌮", "🌯", "🥙", "🥣",
                "🥚", "🍳", "🥘", "🍲", "🥗", "🍿", "🌶️", "🧂", "🥫", "🍱",
                "🍘", "🍙", "🍚", "🍛", "🍜", "🍝", "🍠", "🍣", "🍤", "🍥",
                "🥮", "🍡", "🥟", "🥠", "🥡", "🦀", "🦞", "🦐", "🦑", "🍦",
                "🍧", "🍨", "🍩", "🍪", "🎂", "🍰", "🧁", "🥧", "🍫", "🍬",
                "🍭", "🍮", "🍯", "🍼", "🥛", "☕", "🍵", "🍶", "🍾", "🍷",
                "🍸", "🍹", "🍺", "🍻", "🥂", "🥃", "🥤",
                "🥢", "🍴", "🥄", "🔪"
            )
        ),
        EmojiGroup(
            id = "activity",
            titleRes = R.string.emoji_category_activity,
            icon = Icons.Rounded.SportsSoccer,
            emoji = listOf(
                "⚽", "🏀", "🏈", "⚾", "🥎", "🎾", "🏐", "🏉", "🥏", "🎱",
                "🏓", "🏸", "🏒", "🏑", "🥍", "🏏", "🥅", "⛳", "🏹", "🎣",
                "🏄", "🥊", "🥋", "🎽", "🛹", "🛷", "🥌", "🎿", "🏂", "🤼",
                "🤸", "🤺", "🤾", "🧘", "🏊", "🚣", "🧗", "🏇",
                "🏆", "🥇", "🥈", "🥉", "🏅", "🎫", "🎪", "🎭", "🎨", "🎬",
                "🎤", "🎧", "🎼", "🎹", "🥁", "🎷", "🎺", "🎸", "🎻", "🎲",
                "🎯", "🎳", "🎮", "🎰", "🧩"
            )
        ),
        EmojiGroup(
            id = "travel",
            titleRes = R.string.emoji_category_travel,
            icon = Icons.Rounded.DirectionsCar,
            emoji = listOf(
                "🚗", "🚕", "🚙", "🚌", "🚎", "🚓", "🚑", "🚒", "🚐", "🚚",
                "🚛", "🚜", "🛵", "🚲", "🛴", "🛶", "🚨", "🚔", "🚍", "🚘",
                "🚖", "🚡", "🚠", "🚟", "🚃", "🚋", "🚞", "🚝", "🚄", "🚅",
                "🚈", "🚂", "🚆", "🚇", "🚊", "🚉", "✈️", "🛫", "🛬", "💺",
                "🚀", "🛸", "🚁", "⛵", "🚤", "🚢", "⚓", "⛽", "🚧", "🚦",
                "🚥", "🚏", "🗿", "🗽", "🗼", "🏰", "🏯", "🎡", "🎢", "🎠",
                "⛲", "🌋", "🗻", "⛺", "🏠", "🏡", "🏢", "🏬", "🏣", "🏥",
                "🏦", "🏨", "🏪", "🏫", "🕌", "⛪", "🌅", "🎆", "🎇", "🌇"
            )
        ),
        EmojiGroup(
            id = "objects",
            titleRes = R.string.emoji_category_objects,
            icon = Icons.Rounded.Lightbulb,
            emoji = listOf(
                "⌚", "📱", "📲", "💻", "💽", "💾", "💿", "📀", "📷", "📸",
                "📹", "🎥", "📞", "📺", "📻", "📡", "⏰", "⏳", "⌛", "🔋",
                "🔌", "💡", "💸", "💵", "💴", "💶", "💷", "💰", "💳", "💎",
                "🧰", "🔧", "🔨", "🔩", "🧱", "💊", "💉", "🧷", "🧬", "🔬",
                "🔭", "🧪", "🧹", "🧺", "🧻", "🚽", "🚰", "🚿", "🛁", "🧼",
                "🧽", "🧴", "🔑", "🚪", "🛋️", "🛒", "🎁", "🎈", "🎀", "🎊",
                "🎉", "🎎", "🏮", "🎐", "🧧", "📩", "📨", "📧", "💌", "📥",
                "📤", "📦", "📪", "📫", "📬", "📮", "📜", "📃", "📄", "📑",
                "🧾", "📊", "📈", "📉", "📆", "📅", "📇", "📋", "📁", "📂",
                "📰", "📓", "📔", "📒", "📕", "📗", "📘", "📙", "📚", "📖",
                "🔖", "🔗", "📎", "📐", "📏", "🧮", "📌", "📍", "📝", "🔍"
            )
        ),
        EmojiGroup(
            id = "symbols",
            titleRes = R.string.emoji_category_symbols,
            icon = Icons.Rounded.StarOutline,
            emoji = listOf(
                "✨", "💫", "⭐", "🌟", "💥", "🔥", "💢", "💯", "✅", "❌",
                "❎", "➕", "➖", "➗", "❓", "❔", "❕", "❗", "‼️", "⁉️",
                "⚠️", "🚸", "⛔", "🔴", "🔵", "💠", "🔘", "🔳", "🔲", "🆗",
                "⚫", "⚪", "⬛", "🆒", "🆕", "🆓", "🆙", "🆘", "🆚", "🆎",
                "⬜", "🔶", "🔷", "🔸", "🔹", "🔺", "🔻", "0️⃣", "1️⃣", "2️⃣",
                "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣", "8️⃣", "9️⃣", "#️⃣", "➡️", "⬅️",
                "⬆️", "⬇️", "↗️", "↘️", "↙️", "↖️", "↕️", "↔️", "🔼", "🔽",
                "▶️", "⏸️", "⏹️", "⏩", "⏪", "🔀", "🔁", "🔄", "🔊", "🔇",
                "🔉", "🔔", "🔕", "📣", "📢", "💬", "💭", "🚫", "🚭", "🚷",
                "🔞", "♻️", "✔️", "✖️", "➰", "➿", "〰️"
            )
        ),
        EmojiGroup(
            id = "flags",
            titleRes = R.string.emoji_category_flags,
            icon = Icons.Rounded.Flag,
            emoji = listOf(
                "🏁", "🚩", "🇺🇸", "🇬🇧", "🇨🇦", "🇦🇺", "🇳🇿", "🇮🇪", "🇫🇷", "🇩🇪",
                "🇮🇹", "🇪🇸", "🇵🇹", "🇳🇱", "🇧🇪", "🇨🇭", "🇦🇹", "🇸🇪", "🇳🇴", "🇩🇰",
                "🇫🇮", "🇮🇸", "🇵🇱", "🇨🇿", "🇸🇰", "🇭🇺", "🇷🇴", "🇧🇬", "🇬🇷", "🇹🇷",
                "🇷🇺", "🇺🇦", "🇧🇾", "🇱🇹", "🇱🇻", "🇪🇪", "🇲🇩", "🇬🇪", "🇦🇲", "🇦🇿",
                "🇰🇿", "🇺🇿", "🇨🇳", "🇯🇵", "🇰🇷", "🇹🇼", "🇭🇰", "🇮🇳", "🇵🇰", "🇧🇩",
                "🇹🇭", "🇻🇳", "🇵🇭", "🇮🇩", "🇲🇾", "🇸🇬", "🇦🇪", "🇸🇦", "🇮🇱", "🇪🇬",
                "🇿🇦", "🇳🇬", "🇰🇪", "🇲🇦", "🇧🇷", "🇦🇷", "🇲🇽", "🇨🇴", "🇨🇱", "🇵🇪",
                "🇪🇺", "🇺🇳"
            )
        )
    )

    /** Keep an empty recent section when it provides the history action. */
    fun withRecent(recent: List<String>, showEmpty: Boolean = false): List<EmojiGroup> {
        if (recent.isEmpty() && !showEmpty) return groups
        return listOf(EmojiGroup(RECENT_EMOJI_GROUP_ID, R.string.emoji_category_recent, Icons.Rounded.History, recent)) + groups
    }
}

/** Puts [emoji] first, drops its older copy and keeps only [RECENT_EMOJI_LIMIT] entries. */
internal fun List<String>.withRecentEmoji(emoji: String): List<String> =
    (listOf(emoji) + filterNot { it == emoji }).take(RECENT_EMOJI_LIMIT)

/** Unicode and custom recents belong to the account that selected or restored them. */
internal class RecentEmojiStore(context: Context, private val accountId: String) {
    private val recentKey = "recent_$accountId"
    private val customKey = "custom_recent_$accountId"
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun peekUnicode(): List<String>? = unicodeCache[accountId]

    fun peekCustom(): List<Long>? = customCache[accountId]

    suspend fun warmUp(): Pair<List<String>, List<Long>> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        load() to loadCustom()
    }

    fun load(): List<String> = unicodeCache.computeIfAbsent(accountId) {
        migrateLegacyIfNeeded()
        try {
            preferences.getString(recentKey, null).orEmpty()
                .split(SEPARATOR)
                .filter { it.isNotEmpty() }
                .distinct()
                .take(RECENT_EMOJI_LIMIT)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadCustom(): List<Long> = customCache.computeIfAbsent(accountId) {
        try {
            preferences.getString(customKey, null).orEmpty()
                .split(SEPARATOR)
                .mapNotNull { it.toLongOrNull()?.takeIf { id -> id > 0L } }
                .distinct()
                .take(RECENT_CUSTOM_EMOJI_LIMIT)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Stores [emoji] as the newest entry and returns the updated list so the picker can show it at once. */
    fun record(emoji: String): List<String> {
        val updated = load().withRecentEmoji(emoji)
        unicodeCache[accountId] = updated
        persist(recentKey, updated.joinToString(SEPARATOR))
        return updated
    }

    fun recordCustom(customEmojiId: Long): List<Long> {
        if (customEmojiId <= 0L) return loadCustom()
        val updated = (listOf(customEmojiId) + loadCustom().filterNot { it == customEmojiId })
            .take(RECENT_CUSTOM_EMOJI_LIMIT)
        customCache[accountId] = updated
        persist(customKey, updated.joinToString(SEPARATOR))
        return updated
    }

    /**
     * Snapshot of the current clear boundary. A recovery keeps it and passes it back to [mergeRecovered], so a result
     * requested before an explicit clear cannot land after it or after a newer explicit import.
     */
    fun beginRestore(): Long = restoreEpoch(accountId).get()

    /**
     * Local choices stay first, including those made while the explicit history request was in flight. A result from
     * before the last explicit clear is stale and must not resurrect the cleared entries.
     */
    fun mergeRecovered(history: RecentEmojiHistory, restoreToken: Long): Pair<List<String>, List<Long>>? {
        if (restoreToken != restoreEpoch(accountId).get()) return null
        val unicode = (load() + history.unicode).distinct().take(RECENT_EMOJI_LIMIT)
        val custom = (loadCustom() + history.customEmojiIds.filter { it > 0L }).distinct().take(RECENT_CUSTOM_EMOJI_LIMIT)
        return saveBoth(unicode, custom)
    }

    fun clearAll(): Pair<List<String>, List<Long>> {
        restoreEpoch(accountId).incrementAndGet()
        return saveBoth(emptyList(), emptyList())
    }

    private fun saveBoth(unicode: List<String>, custom: List<Long>): Pair<List<String>, List<Long>> {
        unicodeCache[accountId] = unicode
        customCache[accountId] = custom
        preferences.edit()
            .putString(recentKey, unicode.joinToString(SEPARATOR))
            .putString(customKey, custom.joinToString(SEPARATOR))
            .apply()
        return unicode to custom
    }

    private fun migrateLegacyIfNeeded() {
        if (accountId != LEGACY_ACCOUNT_ID || preferences.contains(recentKey)) return
        val legacyValue = runCatching { preferences.getString(LEGACY_RECENT_KEY, null) }.getOrNull() ?: return
        runCatching {
            preferences.edit()
                .putString(recentKey, legacyValue)
                .remove(LEGACY_RECENT_KEY)
                .apply()
        }
    }

    private fun persist(key: String, value: String) {
        try {
            preferences.edit().putString(key, value).apply()
        } catch (_: Exception) {
            // The list still shows for this session when the preference cannot be written.
        }
    }

    companion object {
        private const val PREFERENCES = "emoji_panel"
        private const val SEPARATOR = ","
        private const val LEGACY_ACCOUNT_ID = "legacy"
        private const val LEGACY_RECENT_KEY = "recent"
        private val unicodeCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
        private val customCache = java.util.concurrent.ConcurrentHashMap<String, List<Long>>()
        private val restoreEpochs = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong>()

        private fun restoreEpoch(accountId: String): java.util.concurrent.atomic.AtomicLong =
            restoreEpochs.computeIfAbsent(accountId) { java.util.concurrent.atomic.AtomicLong() }

        fun clearAccount(context: Context, accountId: String) {
            unicodeCache.remove(accountId)
            customCache.remove(accountId)
            restoreEpoch(accountId).incrementAndGet()
            val prefs = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            prefs.edit().apply {
                remove("recent_$accountId")
                remove("custom_recent_$accountId")
                remove("restore_done_$accountId")
                remove("restore_suppressed_$accountId")
                remove("restore_attempt_$accountId")
                if (accountId == LEGACY_ACCOUNT_ID) remove(LEGACY_RECENT_KEY)
            }.apply()
        }

        internal fun clearMemoryCache() {
            unicodeCache.clear()
            customCache.clear()
            restoreEpochs.clear()
        }
    }
}
