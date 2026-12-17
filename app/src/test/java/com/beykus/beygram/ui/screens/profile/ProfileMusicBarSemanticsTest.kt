package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.media.AudioManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileAudio
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.playback.PlaybackQueueSource
import com.beykus.beygram.playback.PlaybackRepeatMode
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The play/pause control of the profile music bar is one TalkBack target with its own name. It is not
 * announced twice, once on the disc and again as a row action, so Voice and Switch Access see one control.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Plain Application: keeps TDLib and the native media libraries out of this test process.
@Config(sdk = [34], application = Application::class)
class ProfileMusicBarSemanticsTest {
    @get:Rule
    val compose = createComposeRule()

    private val track = ProfileAudio(
        fileId = 7,
        title = "Song",
        performer = "Artist",
        fileName = "song.mp3",
        durationSeconds = 120,
        mimeType = "audio/mpeg",
        sizeBytes = 10L
    )

    @Test
    fun oneTrackOnAnotherProfileExposesOnePlayClick() {
        showBar(listOf(track))

        val play = label(R.string.profile_music_play)
        val row = compose.onNodeWithTag(ProfileMusicRowTag)
        row.assert(SemanticsMatcher("has only the labelled play click") { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.label == play &&
                node.config.getOrNull(SemanticsActions.CustomActions).isNullOrEmpty()
        })
        assertEquals(1, compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun severalTracksExposeOnePlayActionAndOneListClick() {
        showBar(listOf(track, track.copy(fileId = 8, title = "Second song")))

        val play = label(R.string.profile_music_play)
        val row = compose.onNodeWithTag(ProfileMusicRowTag)
        row.assert(SemanticsMatcher("has one separate play action") { node ->
            node.config.getOrNull(SemanticsActions.CustomActions)?.map { it.label } == listOf(play) &&
                node.config.getOrNull(SemanticsActions.OnClick) != null
        })
        assertEquals(1, compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
        row.performClick()
        compose.onNodeWithText(label(R.string.profile_music_title)).assertIsDisplayed()
    }

    @Test
    fun compactSingleTrackKeepsSeparatePlayAndMetadataTargetsAndNoEagerFileRead() {
        var fileReads = 0
        showBar(listOf(track), compact = true, onFileObserved = { fileReads++ })
        compose.onNodeWithTag(ProfileMusicPlayTag).assertHasClickAction().assert(hasContentDescription(label(R.string.profile_music_play)))
        compose.onNodeWithText("Song").assertIsDisplayed()
        compose.onNodeWithText("Artist").assertIsDisplayed()
        assertEquals(2, compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
        compose.onNodeWithTag(ProfileMusicOpenListTag).assertHasClickAction().performClick()
        compose.onNodeWithText(label(R.string.profile_music_title)).assertIsDisplayed()
        compose.onNodeWithText("Artist — Song").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, fileReads) }
    }

    @Test
    fun compactEmptyAudioDoesNotCreateAMetadataOrPlayerTarget() {
        showBar(emptyList(), compact = true)
        compose.onNodeWithTag(ProfileMusicRowTag).assertDoesNotExist()
        compose.onNodeWithTag(ProfileMusicOpenListTag).assertDoesNotExist()
        compose.onNodeWithTag(ProfileMusicPlayTag).assertDoesNotExist()
    }

    @Test
    fun compactMultiTrackListIsSeparateFromPlayAndUsesTheExistingSheet() {
        showBar(listOf(track, track.copy(fileId = 8, title = "Second song")), compact = true)
        compose.onNodeWithTag(ProfileMusicPlayTag).assertHasClickAction()
        compose.onNodeWithTag(ProfileMusicOpenListTag).assertHasClickAction().performClick()
        compose.onNodeWithText(label(R.string.profile_music_title)).assertIsDisplayed()
        compose.onNodeWithText("Artist — Second song").assertIsDisplayed()
    }

    @Test
    fun playFromProfileExplainsTemporaryFocusLossUntilTheRegisteredGain() {
        val app = RuntimeEnvironment.getApplication()
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val appShadow = shadowOf(app)
        val engine = PlaybackEngine
        val accountId = engine.activeAccount() ?: "profile-focus-test"
        val file = File.createTempFile("profile-focus", ".wav", app.cacheDir)
        try {
            val dataSize = 48_000 // 3 s of silence, 8 kHz mono PCM16.
            file.writeBytes(ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
                putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
                put("data".toByteArray()).putInt(dataSize)
            }.array())
            val wav = track.copy(fileName = "song.wav", mimeType = "audio/wav", durationSeconds = 3)
            val item = wav.playbackItem(accountId, 1L, file.path)
                .copy(origin = PlaybackOrigin(1, 2, accountId))
            showBar(listOf(wav), accountId)
            val focus = compose.runOnIdle {
                engine.setForeground(true)
                engine.setTopResumedActivity(true)
                val source = PlaybackQueueSource(
                    accountId = accountId,
                    observeFile = { MutableStateFlow(MediaFileState(id = it)) },
                    download = {},
                    loadMore = null,
                )
                engine.restoreQueue(app, listOf(item), 0, source, 0, false, PlaybackRepeatMode.Off)
                assertEquals(item.key, engine.state.value.item?.key)
                audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                engine.togglePlayPauseFromUi()
                assertTrue(engine.player(app).playWhenReady)
                val request = checkNotNull(audio.lastAudioFocusRequest)
                request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                assertFalse(engine.player(app).playWhenReady)
                while (appShadow.nextStartedService != null) Unit
                request
            }

            compose.onNodeWithTag(ProfileMusicRowTag).performClick()
            compose.runOnIdle {
                assertEquals(label(R.string.music_waiting_for_audio_focus), ShadowToast.getTextOfLatestToast())
                assertEquals(focus.audioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)
                assertNull(appShadow.nextStartedService)
                assertFalse(engine.player(app).playWhenReady)

                focus.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
                assertTrue(engine.player(app).playWhenReady)
            }
        } finally {
            compose.runOnIdle {
                engine.setTopResumedActivity(false)
                engine.setForeground(false)
                engine.stopAll()
            }
            file.delete()
        }
    }

    private fun label(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun showBar(
        tracks: List<ProfileAudio>,
        accountId: String = "profile-focus-test",
        compact: Boolean = false,
        onFileObserved: () -> Unit = {},
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalPlaybackAccountId provides accountId) {
                ProfileMusicBar(
                    ownerId = 1L,
                    tracks = tracks,
                    own = false,
                    observeFile = { fileId ->
                        onFileObserved()
                        MutableStateFlow(MediaFileState(fileId))
                    },
                    downloadFile = {},
                    autoDownloadFile = null,
                    removeTrack = { Result.success(Unit) },
                    moveTrackToFront = { Result.success(Unit) },
                    compact = compact,
                )
            }
        }
    }
}
