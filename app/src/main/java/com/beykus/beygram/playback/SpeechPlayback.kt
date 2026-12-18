package com.beykus.beygram.playback

import android.content.Context
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.beykus.beygram.domain.model.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val SPEECH_POSITION_UPDATE_INTERVAL_MS = 100L

@androidx.annotation.OptIn(UnstableApi::class)
internal class SpeechPlayback(
    private val scope: CoroutineScope,
    private val canPlay: () -> Boolean,
    private val onActivityChanged: (PlaybackItem?) -> Unit,
    private val onAudioBecomingNoisy: () -> Unit = {},
) {
    private val current = MutableStateFlow(PlaybackState())
    val state = current.asStateFlow()
    private var player: ExoPlayer? = null
    private var ticker: Job? = null
    private var idleRelease: Job? = null
    private var surface: Pair<Any, TextureView>? = null
    private var foreground = true
    private var startedCallback: (() -> Unit)? = null
    private var pendingSeek: Long? = null
    /** Последний запуск. Нужен, чтобы пересоздать плеер после освобождения по простою. */
    private var session: Session? = null
    /** Последняя громкость, выставленная координатором. Переживает освобождение плеера. */
    private var lastGain: Float? = null

    private class Session(
        val context: Context,
        val item: PlaybackItem,
        val media: MediaItem,
        val preview: Boolean,
        var speed: Float,
    )

    fun start(
        context: Context,
        item: PlaybackItem,
        media: MediaItem,
        positionMs: Long,
        speed: Float,
        onStarted: (() -> Unit)?,
        preview: Boolean,
        registerSource: () -> Unit,
    ) {
        stop(releasePolicy = false)
        registerSource()
        startedCallback = onStarted
        lastGain = null
        current.value = PlaybackState(item = item, intentPlaying = true, speed = speed, voiceSpeed = speed)
        // The session outlives the screen that started it, so it keeps only the application context.
        session = Session(context.applicationContext, item, media, preview, speed)
        open(positionMs, speed, autoplay = true)
    }

    /** Создаёт плеер для [session]. [autoplay] сразу запускает воспроизведение, если фокус позволяет. */
    private fun open(positionMs: Long, speed: Float, autoplay: Boolean) {
        val s = session ?: return
        val item = s.item
        val target = ExoPlayer.Builder(s.context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(PlaybackDataSourceFactory(s.context.applicationContext)))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                false,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = target
        // The user can scroll a released circle back into view before explicitly resuming it.
        surface?.second?.let(target::setVideoTextureView)
        target.volume = lastGain ?: (AudioCoexistenceSettings.state.value.speechPercent / 100f)
        target.setPlaybackSpeed(speed)
        target.addListener(listenerFor(target))
        pendingSeek = positionMs.takeIf { shouldDeferGrowingSeek(item.growing, it) }
        target.setMediaItem(s.media, if (pendingSeek != null) 0 else positionMs)
        onActivityChanged(item)
        target.prepare()
        if (autoplay) {
            if (canPlay()) target.play() else {
                // Without focus the message waits for it; the engine resumes it when the focus comes back.
                // The flag goes first: the engine reads it when the activity changes, and it keeps the focus request alive.
                current.value = current.value.copy(waitingForFocus = true)
                onActivityChanged(null)
            }
        }
        ticker = scope.launch {
            while (isActive && player === target) {
                delay(SPEECH_POSITION_UPDATE_INTERVAL_MS)
                if (player !== target) break
                val deferred = pendingSeek
                if (deferred != null && !shouldDeferGrowingSeek(item.growing, deferred)) {
                    pendingSeek = null
                    target.seekTo(deferred)
                }
                publish(target)
            }
        }
    }

    internal fun listenerFor(target: ExoPlayer): Player.Listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (player === target && !playWhenReady &&
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
            ) {
                // This individual event precedes onEvents, which releases the speech/music owner.
                onAudioBecomingNoisy()
                // Media3 paused the player directly; this never crossed our pause()/toggle() path.
                if (player === target) scheduleIdleRelease()
            }
        }

        override fun onEvents(source: Player, events: Player.Events) {
            if (player !== target) return
            val s = session ?: return
            val item = s.item
            if (target.playerError != null || target.playbackState == Player.STATE_ENDED) {
                val failed = target.playerError != null
                val snapshot = current.value
                stop()
                if (!item.systemPrivate || (s.preview && failed)) current.value = snapshot.copy(
                    playing = false, intentPlaying = false, isBuffering = false, ended = !failed, failed = failed,
                )
                return
            }
            publish(target)
            onActivityChanged(item.takeIf { target.playWhenReady })
            dispatchStarted()
        }
    }

    fun toggle(key: String): Boolean {
        val item = state.value.item?.takeIf { it.key == key } ?: return false
        val target = player
        if (target == null) {
            // Плеер освобождён по простою: пересоздаём его на сохранённой позиции.
            val s = session?.takeIf { it.item.key == key } ?: return false
            idleRelease?.cancel()
            idleRelease = null
            open(state.value.positionMs, s.speed, autoplay = false)
            val reopened = player ?: return false
            if (canPlay()) {
                reopened.play()
                current.value = current.value.copy(waitingForFocus = false)
            } else {
                current.value = current.value.copy(waitingForFocus = true)
                onActivityChanged(null)
            }
            publish(reopened)
            scheduleIdleRelease()
            return true
        }
        if (target.playWhenReady) {
            target.pause()
            onActivityChanged(null)
            current.value = current.value.copy(waitingForFocus = false)
            publish(target)
            scheduleIdleRelease()
            return true
        }
        onActivityChanged(item)
        if (canPlay()) {
            target.play()
            current.value = current.value.copy(waitingForFocus = false)
        } else {
            current.value = current.value.copy(waitingForFocus = true)
            onActivityChanged(null)
        }
        publish(target)
        return true
    }

    fun seek(key: String, positionMs: Long) {
        val item = state.value.item?.takeIf { it.key == key } ?: return
        val target = player
        if (target == null) {
            if (session?.item?.key == key) current.value = state.value.copy(positionMs = positionMs)
            return
        }
        pendingSeek = positionMs.takeIf { shouldDeferGrowingSeek(item.growing, it) }
        if (pendingSeek == null) target.seekTo(positionMs)
        publish(target)
    }

    fun setForeground(active: Boolean) {
        foreground = active
        if (!active && state.value.item?.systemPrivate == true) stop()
        if (active) dispatchStarted()
    }

    fun pause() {
        val target = player ?: return
        target.pause()
        current.value = current.value.copy(waitingForFocus = false)
        publish(target)
        onActivityChanged(null)
        scheduleIdleRelease()
    }

    fun abandonFocusWait() {
        current.value = current.value.copy(waitingForFocus = false)
        onActivityChanged(null)
        if (player != null) scheduleIdleRelease()
    }

    fun setGain(gain: Float) {
        lastGain = gain
        player?.volume = gain
    }

    fun setSpeed(speed: Float) {
        session?.speed = speed
        player?.setPlaybackSpeed(speed)
        current.value = state.value.copy(speed = speed, voiceSpeed = speed)
    }

    fun attach(key: String, owner: Any, view: TextureView) {
        val item = session?.item?.takeIf { it.key == key && it.kind == MediaKind.VideoNote } ?: return
        val previous = surface?.second
        if (previous === view && surface?.first === owner) return
        val target = player
        if (previous !== view && previous != null) target?.clearVideoTextureView(previous)
        // Keep only the current owner's view. If the renderer is idle-released, open() will bind it on resume.
        surface = owner to view
        if (previous !== view) target?.setVideoTextureView(view)
        if (!item.systemPrivate) {
            idleRelease?.cancel()
            idleRelease = null
        }
    }

    fun detach(owner: Any) {
        val attached = surface ?: return
        if (attached.first !== owner) return
        val target = player
        target?.clearVideoTextureView(attached.second)
        surface = null
        if (target?.playWhenReady == false) scheduleIdleRelease()
    }

    fun stop(releasePolicy: Boolean = true) {
        ticker?.cancel()
        ticker = null
        idleRelease?.cancel()
        idleRelease = null
        val previous = player
        player = null
        previous?.release()
        surface = null
        pendingSeek = null
        startedCallback = null
        session = null
        state.value.item?.systemMediaId?.let(PlaybackSources::remove)
        current.value = PlaybackState()
        if (releasePolicy) onActivityChanged(null)
    }

    /** Keep a paused circle's frame while its row owns the surface. Otherwise retain just its resumable session. */
    private fun scheduleIdleRelease() {
        val target = player ?: return
        val videoNote = session?.item?.takeIf { it.kind == MediaKind.VideoNote }
        if (videoNote != null && (videoNote.systemPrivate || surface != null || current.value.waitingForFocus)) return
        idleRelease?.cancel()
        idleRelease = scope.launch {
            delay(IDLE_RELEASE_MS)
            if (player !== target || target.playWhenReady) return@launch
            if (videoNote != null) {
                if (surface != null || current.value.waitingForFocus) return@launch
                // Preserve a seek that arrived during the idle window, including a not-yet-loaded position.
                publish(target)
                current.value = current.value.copy(isBuffering = false)
            }
            ticker?.cancel()
            ticker = null
            player = null
            pendingSeek = null
            target.release()
            idleRelease = null
        }
    }

    private fun dispatchStarted() {
        if (!foreground || !state.value.started) return
        val callback = startedCallback ?: return
        startedCallback = null
        callback()
    }

    private fun publish(target: ExoPlayer) {
        val snapshot = current.value
        current.value = snapshot.copy(
            playing = target.isPlaying,
            // Поздний GAIN запускает плеер, и ожидание фокуса больше не актуально.
            waitingForFocus = snapshot.waitingForFocus && !target.isPlaying,
            intentPlaying = target.playWhenReady,
            started = snapshot.started || target.isPlaying,
            positionMs = pendingSeek ?: target.currentPosition,
            durationMs = target.duration.takeIf { it > 0 } ?: (snapshot.item?.durationSeconds ?: 0) * 1000L,
            isBuffering = target.playbackState == Player.STATE_BUFFERING,
            bufferedFraction = target.bufferedPercentage / 100f,
        )
    }

    private companion object {
        const val IDLE_RELEASE_MS = 60_000L
    }
}
