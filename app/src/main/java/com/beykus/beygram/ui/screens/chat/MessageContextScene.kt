package com.beykus.beygram.ui.screens.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageSendState
import com.beykus.beygram.domain.model.TextStyleKind
import kotlinx.coroutines.delay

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

internal const val MEDIA_CONTEXT_RIGHTS_WAIT_MS = 250L

/** Cap the silent wait; once shown compact, late results and Retry change actions, not the scene. */
@Composable
internal fun rememberContextScenePresentation(
    chat: ChatPreview,
    message: ChatMessage,
    capabilities: MessageCapabilities?,
    capabilityLoadFailed: Boolean,
): ContextScenePresentation {
    var compactLatched by remember(chat.id, message.id) { mutableStateOf(false) }
    val media = message.media != null
    val presentation = if (media && compactLatched) ContextScenePresentation.Compact
    else contextScenePresentation(chat, message, capabilities, capabilityLoadFailed)
    LaunchedEffect(chat.id, message.id, media, presentation) {
        if (!media) return@LaunchedEffect
        if (presentation == ContextScenePresentation.AwaitingMediaRights) {
            delay(MEDIA_CONTEXT_RIGHTS_WAIT_MS)
            compactLatched = true
        } else if (presentation == ContextScenePresentation.Compact) {
            compactLatched = true
        }
    }
    return presentation
}
