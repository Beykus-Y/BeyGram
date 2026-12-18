package com.beykus.beygram.ui.screens.music

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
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
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.screens.playback.loadTrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sin

internal enum class SimpleTrackAction { Play, Continue, Playing, Loading, Retry, InPlayer }

@Composable
internal fun SimpleMusicHome(
    recordings: List<SimpleRecording>, featured: SimpleRecording?, loading: Boolean, storageError: Boolean,
    stateFor: (SimpleRecording) -> SimpleTrackAction,
    localCoverFor: (SimpleRecording) -> SimpleLocalCover?,
    onRetry: () -> Unit, onBack: () -> Unit, onSearch: () -> Unit, onSettings: () -> Unit,
    onFavorites: () -> Unit, onPlay: (SimpleRecording, SimpleTrackAction) -> Unit, bottomBar: @Composable () -> Unit,
) {
    val palette = beyGramPalette()
    val repeatedLabels = remember(recordings) {
        recordings.groupingBy { it.title.trim().lowercase() to it.artist.trim().lowercase() }
            .eachCount().filterValues { it > 1 }.keys
    }
    val others = remember(recordings, featured) { recordings.filterNot { it.id == featured?.id } }
    MyMusicShell(
        showSourceSwitch = false, selectedSource = MusicHomeSource.Telegram,
        providerLabel = "", onSelectSource = {}, onBack = onBack, onSearch = onSearch,
        onSettings = onSettings, bottomBar = bottomBar,
    ) { insets, _ ->
        item("simple-top") { Spacer(Modifier.height(insets.top + 6.dp)) }
        item("simple-shortcuts") { ListeningShortcuts(onSearch, onFavorites) }
        if (storageError) item("simple-error") { MusicRetryRow(stringResource(R.string.music_storage_error), onRetry) }
        if (featured == null) {
            item("simple-empty") {
                if (loading && !storageError) MusicLoadingSkeleton() else {
                    val shape = styledShape(22.dp)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(shape).background(palette.surface).testTag("simple-empty").padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SignalArtwork(0, null, Modifier.fillMaxWidth().height(64.dp), prominent = true)
                        Text(stringResource(R.string.simple_home_empty), color = palette.textPrimary,
                            fontSize = 25.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.simple_home_empty_hint), color = palette.textSecondary, fontSize = 15.sp)
                    }
                }
            }
        } else {
            item("simple-feature:" + featured.id, contentType = "simple-feature") {
                val action = stateFor(featured)
                ListeningStage(featured, repeatedLabels, action, localCoverFor(featured)) { onPlay(featured, action) }
            }
            if (others.isNotEmpty()) {
                item("simple-heading") {
                    Text(
                        stringResource(R.string.simple_home_more),
                        Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 5.dp).semantics { heading() },
                        color = palette.textPrimary, fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-.40).sp,
                    )
                }
                itemsIndexed(others, key = { _, recording -> recording.id }, contentType = { _, _ -> "simple-track" }) { index, recording ->
                    val action = stateFor(recording)
                    ListeningTrackRow(recording, action, repeatedLabels, localCoverFor(recording), index < others.lastIndex) {
                        onPlay(recording, action)
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningShortcuts(onSearch: () -> Unit, onFavorites: () -> Unit) {
    val palette = beyGramPalette()
    val shape = styledShape(16.dp)
    val glass = LocalDesignSystem.current.usesGlassPanels
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        val stack = maxWidth < 300.dp && LocalDensity.current.fontScale >= 1.4f || LocalDensity.current.fontScale >= 1.7f
        val search: @Composable (Modifier) -> Unit = { modifier ->
            Row(
                modifier.heightIn(min = 48.dp).clip(shape).background(palette.surface2)
                    .then(if (glass) Modifier.border(1.dp, palette.textPrimary.copy(alpha = .085f), shape) else Modifier)
                    .clickable(role = Role.Button, onClick = onSearch).testTag("simple-home-find")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.simple_home_find), color = palette.textPrimary, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        val favorites: @Composable (Modifier) -> Unit = { modifier ->
            Row(
                modifier.heightIn(min = 48.dp).clip(shape)
                    .clickable(role = Role.Button, onClick = onFavorites).testTag("simple-home-favorites")
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.FavoriteBorder, null, tint = palette.accent, modifier = Modifier.size(19.dp))
                Text(stringResource(R.string.music_favorites_title), color = palette.textPrimary, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        if (stack) Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            search(Modifier.fillMaxWidth())
            favorites(Modifier.fillMaxWidth())
        } else Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            search(Modifier.weight(1f))
            favorites(Modifier)
        }
    }
}

@Composable
private fun ListeningStage(
    recording: SimpleRecording,
    repeated: Set<Pair<String, String>>,
    action: SimpleTrackAction,
    cover: SimpleLocalCover?,
    onTap: () -> Unit,
) {
    val palette = beyGramPalette()
    val shape = styledShape(23.dp)
    val glass = LocalDesignSystem.current.usesGlassPanels
    val deep = lerp(Color(0xFF08091B), palette.accent, .13f)
    val tint = lerp(Color(0xFFCABFFF), palette.accent, .30f)
    val parchment = Color(0xFFFAF8FF)
    val dim = Color(0xFFDBD4E9)
    val headingText = stringResource(if (action == SimpleTrackAction.Playing) R.string.simple_home_now else R.string.simple_home_feature)
    val unknownArtist = stringResource(R.string.simple_home_artist_hint)
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape)
            .background(Brush.linearGradient(listOf(deep, Color(0xFF0A0B1A))))
            .border(.75.dp, Brush.verticalGradient(listOf(tint.copy(alpha = if (glass) .54f else .32f),
                tint.copy(alpha = .12f))), shape)
            .testTag("simple-feature"),
    ) {
        val expandedText = LocalDensity.current.fontScale >= 1.45f || maxWidth < 296.dp
        if (!expandedText) {
            SignalArtwork(recording.id.hashCode(), cover, Modifier.align(Alignment.TopEnd)
                .padding(end = 11.dp, top = 13.dp).size(127.dp, 134.dp),
                prominent = true)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(5.dp).background(Color(0xFFE1D7FF), CircleShape))
                Text(headingText, color = tint, fontSize = 11.sp, lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = .9.sp, modifier = Modifier.semantics { heading() })
            }
            Spacer(Modifier.height(9.dp))
            val titleGap = if (expandedText) 0.dp else 119.dp
            Text(
                recording.title, Modifier.padding(end = titleGap),
                color = parchment, fontSize = 26.sp, lineHeight = 28.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = (-.65).sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Column(Modifier.padding(end = titleGap)) {
                Byline(recording, repeated, dim, missingArtist = unknownArtist)
            }
            Spacer(Modifier.height(12.dp))
            val buttonText = stringResource(action.labelResource)
            val actionLabel = stringResource(R.string.simple_home_named_action, buttonText, recording.title)
            Row(
                Modifier.heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (action == SimpleTrackAction.Loading || action == SimpleTrackAction.InPlayer) Color(0xFF433857) else Color(0xFFE1D7FF))
                    .clickable(enabled = action != SimpleTrackAction.Loading && action != SimpleTrackAction.InPlayer, role = Role.Button,
                        onClickLabel = actionLabel, onClick = onTap)
                    .testTag("simple-feature-action").padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val ink = if (action == SimpleTrackAction.Loading || action == SimpleTrackAction.InPlayer) parchment else Color(0xFF211637)
                TrackActionIcon(action, ink, 19.dp)
                Text(buttonText, color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp)
            }
            if (action == SimpleTrackAction.Retry) Text(
                stringResource(R.string.simple_home_play_failed),
                color = Color(0xFFFFC1CF), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

internal val SimpleTrackAction.labelResource: Int
    get() = when (this) {
        SimpleTrackAction.Play -> R.string.simple_home_play_track
        SimpleTrackAction.Continue -> R.string.simple_home_resume
        SimpleTrackAction.Playing -> R.string.simple_home_pause
        SimpleTrackAction.Loading -> R.string.simple_home_loading_track
        SimpleTrackAction.Retry -> R.string.simple_home_retry_track
        SimpleTrackAction.InPlayer -> R.string.simple_home_in_player
    }

@Composable
private fun TrackActionIcon(action: SimpleTrackAction, tint: Color, size: androidx.compose.ui.unit.Dp) {
    if (action == SimpleTrackAction.Loading) {
        CircularProgressIndicator(Modifier.size(size - 4.dp), color = tint, strokeWidth = 2.dp)
    } else {
        Icon(when (action) {
            SimpleTrackAction.Playing -> Icons.Rounded.Pause
            SimpleTrackAction.Retry -> Icons.Rounded.Replay
            SimpleTrackAction.InPlayer -> Icons.Rounded.Headphones
            else -> Icons.Rounded.PlayArrow
        }, contentDescription = null, modifier = Modifier.size(size), tint = tint)
    }
}

@Composable
private fun ListeningTrackRow(
    recording: SimpleRecording, action: SimpleTrackAction, repeated: Set<Pair<String, String>>,
    cover: SimpleLocalCover?, separator: Boolean, onPlay: () -> Unit,
) {
    val palette = beyGramPalette()
    val actionName = stringResource(action.labelResource)
    val actionLabel = stringResource(R.string.simple_home_named_action, actionName, recording.title)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 55.dp).clip(styledShape(10.dp))
                .clickable(enabled = action != SimpleTrackAction.Loading && action != SimpleTrackAction.InPlayer, role = Role.Button,
                    onClickLabel = actionLabel, onClick = onPlay).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SignalArtwork(recording.id.hashCode(), cover, Modifier.size(37.dp), false)
            Column(Modifier.weight(1f)) {
                Text(recording.title, color = palette.textPrimary, fontSize = 15.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Byline(recording, repeated)
                if (action == SimpleTrackAction.Retry) Text(stringResource(R.string.simple_home_play_failed),
                    color = palette.textSecondary, fontSize = 13.sp)
            }
            if (LocalDensity.current.fontScale < 1.35f && recording.duration > 0) Text(
                "${recording.duration / 60}:${(recording.duration % 60).toString().padStart(2, '0')}", color = palette.textSecondary, fontSize = 12.sp, maxLines = 1,
            )
            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                TrackActionIcon(action, palette.accent, 22.dp)
            }
        }
        if (separator) Box(Modifier.fillMaxWidth().padding(start = 47.dp).height(.5.dp)
            .background(palette.textPrimary.copy(alpha = .11f)))
    }
}

@Composable
internal fun Byline(
    item: SimpleRecording, repeated: Set<Pair<String, String>>,
    ink: Color = beyGramPalette().textSecondary, missingArtist: String? = null,
) {
    val source = if ((item.title.trim().lowercase() to item.artist.trim().lowercase()) in repeated) {
        when (item) {
            is SimpleRecording.Telegram -> stringResource(R.string.music_source_telegram)
            is SimpleRecording.Catalog -> if (item.track.source == ProviderSource.SoundCloud) "SoundCloud" else stringResource(R.string.yandex_library_title)
        }
    } else ""
    val label = listOf(item.artist.ifBlank { missingArtist.orEmpty() }, source).filter { it.isNotBlank() }.joinToString(" · ")
    if (label.isNotBlank()) Text(label, color = ink, fontSize = 13.sp, lineHeight = 17.sp,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** Static editorial line art, not album metadata. Verified existing local covers are never replaced with other tracks' covers. */
@Composable
private fun SignalArtwork(seed: Int, cover: SimpleLocalCover?, modifier: Modifier, prominent: Boolean) {
    val accent = beyGramPalette().accent
    val mode = Math.floorMod(seed, 3)
    val glow = lerp(accent, when (mode) {
        0 -> Color(0xFFFF8DBE)
        1 -> Color(0xFF88F2E0)
        else -> Color(0xFFABA7FF)
    }, .66f)
    val bright = lerp(glow, Color.White, .42f)
    val dark = lerp(Color(0xFF151629), glow, .16f)
    val shape = styledShape(if (prominent) 14.dp else 8.dp)
    val bitmap: Bitmap? = if (cover == null) null else key(cover) {
        produceState<Bitmap?>(null, cover) {
            value = withContext(Dispatchers.IO) { loadTrackArtwork(cover.path, cover.audio) }
        }.value
    }
    Box(modifier.clip(shape).background(dark).border(.75.dp, glow.copy(alpha = .36f), shape)) {
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize().testTag("simple-cached-cover"), contentScale = ContentScale.Crop)
        } else Canvas(Modifier.fillMaxSize().testTag("simple-signal-art")) {
            val w = size.width
            val h = size.height
            val focus = Offset(.80f * w, .29f * h)
            drawRect(Brush.radialGradient(listOf(glow.copy(alpha = .65f), dark, Color(0xFF111328)),
                center = focus, radius = w * 1.02f))
            if (prominent) {
                val gridInk = bright.copy(alpha = .12f)
                repeat(7) { i ->
                    val x = w * (.12f + i * .125f)
                    drawLine(gridInk, Offset(x, h * .08f), Offset(x, h * .93f), .45.dp.toPx())
                }
                repeat(5) { i ->
                    val y = h * (.15f + i * .173f)
                    drawLine(gridInk, Offset(w * .08f, y), Offset(w * .94f, y), .45.dp.toPx())
                }
            }
            val strands = if (prominent) 17 else 7
            repeat(strands) { i ->
                val t = i.toFloat() / (strands - 1)
                val path = Path()
                repeat(35) { j ->
                    val x = j / 34f
                    val wave = sin((x * (4.2 + mode * .42) + t * 1.7 + .25) * Math.PI).toFloat()
                    val y = .37f + .38f * t - .27f * x + wave * (x * .08f + .055f)
                    if (j == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h)
                }
                drawPath(path, lerp(glow, bright, t).copy(alpha = .33f + t * .57f),
                    style = Stroke(width = (if (prominent) .85.dp else .60.dp).toPx()))
            }
            if (prominent) {
                val tip = Offset(w * .78f, h * .73f)
                drawCircle(bright.copy(alpha = .22f), radius = w * .12f, center = tip, style = Stroke(.75.dp.toPx()))
                drawCircle(bright.copy(alpha = .82f), radius = 2.2.dp.toPx(), center = tip)
                val y = h * .84f
                drawLine(bright.copy(alpha = .62f), Offset(w * .112f, y), Offset(w * .29f, y), .75.dp.toPx())
                drawLine(bright.copy(alpha = .35f), Offset(w * .112f, y + 3.dp.toPx()), Offset(w * .21f, y + 3.dp.toPx()), .65.dp.toPx())
            }
        }
    }
}
