package com.beykus.beygram.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.beykus.beygram.MainActivity
import com.beykus.beygram.R
import com.beykus.beygram.diagnostics.recordAppEvent
import com.beykus.beygram.diagnostics.report.EventKind
import com.beykus.beygram.diagnostics.report.Severity
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Держит общий плеер на переднем плане, пока он играет: уведомление с управлением, экран блокировки и гарнитура.
 * Сам плеер принадлежит [PlaybackEngine] и не пропадает, когда сервис останавливается на паузе.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val generation = nextGeneration.incrementAndGet()
    private var lastForegroundRequest: Boolean? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val shuffleCommand = SessionCommand(COMMAND_SHUFFLE, Bundle.EMPTY)
    private val closeCommand = SessionCommand(COMMAND_CLOSE, Bundle.EMPTY)

    /** Shuffle and close next to the transport buttons: the two actions people reach for from the lock screen. */
    private fun buttons(shuffleOn: Boolean): ImmutableList<CommandButton> = ImmutableList.of(
        CommandButton.Builder(if (shuffleOn) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(getString(R.string.player_notification_shuffle))
            .setSessionCommand(shuffleCommand)
            .build(),
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(R.drawable.ic_notification_close)
            .setDisplayName(getString(R.string.player_notification_close))
            .setSessionCommand(closeCommand)
            .build()
    )

    private val callback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean = PlaybackEngine.handleSpeechMediaButton(intent)

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(shuffleCommand)
                .add(closeCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                COMMAND_SHUFFLE -> PlaybackEngine.setShuffle(!PlaybackEngine.state.value.shuffleEnabled)
                COMMAND_CLOSE -> PlaybackEngine.close()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (PlaybackEngine.state.value.item?.systemPrivate == true) {
            stopSelf()
            return
        }
        setListener(object : MediaSessionService.Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                Log.w(TAG, "foreground_start_denied generation=$generation")
                recordSessionEvent(
                    "media_session_foreground_denied",
                    "Плеер: системе не разрешено поднять сервис воспроизведения",
                    Severity.WARNING
                )
            }
        })
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.player_notification_channel)
                .build()
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            // The marker makes a tap on the notification open the full player, not just the app.
            Intent(this, MainActivity::class.java).putExtra(EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val created = MediaSession.Builder(this, PlaybackEngine.player(this))
            .setSessionActivity(openApp)
            .setCallback(callback)
            .setMediaButtonPreferences(buttons(PlaybackEngine.state.value.shuffleEnabled))
            .build()
        session = created
        // The app starts this service directly, not through a MediaController. Register now so
        // Media3 attaches its notification controller even if no external controller binds.
        addSession(created)
        Log.i(TAG, "session_registered generation=$generation count=${sessions.size}")
        recordSessionEvent("media_session_registered", "Плеер: медиасессия зарегистрирована", Severity.INFO)
        scope.launch {
            PlaybackEngine.state.map { it.shuffleEnabled }.distinctUntilChanged().collect { shuffleOn ->
                created.setMediaButtonPreferences(buttons(shuffleOn))
            }
        }
        // Equalizer failures must never prevent music from playing; the runtime reports them to the UI instead.
        runCatching { EqualizerRuntime.start(this) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session?.takeUnless { PlaybackEngine.state.value.item?.systemPrivate == true }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (lastForegroundRequest != startInForegroundRequired) {
            lastForegroundRequest = startInForegroundRequired
            Log.i(TAG, "notification_update generation=$generation foregroundRequested=$startInForegroundRequired")
            runCatching {
                recordAppEvent(
                    kind = EventKind.NOTIFICATION,
                    code = "media_session_foreground_changed",
                    text = "Плеер: передний план медиасессии изменён",
                    attrs = mapOf(
                        "generation" to generation.toString(),
                        "foreground_required" to startInForegroundRequired.toString(),
                        "renderer" to if (PlaybackEngine.state.value.bgMixActive) "bgmix" else "exo",
                    )
                )
            }
        }
        // Keep Media3 in charge of the actual notification and foreground-service lifecycle.
        super.onUpdateNotification(session, startInForegroundRequired)
    }

    override fun onDestroy() {
        scope.cancel()
        clearListener()
        runCatching { EqualizerRuntime.stop() }
        val created = session
        session = null
        if (created != null) {
            if (isSessionAdded(created)) removeSession(created)
            created.release()
            Log.i(TAG, "session_released generation=$generation count=${sessions.size}")
            recordSessionEvent("media_session_released", "Плеер: медиасессия освобождена", Severity.INFO)
        }
        super.onDestroy()
    }

    /** Privacy-safe lifecycle rows for the diagnostics export: generation, renderer and counts only. */
    private fun recordSessionEvent(code: String, text: String, severity: Severity) {
        runCatching {
            recordAppEvent(
                kind = EventKind.NOTIFICATION,
                code = code,
                text = text,
                severity = severity,
                attrs = mapOf(
                    "generation" to generation.toString(),
                    "sessions" to sessions.size.toString(),
                    "renderer" to if (PlaybackEngine.state.value.bgMixActive) "bgmix" else "exo",
                    "channel" to CHANNEL_ID,
                )
            )
        }
    }

    companion object {
        private const val TAG = "PlaybackService"
        private val nextGeneration = AtomicInteger()
        private const val CHANNEL_ID = "playback"

        /** Set on the notification's tap intent; [MainActivity] then opens the full player. */
        const val EXTRA_OPEN_PLAYER = "beygram.open_player"

        private const val COMMAND_SHUFFLE = "beygram.shuffle"
        private const val COMMAND_CLOSE = "beygram.close"
    }
}
