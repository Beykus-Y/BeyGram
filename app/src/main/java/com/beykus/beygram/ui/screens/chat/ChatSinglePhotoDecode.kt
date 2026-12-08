package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia

/**
 * Opts an ordinary single still photo into the same bounded shared-decode flight that #1690 added
 * for album tiles. The key keeps the account, file id, completed path, file size, last-modified
 * version and decode dimension, so equal requests share one immutable Bitmap while each consumer
 * still owns its drawable and cancellation.
 *
 * Protected media keeps the normal per-consumer decode: secret and secret-chat photos, view-once
 * attachments, spoilers, animations and videos never enter this path.
 */
internal fun chatSinglePhotoSource(
    allowSharedDecode: Boolean,
    accountId: String,
    fileId: Int,
    path: String?,
    state: MediaFileState,
    media: MessageMedia,
    viewOnce: Boolean,
): AlbumThumbnailSource? {
    if (!allowSharedDecode || viewOnce || media.isSecret || media.isSecretChat || media.hasSpoiler ||
        media.kind != MediaKind.Photo ||
        (media.mimeType != "image/jpeg" && media.mimeType != "image/png")
    ) return null
    return albumThumbnailSource(true, accountId, fileId, path, state)
}
