package com.beykus.beygram.domain.model

import com.beykus.beygram.domain.UiText

data class AvatarPhoto(val smallFileId: Int, val bigFileId: Int, val photoId: Long = 0L)

enum class ProfileKind { Person, Bot, Group, Channel, Secret }

/** Присутствие пользователя из TDLib; текст подбирает интерфейс по ключам. */
sealed interface ProfilePresence {
    data object Bot : ProfilePresence
    data object DeletedAccount : ProfilePresence
    data object Online : ProfilePresence
    /** Был(а) в сети в [wasOnlineMillis]; текст строит интерфейс по настройке и текущему времени, поэтому здесь только момент. */
    data class LastSeen(val wasOnlineMillis: Long) : ProfilePresence
    data object Recently : ProfilePresence
    data object LastWeek : ProfilePresence
    data object LastMonth : ProfilePresence
    data object LongAgo : ProfilePresence
}

/** День рождения из TDLib; год неизвестен, если аккаунт его не указал. */
data class ProfileBirthday(val day: Int, val month: Int, val year: Int?)

enum class ProfileMemberRole { Owner, Admin, Member }

/**
 * Участник группы или канала. [tag] — тег участника; у владельца и администратора без тега здесь их звание.
 * [online] известен только для тех, кого TDLib уже прислал; у ботов он всегда false.
 */
data class ProfileMember(
    val userId: Long,
    val name: String,
    val role: ProfileMemberRole,
    val online: Boolean,
    val isBot: Boolean,
    val tag: String,
    val photo: AvatarPhoto?,
    val avatarColorArgb: Long,
    val accentColor: PeerAccentColor? = null
) {
    val initials: String get() = initialsOf(name)
}

/**
 * Страница участников. [fetched] — сколько записей TDLib вернул до фильтрации: именно он двигает смещение следующей страницы,
 * потому что часть записей (чаты, недоступные пользователи) в [members] не попадает.
 */
data class ChatMembersPage(val total: Int, val members: List<ProfileMember>, val fetched: Int)

/** Владелец или администратор группы/канала; роль берётся из статуса участника в TDLib. */
data class ProfileAdmin(val userId: Long, val name: String, val isOwner: Boolean, val customTitle: String)

/** Число сообщений с медиа, файлами, ссылками, голосовыми и музыкой в чате; null, если TDLib не ответил по этому типу. */
data class SharedCounts(val media: Int?, val files: Int?, val links: Int?, val voice: Int?, val music: Int? = null)

/** Real TDLib profile cover palette (from `ProfileAccentColors` or `UpgradedGiftColors`). */
data class ProfileAccentTheme(
    val lightBackground: List<Int> = emptyList(),
    val darkBackground: List<Int> = emptyList(),
    val lightPalette: List<Int> = emptyList(),
    val darkPalette: List<Int> = emptyList()
)

data class ProfileInfo(
    val id: Long,
    val title: String,
    val kind: ProfileKind = ProfileKind.Person,
    val photo: AvatarPhoto? = null,
    val firstName: String = "",
    val lastName: String = "",
    val username: String = "",
    val usernames: List<String> = emptyList(),
    val phone: String = "",
    val bio: String = "",
    val birthday: ProfileBirthday? = null,
    /** Адрес бизнес-аккаунта из TDLib; у обычных аккаунтов пусто. */
    val address: String = "",
    /** Число общих групп с собеседником; null, если их нет или это свой профиль. */
    val commonGroupCount: Int? = null,
    val status: ProfilePresence? = null,
    val memberCount: Int? = null,
    /** Участники, онлайн прямо сейчас; TDLib присылает число только для открытого чата. */
    val onlineMemberCount: Int? = null,
    val administratorCount: Int? = null,
    /** Основная ссылка-приглашение; TDLib отдаёт её не всем, поэтому может быть пусто. */
    val inviteLink: String = "",
    val sharedCounts: SharedCounts? = null,
    val administrators: List<ProfileAdmin> = emptyList(),
    /** Первые участники для предпросмотра; полный список открывается отдельным экраном. */
    val memberPreview: List<ProfileMember> = emptyList(),
    /** TDLib разрешает получать список участников: у каналов это часто запрещено. */
    val canListMembers: Boolean = false,
    /** Что текущий аккаунт может менять в этой группе или канале; null для личных чатов. */
    val groupAdmin: GroupAdminRights? = null,
    /** TDLib's supergroupFullInfo.canGetStatistics: owner/admin with the server-side statistics right. */
    val canViewStatistics: Boolean = false,
    val isSelf: Boolean = false,
    val isPremium: Boolean = false,
    val isVerified: Boolean = false,
    /** Telegram's personal profile channel, present on the user's own or another person's profile. */
    val personalChatId: Long = 0L,
    val personalChatTitle: String = "",
    /** TDLib's main block list contains this user; the profile menu must offer Unblock, not Block. */
    val isBlocked: Boolean = false,
    /** Profile music from TDLib, in the owner's order; empty when hidden by privacy, absent, or for groups and channels. */
    val profileAudios: List<ProfileAudio> = emptyList(),
    /** Real TDLib profile cover palette; null when the profile uses the default theme accent. */
    val profileAccentTheme: ProfileAccentTheme? = null,
    /**
     * Custom emoji pattern id for the profile background when provided by TDLib; 0 when absent.
     * Not read by any screen yet: kept on purpose for Profile C, do not remove.
     */
    val profileBackgroundCustomEmojiId: Long = 0L,
    /** Upgraded gift id when the user's emoji status is an upgraded collectible gift. */
    val emojiStatusUpgradedGiftId: Long? = null,
    /** Active collectible usernames are marked using explicit TDLib metadata. */
    val collectibleUsernames: List<String> = emptyList(),
    /** Published business schedule in the business time zone; null when unavailable. */
    val businessHours: ProfileBusinessHours? = null,
    /** A cached chat shell or a user loaded before GetMe is not evidence that the peer is someone else. */
    val ownIdentityKnown: Boolean = false,
) {
    val initials: String get() = initialsOf(title)
}

/**
 * Statistics for supergroups is server-gated by TDLib's canGetStatistics. Basic groups also use
 * [ProfileKind.Group], but never receive the flag, so they stay excluded.
 */
internal fun canOpenGroupStatistics(info: ProfileInfo?): Boolean =
    info != null && info.kind == ProfileKind.Group && info.canViewStatistics

data class ProfileState(val info: ProfileInfo? = null, val isLoading: Boolean = false, val error: UiText? = null)

data class ProfileEdit(val firstName: String, val lastName: String, val username: String, val bio: String)

/** Инициалы для аватара без фото: первые буквы первых двух слов. Общие для контактов, звонков и профилей. */
internal fun initialsOf(name: String): String = name.trim().split(Regex("\\s+"))
    .filter { it.isNotEmpty() }
    .take(2)
    .joinToString("") { it.first().uppercaseChar().toString() }
