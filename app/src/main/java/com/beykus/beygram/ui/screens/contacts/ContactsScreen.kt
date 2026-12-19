package com.beykus.beygram.ui.screens.contacts

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.design.groupCardShape
import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.ContactPreview
import com.beykus.beygram.domain.model.ForumTopic
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.accessibility.accessibleDescription
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import com.beykus.beygram.ui.components.ChatAvatar
import com.beykus.beygram.ui.screens.chat.ForwardChatDialog
import com.beykus.beygram.ui.screens.chat.ForwardTarget
import com.beykus.beygram.ui.components.SearchField
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.components.listRowTitleWeight
import com.beykus.beygram.ui.components.StyledListDivider
import com.beykus.beygram.ui.components.MainTabLayout
import com.beykus.beygram.ui.components.MainTabTitle
import com.beykus.beygram.ui.components.LocalNavigationDock
import com.beykus.beygram.ui.components.scrollClearance
import com.beykus.beygram.ui.components.mainTabInsets
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Do not navigate from a delayed result belonging to a different Telegram account. */
internal fun canUseContactResult(requestAccountId: String, activeAccountId: String): Boolean =
    requestAccountId == activeAccountId

/** A repository implementation may return successfully even after its caller was disposed. */
private suspend fun <T> Result<T>.whileContactScopeActive(): Result<T> {
    currentCoroutineContext().ensureActive()
    exceptionOrNull()?.let { if (it is CancellationException) throw it }
    return this
}

/** Контакты из адресной книги Telegram: список, поиск, добавление, изменение, удаление и отправка. */
@Composable
internal fun ContactsScreen(
    loadContacts: suspend () -> Result<List<ContactPreview>>,
    addContact: suspend (firstName: String, lastName: String, phone: String) -> Result<Unit>,
    updateContact: suspend (userId: Long, firstName: String, lastName: String, phone: String) -> Result<Unit>,
    deleteContact: suspend (userId: Long) -> Result<Unit>,
    sendContact: suspend (chatId: Long, userId: Long) -> Result<Unit>,
    chats: List<ChatPreview>,
    openPrivateChat: suspend (userId: Long) -> Result<Long>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onChatOpened: (chatId: Long) -> Unit,
    accountId: String = "legacy",
    loadShareTopics: (suspend (Long) -> Result<List<ForumTopic>?>)? = null,
    sendContactToTopic: (suspend (Long, Long, Long) -> Result<Unit>)? = null,
    recipientRepository: TelegramRepository? = null,
    state: ContactsScreenState = remember(accountId) { ContactsScreenState() },
    isStillOwner: () -> Boolean = { true },
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val dockInset = LocalNavigationDock.current.scrollClearance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeState by rememberUpdatedState(state)
    val contacts = state.contacts
    var reloadJob by remember(state) { mutableStateOf<Job?>(null) }
    // The composable can stay mounted while the selected Telegram account changes.
    // Never carry searches, dialogs or pending controls into the next account.
    var loading by remember(state) { mutableStateOf(!state.hasSnapshot) }
    var loadError by remember(state) { mutableStateOf<String?>(null) }
    var openError by remember(state) { mutableStateOf<String?>(null) }
    var openingUserId by remember(state) { mutableStateOf<Long?>(null) }
    var editingContact by remember(state) { mutableStateOf<ContactPreview?>(null) }
    var deletingContact by remember(state) { mutableStateOf<ContactPreview?>(null) }
    var sharingContact by remember(state) { mutableStateOf<ContactPreview?>(null) }
    var query by rememberSaveable(accountId) { mutableStateOf("") }
    // The form's unsaved values are also local; never resurrect a blank editor across session replacement/recreation.
    var showAddDialog by remember(state) { mutableStateOf(false) }
    val coveredByOverlay = com.beykus.beygram.LocalMainTabsCovered.current
    LaunchedEffect(coveredByOverlay) {
        if (coveredByOverlay) {
            showAddDialog = false
            editingContact = null
            deletingContact = null
            sharingContact = null
        }
    }
    val activeAccountId by rememberUpdatedState(accountId)
    val visible = remember(contacts, query) {
        contacts.filter { contactMatchesQuery(it, query) }
    }
    val contactGroups = remember(visible) {
        val groups = visible.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            .groupBy { contactAlphabetGroup(it.title) }
        // Names that start with a digit or a symbol go last, under #, as in the system address books. Sorted first they
        // put a lone # right under the hint at the top of the list.
        groups.filterKeys { it != CONTACT_SYMBOL_GROUP } + groups.filterKeys { it == CONTACT_SYMBOL_GROUP }
    }
    val shareChats = remember(chats) {
        chats
    }

    fun reload(force: Boolean) {
        if (activeState !== state || !isStillOwner()) return
        val request = state.beginRefresh(SystemClock.elapsedRealtime(), force) ?: return
        if (force) reloadJob?.cancel()
        // Enter the finally block even if this screen leaves composition before the first suspension.
        reloadJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                currentCoroutineContext().ensureActive()
                // A stale successful snapshot (including an empty address book) stays visible during revalidation.
                loading = force || !state.hasSnapshot
                loadError = null
                val result = loadContacts().whileContactScopeActive()
                if (activeState !== state || !isStillOwner() || !state.isCurrent(request)) return@launch
                result.onSuccess { state.accept(request, it, SystemClock.elapsedRealtime()) }
                    .onFailure {
                        if (force || !state.hasSnapshot) loadError = it.userMessage(context, R.string.contacts_load_failed)
                    }
            } finally {
                if (state.finishRefresh(request) && activeState === state) loading = false
            }
        }
    }
    fun openChat(contact: ContactPreview) {
        if (openingUserId != null || !isStillOwner()) return
        val requestAccountId = accountId
        scope.launch {
            openingUserId = contact.userId
            openError = null
            try {
                val result = openPrivateChat(contact.userId).whileContactScopeActive()
                // Check the live owner as well as Compose's state: auth can change just before recomposition.
                if (activeState !== state || !isStillOwner() || !canUseContactResult(requestAccountId, activeAccountId)) {
                    return@launch
                }
                result.onSuccess(onChatOpened)
                    .onFailure { openError = it.userMessage(context, R.string.contacts_open_chat_failed) }
            } finally {
                if (activeState === state) openingUserId = null
            }
        }
    }
    fun copyNumber(contact: ContactPreview) {
        if (contact.phone.isBlank()) {
            Toast.makeText(context, R.string.contacts_number_hidden, Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(contact.title, contact.phone))
        Toast.makeText(context, R.string.contacts_number_copied, Toast.LENGTH_SHORT).show()
    }
    fun copyUsername(contact: ContactPreview) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(contact.title, contact.subtitle))
        Toast.makeText(context, R.string.contacts_username_copied, Toast.LENGTH_SHORT).show()
    }
    LaunchedEffect(state, coveredByOverlay) {
        if (!coveredByOverlay) reload(force = false)
    }

    // The same screen surface as Settings: the glass style draws its glow, the others the plain screen colour.
    MainTabLayout(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen).mainTabInsets().imePadding(),
        header = {
            Column {
                MainTabTitle(stringResource(R.string.contacts_title), Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                    IconButton(onClick = { showAddDialog = true }) { Icon(Icons.Rounded.PersonAdd, stringResource(R.string.contacts_add_contact_description), tint = palette.accent) }
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SearchField(query = query, onChange = { query = it }, placeholder = stringResource(R.string.contacts_search_placeholder))
                }
            }
        }
    ) { headerInset ->
        val showProgress = loading && contacts.isNotEmpty()
        val hasTopMessage = showProgress || openError != null
        if (hasTopMessage) Spacer(Modifier.height(headerInset))
        val topInset = if (hasTopMessage) 0.dp else headerInset
        if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent)
        openError?.let { Text(it, color = palette.danger, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
        when {
            loading && contacts.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(top = topInset), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent)
            }
            loadError != null && contacts.isEmpty() -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(top = topInset).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(loadError.orEmpty(), color = palette.danger, textAlign = TextAlign.Center)
                TextButton(onClick = { reload(force = true) }) { Text(stringResource(R.string.common_retry)) }
            }
            contacts.isEmpty() -> EmptyState(stringResource(R.string.contacts_empty_none), Modifier.weight(1f).padding(top = topInset))
            visible.isEmpty() -> EmptyState(stringResource(R.string.contacts_empty_no_results), Modifier.weight(1f).padding(top = topInset))
            else -> Box(
                // The list is one group card, as a settings list is; the hint, the headings and the rows inside carry no glass.
                Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = if (dockInset > 0.dp) 0.dp else 16.dp)
                    .glassCard(design, groupSurfaceColor(), palette.textSecondary, groupCardShape())
            ) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp + topInset, bottom = 6.dp + dockInset)) {
                    item(key = "contacts_actions_hint") {
                        Text(
                            stringResource(R.string.contacts_actions_hint),
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 2.dp)
                        )
                    }
                    contactGroups.forEach { (initial, group) ->
                        item(key = "contacts_group_$initial") {
                            Text(
                                initial,
                                color = palette.accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 10.dp, bottom = 4.dp)
                            )
                        }
                        items(group, key = { it.userId }) { contact ->
                            ContactRow(
                                contact = contact,
                                observeFile = observeFile,
                                downloadFile = downloadFile,
                                enabled = openingUserId == null,
                                onClick = { openChat(contact) },
                                onEdit = { editingContact = contact },
                                onDelete = { deletingContact = contact },
                                onShare = { sharingContact = contact },
                                onCopy = { copyNumber(contact) },
                                onCopyUsername = { copyUsername(contact) }
                            )
                            StyledListDivider()
                        }
                    }
                }
            }
        }
    }
    if (showAddDialog) AddContactDialog(
        onDismiss = { showAddDialog = false },
        onSubmit = addContact,
        onAdded = { reload(force = true) }
    )
    editingContact?.let { contact ->
        EditContactDialog(
            contact = contact,
            onSubmit = updateContact,
            onDismiss = { editingContact = null },
            onSaved = { reload(force = true) }
        )
    }
    deletingContact?.let { contact ->
        DeleteContactDialog(
            contact = contact,
            onDelete = deleteContact,
            onDismiss = { deletingContact = null },
            onDeleted = {
                if (activeState === state && isStillOwner()) {
                    state.removeCached(contact.userId)
                    reload(force = true)
                }
            }
        )
    }
    sharingContact?.let { contact ->
        ShareContactDialog(
            contact = contact,
            chats = shareChats,
            sendContact = sendContact,
            loadTopics = loadShareTopics,
            sendContactToTopic = sendContactToTopic,
            recipientRepository = recipientRepository,
            observeFile = observeFile,
            downloadFile = downloadFile,
            onDismiss = { sharingContact = null },
            onSent = { Toast.makeText(context, R.string.contacts_share_sent, Toast.LENGTH_SHORT).show() }
        )
    }
}

/**
 * Search by the displayed name/username and by the saved TDLib number, even when
 * @username occupies the subtitle. Number matching is local and does not reveal
 * the number in the row or query the network.
 */
internal fun contactMatchesQuery(contact: ContactPreview, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    if (contact.title.contains(needle, ignoreCase = true) ||
        contact.subtitle.contains(needle, ignoreCase = true)
    ) return true
    // Ignore separators only for phone-like input; a one-digit query would match nearly everyone.
    if (needle.any { !it.isDigit() && it !in "+-() .\t" }) return false
    val digits = needle.filter { it.isDigit() }
    return digits.length >= 3 &&
        contact.phone.filter { it.isDigit() }.contains(digits)
}

/** Heading of the names that do not start with a letter. It goes last in the list. */
internal const val CONTACT_SYMBOL_GROUP = "#"

/** Stable alphabet heading for local and non-Latin contact names; symbols go into [CONTACT_SYMBOL_GROUP]. */
internal fun contactAlphabetGroup(title: String): String =
    title.trim().firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()?.toString() ?: CONTACT_SYMBOL_GROUP

@Composable
internal fun ContactRow(
    contact: ContactPreview,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    enabled: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onCopyUsername: () -> Unit
) {
    val palette = beyGramPalette()
    val contextLabel = stringResource(R.string.feature_more_actions)
    val title = contact.title.ifBlank { stringResource(R.string.user_name_unknown) }
    var menuOpen by remember { mutableStateOf(false) }
    // Signature draws the row as the same rounded inset tile as a chat row; other styles keep the full-width row.
    val main = LocalDesignSystem.current.mainScreen
    Row(
        Modifier.fillMaxWidth()
            .then(if (main.rowInset > 0.dp) Modifier.padding(horizontal = main.rowInset).clip(RoundedCornerShape(main.rowRadius)) else Modifier)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClickLabel = contextLabel,
                onLongClick = { menuOpen = true }
            )
            // The row is one TalkBack stop: name, visible secondary line and the row's own actions.
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleDescription(title, contact.subtitle)
                customActions = listOf(
                    CustomAccessibilityAction(contextLabel) {
                        if (enabled) {
                            menuOpen = true
                            true
                        } else false
                    }
                )
            }
            .padding(horizontal = (20.dp - main.rowInset).coerceAtLeast(0.dp), vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TelegramAvatar(contact.initials, Color(contact.avatarColorArgb), 48.dp, contact.photo, observeFile, downloadFile)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, color = palette.textPrimary, fontSize = 16.sp, fontWeight = listRowTitleWeight, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(contact.subtitle, color = palette.textSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // The row itself owns the long-press and TalkBack actions; no repeated overflow icon on every contact.
        Box(Modifier.width(1.dp)) {
            BeyGramPopover(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                BeyGramPopoverItem(
                    text = stringResource(R.string.contacts_action_edit),
                    onClick = { menuOpen = false; onEdit() }
                )
                BeyGramPopoverItem(
                    text = stringResource(R.string.contacts_action_share),
                    onClick = { menuOpen = false; onShare() }
                )
                BeyGramPopoverItem(
                    text = stringResource(
                        if (contact.phone.isBlank()) R.string.contacts_number_hidden else R.string.contacts_action_copy
                    ),
                    enabled = contact.phone.isNotBlank(),
                    onClick = { menuOpen = false; onCopy() }
                )
                // The subtitle is @username only when the contact has one; otherwise it shows the phone number.
                if (contact.subtitle.startsWith("@")) BeyGramPopoverItem(
                    text = stringResource(R.string.contacts_action_copy_username),
                    onClick = { menuOpen = false; onCopyUsername() }
                )
                BeyGramPopoverItem(
                    text = stringResource(R.string.contacts_action_delete),
                    danger = true,
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun EmptyState(text: String, modifier: Modifier) {
    val palette = beyGramPalette()
    Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = palette.textSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AddContactDialog(
    onDismiss: () -> Unit,
    onSubmit: suspend (firstName: String, lastName: String, phone: String) -> Result<Unit>,
    onAdded: () -> Unit
) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Личные данные нового контакта не уходят в saved state: после пересоздания экрана поля очищаются.
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val canSave = !saving && firstName.isNotBlank() && phone.count { it.isDigit() } >= 7
    BeyGramDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = stringResource(R.string.contacts_add_dialog_title),
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(firstName, { firstName = it.take(64) }, label = { Text(stringResource(R.string.contacts_field_first_name)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                OutlinedTextField(lastName, { lastName = it.take(64) }, label = { Text(stringResource(R.string.contacts_field_last_name)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                OutlinedTextField(phone, { phone = it.take(20) }, label = { Text(stringResource(R.string.contacts_field_phone)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                error?.let { Text(it, color = palette.danger, fontSize = 14.sp) }
            }
        },
        confirmText = if (saving) stringResource(R.string.contacts_adding) else stringResource(R.string.contacts_add),
        confirmEnabled = canSave,
        onConfirm = {
            scope.launch {
                saving = true
                error = null
                onSubmit(firstName.trim(), lastName.trim(), phone.filter { it.isDigit() || it == '+' })
                    .whileContactScopeActive()
                    .onSuccess { onAdded(); onDismiss() }
                    .onFailure { error = it.userMessage(context, R.string.contacts_add_failed) }
                saving = false
            }
        },
        dismissText = stringResource(R.string.common_cancel),
        dismissEnabled = !saving,
        onDismiss = onDismiss
    )
}

@Composable
private fun EditContactDialog(
    contact: ContactPreview,
    onSubmit: suspend (userId: Long, firstName: String, lastName: String, phone: String) -> Result<Unit>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Черновик живёт только в этом диалоге: после отмены на экране остаются данные TDLib.
    var firstName by remember(contact.userId) { mutableStateOf(contact.firstName) }
    var lastName by remember(contact.userId) { mutableStateOf(contact.lastName) }
    var phone by remember(contact.userId) { mutableStateOf(contact.phone) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val nameValid = firstName.isNotBlank() || lastName.isNotBlank()
    val phoneValid = phone.isBlank() || phone.count { it.isDigit() } >= 7
    val canSave = !saving && nameValid && phoneValid
    BeyGramDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = stringResource(R.string.contacts_edit_title),
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(firstName, { firstName = it.take(64) }, label = { Text(stringResource(R.string.contacts_field_first_name)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                OutlinedTextField(lastName, { lastName = it.take(64) }, label = { Text(stringResource(R.string.contacts_field_last_name)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                OutlinedTextField(phone, { phone = it.take(20) }, label = { Text(stringResource(R.string.contacts_field_phone)) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                if (phone.isNotBlank() && !phoneValid) Text(stringResource(R.string.err_phone_incomplete), color = palette.danger, fontSize = 14.sp)
                Text(stringResource(R.string.contacts_edit_sync_hint), color = palette.textSecondary, fontSize = 13.sp)
                error?.let { Text(it, color = palette.danger, fontSize = 14.sp) }
            }
        },
        confirmText = if (saving) stringResource(R.string.contacts_saving) else stringResource(R.string.contacts_save),
        confirmEnabled = canSave,
        onConfirm = {
            scope.launch {
                saving = true
                error = null
                onSubmit(contact.userId, firstName.trim(), lastName.trim(), phone.filter { it.isDigit() || it == '+' })
                    .whileContactScopeActive()
                    .onSuccess { onSaved(); onDismiss() }
                    .onFailure { error = it.userMessage(context, R.string.contacts_edit_failed) }
                saving = false
            }
        },
        dismissText = stringResource(R.string.common_cancel),
        dismissEnabled = !saving,
        onDismiss = onDismiss
    )
}

@Composable
private fun DeleteContactDialog(
    contact: ContactPreview,
    onDelete: suspend (userId: Long) -> Result<Unit>,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit
) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val displayName = contact.title.ifBlank { stringResource(R.string.user_name_unknown) }
    val shownError = error
    val errorContent: @Composable () -> Unit = {
        Text(shownError.orEmpty(), color = palette.danger, fontSize = 14.sp)
    }
    BeyGramDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = stringResource(R.string.contacts_delete_title),
        message = stringResource(R.string.contacts_delete_message, displayName),
        content = if (shownError != null) errorContent else null,
        confirmText = if (deleting) stringResource(R.string.contacts_deleting) else stringResource(R.string.contacts_delete_confirm),
        confirmEnabled = !deleting,
        destructive = true,
        onConfirm = {
            scope.launch {
                deleting = true
                error = null
                onDelete(contact.userId)
                    .whileContactScopeActive()
                    .onSuccess { onDeleted(); onDismiss() }
                    .onFailure { error = it.userMessage(context, R.string.contacts_delete_failed) }
                deleting = false
            }
        },
        dismissText = stringResource(R.string.common_cancel),
        dismissEnabled = !deleting,
        onDismiss = onDismiss
    )
}

@Composable
private fun ShareContactDialog(
    contact: ContactPreview,
    chats: List<ChatPreview>,
    sendContact: suspend (chatId: Long, userId: Long) -> Result<Unit>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onDismiss: () -> Unit,
    onSent: () -> Unit,
    loadTopics: (suspend (Long) -> Result<List<ForumTopic>?>)?,
    sendContactToTopic: (suspend (Long, Long, Long) -> Result<Unit>)?,
    recipientRepository: TelegramRepository?
) {
    val context = LocalContext.current
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryBlocked by rememberSaveable { mutableStateOf(false) }
    val completed = rememberSaveable { arrayListOf<String>() }
    val displayName = contact.title.ifBlank { stringResource(R.string.user_name_unknown) }
    ForwardChatDialog(
        chats = chats,
        busy = sending,
        error = error,
        observeFile = observeFile,
        downloadFile = downloadFile,
        allowComment = false,
        retryBlocked = retryBlocked,
        loadTopics = loadTopics.takeIf { sendContactToTopic != null },
        recipientRepository = recipientRepository,
        titleOverride = stringResource(R.string.contacts_share_title),
        previewText = displayName,
        onSend = { targets, _ ->
            sending = true
            error = null
            val failed = mutableListOf<ForwardTarget>()
            try {
                for (target in targets) {
                    val key = "${target.chatId}:${target.topicId}"
                    if (key in completed) continue
                    val result = if (target.topicId == 0L) sendContact(target.chatId, contact.userId)
                        else sendContactToTopic?.invoke(target.chatId, contact.userId, target.topicId)
                            ?: Result.failure(IllegalStateException())
                    if (result.isSuccess) completed.add(key)
                    else {
                        failed += target
                        if (com.beykus.beygram.share.isShareOutcomeUnknown(result.exceptionOrNull())) retryBlocked = true
                        error = result.exceptionOrNull().userMessage(context, R.string.contacts_share_failed)
                    }
                }
                if (failed.isEmpty()) onSent()
                else error = context.getString(R.string.forward_failed_chats, failed.size) + error?.let { "\n$it" }.orEmpty()
                failed
            } finally {
                sending = false
            }
        },
        onClose = onDismiss
    )
}
