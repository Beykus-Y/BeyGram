package com.beykus.beygram

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMembersPage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfileMember
import com.beykus.beygram.domain.model.ProfileMemberRole
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.ui.components.ChatAvatar
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.motion.ChatProfileBackOrchestration
import com.beykus.beygram.ui.motion.ChatProfileFlightVisuals
import com.beykus.beygram.ui.motion.ChatProfilePushOrchestration
import com.beykus.beygram.ui.motion.ChatProfileTransitionOverlay
import com.beykus.beygram.ui.motion.ChatProfileWindowFingerprint
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberChatProfileTransitionController
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.chat.ChatTopBar
import com.beykus.beygram.ui.screens.chat.chatPresenceLine
import com.beykus.beygram.ui.screens.profile.ChatMembersScreen
import com.beykus.beygram.ui.screens.profile.ProfileScreen
import com.beykus.beygram.ui.text.resolve
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.resolveTokens
import kotlinx.coroutines.flow.MutableStateFlow

/** Debug-only, offline sample routes using the real headers, transition controller and profile/member screens. */
class ChatProfilePreviewHarnessActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = when (intent.getStringExtra("mode")) {
            "Dark" -> ThemeMode.Dark
            "Amoled" -> ThemeMode.Amoled
            else -> ThemeMode.Light
        }
        val kind = when (intent.getStringExtra("kind")) {
            "group", "hidden" -> ProfileKind.Group
            "channel" -> ProfileKind.Channel
            else -> ProfileKind.Person
        }
        val canList = kind != ProfileKind.Person && intent.getStringExtra("kind") != "hidden"
        val appearance = AppearanceConfig(mode = mode)
        val bar = if (mode == ThemeMode.Light) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
        setContent {
            BeyGramTheme(
                darkTheme = mode != ThemeMode.Light,
                tokens = resolveTokens(appearance, systemDark = false),
                design = rememberDesign(appearance),
            ) {
                Surface(Modifier.fillMaxSize()) { Demo(kind, canList) }
            }
        }
    }

    @Composable
    private fun Demo(kind: ProfileKind, canList: Boolean) {
        val peer = remember(kind, canList) {
            when (kind) {
                ProfileKind.Group -> ProfileInfo(201L, "Команда «Маяк»", kind, memberCount = 42, canListMembers = canList,
                    bio = "Обсуждаем дизайн, релизы и идеи для следующей недели.")
                ProfileKind.Channel -> ProfileInfo(202L, "Новости Маяка", kind, memberCount = 120, canListMembers = canList,
                    username = "lighthouse_sample", bio = "Обновления, анонсы и короткие заметки о разработке.")
                else -> ProfileInfo(203L, "Лена Волкова", kind, firstName = "Лена", username = "lena_sample",
                    status = ProfilePresence.Online, bio = "Дизайн и короткие записки о путешествиях.", ownIdentityKnown = true)
            }
        }
        val chat = remember(peer) {
            ChatPreview(peer.id, peer.title, peer.initials, UiText.Raw("Успею до обеда."), "10:28", 0, 0xff7560ce,
                isGroup = kind == ProfileKind.Group, isChannel = kind == ProfileKind.Channel)
        }
        var route by rememberSaveable(peer.id) { mutableStateOf("chat") }
        val controller = rememberChatProfileTransitionController("offline-profile-sample")
        val window = LocalWindowInfo.current.containerSize
        val density = LocalDensity.current.density
        val fingerprint by rememberUpdatedState(ChatProfileWindowFingerprint(window.width, window.height, density))
        val push by rememberUpdatedState(rememberMotionSpec(MotionToken.NavigationPush))
        val pop by rememberUpdatedState(rememberMotionSpec(MotionToken.NavigationPop))
        val context = LocalContext.current
        val visuals = remember(chat, context) {
            ChatProfileFlightVisuals(
                avatar = { size -> ChatAvatar(chat, size, { file }, {}) },
                chatTitle = chat.title,
                chatStatus = chatPresenceLine(chat, peer, LastSeenStyle.Relative, System.currentTimeMillis()).resolve(context),
                avatarSize = 112.dp,
            )
        }
        val source = remember(controller, chat) {
            controller.chatHeaderSource(chat.id, ChatProfilePushOrchestration(
                visuals = { visuals }, fingerprint = { fingerprint }, pushSpec = { push }, popSpec = { pop },
                navigate = { route = "profile" },
            ))
        }
        val target = remember(controller, chat) {
            controller.profileTarget(chat.id, ChatProfileBackOrchestration(
                visuals = { visuals }, fingerprint = { fingerprint }, popSpec = { pop }, navigate = { route = "chat" },
            ))
        }
        Box(Modifier.fillMaxSize()) {
            when (route) {
                "profile" -> ProfileScreen(
                    state = ProfileState(peer), isOwnProfile = false, observeFile = { file }, downloadFile = {},
                    onBack = { route = "chat" }, onRefresh = {}, onEdit = {},
                    setPhoto = { error("Synthetic profile never uploads media") },
                    lastSeenStyle = LastSeenStyle.Relative, accountId = "offline-profile-sample",
                    onMembers = { route = "members" }, onOpenUser = {},
                    profileTransition = target, showChatReturnAction = true,
                )
                "members" -> ChatMembersScreen(
                    loadPage = { offset, _ ->
                        Result.success(if (offset == 0) ChatMembersPage(3, emptyList(), 2) else ChatMembersPage(3, listOf(laterMember), 1))
                    },
                    observeFile = { file }, downloadFile = {}, onOpenUser = {}, onBack = { route = "profile" },
                )
                else -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    ChatTopBar(chat, peer, LastSeenStyle.Relative, onBack = ::finish, onInfo = source::open,
                        onSearch = {}, observeFile = { file }, downloadFile = {}, profileTransition = source)
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                    ) {
                        listOf("Привет! Смотрела план?", "Да, только что дочитала.", "Успею до обеда.").forEachIndexed { index, text ->
                            Surface(
                                modifier = Modifier.align(if (index == 0) Alignment.End else Alignment.Start),
                                shape = MaterialTheme.shapes.large,
                                color = if (index == 0) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                            ) { Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
                        }
                    }
                    Text("Сообщение", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
            ChatProfileTransitionOverlay(controller)
        }
    }

    private val file = MutableStateFlow(MediaFileState(0))
    private val laterMember = ProfileMember(305L, "Маша Смирнова", ProfileMemberRole.Member, false, false, "", null, 0xff7560ce)
}
