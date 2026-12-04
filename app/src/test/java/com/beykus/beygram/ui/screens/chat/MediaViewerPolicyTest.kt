package com.beykus.beygram.ui.screens.chat

import android.view.InputDevice
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessagePaidMediaInfo
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.ui.accessibility.hasMouseInputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaViewerPolicyTest {
    private val plain = MessageMedia(MediaKind.Photo, fileId = 1, mimeType = "image/jpeg")
    private val secret = MessageMedia(MediaKind.Photo, fileId = 2, mimeType = "image/jpeg", isSecret = true)
    private val secretVideo = MessageMedia(MediaKind.Video, fileId = 3, mimeType = "video/mp4", isSecret = true)
    private val savable = MessageRights(messageId = 10, capabilities = MessageCapabilities(canSave = true, canForward = true))

    @Test fun livePhotoIsExplicitOnlyForOrdinaryVisibleIncomingPhoto() {
        val live = plain.copy(livePhotoVideoFileId = 7)
        val item = MediaViewerItem(20, live, chatId = 1, livePhotoAllowed = true)
        assertTrue(MediaViewerPolicy.canOfferLivePhoto(item, active = true, forceSecure = false, spoilerHidden = false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item.copy(livePhotoAllowed = false), true, false, false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item, active = false, forceSecure = false, spoilerHidden = false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item, active = true, forceSecure = true, spoilerHidden = false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item.copy(viewOnce = true), true, false, false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item, active = true, forceSecure = false, spoilerHidden = true))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item.copy(media = live.copy(isSecret = true)), true, false, false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item.copy(media = live.copy(isSecretChat = true)), true, false, false))
        assertFalse(MediaViewerPolicy.canOfferLivePhoto(item.copy(media = plain), true, false, false))
    }

    @Test fun livePhotoIsNotOfferedForOutgoingProtectedOrExpiringMessages() {
        val chat = ChatPreview(1, "chat", "c", UiText.Raw(""), "", 0, 0)
        val live = MessageMedia(MediaKind.Photo, 1, mimeType = "image/jpeg", livePhotoVideoFileId = 7)
        val incoming = ChatMessage(20, 1, "", "", isOutgoing = false, media = live)
        assertTrue(incoming.allowsIncomingLivePhotoIn(chat))
        assertFalse(incoming.copy(canBeSaved = false).allowsIncomingLivePhotoIn(chat))
        assertFalse(incoming.copy(isOutgoing = true).allowsIncomingLivePhotoIn(chat))
        assertFalse(incoming.copy(autoDeleteInSeconds = 60).allowsIncomingLivePhotoIn(chat))
        assertFalse(incoming.copy(selfDestructInSeconds = 5).allowsIncomingLivePhotoIn(chat))
        assertFalse(incoming.allowsIncomingLivePhotoIn(chat.copy(isSecret = true)))
        assertFalse(incoming.allowsIncomingLivePhotoIn(chat.copy(hasProtectedContent = true)))
    }

    private fun concealedWhenSettledOn(pages: List<MessageMedia>, settled: Int): List<Boolean> =
        pages.mapIndexed { index, media -> MediaViewerPolicy.concealed(media, active = index == settled) }

    @Test fun inactiveSecretPageStaysConcealed() {
        assertTrue(MediaViewerPolicy.concealed(secret, active = false))
        assertTrue(MediaViewerPolicy.concealed(secretVideo, active = false))
    }

    @Test fun activeSecretPageIsShown() {
        assertFalse(MediaViewerPolicy.concealed(secret, active = true))
    }

    @Test fun inactivePlainPageStaysPreloaded() {
        assertFalse(MediaViewerPolicy.concealed(plain, active = false))
    }

    @Test fun secureFollowsSettledPage() {
        assertTrue(MediaViewerPolicy.secureWhileShowing(secret))
        assertFalse(MediaViewerPolicy.secureWhileShowing(plain))
        // View-once media in an ordinary private chat is still a one-time secret while its viewer is open.
        assertTrue(MediaViewerPolicy.secureWhileShowing(plain, viewOnce = true))
    }

    @Test fun paidGalleryRemainsSecureEvenForPlainMedia() {
        assertTrue(MediaViewerPolicy.secureWhileShowing(plain, forceSecure = true))
        assertTrue(MediaViewerPolicy.secureWhileShowing(secretVideo, forceSecure = true))
    }

    @Test fun pipIsAvailableOnlyForUnprotectedMedia() {
        val video = secretVideo.copy(isSecret = false)
        assertTrue(MediaViewerPolicy.canOpenPip(video, viewOnce = false, forceSecure = false))
        assertFalse(MediaViewerPolicy.canOpenPip(secretVideo, viewOnce = false, forceSecure = false))
        assertFalse(MediaViewerPolicy.canOpenPip(video.copy(isSecretChat = true), viewOnce = false, forceSecure = false))
        assertFalse(MediaViewerPolicy.canOpenPip(video.copy(hasSpoiler = true), viewOnce = false, forceSecure = false))
        assertFalse(MediaViewerPolicy.canOpenPip(video, viewOnce = true, forceSecure = false))
        assertFalse(MediaViewerPolicy.canOpenPip(video, viewOnce = false, forceSecure = true))
    }

    @Test fun purchasedGalleryUsesDistinctOccurrenceIdsForDuplicateFiles() {
        val paid = MessagePaidMediaInfo(
            starCount = 5L, itemCount = 3, isPurchased = true,
            firstPurchasedMedia = plain, additionalPurchasedMedia = listOf(secretVideo, plain),
            caption = "album"
        )
        val pages = purchasedMediaPages(paid)
        assertEquals(listOf(1L, 2L, 3L), pages.map { it.messageId })
        assertEquals(listOf(1, 3, 1), pages.map { it.media.fileId })
        assertTrue(pages.all { it.caption == "album" })
        assertTrue(purchasedMediaPages(paid.copy(isPurchased = false)).isEmpty())
    }

    @Test fun neighbourSecretPageStaysClosedWhileSwipeIsNotSettled() {
        // Свайп от первой страницы ко второй ещё не завершён: settledPage остаётся первым, вторая закрыта.
        assertEquals(listOf(false, true, false), concealedWhenSettledOn(listOf(plain, secret, plain), settled = 0))
    }

    @Test fun secretPageOpensOnlyAfterSwipeSettlesOnIt() {
        assertEquals(listOf(false, false, false), concealedWhenSettledOn(listOf(plain, secret, plain), settled = 1))
    }

    @Test fun secretPageClosesAgainAfterSwipingAway() {
        assertEquals(listOf(true, false), concealedWhenSettledOn(listOf(secret, plain), settled = 1))
    }

    @Test fun rightsApplyOnlyToTheMessageTheyWereLoadedFor() {
        assertEquals(savable.capabilities, MediaViewerPolicy.rightsFor(10, savable))
        assertNull(MediaViewerPolicy.rightsFor(11, savable))
    }

    @Test fun savingAllowedForOnePageDoesNotCarryToTheNextPage() {
        // Право на сохранение, полученное для 10, не действует на соседнее вложение 11 до собственного ответа.
        assertFalse(MediaViewerPolicy.rightsFor(11, savable)?.canSave == true)
    }

    @Test fun noLoadedRightsAllowNothing() {
        assertNull(MediaViewerPolicy.rightsFor(10, null))
    }

    @Test fun deletedViewOncePageStaysInViewerUntilClosed() {
        val retained = MediaViewerItem(messageId = 20, media = plain, viewOnce = true)
        val other = MediaViewerItem(messageId = 21, media = plain)

        assertEquals(listOf(retained, other), MediaViewerPolicy.retainViewOncePage(listOf(other), retained))
        assertEquals(listOf(retained), MediaViewerPolicy.retainViewOncePage(emptyList(), retained))
    }

    @Test fun deletedViewOncePageKeepsItsPlace() {
        val retained = MediaViewerItem(messageId = 20, media = plain, viewOnce = true)
        val older = MediaViewerItem(messageId = 19, media = plain)
        val newer = MediaViewerItem(messageId = 23, media = plain)
        val newest = MediaViewerItem(messageId = 30, media = plain)

        assertEquals(
            listOf(older, retained, newer, newest),
            MediaViewerPolicy.retainViewOncePage(listOf(older, newer, newest), retained)
        )
        assertEquals(
            listOf(newest, newer, retained, older),
            MediaViewerPolicy.retainViewOncePage(listOf(newest, newer, older), retained)
        )
        assertEquals(listOf(older, retained), MediaViewerPolicy.retainViewOncePage(listOf(older), retained))
    }

    @Test fun retainedViewOncePageIsNotDuplicated() {
        val retained = MediaViewerItem(messageId = 20, media = plain, viewOnce = true)
        val pages = listOf(MediaViewerItem(messageId = 20, media = secret), retained)

        assertEquals(pages, MediaViewerPolicy.retainViewOncePage(pages, retained))
    }

    @Test fun ordinaryDeletedPageIsNotRetained() {
        val ordinary = MediaViewerItem(messageId = 20, media = plain, viewOnce = false)
        assertEquals(emptyList<MediaViewerItem>(), MediaViewerPolicy.retainViewOncePage(emptyList(), ordinary))
        assertEquals(emptyList<MediaViewerItem>(), MediaViewerPolicy.retainViewOncePage(emptyList(), null))
    }

    @Test fun navigationControlsHiddenOnTouchPhoneAndShownForAssistiveOrLargeScreens() {
        assertFalse(MediaViewerPolicy.shouldShowNavigationControls(touchExploration = false, smallestScreenWidthDp = 390, hasNonTouchNavigation = false))
        assertTrue(MediaViewerPolicy.shouldShowNavigationControls(touchExploration = true, smallestScreenWidthDp = 390, hasNonTouchNavigation = false))
        assertTrue(MediaViewerPolicy.shouldShowNavigationControls(touchExploration = false, smallestScreenWidthDp = 600, hasNonTouchNavigation = false))
        assertTrue(MediaViewerPolicy.shouldShowNavigationControls(touchExploration = false, smallestScreenWidthDp = 390, hasNonTouchNavigation = true))
    }

    @Test fun autoHideOnlyAppliesToReadyUnobstructedStillImages() {
        assertTrue(MediaViewerPolicy.shouldAutoHideControls(isStillImage = true, controlsVisible = true, menuOpen = false, touchExploration = false, spoilerHidden = false, fileReady = true))
        assertFalse(MediaViewerPolicy.shouldAutoHideControls(isStillImage = false, controlsVisible = true, menuOpen = false, touchExploration = false, spoilerHidden = false, fileReady = true))
        assertFalse(MediaViewerPolicy.shouldAutoHideControls(isStillImage = true, controlsVisible = true, menuOpen = true, touchExploration = false, spoilerHidden = false, fileReady = true))
        assertFalse(MediaViewerPolicy.shouldAutoHideControls(isStillImage = true, controlsVisible = true, menuOpen = false, touchExploration = true, spoilerHidden = false, fileReady = true))
        assertFalse(MediaViewerPolicy.shouldAutoHideControls(isStillImage = true, controlsVisible = true, menuOpen = false, touchExploration = false, spoilerHidden = true, fileReady = true))
        assertFalse(MediaViewerPolicy.shouldAutoHideControls(isStillImage = true, controlsVisible = true, menuOpen = false, touchExploration = false, spoilerHidden = false, fileReady = false))
    }

    @Test fun mouseOnlyDeviceDetectedWithoutHardwareKeyboard() {
        val sources = listOf(InputDevice.SOURCE_TOUCHSCREEN, InputDevice.SOURCE_MOUSE)
        assertTrue(hasMouseInputDevice(sources))
        assertFalse(hasMouseInputDevice(listOf(InputDevice.SOURCE_TOUCHSCREEN)))
        assertTrue(
            MediaViewerPolicy.shouldShowNavigationControls(
                touchExploration = false,
                smallestScreenWidthDp = 390,
                hasNonTouchNavigation = hasMouseInputDevice(sources)
            )
        )
    }
}
