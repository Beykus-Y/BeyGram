package com.beykus.beygram.ui.screens.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.CustomEmojiSetBrief
import com.beykus.beygram.domain.model.CustomReactionAccess
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageReaction
import com.beykus.beygram.domain.model.EmojiPickerSearchResults
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.model.identity
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.SystemEmojiFont
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.emojiPresentation
import com.beykus.beygram.ui.components.emojiClusterRanges
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.SurfaceTreatment
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

/**
 * Reaction chips under a bubble. The user's own reaction is filled with the accent colour; a tap passes its option to [onToggle].
 * A custom emoji is drawn as its sticker, with a visible emoji placeholder until the sticker can be drawn. A paid reaction shows a
 * star and its Stars count, and a tap passes it to [onToggle] too: the caller opens the Stars confirmation instead of adding it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageReactionChips(
    reactions: List<MessageReaction>, observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>, observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit, onToggle: (ReactionOption) -> Unit, modifier: Modifier = Modifier,
    onViewParticipants: ((ReactionOption) -> Unit)? = null,
    motionMessageId: Long? = null,
    interactive: Boolean = true
) {
    if (reactions.isEmpty()) return
    FlowRow(modifier.widthIn(max = 292.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        reactions.forEach { reaction ->
            key(reaction.option) {
                ReactionChip(reaction, observeCustomEmoji, observeFile, downloadFile, onToggle, onViewParticipants, motionMessageId, interactive)
            }
        }
    }
}

@Composable
private fun ReactionChip(
    reaction: MessageReaction, observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>, observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit, onToggle: (ReactionOption) -> Unit,
    onViewParticipants: ((ReactionOption) -> Unit)?,
    motionMessageId: Long?,
    interactive: Boolean
) {
    val palette = beyGramPalette()
    val shape = RoundedCornerShape(50)
    // Liquid Glass: a chip is a tint of the bubble it sits in and carries no outline, so the bubble keeps the only stroke.
    val glass = LocalDesignSystem.current.surfaces.treatment == SurfaceTreatment.Glass
    val fill = when {
        glass && reaction.isChosen -> palette.accent.copy(alpha = 0.2f)
        glass -> palette.messageText.copy(alpha = 0.08f)
        reaction.isChosen -> palette.accentSoft
        else -> palette.surface2
    }
    val description = when {
        reaction.isPaid -> stringResource(R.string.chat_reaction_paid_description, reaction.count)
        reaction.customEmojiId == 0L -> stringResource(R.string.chat_reaction_description, reaction.emoji, reaction.count)
        else -> stringResource(R.string.chat_reaction_custom_description, reaction.count)
    }
    val participants = onViewParticipants?.takeUnless { reaction.isPaid || !interactive }
    val flight = LocalReactionFlight.current
    val target = motionMessageId?.let { ReactionFlightTarget(it, reaction.option.identity()) }
    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    val scale = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(reaction.count to reaction.isChosen) }
    LaunchedEffect(reaction.count, reaction.isChosen, motion) {
        val next = reaction.count to reaction.isChosen
        if (previous != next && !reaction.isPaid && !motion.isInstant) {
            previous = next
            scale.snapTo(1f + 0.14f * motion.intensity)
            scale.animateTo(1f, motion.animationSpec())
        } else {
            previous = next
            scale.snapTo(1f)
        }
    }
    if (flight != null && target != null) {
        DisposableEffect(flight, target) { onDispose { flight.anchors.remove(target) } }
    }
    // Compact vertical geometry; Compose expands small click targets for touch input.
    Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
            .semantics { contentDescription = description; selected = reaction.isChosen }
            .then(if (interactive) Modifier.combinedClickable(
                role = Role.Button,
                onClick = { onToggle(reaction.option) },
                onLongClickLabel = if (participants != null) stringResource(R.string.chat_reaction_participants) else null,
                onLongClick = participants?.let { open -> { open(reaction.option) } }
            ) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.clip(shape)
                .background(fill)
                .then(if (reaction.isChosen && !glass) Modifier.border(1.dp, palette.accent, shape) else Modifier)
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .then(if (flight == null || target == null) Modifier else Modifier.onGloballyPositioned { flight.anchors[target] = it })
                    .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            ) {
                ReactionGlyph(reaction.option, 18.dp, 15.sp, observeCustomEmoji, observeFile, downloadFile)
            }
            Spacer(Modifier.width(4.dp))
            if (participants != null && reaction.recentParticipants.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                    reaction.recentParticipants.forEach { participant ->
                        key(participant.key) {
                            TelegramAvatar(
                                initials = participant.name.take(1),
                                color = palette.accentSoft,
                                size = 14.dp,
                                photo = participant.photo,
                                observeFile = observeFile,
                                downloadFile = downloadFile,
                                decodeAtDisplaySize = true
                            )
                        }
                    }
                }
            } else {
                Text(
                    reaction.count.toString(),
                    color = if (reaction.isChosen) palette.accentInk else palette.textSecondary,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/** A reaction as it is drawn: its emoji text, a custom emoji's sticker, or the paid Stars star. */
@Composable
internal fun ReactionGlyph(
    option: ReactionOption, size: Dp, fontSize: TextUnit,
    observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>, observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit, animated: Boolean = true
) {
    if (option.isPaid) {
        Icon(Icons.Rounded.Star, contentDescription = null, tint = PaidReactionTint, modifier = Modifier.size(size))
        return
    }
    if (option.customEmojiId == 0L) {
        Text(emojiPresentation(option.emoji.ifBlank { CUSTOM_EMOJI_FALLBACK }), fontSize = fontSize, fontFamily = SystemEmojiFont)
        return
    }
    val custom by remember(option.customEmojiId) { observeCustomEmoji(option.customEmojiId) }.collectAsStateWithLifecycle()
    ReactionCustomGlyph(custom, size, fontSize, observeFile, downloadFile, animated)
}

@Composable
private fun ReactionCustomGlyph(
    emoji: CustomEmoji?, size: Dp, fontSize: TextUnit,
    observeFile: (Int) -> StateFlow<MediaFileState>, downloadFile: (Int) -> Unit, animated: Boolean,
) {
    // A chip must never collapse to an empty box while TDLib looks the sticker up, or after it reports that the id is gone.
    if (emoji == null) {
        Text(emojiPresentation(CUSTOM_EMOJI_FALLBACK), fontSize = fontSize, fontFamily = SystemEmojiFont)
        return
    }
    CustomEmojiImage(emoji, size, observeFile, downloadFile, animated = animated) {
        Text(emojiPresentation(emoji.emoji.ifBlank { CUSTOM_EMOJI_FALLBACK }), fontSize = fontSize, fontFamily = SystemEmojiFont)
    }
}

private const val CUSTOM_EMOJI_FALLBACK = "🙂"
internal val PaidReactionTint = Color(0xFFFFB300)

internal fun filterReactionCatalog(
    options: List<ReactionOption>,
    query: String,
    matches: EmojiPickerSearchResults?,
    allowAnyCustomEmoji: Boolean = false
): List<ReactionOption> {
    if (query.isBlank()) return options
    val normalized = query.replace("\uFE0F", "")
    val unicode = matches?.unicode.orEmpty().mapTo(hashSetOf()) { it.replace("\uFE0F", "") }
    val custom = matches?.custom.orEmpty().toSet()
    val listed = options.filter { option ->
        when {
            option.isPaid -> false
            option.customEmojiId != 0L -> option.customEmojiId in custom
            else -> option.emoji.replace("\uFE0F", "").let { it == normalized || it in unicode }
        }
    }
    if (!allowAnyCustomEmoji) return listed
    return (listed + custom.filter { it > 0L }.map { ReactionOption("", it) }).distinctBy(ReactionOption::identity)
}

internal fun allowedReactionPacks(packs: List<CustomEmojiSetBrief>, allowedIds: Set<Long>): List<CustomEmojiSetBrief> =
    packs.filter { pack -> pack.covers.any { it in allowedIds } }.distinctBy { it.id }

internal fun reactionsInPack(options: List<ReactionOption>, packIds: Collection<Long>): List<ReactionOption> =
    options.filter { !it.isPaid && it.customEmojiId != 0L && it.customEmojiId in packIds }

@Composable
internal fun MessageReactionCatalog(
    options: List<ReactionOption>,
    chosen: Set<ReactionOption>,
    query: String,
    onQueryChange: (String) -> Unit,
    catalog: ConversationRepository?,
    observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onPick: (ReactionOption) -> Unit,
    onPickAt: ((ReactionOption, Offset) -> Unit)? = null,
    customAccess: CustomReactionAccess = CustomReactionAccess.Unavailable,
    onCollapse: (() -> Unit)? = null
) {
    val locales = LocalConfiguration.current.locales
    val languages = remember(locales) { (List(locales.size()) { locales[it].language } + "en").distinct() }
    val needle = query.trim()
    val allowAnyCustomEmoji = customAccess == CustomReactionAccess.Allowed
    val allowedIds = remember(options) { options.mapNotNullTo(hashSetOf()) { it.customEmojiId.takeIf { id -> id > 0L } } }
    val includeCustom = allowAnyCustomEmoji || allowedIds.isNotEmpty()
    val searchKeywords = catalog != null && (
        needle.any(Char::isLetter) || (includeCustom && emojiClusterRanges(needle).singleOrNull() == needle.indices)
    )
    var matches by remember(needle, catalog, languages, includeCustom) { mutableStateOf<Result<EmojiPickerSearchResults>?>(null) }
    var attempt by remember(needle) { mutableIntStateOf(0) }
    LaunchedEffect(needle, catalog, languages, includeCustom, attempt) {
        if (catalog == null || !searchKeywords) return@LaunchedEffect
        matches = null
        delay(300)
        val found = catalog.searchReactionEmoji(needle, languages, includeCustom)
        coroutineContext.ensureActive()
        matches = found
    }
    var showPremium by remember(catalog, needle, customAccess) { mutableStateOf(false) }
    var packList by remember(catalog, customAccess, includeCustom) { mutableStateOf<Result<List<CustomEmojiSetBrief>>?>(null) }
    var packListAttempt by remember(catalog, customAccess) { mutableIntStateOf(0) }
    LaunchedEffect(catalog, includeCustom, allowAnyCustomEmoji, packListAttempt) {
        if (catalog == null || !includeCustom) return@LaunchedEffect
        packList = null
        val installed = catalog.installedCustomEmojiSets()
        val found = if (allowAnyCustomEmoji && installed.getOrNull().isNullOrEmpty()) {
            catalog.recommendedCustomEmojiSets()
        } else installed
        coroutineContext.ensureActive()
        packList = found
    }
    val packs = remember(packList, allowedIds, allowAnyCustomEmoji) {
        val found = packList?.getOrNull().orEmpty()
        if (allowAnyCustomEmoji) found.distinctBy { it.id } else allowedReactionPacks(found, allowedIds)
    }
    var selectedPackId by remember(catalog, needle, customAccess) { mutableStateOf<Long?>(null) }
    val selectedPack = packs.firstOrNull { it.id == selectedPackId }.takeIf { needle.isBlank() }
    var selectedPackIds by remember(catalog, selectedPack) { mutableStateOf<Result<List<Long>>?>(null) }
    var packAttempt by remember(selectedPack) { mutableIntStateOf(0) }
    LaunchedEffect(catalog, selectedPack, packAttempt) {
        if (catalog == null || selectedPack == null) return@LaunchedEffect
        val ids = catalog.customEmojiSetIds(selectedPack.id)
        coroutineContext.ensureActive()
        selectedPackIds = ids
    }
    val visible = remember(options, needle, matches, selectedPack, selectedPackIds, showPremium, packs, allowAnyCustomEmoji) {
        when {
            needle.isNotBlank() -> filterReactionCatalog(options, needle, matches?.getOrNull(), allowAnyCustomEmoji)
            selectedPack != null -> {
                val ids = selectedPackIds?.getOrNull() ?: selectedPack.covers
                if (allowAnyCustomEmoji) ids.distinct().filter { it > 0L }.map { ReactionOption("", it) }
                else reactionsInPack(options, ids.toHashSet())
            }
            showPremium -> {
                val ids = options.map { it.customEmojiId } + packs.flatMap { it.covers }
                ids.asSequence().filter { it > 0L }.distinct().take(24).map { ReactionOption("", it) }.toList()
            }
            else -> options
        }
    }
    val chosenIdentities = remember(chosen) { chosen.mapTo(hashSetOf(), ReactionOption::identity) }
    Column(Modifier.fillMaxWidth()) {
        ReactionCatalogSearch(query, { onQueryChange(it.take(80)) }, onCollapse)
        if (needle.isBlank() && customAccess != CustomReactionAccess.Unavailable) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = !showPremium,
                    onClick = { showPremium = false; selectedPackId = null },
                    label = { Text(stringResource(R.string.sticker_panel_tab_emoji), maxLines = 1) }
                )
                FilterChip(
                    selected = showPremium,
                    onClick = { showPremium = true },
                    label = { Text(stringResource(R.string.premium_title), maxLines = 1) },
                    leadingIcon = if (customAccess == CustomReactionAccess.Locked) {
                        { Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp)) }
                    } else null
                )
            }
        }
        if (needle.isBlank() && packs.isNotEmpty() && (showPremium || !allowAnyCustomEmoji)) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                lazyRowItems(packs, key = { it.id }) { pack ->
                    FilterChip(
                        selected = selectedPackId == pack.id,
                        onClick = { selectedPackId = pack.id.takeUnless { it == selectedPackId } },
                        label = { Text(pack.title, maxLines = 1) }
                    )
                }
            }
        }
        if (selectedPackIds?.isFailure == true) {
            TextButton(onClick = { packAttempt++ }) { Text(stringResource(R.string.common_retry)) }
        }
        when {
            showPremium && customAccess == CustomReactionAccess.Locked ->
                Text(stringResource(R.string.err_premium_required), Modifier.padding(12.dp))
            visible.isNotEmpty() -> LazyVerticalGrid(
                columns = GridCells.Adaptive(48.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                val paid = visible.firstOrNull { it.isPaid }
                if (paid != null) {
                    item(key = "paid-action", span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(onClick = { onPick(paid) }) {
                            Icon(Icons.Rounded.Star, null, tint = PaidReactionTint, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.paid_reaction_pick_description))
                        }
                    }
                }
                items(visible.filterNot { it.isPaid }, key = ::reactionPickerKey) { option ->
                    ReactionPickerCell(option, option.identity() in chosenIdentities, observeCustomEmoji, observeFile, downloadFile, onPick, onPickAt)
                }
            }
            showPremium && packList?.isFailure == true ->
                TextButton(onClick = { packListAttempt++ }) { Text(stringResource(R.string.common_retry)) }
            (searchKeywords && matches == null) || (showPremium && catalog != null && packList == null) -> Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp))
            }
            matches?.isFailure == true -> TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.common_retry)) }
            else -> PanelEmpty(stringResource(R.string.sticker_panel_empty_search))
        }
    }
}

@Composable
private fun ReactionCatalogSearch(query: String, onQueryChange: (String) -> Unit, onCollapse: (() -> Unit)?) {
    val palette = beyGramPalette()
    var editing by remember { mutableStateOf(query.isNotEmpty()) }
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val searchLabel = stringResource(R.string.chat_reaction_search)
        if (editing) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).focusRequester(requester),
                singleLine = true,
                placeholder = { Text(searchLabel) }
            )
            LaunchedEffect(Unit) {
                requester.requestFocus()
                keyboard?.show()
            }
        } else {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                    .background(palette.surface2).clickable(role = Role.Button) { editing = true }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                Text(searchLabel, color = palette.textSecondary, fontSize = 14.sp)
            }
        }
        if (onCollapse != null) {
            IconButton(onClick = { keyboard?.hide(); onCollapse() }) {
                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_back), tint = palette.accent)
            }
        }
    }
}

private fun reactionPickerKey(option: ReactionOption): String = when {
    option.isPaid -> "paid"
    option.customEmojiId != 0L -> "#${option.customEmojiId}"
    else -> option.emoji
}

@Composable
internal fun ReactionPickerCell(
    option: ReactionOption,
    isChosen: Boolean,
    observeCustomEmoji: (Long) -> StateFlow<CustomEmoji?>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onPick: (ReactionOption) -> Unit,
    onPickAt: ((ReactionOption, Offset) -> Unit)? = null
) {
    val palette = beyGramPalette()
    val description = when {
        option.isPaid -> stringResource(R.string.paid_reaction_pick_description)
        option.customEmojiId != 0L -> stringResource(
            if (isChosen) R.string.chat_reaction_custom_remove_description else R.string.chat_reaction_custom_pick_description
        )
        else -> stringResource(
            if (isChosen) R.string.chat_reaction_remove_description else R.string.chat_reaction_pick_description, option.emoji
        )
    }
    val isCustom = !option.isPaid && option.customEmojiId != 0L
    val custom = if (isCustom) {
        val current by remember(option.customEmojiId, observeCustomEmoji) {
            observeCustomEmoji(option.customEmojiId)
        }.collectAsStateWithLifecycle()
        current?.takeIf { it.customEmojiId == option.customEmojiId }
    } else null
    val glyphLabel = custom?.emoji?.takeIf { it.isNotBlank() }
    val coordinates = remember(option) { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .background(if (isChosen) palette.accentSoft else Color.Transparent)
            .semantics {
                this[SemanticsProperties.ContentDescription] = listOfNotNull(description, glyphLabel)
                selected = isChosen
            }
            .clickable(role = Role.Button) {
                val source = coordinates[0]?.mediaScreenBounds()?.center
                if (onPickAt != null && source != null) onPickAt(option, source) else onPick(option)
            },
        contentAlignment = Alignment.Center
    ) {
        Box(if (onPickAt == null) Modifier else Modifier.onGloballyPositioned { coordinates[0] = it }) {
            if (isCustom) {
                // Keep one focus description while the fallback text switches to decorative artwork.
                Box(Modifier.clearAndSetSemantics {}) {
                    ReactionCustomGlyph(custom, 26.dp, 23.sp, observeFile, downloadFile, animated = false)
                }
            } else {
                ReactionGlyph(option, 26.dp, 23.sp, observeCustomEmoji, observeFile, downloadFile, animated = false)
            }
        }
    }
}
