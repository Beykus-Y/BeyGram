package com.beykus.beygram.benchmarkfixture

import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.beykus.beygram.ui.screens.contacts.ContactsScreen
import com.beykus.beygram.domain.model.MediaFileState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.beykus.beygram.BeyGramAppContent
import com.beykus.beygram.BeyGramApplication
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.presence.LastSeenSettingsStore
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibRuntimeStatus
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.data.vpn.VpnBackend
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.ContactPreview
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.navigation.MainTabPreferences
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.notifications.NotificationRuntime
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.resolveTokens
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** Shell-only activity in devBenchmark: real routes and screens, synthetic data and account only. */
class ContactsTabBenchmarkActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration).apply { setLocale(Locale.US) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(packageName == "com.beykus.beygram.dev.benchmark")
        check(BuildConfig.TELEGRAM_API_ID == 0 && BuildConfig.TELEGRAM_API_HASH.isEmpty() &&
            BuildConfig.DIAGNOSTICS_API_BASE_URL.isEmpty())
        check(getSystemService(ConnectivityManager::class.java)?.activeNetwork == null) {
            "Run only with the disposable emulator offline."
        }
        enableEdgeToEdge()

        val app = application as BeyGramApplication
        val scenario = intent.getStringExtra("fixture_case") ?: "regular"
        val repository = ContactsFixtureRepository(scenario)
        Log.i("BeyGramTabRepo", "fixture=" + scenario + " launched atMs=" + SystemClock.elapsedRealtime())
        val missing = TdLibRuntimeStatus.Missing("Local benchmark fixture; no real Telegram session")
        val vpn = VpnBackend.getInstance(
            app, repository.connectionState, app.applicationScope,
            repository::setMihomoProxyEnabled, repository::isMihomoProxyEnabled,
        )
        val appearance = AppearanceConfig()
        MainTabPreferences(app).save(TabVisibility(musicVisible = true))
        val notifications = NotificationRuntime.get(app)
        // Notification onboarding is out of scope; leave the permission ungranted in this offline fixture.
        notifications.preferences.permissionAsked = true
        val recording = VideoMessageSettingsStore(app)
        val lastSeen = LastSeenSettingsStore(app)

        setContent {
            if (scenario == "coldPredraw") ColdContactsPreDrawProbe(repository)
            val design = rememberDesign(appearance)
            val backdrop = rememberGlassBackdrop()
            BeyGramTheme(darkTheme = false, design = design, tokens = resolveTokens(appearance, systemDark = false)) {
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                        if (scenario == "accountScope") ContactsScopeProbe() else BeyGramAppContent(
                            legacyRepository = repository, tdLibReadiness = TdLibReadiness(false, missing, missing),
                            appearance = appearance, onAppearanceChange = {}, notificationRuntime = notifications,
                            vpnBackend = vpn, recordingSettings = recording, lastSeenSettings = lastSeen,
                            notificationRequest = null, onNotificationHandled = {},
                            incomingShare = null, onIncomingShareHandled = {}, pendingDeepLink = null,
                            onDeepLinkBound = { _, _ -> }, onDeepLinkHandled = {}, onSecureScreenChange = {},
                            locked = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * QA-only marker for a laid-out real Contacts row before its first draw. No UIAutomator polling or
 * screenshot reads in the critical interval, no changes to production Compose to add this probe.
 */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun ColdContactsPreDrawProbe(repository: ContactsFixtureRepository) {
    val view = LocalView.current
    DisposableEffect(view, repository) {
        val root = view as? RootForTest ?: error("Compose fixture has no semantics root")
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = repository.firstColdResultReadyAtMs ?: return true
                if (containsLaidOutFirstContact(root.semanticsOwner.unmergedRootSemanticsNode)) {
                    val drawnAt = SystemClock.elapsedRealtime()
                    Log.i("BeyGramTabRepo", "preDraw=firstContact readyAtMs=" + ready + " atMs=" + drawnAt)
                    repository.firstColdResultReadyAtMs = null
                    // One marker per cold app process, then detach the observer.
                    view.viewTreeObserver.removeOnPreDrawListener(this)
                }
                return true
            }
        }
        view.viewTreeObserver.addOnPreDrawListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(listener)
        }
    }
}

private fun containsLaidOutFirstContact(node: SemanticsNode, underContacts: Boolean = false): Boolean {
    val inContacts = underContacts || node.config.getOrNull(SemanticsProperties.TestTag) == "MainTabPage-Contacts"
    if (inContacts && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Alpha Fixture 000" } == true) {
        val bounds = node.boundsInWindow
        if (bounds.width > 0f && bounds.height > 0f) return true
    }
    return node.children.any { containsLaidOutFirstContact(it, inContacts) }
}

private class ContactsFixtureRepository(private val scenario: String) :
    TelegramRepository by UnavailableTelegramRepository() {
    override val authState = MutableStateFlow<AuthState>(AuthState.Ready)
    override val connectionState = MutableStateFlow(TelegramConnectionState.Connected)
    override val chats = MutableStateFlow(listOf(
        ChatPreview(
            id = 41L, title = "Synthetic navigation chat", initials = "SN",
            lastMessage = UiText.Raw("Local only"), lastMessageTime = "", unreadCount = 0, avatarColorArgb = 0L,
        ),
    ))
    override fun observeChat(chatId: Long): MutableStateFlow<ChatPreview?> =
        MutableStateFlow(chats.value.firstOrNull { it.id == chatId })
    private val contacts = List(48) { index ->
        ContactPreview(
            userId = index.toLong() + 1L, title = "Alpha Fixture " + index.toString().padStart(3, '0'),
            subtitle = "", photo = null, avatarColorArgb = 0xff405d9aL,
        )
    }
    private val requests = AtomicInteger()
    var firstColdResultReadyAtMs: Long? = null // Both producer and pre-draw observer run on the app's Main thread.
    private var replacementSession = false
    private val replacementContacts = contacts.map { it.copy(title = it.title.replace("Alpha", "Beta")) }

    private suspend fun replaceSessionWithLateResult(operation: String) {
        withContext(NonCancellable) {
            delay(400L)
            authState.value = AuthState.WaitingForPhone
            Log.i("BeyGramTabRepo", "ownerOperation=" + operation + " state=signedOut")
            delay(2_500L)
            replacementSession = true
            authState.value = AuthState.Ready
            Log.i("BeyGramTabRepo", "ownerOperation=" + operation + " state=reusedLegacy")
            delay(3_500L)
        }
        // Deliberately return success even when the screen's coroutine has already been cancelled.
        Log.i("BeyGramTabRepo", "ownerOperation=" + operation + " state=deliveredLate")
    }

    override suspend fun openPrivateChat(userId: Long): Result<Long> {
        if (scenario == "ownerOpen") replaceSessionWithLateResult("open")
        return if (scenario == "ownerOpen" || scenario == "overlayBack") Result.success(41L)
        else Result.failure(UnsupportedOperationException())
    }

    override suspend fun addContact(firstName: String, lastName: String, phone: String): Result<Unit> {
        if (scenario != "ownerMutation") return Result.failure(UnsupportedOperationException())
        check(firstName == "Local fixture name" && phone == "15550000123")
        replaceSessionWithLateResult("add")
        return Result.success(Unit)
    }

    override suspend fun loadContacts(): Result<List<ContactPreview>> {
        val request = requests.incrementAndGet()
        val forReplacement = replacementSession
        record(request, "start")
        try {
            delay(if (scenario == "cancelFirst" && request == 1) 4_000L else 650L)
            if ((scenario == "failFirst" && request == 1) || (scenario == "staleEmpty" && request == 2)) {
                record(request, "error")
                return Result.failure(IllegalStateException("Synthetic first load failed"))
            }
            val readyAt = SystemClock.elapsedRealtime()
            if (scenario == "coldPredraw" && request == 1) firstColdResultReadyAtMs = readyAt
            record(request, "ready", readyAt)
            return Result.success(
                when {
                    scenario == "staleEmpty" -> emptyList()
                    forReplacement -> replacementContacts
                    else -> contacts
                }
            )
        } catch (cancelled: CancellationException) {
            record(request, "cancel")
            throw cancelled
        }
    }

    private fun record(request: Int, event: String, atMs: Long = SystemClock.elapsedRealtime()) {
        Log.i("BeyGramTabRepo", "case=" + scenario + " request=" + request + " event=" + event +
            " atMs=" + atMs)
    }
}

/** Functional only: verify production ContactsScreen's account-scoped state, not actual login/account switching. */
@Composable
private fun ContactsScopeProbe() {
    var account by remember { mutableStateOf("A") }
    val owner = account
    Column(Modifier.fillMaxSize()) {
        Button(onClick = { account = "B" }, enabled = owner != "B") { Text("Switch to local account B") }
        Box(Modifier.weight(1f)) {
            ContactsScreen(
                accountId = "fixture-" + owner,
                loadContacts = {
                    delay(450L)
                    Result.success(listOf(ContactPreview(
                        userId = if (owner == "A") 1L else 2L,
                        title = "Account " + owner + " fixture contact",
                        subtitle = "", photo = null, avatarColorArgb = 0xff405d9aL,
                    )))
                },
                addContact = { _, _, _ -> Result.failure(UnsupportedOperationException()) },
                updateContact = { _, _, _, _ -> Result.failure(UnsupportedOperationException()) },
                deleteContact = { Result.failure(UnsupportedOperationException()) },
                sendContact = { _, _ -> Result.failure(UnsupportedOperationException()) },
                chats = emptyList(),
                openPrivateChat = { Result.failure(UnsupportedOperationException()) },
                observeFile = { MutableStateFlow(MediaFileState(it)) },
                downloadFile = {},
                onChatOpened = {},
            )
        }
    }
}
