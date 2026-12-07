package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageSendState
import com.beykus.beygram.domain.model.TextStyleKind

/**
 * Single messages eligible for the foreground context scene.
 * Secret, view-once, self-destruct, spoiler-text/media, effect, expired, service, and album rows stay on the fallback path.
 */
internal fun ChatMessage.supportsContextScene(): Boolean =
    sendState == MessageSendState.Sent &&
        serviceText == null &&
        expiredMediaKind == null &&
        mediaAlbumId == 0L &&
        entities.none { it.kind == TextStyleKind.Spoiler } &&
        effectId == 0L &&
        !isViewOnce &&
        selfDestruct == null &&
        (media?.let {
            !it.isSecret && !it.isSecretChat && !it.hasSpoiler
        } ?: (text.isNotBlank() || special != null))

internal enum class ContextScenePresentation { AwaitingMediaRights, Compact, Lifted }

/** Decide before drawing the popup, so a denied late answer never displaces a bubble already in the scene. */
internal fun contextScenePresentation(
    chat: ChatPreview,
    message: ChatMessage,
    capabilities: MessageCapabilities?,
    capabilityLoadFailed: Boolean,
): ContextScenePresentation {
    if (!messageContextSceneEligible(chat, message, capabilities)) return ContextScenePresentation.Compact
    if (message.media == null || capabilities != null) return ContextScenePresentation.Lifted
    return if (capabilityLoadFailed) ContextScenePresentation.Compact
    else ContextScenePresentation.AwaitingMediaRights
}
