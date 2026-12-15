package com.beykus.beygram.ui.screens.chat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ContactPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageExtraDraft
import com.beykus.beygram.domain.model.MessageSendOptions
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.playback.MusicSearchScreen
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Poll, location, contact, dice and music choices of the attachment menu. Kept out of [ChatScreen] so its
 * composable body stays under the JVM method size limit; each choice ends in [AttachmentState.prepareExtra].
 */
@Composable
internal fun ComposerExtraPickers(
    chatId: Long,
    pollsAllowed: Boolean,
    conversation: ConversationRepository,
    attachments: AttachmentState,
    music: ComposerMusicSource? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    attachments.allowsPolls = pollsAllowed
    attachments.allowsMusic = music != null
    var musicPickerOpen by remember(chatId) { mutableStateOf(false) }
    var pollComposerOpen by remember(chatId) { mutableStateOf(false) }
    var contactPickerOpen by remember(chatId) { mutableStateOf(false) }
    var dicePickerOpen by remember(chatId) { mutableStateOf(false) }
    var contactPickerContacts by remember(chatId) { mutableStateOf<List<ContactPreview>?>(null) }
    var contactPickerLoading by remember(chatId) { mutableStateOf(false) }
    var contactPickerError by remember(chatId) { mutableStateOf<String?>(null) }
    fun loadContactPicker() {
        if (contactPickerLoading) return
        contactPickerLoading = true
        contactPickerError = null
        scope.launch {
            conversation.contacts()
                .onSuccess { contactPickerContacts = it }
                .onFailure { contactPickerError = it.userMessage(context, R.string.contact_picker_load_failed) }
            contactPickerLoading = false
        }
    }
    LaunchedEffect(contactPickerOpen) {
        if (contactPickerOpen && contactPickerContacts == null && !contactPickerLoading) loadContactPicker()
    }
    fun locateNow() {
        val request = attachments.beginLocationRequest() ?: return
        scope.launch {
            val point = currentGeoPoint(context).getOrNull()
            val accepted = attachments.completeLocationRequest(request, point?.let { MessageExtraDraft.Location(it) })
            if (accepted && point == null) attachments.reportError(context.getString(R.string.chat_location_unavailable))
        }
    }
    var locationDenied by remember(chatId, attachments) { mutableStateOf(false) }
    val appLock = AppLockManager.get(context)
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        appLock.clearExpectedExternalActivity()
        when (locationPermissionOutcome(granted)) {
            LocationPermissionOutcome.Granted -> locateNow()
            LocationPermissionOutcome.Denied -> locationDenied = true
            LocationPermissionOutcome.Cancelled -> Unit
        }
    }
    val locationSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        appLock.clearExpectedExternalActivity()
        // The user explicitly chooses Location again; permission approval is not consent to attach anything.
    }
    if (locationDenied) LocationPermissionRecoveryDialog(
        onDismiss = { locationDenied = false },
        onOpenSettings = {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null))
            appLock.expectExternalActivity()
            try {
                locationSettings.launch(intent)
                locationDenied = false
            } catch (_: ActivityNotFoundException) {
                appLock.clearExpectedExternalActivity()
                locationDenied = false
                attachments.reportError(context.getString(R.string.chat_location_permission_denied))
            } catch (_: SecurityException) {
                appLock.clearExpectedExternalActivity()
                locationDenied = false
                attachments.reportError(context.getString(R.string.chat_location_permission_denied))
            }
        },
    )
    fun requestLocation() {
        if (attachments.sending || attachments.importing || attachments.locating) return
        if (hasLocationPermission(context)) locateNow()
        else {
            appLock.expectExternalActivity()
            locationPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    attachments.pickPoll = { pollComposerOpen = true }
    attachments.pickLocation = { requestLocation() }
    attachments.pickContact = { contactPickerOpen = true }
    attachments.pickDice = { dicePickerOpen = true }
    attachments.pickMusic = { musicPickerOpen = true }

    if (pollComposerOpen) PollComposerDialog(
        onDismiss = { pollComposerOpen = false },
        onSend = { poll ->
            pollComposerOpen = false
            attachments.prepareExtra(MessageExtraDraft.Poll(poll))
        }
    )
    if (contactPickerOpen) ContactPickerDialog(
        contacts = contactPickerContacts.orEmpty(),
        loading = contactPickerLoading && contactPickerContacts == null,
        error = contactPickerError,
        onRetry = ::loadContactPicker,
        onDismiss = { contactPickerOpen = false },
        onPick = { contact ->
            contactPickerOpen = false
            attachments.prepareExtra(MessageExtraDraft.Contact(contact.userId, contact.title))
        }
    )
    if (musicPickerOpen && music != null) MusicPickerDialog(chatId, conversation, music,
        onDismiss = { musicPickerOpen = false },
        onPick = { draft ->
            musicPickerOpen = false
            attachments.prepareExtra(draft)
        }
    )
    if (dicePickerOpen) DicePickerDialog(
        onDismiss = { dicePickerOpen = false },
        onPick = { emoji ->
            dicePickerOpen = false
            attachments.prepareExtra(MessageExtraDraft.Dice(emoji))
        }
    )
}

internal enum class LocationPermissionOutcome { Granted, Denied, Cancelled }

internal fun locationPermissionOutcome(granted: Map<String, Boolean>): LocationPermissionOutcome = when {
    granted.isEmpty() -> LocationPermissionOutcome.Cancelled
    granted.values.any { it } -> LocationPermissionOutcome.Granted
    else -> LocationPermissionOutcome.Denied
}

@Composable
internal fun LocationPermissionRecoveryDialog(onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_location_title)) },
        text = { Text(stringResource(R.string.chat_location_permission_denied)) },
        confirmButton = {
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.camera_permission_settings_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** What the music picker needs from the chat: the account and its file access. Null where music cannot be sent. */
internal class ComposerMusicSource(
    val accountId: String,
    val observeFile: (Int) -> StateFlow<MediaFileState>,
    val downloadFile: (Int) -> Unit
)

/** The shared music search, full screen over the chat; a picked track goes to the composer panel, not straight to the chat. */
@Composable
private fun MusicPickerDialog(
    chatId: Long,
    conversation: ConversationRepository,
    music: ComposerMusicSource,
    onDismiss: () -> Unit,
    onPick: (MessageExtraDraft) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = beyGramPalette().screen) {
            MusicSearchScreen(
                accountId = music.accountId,
                conversation = conversation,
                observeFile = music.observeFile,
                downloadFile = music.downloadFile,
                onBack = onDismiss,
                pickChatId = chatId,
                onPick = onPick
            )
        }
    }
}

/** Sends a track picked in the music search with the composer's reply, topic and delivery options. */
internal suspend fun ConversationRepository.sendMusicDraft(
    chatId: Long,
    draft: MessageExtraDraft,
    replyId: Long?,
    forumTopicId: Long,
    options: MessageSendOptions
): Result<Unit> = when (draft) {
    is MessageExtraDraft.MusicFile -> sendMedia(chatId, draft.media, "", replyId, forumTopicId = forumTopicId, options = options)
    is MessageExtraDraft.MusicBotResult -> sendInlineBotResult(chatId, draft.queryId, draft.resultId, replyId, forumTopicId, options)
    else -> Result.failure(IllegalArgumentException("Not a music draft"))
}
