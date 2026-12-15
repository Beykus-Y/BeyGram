package com.beykus.beygram.playback

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.beykus.beygram.MainActivity
import com.beykus.beygram.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal const val SPEECH_SERVICE_GENERATION = "beygram.speech_service_generation"

/**
 * Keeps the process in the foreground while a voice message or video note plays, so that leaving the app or locking
 * the screen does not stop a long recording. [PlaybackEngine] starts it when speech starts and stops it on pause,
 * stop and account switch, with a short grace period for resuming a headset pause. The notification names no chat
 * and no message text: secret-chat speech never gets this service at all.
 */
class SpeechForegroundService : Service() {
    private var mediaSession: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.speech_notification_channel), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The system requires startForeground right after the start request, so it is called before anything else.
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.speech_notification_title))
            .setContentText(getString(R.string.speech_notification_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .build()
        val generation = intent?.getLongExtra(SPEECH_SERVICE_GENERATION, 0L) ?: 0L
        val rejection = try {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            null
        } catch (error: SecurityException) {
            error.javaClass.simpleName
        } catch (error: IllegalStateException) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                error !is ForegroundServiceStartNotAllowedException
            ) throw error
            error.javaClass.simpleName
        }
        if (!PlaybackEngine.finishSpeechServiceStart(generation, rejection)) {
            // Don't expose transport for a rejected or superseded start. Don't stop a newer startId.
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (mediaSession == null) {
            val session = MediaSession(this, "BeyGramSpeech")
            // Transport only. Do not publish a message id, chat, title, artwork or position.
            session.setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean =
                    PlaybackEngine.handleSpeechMediaButton(mediaButtonIntent)
                override fun onPlay() = PlaybackEngine.setSpeechFromSystemTransport(true)
                override fun onPause() = PlaybackEngine.setSpeechFromSystemTransport(false)
            })
            mediaSession = session
            scope.launch {
                PlaybackEngine.speechTransportState.collect { state ->
                    session.setPlaybackState(PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE)
                        .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                            if (state == PlaybackState.STATE_PLAYING) 1f else 0f)
                        .build())
                    session.isActive = state != PlaybackState.STATE_NONE
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL_ID = "speech_playback"
        const val NOTIFICATION_ID = 1511
    }
}
