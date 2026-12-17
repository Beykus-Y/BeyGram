package com.beykus.beygram.ui.screens.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.styledShape

/** One record sleeve, then a continuous track list. The line art is decoration, not a fictional album cover. */
@Composable
internal fun SimpleMusicHome(
    recordings: List<SimpleRecording>, loading: Boolean, storageError: Boolean,
    onRetry: () -> Unit, onBack: () -> Unit, onSearch: () -> Unit, onSettings: () -> Unit,
    onPlay: (SimpleRecording) -> Unit, bottomBar: @Composable () -> Unit,
) {
    val palette = beyGramPalette()
    val repeatedLabels = remember(recordings) {
        recordings.groupingBy { it.title.trim().lowercase() to it.artist.trim().lowercase() }
            .eachCount().filterValues { it > 1 }.keys
    }
    MyMusicShell(
        showSourceSwitch = false, selectedSource = MusicHomeSource.Telegram,
        providerLabel = "", onSelectSource = {}, onBack = onBack, onSearch = onSearch,
        onSettings = onSettings, bottomBar = bottomBar,
    ) { insets, _ ->
        item("simple-top") { Spacer(Modifier.height(insets.top + 6.dp)) }
        if (storageError) item("simple-error") { MusicRetryRow(stringResource(R.string.music_storage_error), onRetry) }
        if (recordings.isEmpty()) {
            item("simple-empty") {
                if (loading && !storageError) MusicLoadingSkeleton() else {
                    Column(Modifier.fillMaxWidth().padding(24.dp).testTag("simple-empty")) {
                        SleeveArt(Modifier.fillMaxWidth().height(80.dp))
                        Spacer(Modifier.height(18.dp))
                        Text(stringResource(R.string.simple_home_empty), color = palette.textPrimary,
                            fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.simple_home_empty_hint), color = palette.textSecondary, fontSize = 15.sp)
                        TextButton(onClick = onSearch) { Text(stringResource(R.string.music_search_action)) }
                    }
                }
            }
        } else {
            val first = recordings.first()
            item("simple-feature:" + first.id) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(styledShape(22.dp))
                    .background(Brush.linearGradient(listOf(palette.accentSoft, palette.surface)))
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.simple_home_play)) { onPlay(first) }
                    .testTag("simple-feature").padding(20.dp)) {
                    Box(Modifier.fillMaxWidth()) {
                        SleeveArt(Modifier.align(Alignment.TopEnd).width(92.dp).height(46.dp))
                        Text(stringResource(R.string.simple_home_feature), Modifier.padding(end = 94.dp),
                            color = palette.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(first.title, color = palette.textPrimary, fontSize = 28.sp, lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Byline(first, repeatedLabels)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = palette.accent, modifier = Modifier.size(24.dp))
                        Text(stringResource(R.string.simple_home_play), color = palette.textPrimary, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (recordings.size > 1) {
                item("simple-heading") {
                    Text(stringResource(R.string.simple_home_more),
                        Modifier.padding(start = 22.dp, top = 24.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
                        color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                itemsIndexed(recordings.drop(1), key = { _, recording -> recording.id }, contentType = { _, _ -> "simple-track" }) { index, recording ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
                        onClickLabel = stringResource(R.string.simple_home_play)) { onPlay(recording) }
                        .heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 2).toString().padStart(2, '0'), color = palette.textSecondary,
                            fontSize = 13.sp, maxLines = 1, modifier = Modifier.widthIn(min = 32.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Text(recording.title, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Byline(recording, repeatedLabels)
                        }
                        Icon(Icons.Rounded.PlayArrow, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Byline(item: SimpleRecording, repeated: Set<Pair<String, String>>) {
    val source = if ((item.title.trim().lowercase() to item.artist.trim().lowercase()) in repeated) {
        when (item) {
            is SimpleRecording.Telegram -> stringResource(R.string.music_source_telegram)
            is SimpleRecording.Catalog -> if (item.track.source == ProviderSource.SoundCloud) "SoundCloud" else stringResource(R.string.yandex_library_title)
        }
    } else ""
    val label = listOf(item.artist, source).filter { it.isNotBlank() }.joinToString(" · ")
    if (label.isNotBlank()) Text(label, color = beyGramPalette().textSecondary, fontSize = 14.sp, maxLines = 2,
        overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SleeveArt(modifier: Modifier) {
    val accent = beyGramPalette().accent
    Canvas(modifier.clip(styledShape(12.dp))) {
        val center = Offset(size.width * .7f, size.height * .95f)
        repeat(8) { i ->
            drawCircle(accent.copy(alpha = .2f + .035f * i), size.height * (.13f + i * .12f),
                center = center, style = Stroke(width = 1.5.dp.toPx()))
        }
        drawCircle(accent, 3.dp.toPx(), center)
    }
}
