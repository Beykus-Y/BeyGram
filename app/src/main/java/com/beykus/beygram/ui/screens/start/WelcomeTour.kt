package com.beykus.beygram.ui.screens.start

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.*
import com.beykus.beygram.ui.components.*
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.chat.PatternWallpaper
import com.beykus.beygram.ui.screens.theme.wallpaperPresetNameRes

internal sealed interface WelcomeAction {
    val label: Int
    data class TryWallpaper(val wallpaper: ChatWallpaper.Preset) : WelcomeAction {
        override val label = R.string.welcome_try
    }
}

internal data class WelcomePage(
    val title: Int,
    val detail: Int,
    val action: WelcomeAction? = null,
    val preview: (@Composable () -> Unit)? = null
)

internal class WelcomeStory(
    val edition: Int,
    val teaser: Int,
    val pages: List<WelcomePage>,
    val thumbnail: (@Composable (Modifier) -> Unit)? = null
) {
    init { require(pages.isNotEmpty()) }
}

private fun wallpaperPage(id: String, detail: Int, incoming: Int, outgoing: Int): WelcomePage {
    val preset = requireNotNull(wallpaperPreset(id))
    return WelcomePage(wallpaperPresetNameRes(id), detail, WelcomeAction.TryWallpaper(ChatWallpaper.Preset(id))) {
        WallpaperExample(preset, incoming, outgoing)
    }
}

private val currentStory = WelcomeStory(
    edition = WelcomeEdition,
    teaser = R.string.welcome_teaser,
    pages = listOf(
        wallpaperPage("first-light", R.string.welcome_first_story, R.string.welcome_sample_a, R.string.welcome_sample_b),
        wallpaperPage("silk-tide", R.string.welcome_second_story, R.string.welcome_silk_a, R.string.welcome_silk_b)
    ),
    thumbnail = { modifier ->
        PatternWallpaper(requireNotNull(wallpaperPreset("first-light")), ChatWallpaper.MAX_PATTERN_INTENSITY, modifier)
    }
)

@Composable
private fun WallpaperExample(preset: WallpaperPresetSpec, incoming: Int, outgoing: Int) {
    val palette = beyGramPalette()
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))) {
        PatternWallpaper(preset, ChatWallpaper.DEFAULT_PATTERN_INTENSITY,
            Modifier.matchParentSize())
        // Decorative, local example bubbles only. Do not fetch the user's actual messages.
        Column(
            Modifier.fillMaxWidth().heightIn(min = 224.dp).padding(16.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.Center
        ) {
            Text(stringResource(incoming),
                Modifier.padding(end = 32.dp).background(palette.incomingBubble, RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp), color = palette.textPrimary)
            Spacer(Modifier.height(22.dp))
            Text(stringResource(outgoing),
                Modifier.align(Alignment.End).padding(start = 32.dp)
                    .background(palette.outgoingBubble, RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp), color = palette.messageText)
        }
    }
}

/** Scrolling inbox entry instead of an automatic modal on top of a chat or permission prompt. */
@Composable
internal fun WelcomeEntry(onOpen: () -> Unit, onDismiss: () -> Unit, story: WelcomeStory = currentStory) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp)).background(palette.surface2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).testTag("welcome-open").clickable(role = Role.Button, onClick = onOpen).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            story.thumbnail?.let { thumbnail ->
                thumbnail(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)))
                Spacer(Modifier.width(12.dp))
            }
            Column {
                Text(stringResource(R.string.welcome_news), style = MaterialTheme.typography.titleSmall,
                    color = palette.textPrimary, fontWeight = FontWeight.Bold)
                Text(stringResource(story.teaser), style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
            }
        }
        CloseTour(onDismiss)
    }
}

@Composable
private fun CloseTour(onClose: () -> Unit) {
    IconButton(onClick = onClose, modifier = Modifier.size(48.dp).testTag("welcome-close")) {
        Icon(Icons.Rounded.Close, stringResource(R.string.common_close), tint = beyGramPalette().textSecondary)
    }
}

/** User-paced and replayable. The CTA opens the usual unsaved Appearance draft, never writes settings. */
@Composable
internal fun WelcomeTour(
    onClose: () -> Unit,
    story: WelcomeStory = currentStory,
    onAction: (WelcomeAction) -> Unit
) {
    val pages = story.pages
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.PickerSwitch)
    var page by rememberSaveable(story.edition) { mutableIntStateOf(0) }
    val current = pages.getOrElse(page) { pages.first() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.welcome_news),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            CloseTour(onClose)
        }
        Spacer(Modifier.height(8.dp))
        Crossfade(current, animationSpec = motion.animationSpec(), label = "Edition page") { item ->
            Column(Modifier.fillMaxWidth()) {
                item.preview?.let { preview ->
                    preview()
                    Spacer(Modifier.height(20.dp))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(item.title),
                        Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    if (pages.size > 1) Text("${pages.indexOf(item) + 1} / ${pages.size}", style = MaterialTheme.typography.labelLarge,
                        color = palette.textSecondary)
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(item.detail), style = MaterialTheme.typography.bodyLarge, color = palette.textSecondary)
            }
        }
        Spacer(Modifier.height(24.dp))
        current.action?.let { action ->
            Button(onClick = { onAction(action) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("welcome-try")) {
                Text(stringResource(action.label))
            }
        }
        if (pages.size > 1) TextButton(
            onClick = { page = (page + 1) % pages.size },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("welcome-other")
        ) {
            Text(stringResource(if (page == pages.lastIndex) R.string.welcome_again else R.string.welcome_other))
        }
    }
}
