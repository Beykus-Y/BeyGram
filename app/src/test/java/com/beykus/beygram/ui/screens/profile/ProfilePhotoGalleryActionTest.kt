package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.AvatarPhoto
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfilePhotoMedia
import com.beykus.beygram.domain.model.ProfilePhotosPage
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class ProfilePhotoGalleryActionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedSetMainShowsActionErrorAndDoesNotBlockHistory() {
        val context = RuntimeEnvironment.getApplication()
        val avatar = AvatarPhoto(smallFileId = 101, bigFileId = 102, photoId = 10L)
        val previous = ProfilePhotoMedia(9L, 201, 202)
        val history = ProfilePhotoHistory(avatar, mutableLongStateOf(previous.photoId)).apply {
            append(ProfilePhotosPage(listOf(previous), totalCount = 6, nextOffset = 2, hasMore = true))
        }
        val requested = mutableListOf<Long>()
        var changed = 0
        var closed = 0
        compose.setContent {
            BeyGramTheme {
                ProfilePhotoGallery(
                    profileId = 1L,
                    avatar = avatar,
                    own = true,
                    observeFile = { id -> MutableStateFlow(MediaFileState(id)) },
                    downloadFile = {},
                    loadPhotos = { _, _, _ -> error("Use the already shared history") },
                    deletePhoto = { error("Set main must not delete") },
                    setAsMain = { photoId ->
                        requested += photoId
                        if (requested.size == 1) Result.failure(IllegalStateException("Rejected"))
                        else Result.success(Unit)
                    },
                    onChanged = { changed++ },
                    onClose = { closed++ },
                    autoDownloadFile = {},
                    sharedHistory = history,
                )
            }
        }

        val setMain = compose.onNodeWithText(context.getString(R.string.profile_gallery_set_main))
        setMain.performClick()
        val error = compose.onNodeWithText(context.getString(R.string.feature_action_failed))
        error.assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.profile_gallery_retry)).assertDoesNotExist()
        compose.runOnIdle {
            assertNull(history.error)
            assertEquals(9L, history.selected.photoId)
            assertEquals(0, closed)
        }

        setMain.performClick()
        error.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(9L, 9L), requested)
            assertEquals(1, changed)
            assertEquals(1, closed)
        }
    }
}
