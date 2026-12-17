package com.beykus.beygram

import android.app.Application
import android.util.Log
import com.beykus.beygram.ui.screens.chat.PendingTextSendSessions
import com.beykus.beygram.analytics.AnalyticsSync
import com.beykus.beygram.media.bgwave.BgWaveHub
import com.beykus.beygram.media.bgwave.BgWaveListenerKeepAlive
import com.beykus.beygram.data.music.MusicHistoryRecorder
import com.beykus.beygram.data.music.MusicHistoryStartup
import com.beykus.beygram.data.music.MusicLibraries
import com.beykus.beygram.data.speech.MessageSpeechCache
import com.beykus.beygram.data.tdlib.TdAccountRegistry
import com.beykus.beygram.data.tdlib.TdLibBootstrap
import com.beykus.beygram.data.tdlib.TdLibTelegramRepository
import com.beykus.beygram.data.tdlib.TdSecondaryAccountController
import com.beykus.beygram.data.tdlib.withSharedMihomoLinks
import com.beykus.beygram.data.update.AutomaticUpdateChecks
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.data.vpn.MihomoProxyClient
import com.beykus.beygram.data.vpn.VpnBackend
import com.beykus.beygram.diagnostics.MultiAccountDiagnostics
import com.beykus.beygram.notifications.TelegramNotificationService
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.share.DirectShareShortcuts
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class BeyGramApplication : Application() {
    /** Lives as long as the process, so the proxy and its automatic selection do not depend on an Activity. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var directShareRepository: TelegramRepository? = null
    private var directShareJob: Job? = null
    private val listenHistory = MusicHistoryStartup()

    internal fun startListenHistoryWhenReady(auth: AuthState, hasRepository: Boolean) {
        listenHistory.startWhenReady(auth, hasRepository) {
            MusicHistoryRecorder.start(applicationScope, MusicLibraries.get(this))
        }
    }

    @Synchronized
    fun startDirectShare(repository: TelegramRepository) {
        if (directShareRepository === repository && directShareJob?.isActive == true) return
        directShareJob?.cancel()
        directShareRepository = repository
        directShareJob = DirectShareShortcuts.observe(this, repository, applicationScope)
    }

    override fun onCreate() {
        super.onCreate()
        PendingTextSendSessions.scheduleStartupQuarantine(this)
        applicationScope.launch(Dispatchers.IO) {
            runCatching { MessageSpeechCache.purgeLegacy(cacheDir) }
                .onFailure { Log.w("BeyGramSpeech", "Obsolete local transcript cache could not be removed") }
        }
        MultiAccountDiagnostics.initialize(this)
        BgWaveHub.attachAudioManager(getSystemService(android.media.AudioManager::class.java), this)
        BgWaveHub.attachConnectivityManager(getSystemService(android.net.ConnectivityManager::class.java))
        // Keeps a listener's wave alive with the screen off; installed once, for the life of the process.
        BgWaveListenerKeepAlive.install(this, applicationScope)
        // Stage A of multi-account: metadata-only zero-copy migration. The existing
        // TDLib client continues to use filesDir/tdlib exactly as before. If
        // disk/metadata is corrupt, leave TDLib untouched and report the failure;
        // never overwrite a potentially recoverable account registry.
        runCatching { TdAccountRegistry(filesDir).loadOrCreate() }
            .onFailure { Log.e("BeyGramAccounts", "Account registry initialization failed", it) }
        MihomoProxyClient.install(this)
        // Analytics runs on its own store and HTTPS client, so it neither waits for Telegram nor starts TDLib.
        AnalyticsSync.install(this, applicationScope)
        // Unattended update checks: one process-wide scheduler, independent of TDLib, of notifications and of any
        // screen. It only schedules; the actual request goes through the existing UpdateCoordinator.
        AutomaticUpdateChecks.get(this, applicationScope).start()
        // Background notifications are the only work that needs TDLib without a screen. Starting the client only when they
        // run keeps a disabled feature from connecting after boot; the backend restores the local proxy for that client.
        if (TelegramNotificationService.shouldRun(this) && TdLibBootstrap(this).readiness().canCreateClient) {
            // A secondary-only background service MUST NOT create legacy TDLib:
            // the first account can explicitly have background delivery disabled.
            val legacy = if (TelegramNotificationService.shouldRunLegacy(this))
                TdLibTelegramRepository.getInstance(this) else null
            if (legacy != null) {
                startDirectShare(legacy)
                VpnBackend.getInstance(
                    context = this,
                    // Secondary accounts that really use the shared listener also count for auto-selection.
                    connectionState = legacy.connectionState.withSharedMihomoLinks(applicationScope),
                    scope = applicationScope,
                    setTdLibProxy = legacy::setMihomoProxyEnabled,
                    isTdLibProxyEnabled = legacy::isMihomoProxyEnabled
                )
            }
            // The controller only resumes notification-enabled secondary slots on
            // background startup. Unknown primary/proxy policy blocks network access.
            val secondary = TdSecondaryAccountController.get(
                this, { legacy?.currentRoute()?.getOrNull() }, backgroundOnly = true
            )
            if (legacy != null) {
                applicationScope.launch {
                    legacy.authState.collect { state ->
                        if (state == AuthState.Ready) secondary.restoreRemembered()
                    }
                }
            }
        }
    }
}
