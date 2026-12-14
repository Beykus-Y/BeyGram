package com.beykus.beygram.data.tdlib

import com.beykus.beygram.R
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.UserMessageException
import com.beykus.beygram.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** TDLib objects stay behind this lock; UI observes immutable domain snapshots. */
internal class TdProfiles(private val client: () -> Client, private val files: MediaFileStore) {
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val chats = mutableMapOf<Long, TdApi.Chat>()
    private val users = mutableMapOf<Long, TdApi.User>()
    private val peerColors = TdPeerColors()

    fun accentForColorId(accentColorId: Int): PeerAccentColor? = synchronized(lock) { peerColors.accent(accentColorId) }

    fun accentForUser(userId: Long): PeerAccentColor? = synchronized(lock) {
        users[userId]?.let { peerColors.accent(it.accentColorId) }
    }

    fun accentForChat(chatId: Long): PeerAccentColor? = synchronized(lock) {
        chats[chatId]?.let { peerColors.accent(it.accentColorId) }
    }

    fun observeGroupAuthor(userId: Long, senderChatId: Long): Flow<GroupAuthorAppearance?> = peerColors.revision
        .map {
            synchronized(lock) {
                if (senderChatId != 0L) {
                    chats[senderChatId]?.let { chat ->
                        GroupAuthorAppearance(peerColors.accent(chat.accentColorId), groupAuthorEmojiStatus(chat.emojiStatus))
                    }
                } else {
                    users[userId]?.let { user ->
                        GroupAuthorAppearance(peerColors.accent(user.accentColorId), groupAuthorEmojiStatus(user.emojiStatus))
                    }
                }
            }
        }
        .distinctUntilChanged()

    private fun putUser(user: TdApi.User) {
        val previous = users.put(user.id, user)
        if (previous?.accentColorId != user.accentColorId ||
            groupAuthorEmojiStatus(previous?.emojiStatus) != groupAuthorEmojiStatus(user.emojiStatus)
        ) peerColors.userAppearanceChanged()
    }

    private val userFull = mutableMapOf<Long, TdApi.UserFullInfo>()
    private val profileAudios = mutableMapOf<Long, List<ProfileAudio>>()
    /** Orders the answers about a user's profile music, so an answer that arrives late cannot put back an older list. */
    private val profileAudioAnswers = NewestAnswers<Long>()
    private val groups = mutableMapOf<Long, TdApi.BasicGroup>()
    private val groupFull = mutableMapOf<Long, TdApi.BasicGroupFullInfo>()
    private val supers = mutableMapOf<Long, TdApi.Supergroup>()
    private val superFull = mutableMapOf<Long, TdApi.SupergroupFullInfo>()
    private val onlineCounts = mutableMapOf<Long, Int>()
    private val sharedCounts = mutableMapOf<Long, SharedCounts>()
    private val chatAdmins = mutableMapOf<Long, List<ProfileAdmin>>()
    private val chatMemberPreview = mutableMapOf<Long, List<ProfileMember>>()
    private val typingBy = mutableMapOf<Long, MutableMap<String, Typist>>()
    private val typingFlows = ConcurrentHashMap<Long, MutableStateFlow<List<String>>>()
    private val details = ConcurrentHashMap<Long, MutableStateFlow<ProfileState>>()
    private var myId = 0L
    private val _me = MutableStateFlow(ProfileState())
    val me = _me.asStateFlow()
    private val _bioLimit = MutableStateFlow(70)
    val bioLimit = _bioLimit.asStateFlow()
    fun rememberServiceUser(user: TdApi.User) = synchronized(lock) {
        putUser(user)
        publish()
    }

    /** Seeds the signed-in user (including Premium) from GetMe, so UpdateUser can keep it current. */
    fun rememberMe(user: TdApi.User) = synchronized(lock) {
        myId = user.id
        putUser(user)
        publish()
    }
    /** Whether TDLib reports this user as a deleted Telegram account. */
    fun isDeletedUser(userId: Long): Boolean = synchronized(lock) { users[userId]?.type is TdApi.UserTypeDeleted }

    fun senderName(sender: TdApi.MessageSender?): String = synchronized(lock) {
        when (sender) {
            is TdApi.MessageSenderUser -> users[sender.userId]?.let { listOf(it.firstName, it.lastName).filter { name -> !name.isNullOrBlank() }.joinToString(" ") }.orEmpty()
            is TdApi.MessageSenderChat -> chats[sender.chatId]?.title.orEmpty()
            else -> ""
        }
    }

    fun reactionParticipant(sender: TdApi.MessageSender): ReactionParticipant? = synchronized(lock) {
        when (sender) {
            is TdApi.MessageSenderUser -> {
                val user = users[sender.userId]
                ReactionParticipant(
                    key = "user:${sender.userId}",
                    name = senderName(sender),
                    photo = user?.profilePhoto?.let { photo(it.small, it.big) },
                    accessibleUserId = sender.userId.takeIf { user?.haveAccess == true && user.type !is TdApi.UserTypeDeleted }
                )
            }
            is TdApi.MessageSenderChat -> ReactionParticipant(
                key = "chat:${sender.chatId}", name = senderName(sender), photo = photo(chats[sender.chatId]?.photo)
            )
            else -> null
        }
    }

    fun photo(photo: TdApi.ChatPhotoInfo?): AvatarPhoto? = photo?.let { photo(it.small, it.big) }
    fun photo(small: TdApi.File, big: TdApi.File): AvatarPhoto {
        files.register(small.toMediaFileState()); files.register(big.toMediaFileState())
        return AvatarPhoto(small.id, big.id)
    }
    /** Фото из полной информации о группе: TDLib отдаёт набор размеров, а не готовую пару файлов. */
    fun avatar(photo: TdApi.ChatPhoto?): AvatarPhoto? {
        val sizes = photo?.sizes.orEmpty()
            .filter { it.photo != null && it.photo.id > 0 }
            .sortedBy { it.width.toLong() * it.height }
        val small = sizes.firstOrNull()?.photo ?: return null
        val big = sizes.lastOrNull()?.photo ?: small
        files.register(small.toMediaFileState()); files.register(big.toMediaFileState())
        return AvatarPhoto(small.id, big.id)
    }
    /** Идентификатор подписанного аккаунта; первый запрос при необходимости загружает GetMe. */
    internal suspend fun myUserId(): Long {
        synchronized(lock) { myId }.takeIf { it > 0L }?.let { return it }
        val me = request(TdApi.GetMe())
        synchronized(lock) {
            myId = me.id
            putUser(me)
            publish()
        }
        return me.id
    }
    /** Догружает отсутствующих пользователей параллельно: страница участников не должна ждать их по одному. */
    internal suspend fun resolveUsers(ids: Collection<Long>): Map<Long, TdApi.User> {
        val unique = ids.distinct().filter { it > 0L }
        val missing = unique.filter { synchronized(lock) { users[it] } == null }
        if (missing.isNotEmpty()) coroutineScope { missing.map { id -> async { fetchUser(id) } }.awaitAll() }
        return synchronized(lock) { unique.mapNotNull { id -> users[id]?.let { id to it } }.toMap() }
    }
    fun putChat(chat: TdApi.Chat) = synchronized(lock) {
        val previous = chats.put(chat.id, chat)
        if (previous?.accentColorId != chat.accentColorId ||
            groupAuthorEmojiStatus(previous?.emojiStatus) != groupAuthorEmojiStatus(chat.emojiStatus)
        ) peerColors.userAppearanceChanged()
        publish()
    }
    fun chat(chatId: Long): TdApi.Chat? = synchronized(lock) { chats[chatId] }
    /** Uses the group membership status cached with the chat, so a chat whose group is not known yet keeps its composer. */
    fun canPost(chat: TdApi.Chat): Boolean = synchronized(lock) {
        val status = when (val type = chat.type) {
            is TdApi.ChatTypeSupergroup -> supers[type.supergroupId]?.status
            is TdApi.ChatTypeBasicGroup -> groups[type.basicGroupId]?.status
            else -> null
        }
        chat.canPostMessages(status)
    }
    /**
     * Polls are available in groups/channels with the poll right, in Saved Messages and in private bot chats. Telegram
     * rejects polls in ordinary private chats, so the composer must not offer them there.
     */
    fun canSendPolls(chat: TdApi.Chat): Boolean = synchronized(lock) {
        when (val type = chat.type) {
            is TdApi.ChatTypeSecret -> false
            is TdApi.ChatTypePrivate -> isSelf(type.userId) || users[type.userId]?.type is TdApi.UserTypeBot
            is TdApi.ChatTypeBasicGroup -> chat.canSendPolls(groups[type.basicGroupId]?.status)
            is TdApi.ChatTypeSupergroup -> {
                val supergroup = supers[type.supergroupId]
                supergroup?.isDirectMessagesGroup != true && chat.canSendPolls(supergroup?.status)
            }
            else -> false
        }
    }
    fun canSuggestStickers(chat: TdApi.Chat): Boolean = synchronized(lock) {
        if (chat.hasProtectedContent) return@synchronized false
        val status = when (val type = chat.type) {
            is TdApi.ChatTypePrivate -> return@synchronized true
            is TdApi.ChatTypeBasicGroup -> groups[type.basicGroupId]?.status
            is TdApi.ChatTypeSupergroup -> supers[type.supergroupId]?.status
            else -> null
        }
        when (status) {
            is TdApi.ChatMemberStatusCreator, is TdApi.ChatMemberStatusAdministrator -> chat.canPostMessages(status)
            is TdApi.ChatMemberStatusMember -> chat.canPostMessages(status) && chat.permissions?.canSendOtherMessages == true
            is TdApi.ChatMemberStatusRestricted -> chat.canPostMessages(status) && status.permissions?.canSendOtherMessages == true
            else -> false
        }
    }

    /** Owner/administrator membership is separate from the posting right: some admins only moderate or manage settings. */
    fun isChannelAdministrator(chat: TdApi.Chat): Boolean = synchronized(lock) {
        val supergroupId = (chat.type as? TdApi.ChatTypeSupergroup)?.supergroupId ?: return@synchronized false
        val status = supers[supergroupId]?.status
        status is TdApi.ChatMemberStatusCreator || status is TdApi.ChatMemberStatusAdministrator
    }
    /** The forum flag is part of the cached supergroup, so the chat list learns it without another request. */
    fun isForum(chat: TdApi.Chat): Boolean = synchronized(lock) {
        val supergroupId = (chat.type as? TdApi.ChatTypeSupergroup)?.supergroupId ?: return@synchronized false
        supers[supergroupId]?.isForum == true
    }
    fun observe(chatId: Long): StateFlow<ProfileState> = synchronized(lock) {
        details.getOrPut(chatId) { MutableStateFlow(ProfileState(info = chatInfo(chatId))) }.asStateFlow()
    }
    /** Names of people typing in the chat now. The same flow instance comes back on every call, so collectors are not restarted. */
    fun observeTyping(chatId: Long): StateFlow<List<String>> = typingFlow(chatId)
    private fun typingFlow(chatId: Long): MutableStateFlow<List<String>> = typingFlows.getOrPut(chatId) { MutableStateFlow(emptyList()) }
    fun handle(update: TdApi.Object) = synchronized(lock) {
        when (update) {
            is TdApi.UpdateUser -> putUser(update.user)
            is TdApi.UpdateAccentColors -> { peerColors.update(update); return@synchronized }
            is TdApi.UpdateProfileAccentColors -> { peerColors.updateProfiles(update); return@synchronized }
            is TdApi.UpdateChatAccentColors -> {
                chats[update.chatId]?.let { chat ->
                    if (chat.accentColorId != update.accentColorId) {
                        chat.accentColorId = update.accentColorId
                        peerColors.userAppearanceChanged()
                    }
                    chat.profileAccentColorId = update.profileAccentColorId
                }
                return@synchronized
            }
            is TdApi.UpdateChatEmojiStatus -> {
                chats[update.chatId]?.let { chat ->
                    if (groupAuthorEmojiStatus(chat.emojiStatus) != groupAuthorEmojiStatus(update.emojiStatus)) {
                        chat.emojiStatus = update.emojiStatus
                        peerColors.userAppearanceChanged()
                    }
                }
                return@synchronized
            }
            is TdApi.UpdateUserStatus -> users[update.userId]?.status = update.status
            is TdApi.UpdateUserFullInfo -> userFull[update.userId] = update.userFullInfo
            is TdApi.UpdateBasicGroup -> groups[update.basicGroup.id] = update.basicGroup
            is TdApi.UpdateBasicGroupFullInfo -> groupFull[update.basicGroupId] = update.basicGroupFullInfo
            is TdApi.UpdateSupergroup -> supers[update.supergroup.id] = update.supergroup
            is TdApi.UpdateSupergroupFullInfo -> superFull[update.supergroupId] = update.supergroupFullInfo
            is TdApi.UpdateChatPhoto -> chats[update.chatId]?.photo = update.photo
            is TdApi.UpdateChatTitle -> chats[update.chatId]?.title = update.title
            is TdApi.UpdateChatPermissions -> chats[update.chatId]?.permissions = update.permissions
            is TdApi.UpdateChatOnlineMemberCount -> onlineCounts[update.chatId] = update.onlineMemberCount
            is TdApi.UpdateChatAction -> { updateTyping(update); return@synchronized }
            is TdApi.UpdateOption -> if (update.name == "bio_length_max") (update.value as? TdApi.OptionValueInteger)?.let { _bioLimit.value = it.value.toInt().coerceIn(1, 4096) }
            else -> return@synchronized
        }
        publish()
    }

    /** Личный чат с самим собой, «Избранное», имеет id аккаунта; до загрузки GetMe ни один чат не считается своим. */
    fun isSelf(userId: Long): Boolean = userId != 0L && userId == myId

    fun refreshMe() {
        synchronized(lock) { if (_me.value.isLoading) return; _me.value = _me.value.copy(isLoading = true, error = null) }
        scope.launch {
            val result = runCatching { withTimeout(25_000) {
                val user = request(TdApi.GetMe())
                synchronized(lock) { myId = user.id; putUser(user); publish() }
                val full = request(TdApi.GetUserFullInfo(user.id))
                synchronized(lock) { userFull[user.id] = full; publish() }
                loadPersonalChatIfPresent(full.personalChatId)
                loadProfileAudiosQuietly(user.id)
                val option = request(TdApi.GetOption("bio_length_max"))
                if (option is TdApi.OptionValueInteger) _bioLimit.value = option.value.toInt().coerceIn(1, 4096)
            } }
            synchronized(lock) { _me.value = _me.value.copy(isLoading = false, error = result.exceptionOrNull()?.profileError()) }
        }
    }

    fun refreshChat(chatId: Long) {
        val state = synchronized(lock) {
            val state = details.getOrPut(chatId) { MutableStateFlow(ProfileState(info = chatInfo(chatId))) }
            if (state.value.isLoading) return
            state.value = state.value.copy(isLoading = true, error = null)
            state
        }
        scope.launch {
            val result = runCatching { withTimeout(25_000) {
                val chat = request(TdApi.GetChat(chatId))
                putChat(chat)
                when (val type = chat.type) {
                    is TdApi.ChatTypePrivate -> loadUser(type.userId)
                    is TdApi.ChatTypeSecret -> loadUser(type.userId)
                    is TdApi.ChatTypeBasicGroup -> {
                        val group = request(TdApi.GetBasicGroup(type.basicGroupId))
                        val full = request(TdApi.GetBasicGroupFullInfo(type.basicGroupId))
                        synchronized(lock) { groups[group.id] = group; groupFull[group.id] = full }
                    }
                    is TdApi.ChatTypeSupergroup -> {
                        val group = request(TdApi.GetSupergroup(type.supergroupId))
                        val full = request(TdApi.GetSupergroupFullInfo(type.supergroupId))
                        synchronized(lock) { supers[group.id] = group; superFull[group.id] = full }
                    }
                }
            } }
            synchronized(lock) { publish(); state.value = state.value.copy(isLoading = false, error = result.exceptionOrNull()?.profileError()) }
            // Счётчики не входят в общий таймаут: медленный подсчёт не должен показать ошибку загрузки профиля.
            scope.launch {
                val counts = runCatching { withTimeout(25_000) { loadSharedCounts(chatId) } }.getOrNull() ?: return@launch
                synchronized(lock) { sharedCounts[chatId] = counts; publish() }
            }
            scope.launch {
                val admins = runCatching { withTimeout(25_000) { loadAdministrators(chatId) } }.getOrNull() ?: return@launch
                synchronized(lock) { chatAdmins[chatId] = admins; publish() }
            }
            scope.launch {
                if (synchronized(lock) { chatProfile(chatId)?.canListMembers } != true) return@launch
                val page = runCatching { withTimeout(25_000) { loadMembers(chatId, 0, PREVIEW_MEMBERS) } }.getOrNull() ?: return@launch
                synchronized(lock) { chatMemberPreview[chatId] = page.members; publish() }
            }
        }
    }
    /** Владелец и администраторы групп и каналов. Личным чатам TDLib их не отдаёт, поэтому запрос не отправляем. */
    private suspend fun loadAdministrators(chatId: Long): List<ProfileAdmin> {
        val type = synchronized(lock) { chats[chatId]?.type }
        if (type == null || type is TdApi.ChatTypePrivate || type is TdApi.ChatTypeSecret) return emptyList()
        val admins = request(TdApi.GetChatAdministrators(chatId)).administrators.take(MAX_ADMINS)
        return admins.mapNotNull { admin ->
            val user = synchronized(lock) { users[admin.userId] } ?: fetchUser(admin.userId) ?: return@mapNotNull null
            ProfileAdmin(
                userId = admin.userId, name = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" "),
                isOwner = admin.isOwner, customTitle = admin.customTitle.orEmpty()
            )
        }
    }
    /** Страница участников для экрана списка; у обычной группы TDLib отдаёт список целиком, поэтому страница режется локально. */
    suspend fun loadMembers(chatId: Long, offset: Int, limit: Int): ChatMembersPage = withTimeout(25_000) {
        val (total, raw) = fetchMembers(chatId, offset, limit)
        // Незнакомых пользователей догружаем параллельно: страница до 50 записей не должна тянуть их по одной.
        val missing = raw.mapNotNull { (it.memberId as? TdApi.MessageSenderUser)?.userId }.distinct()
            .filter { id -> synchronized(lock) { users[id] } == null }
        coroutineScope { missing.map { id -> async { fetchUser(id) } }.awaitAll() }
        // Звания администраторов TDLib отдаёт отдельным списком: запрашиваем его, только если в странице есть владелец или админ без тега.
        val titles = if (raw.any { it.tag.isNullOrBlank() && it.status.isStaff() }) adminTitles(chatId) else emptyMap()
        ChatMembersPage(total, raw.mapNotNull { member ->
            val id = (member.memberId as? TdApi.MessageSenderUser)?.userId ?: return@mapNotNull null
            val user = synchronized(lock) { users[id] } ?: return@mapNotNull null
            val isBot = user.type is TdApi.UserTypeBot
            ProfileMember(
                userId = id,
                name = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" "),
                role = when (member.status) {
                    is TdApi.ChatMemberStatusCreator -> ProfileMemberRole.Owner
                    is TdApi.ChatMemberStatusAdministrator -> ProfileMemberRole.Admin
                    else -> ProfileMemberRole.Member
                },
                // TDLib может присылать ботам статус «в сети», но в списке их показываем как ботов.
                online = !isBot && (user.status as? TdApi.UserStatusOnline)?.let { it.expires > System.currentTimeMillis() / 1000 } == true,
                isBot = isBot,
                tag = member.tag.orEmpty().ifBlank { titles[id].orEmpty() },
                photo = user.profilePhoto?.let { photo(it.small, it.big) },
                avatarColorArgb = id.stableColor(),
                accentColor = synchronized(lock) { peerColors.accent(user.accentColorId) }
            )
        }, fetched = raw.size)
    }
    /** Звания администраторов по id. Сбой не срывает страницу: тогда у администратора останется роль. */
    private suspend fun adminTitles(chatId: Long): Map<Long, String> = try {
        request(TdApi.GetChatAdministrators(chatId)).administrators
            .filter { !it.customTitle.isNullOrBlank() }
            .associate { it.userId to it.customTitle.orEmpty() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        emptyMap()
    }
    private suspend fun fetchMembers(chatId: Long, offset: Int, limit: Int): Pair<Int, List<TdApi.ChatMember>> {
        return when (val type = synchronized(lock) { chats[chatId]?.type }) {
            is TdApi.ChatTypeSupergroup -> request(TdApi.GetSupergroupMembers(type.supergroupId, TdApi.SupergroupMembersFilterRecent(), offset, limit))
                .let { it.totalCount to it.members.toList() }
            is TdApi.ChatTypeBasicGroup -> {
                val full = synchronized(lock) { groupFull[type.basicGroupId] }
                    ?: request(TdApi.GetBasicGroupFullInfo(type.basicGroupId)).also { loaded -> synchronized(lock) { groupFull[type.basicGroupId] = loaded } }
                val all = full.members.toList()
                all.size to all.drop(offset).take(limit)
            }
            else -> throw UserMessageException(UiText.Res(R.string.profile_members_load_failed))
        }
    }
    private suspend fun fetchUser(id: Long): TdApi.User? = try {
        request(TdApi.GetUser(id)).also { user -> synchronized(lock) { putUser(user) } }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        null
    }
    private suspend fun loadUser(id: Long) {
        val user = request(TdApi.GetUser(id))
        synchronized(lock) { putUser(user); publish() }
        val full = request(TdApi.GetUserFullInfo(id))
        synchronized(lock) { userFull[id] = full }
        loadPersonalChatIfPresent(full.personalChatId)
        loadProfileAudiosQuietly(id)
    }

    /** Missing/hidden linked channels are optional profile content and must not fail the profile refresh. */
    private suspend fun loadPersonalChatIfPresent(chatId: Long) {
        if (chatId <= 0L) return
        val chat = try { request(TdApi.GetChat(chatId)) } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { return }
        synchronized(lock) { chats[chat.id] = chat; publish() }
    }

    /** The gallery can only fetch what the server permits; notably personal/public photos are not in history. */
    suspend fun loadProfilePhotos(profileId: Long, offset: Int, limit: Int): Result<ProfilePhotosPage> {
        return try {
            // Users and private chats have positive ids; groups and channels have negative chat ids.
            require(profileId != 0L && offset >= 0 && limit in 1..100)
            val type = synchronized(lock) {
                when {
                    profileId == myId -> Pair(myId, null)
                    else -> when (val chatType = chats[profileId]?.type) {
                        is TdApi.ChatTypePrivate -> Pair(chatType.userId, null)
                        is TdApi.ChatTypeSecret -> Pair(chatType.userId, null)
                        else -> Pair(0L, chatType)
                    }
                }
            }
            val page = withTimeout(25_000) {
                if (type.first > 0) {
                    val raw = request(TdApi.GetUserProfilePhotos(type.first, offset, limit))
                    val records = raw.photos.orEmpty().toList()
                    // Full user info can contain the animated variant of the currently visible avatar.
                    // The history endpoint omits some personal/public avatars, so include only data TDLib
                    // has actually delivered for this user; never synthesize inaccessible historical media.
                    val currentFull = if (offset == 0) synchronized(lock) { userFull[type.first]?.photo } else null
                    val head = currentFull?.toProfilePhotoMedia { file -> files.register(file.toMediaFileState()) }
                    val history = records.mapNotNull { it.toProfilePhotoMedia { file -> files.register(file.toMediaFileState()) } }
                    val photos = (listOfNotNull(head) + history).distinctBy(ProfilePhotoMedia::photoId)
                    ProfilePhotosPage(
                        photos = photos,
                        totalCount = maxOf(raw.totalCount, photos.size),
                        nextOffset = offset + records.size,
                        hasMore = records.isNotEmpty() && offset + records.size < raw.totalCount
                    )
                } else {
                    // For groups/channels TDLib exposes only the current full chat photo, not a list of past photos.
                    val current = synchronized(lock) {
                        when (val chatType = type.second) {
                            is TdApi.ChatTypeSupergroup -> superFull[chatType.supergroupId]?.photo
                            is TdApi.ChatTypeBasicGroup -> groupFull[chatType.basicGroupId]?.photo
                            else -> null
                        }
                    }
                    val photos = if (offset == 0) listOfNotNull(current?.toProfilePhotoMedia { file -> files.register(file.toMediaFileState()) }) else emptyList()
                    ProfilePhotosPage(photos, photos.size, offset + photos.size, false)
                }
            }
            Result.success(page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun setPreviousPhoto(photoId: Long): Result<Unit> {
        return try {
            require(photoId > 0L && synchronized(lock) { myId > 0L })
            withTimeout(30_000) {
                request(TdApi.SetProfilePhoto(TdApi.InputChatPhotoPrevious(photoId), false))
            }
            refreshMe()
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun deleteMyPhoto(photoId: Long): Result<Unit> {
        return try {
            require(photoId > 0L && synchronized(lock) { myId > 0L })
            withTimeout(30_000) { request(TdApi.DeleteProfilePhoto(photoId)) }
            refreshMe()
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun edit(edit: ProfileEdit): Result<Unit> = runCatching {
        val current = me.value.info ?: throw UserMessageException(UiText.Res(R.string.err_profile_not_loaded))
        if (edit.firstName.trim().isEmpty()) throw UserMessageException(UiText.Res(R.string.err_name_empty))
        if (edit.firstName.length > 64 || edit.lastName.length > 64) throw UserMessageException(UiText.Res(R.string.err_name_too_long, listOf(64)))
        if (edit.bio.codePointCount(0, edit.bio.length) > bioLimit.value) throw UserMessageException(UiText.Res(R.string.err_bio_too_long, listOf(bioLimit.value)))
        val username = edit.username.trim().removePrefix("@")
        if (!(username.isBlank() || username.matches(Regex("[A-Za-z][A-Za-z0-9_]{4,31}")) || username == current.username)) throw UserMessageException(UiText.Res(R.string.err_username_format))
        // Each accepted change is immediately published by TDLib. Refresh even after a partial failure.
        try {
            withTimeout(30_000) {
                if (username != current.username) request(TdApi.SetUsername(username))
                if (edit.firstName.trim() != current.firstName || edit.lastName.trim() != current.lastName) request(TdApi.SetName(edit.firstName.trim(), edit.lastName.trim()))
                if (edit.bio != current.bio) request(TdApi.SetBio(edit.bio))
            }
        } finally { refreshMe() }
    }.mapProfileError()

    suspend fun setPhoto(media: OutgoingMedia): Result<Unit> = runCatching {
        try { withTimeout(60_000) { request(TdApi.SetProfilePhoto(TdApi.InputChatPhotoStatic(TdApi.InputFileLocal(media.path)), false)) } }
        finally { refreshMe() }
        Unit
    }.mapProfileError()

    /**
     * Profile music is a separate TDLib request, so its failure must not fail the profile. Only a "hidden or not
     * available" answer clears the cached tracks; any other failure keeps the list the user already sees.
     */
    private suspend fun loadProfileAudiosQuietly(userId: Long) {
        val ticket = profileAudioAnswers.start()
        try {
            when (val answer = ask(TdApi.GetUserProfileAudios(userId, 0, PROFILE_AUDIO_PAGE_LIMIT))) {
                is TdApi.Audios -> {
                    val tracks = answer.audios.map { track ->
                        files.register(track.audio.toMediaFileState())
                        track.toProfileAudio()
                    }
                    // An answer that a newer load or a change of the list has overtaken must not show the list as it was before.
                    synchronized(lock) {
                        if (profileAudioAnswers.accept(userId, ticket)) { profileAudios[userId] = tracks; publish() }
                    }
                }
                is TdApi.Error -> if (answer.code in profileAudioHiddenCodes) {
                    synchronized(lock) {
                        if (profileAudioAnswers.accept(userId, ticket)) { profileAudios.remove(userId); publish() }
                    }
                }
                else -> Unit
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the list the user already sees.
        }
    }

    /** Asks TDLib and returns the answer as it is, so the caller can see an error code. */
    private suspend fun <T : TdApi.Object> ask(function: TdApi.Function<T>): TdApi.Object = suspendCancellableCoroutine { continuation ->
        client().send(function, Client.ResultHandler { result -> if (continuation.isActive) continuation.resume(result) })
    }

    /**
     * Runs one change of the own list. Once TDLib has applied it, a failed refresh is not reported as a failed change:
     * the next profile load shows the server order anyway.
     */
    private suspend fun changeProfileAudios(failure: Int, change: suspend () -> Unit): Result<Unit> {
        val result = runCatching { change() }.mapProfileAudioError(failure)
        if (result.isSuccess) {
            val me = myUserId()
            // Answers to loads that started before this change must not show the list as it was before it.
            profileAudioAnswers.change(me)
            loadProfileAudiosQuietly(me)
        }
        return result
    }

    /** Adds a track from a chat to the start of the own profile list. The file must be known to TDLib for this account. */
    suspend fun addProfileAudio(fileId: Int, title: String, performer: String, durationSeconds: Int): Result<Unit> =
        changeProfileAudios(R.string.player_add_to_profile_failed) {
            // The file is already known to TDLib from a chat, so its id is enough.
            request(TdApi.AddProfileAudio(TdApi.InputAudio(TdApi.InputFileId(fileId), null, durationSeconds, title, performer)))
        }

    suspend fun removeProfileAudio(fileId: Int): Result<Unit> = changeProfileAudios(R.string.profile_music_failed) {
        request(TdApi.RemoveProfileAudio(fileId))
    }

    /** Position 0 means the first place in the list, as TDLib defines it. */
    suspend fun moveProfileAudioToFront(fileId: Int): Result<Unit> = changeProfileAudios(R.string.profile_music_failed) {
        request(TdApi.SetProfileAudioPosition(fileId, 0))
    }

    private fun publish() {
        users[myId]?.let { _me.value = _me.value.copy(info = userInfo(it)) }
        details.forEach { (id, state) -> state.value = state.value.copy(info = chatInfo(id)) }
    }
    private fun updateTyping(update: TdApi.UpdateChatAction) {
        val sender = update.senderId
        // TDLib не присылает собственный набор. Апдейты не отбрасываем, пока myId не загружен: иначе при сбое GetMe чужой набор пропал бы.
        if (sender is TdApi.MessageSenderUser && sender.userId == myId) return
        // Темы форума не различаем: строка набора общая для всего чата.
        val key = when (sender) {
            is TdApi.MessageSenderUser -> "u${sender.userId}"
            is TdApi.MessageSenderChat -> "c${sender.chatId}"
            else -> return
        }
        val typists = typingBy.getOrPut(update.chatId) { mutableMapOf() }
        if (update.action is TdApi.ChatActionTyping) {
            val typist = Typist(sender)
            // put по существующему ключу сохраняет место в порядке имён, поэтому повторный набор не переставляет строку.
            typists.put(key, typist)?.expiry?.cancel()
            typist.expiry = scope.launch {
                delay(TYPING_TIMEOUT_MS)
                synchronized(lock) {
                    val current = typingBy[update.chatId]
                    if (current != null && current[key] === typist) current.remove(key)
                    publishTyping(update.chatId)
                }
            }
        } else {
            typists.remove(key)?.expiry?.cancel()
        }
        publishTyping(update.chatId)
    }
    private fun publishTyping(chatId: Long) {
        val typists = typingBy[chatId]
        if (typists != null && typists.isEmpty()) typingBy.remove(chatId)
        typingFlow(chatId).value = typists?.values?.map { typingName(it.sender) }.orEmpty()
    }
    private fun typingName(sender: TdApi.MessageSender): String {
        val name = when (sender) {
            is TdApi.MessageSenderUser -> users[sender.userId]?.firstName
            is TdApi.MessageSenderChat -> chats[sender.chatId]?.title
            else -> null
        }
        return name?.takeIf { it.isNotBlank() }.orEmpty()
    }
    private fun userInfo(user: TdApi.User): ProfileInfo {
        val full = userFull[user.id]
        val accentTheme = user.upgradedGiftColors?.toProfileAccentTheme()
            ?: peerColors.profileAccentTheme(user.profileAccentColorId)
        val bgCustomEmojiId = user.profileBackgroundCustomEmojiId.takeIf { it > 0L } ?: 0L
        val statusUpgradedGiftId = (user.emojiStatus?.type as? TdApi.EmojiStatusTypeUpgradedGift)
            ?.upgradedGiftId?.takeIf { it > 0L }
        return ProfileInfo(
            id = user.id, title = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" "),
            kind = if (user.type is TdApi.UserTypeBot) ProfileKind.Bot else ProfileKind.Person,
            photo = user.profilePhoto?.let { p -> photo(p.small, p.big).copy(photoId = p.id) },
            firstName = user.firstName.orEmpty(), lastName = user.lastName.orEmpty(),
            username = user.usernames?.editableUsername.orEmpty(), usernames = user.usernames?.activeUsernames.orEmpty().toList(),
            phone = user.phoneNumber.orEmpty(), bio = full?.bio?.text.orEmpty(), status = status(user),
            birthday = full?.birthdate?.let { ProfileBirthday(it.day, it.month, it.year.takeIf { year -> year > 0 }) },
            address = full?.businessInfo?.location?.address.orEmpty(),
            collectibleUsernames = user.usernames?.collectibleUsernames.orEmpty().toList(),
            businessHours = full?.businessInfo?.openingHours?.let { hours ->
                ProfileBusinessHours(hours.timeZoneId.orEmpty(), hours.openingHours.orEmpty().map {
                    ProfileBusinessInterval(it.startMinute, it.endMinute)
                })
            },
            commonGroupCount = full?.groupInCommonCount?.takeIf { it > 0 && user.id != myId },
            personalChatId = full?.personalChatId?.toLong() ?: 0L,
            personalChatTitle = full?.personalChatId?.let { chats[it]?.title }.orEmpty(),
            isSelf = user.id == myId, isPremium = user.isPremium, isVerified = user.verificationStatus?.isVerified == true,
            ownIdentityKnown = myId > 0L && user.id > 0L,
            isBlocked = user.id != myId && full?.blockList is TdApi.BlockListMain,
            profileAudios = profileAudios[user.id].orEmpty(),
            profileAccentTheme = accentTheme,
            profileBackgroundCustomEmojiId = bgCustomEmojiId,
            emojiStatusUpgradedGiftId = statusUpgradedGiftId
        )
    }
    private fun chatInfo(id: Long): ProfileInfo? = chatProfile(id)?.copy(
        sharedCounts = sharedCounts[id], administrators = chatAdmins[id].orEmpty(), memberPreview = chatMemberPreview[id].orEmpty()
    )
    private fun chatProfile(id: Long): ProfileInfo? {
        val chat = chats[id] ?: return null
        val chatAccentTheme = chat.upgradedGiftColors?.toProfileAccentTheme()
            ?: peerColors.profileAccentTheme(chat.profileAccentColorId)
        val chatBgEmojiId = chat.profileBackgroundCustomEmojiId.takeIf { it > 0L } ?: 0L
        val chatStatusGiftId = (chat.emojiStatus?.type as? TdApi.EmojiStatusTypeUpgradedGift)
            ?.upgradedGiftId?.takeIf { it > 0L }
        val base = ProfileInfo(
            id = id,
            title = chat.title,
            photo = photo(chat.photo),
            onlineMemberCount = onlineCounts[id]?.takeIf { it > 0 },
            profileAccentTheme = chatAccentTheme,
            profileBackgroundCustomEmojiId = chatBgEmojiId,
            emojiStatusUpgradedGiftId = chatStatusGiftId
        )
        return when (val type = chat.type) {
            is TdApi.ChatTypePrivate -> users[type.userId]?.let { userInfo(it).copy(id = id, title = chat.title, photo = photo(chat.photo) ?: it.profilePhoto?.let { p -> photo(p.small, p.big) }) } ?: base
            is TdApi.ChatTypeSecret -> users[type.userId]?.let { userInfo(it).copy(id = id, title = chat.title, kind = ProfileKind.Secret) } ?: base.copy(kind = ProfileKind.Secret)
            is TdApi.ChatTypeBasicGroup -> {
                val full = groupFull[type.basicGroupId]
                base.copy(kind = ProfileKind.Group, bio = full?.description.orEmpty(), memberCount = groups[type.basicGroupId]?.memberCount, canListMembers = true,
                    administratorCount = full?.members?.count { it.status is TdApi.ChatMemberStatusCreator || it.status is TdApi.ChatMemberStatusAdministrator }?.takeIf { it > 0 },
                    inviteLink = full?.inviteLink?.inviteLink.orEmpty(),
                    groupAdmin = groups[type.basicGroupId]?.status?.toGroupAdminRights(ManagedChatKind.BasicGroup))
            }
            is TdApi.ChatTypeSupergroup -> {
                val group = supers[type.supergroupId]
                val full = superFull[type.supergroupId]
                val kind = if (type.isChannel) ManagedChatKind.Channel else ManagedChatKind.Supergroup
                base.copy(kind = if (type.isChannel) ProfileKind.Channel else ProfileKind.Group,
                    bio = full?.description.orEmpty(), memberCount = full?.memberCount?.takeIf { it > 0 } ?: group?.memberCount,
                    administratorCount = full?.administratorCount?.takeIf { it > 0 }, inviteLink = full?.inviteLink?.inviteLink.orEmpty(),
                    canListMembers = full?.canGetMembers == true, canViewStatistics = full?.canGetStatistics == true,
                    usernames = group?.usernames?.activeUsernames.orEmpty().toList(),
                    collectibleUsernames = group?.usernames?.collectibleUsernames.orEmpty().toList(), isVerified = group?.verificationStatus?.isVerified == true,
                    groupAdmin = group?.status?.toGroupAdminRights(kind))
            }
            else -> base
        }
    }
    /** Каждый тип считается отдельно: сбой одного запроса не скрывает остальные строки. */
    private suspend fun loadSharedCounts(chatId: Long): SharedCounts = SharedCounts(
        media = sharedCount(chatId, TdApi.SearchMessagesFilterPhotoAndVideo()),
        files = sharedCount(chatId, TdApi.SearchMessagesFilterDocument()),
        links = sharedCount(chatId, TdApi.SearchMessagesFilterUrl()),
        voice = sharedCount(chatId, TdApi.SearchMessagesFilterVoiceNote()),
        music = sharedCount(chatId, TdApi.SearchMessagesFilterAudio())
    )
    private suspend fun sharedCount(chatId: Long, filter: TdApi.SearchMessagesFilter): Int? = try {
        request(TdApi.GetChatMessageCount(chatId, null, filter, false)).count
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        null
    }
    private fun status(user: TdApi.User): ProfilePresence {
        if (user.type is TdApi.UserTypeBot) return ProfilePresence.Bot
        if (user.type is TdApi.UserTypeDeleted) return ProfilePresence.DeletedAccount
        return when (val status = user.status) {
            is TdApi.UserStatusOnline -> if (status.expires > System.currentTimeMillis() / 1000) ProfilePresence.Online else ProfilePresence.Recently
            is TdApi.UserStatusOffline -> if (status.wasOnline > 0) ProfilePresence.LastSeen(status.wasOnline * 1000L) else ProfilePresence.LongAgo
            is TdApi.UserStatusRecently -> ProfilePresence.Recently
            is TdApi.UserStatusLastWeek -> ProfilePresence.LastWeek
            is TdApi.UserStatusLastMonth -> ProfilePresence.LastMonth
            else -> ProfilePresence.LongAgo
        }
    }
    private suspend fun <T : TdApi.Object> request(function: TdApi.Function<T>): T = suspendCancellableCoroutine { continuation ->
        client().send(function, Client.ResultHandler { result ->
            if (continuation.isActive) {
                if (result is TdApi.Error) continuation.resumeWith(Result.failure(IllegalStateException(result.message)))
                else { @Suppress("UNCHECKED_CAST") continuation.resume(result as T) }
            }
        })
    }
}

private const val TYPING_TIMEOUT_MS = 6_000L
private const val MAX_ADMINS = 20
private const val PREVIEW_MEMBERS = 10

private class Typist(val sender: TdApi.MessageSender) {
    /** Срок набора: новое действие или отмена отменяют прежний таймер. */
    var expiry: Job? = null
}

private fun TdApi.ChatMemberStatus.isStaff(): Boolean = this is TdApi.ChatMemberStatusCreator || this is TdApi.ChatMemberStatusAdministrator

private fun Throwable.profileError(): UiText = when {
    this is UserMessageException -> text
    this is TimeoutCancellationException -> UiText.Res(R.string.err_profile_timeout)
    message?.contains("USERNAME_OCCUPIED") == true -> UiText.Res(R.string.err_username_taken)
    message?.contains("USERNAME_INVALID") == true -> UiText.Res(R.string.err_username_invalid)
    message?.contains("USERNAME_PURCHASE_AVAILABLE") == true -> UiText.Res(R.string.err_username_purchase)
    message?.contains("FLOOD_WAIT") == true || message?.contains("Too Many Requests") == true -> UiText.Res(R.string.err_profile_flood_wait)
    else -> UiText.Res(R.string.err_profile_load_failed)
}
private fun Result<Unit>.mapProfileError(): Result<Unit> = fold({ Result.success(Unit) }, { Result.failure(UserMessageException(it.profileError(), it)) })

/**
 * A failed profile-music change shows its own message. The generic profile-load text would hide it, except for a
 * flood wait, which the user can act on.
 */
private fun Result<Unit>.mapProfileAudioError(message: Int): Result<Unit> = fold({ Result.success(Unit) }, { error ->
    val text = error.profileError().takeIf { it == UiText.Res(R.string.err_profile_flood_wait) } ?: UiText.Res(message)
    Result.failure(UserMessageException(text, error))
})
