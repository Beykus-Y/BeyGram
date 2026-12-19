package com.beykus.beygram.ui.screens.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.styledShape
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
    recommendations: List<SimpleRecording>, waveStarting: Boolean, waveFailed: Boolean, onWave: (() -> Unit)?,
    onRetry: () -> Unit, onBack: () -> Unit, onSearch: () -> Unit, onSettings: () -> Unit,
    onFavorites: () -> Unit, onPlay: (SimpleRecording, SimpleTrackAction) -> Unit, bottomBar: @Composable () -> Unit,
) {
    val palette = beyGramPalette()
    val repeatedLabels = remember(recordings) {
        recordings.groupingBy { it.title.trim().lowercase() to it.artist.trim().lowercase() }
            .eachCount().filterValues { it > 1 }.keys
    }
    val others = remember(recordings, featured) { recordings.filterNot { it.id == featured?.id } }
    val placed = remember(recommendations) { recommendations.map { it.id }.toSet() }
    val rest = remember(others, placed) { others.drop(SIMPLE_DISCOVERY_LEAD_TRACKS).filterNot { it.id in placed } }
    val hasDiscovery = onWave != null || recommendations.isNotEmpty()
    MusicGlassScaffold(
        modifier = Modifier.fillMaxSize().background(palette.screen),
        topBar = { onGlass ->
            Box(Modifier.fillMaxWidth().testTag("simple-home-top")) {
                MusicSubscreenFloatingBar(
                    title = stringResource(R.string.music_library_title),
                    scrolledFraction = 0f, alwaysShowTitle = true,
                    onBack = onBack, onGlass = onGlass,
                ) {
                    IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Settings, stringResource(R.string.music_settings_title), tint = palette.textPrimary)
                    }
                }
            }
        },
        bottomBar = bottomBar,
    ) { insets ->
        // The entire scroll viewport starts below the measured pinned header, even with a mini-player.
        // A changing-height first lazy item let its anchor slip underneath the floating chrome when the dock appeared.
        LazyColumn(
            Modifier.fillMaxSize().padding(top = insets.top).testTag("simple-home-tracks"),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            if (storageError) item("simple-error") { MusicRetryRow(stringResource(R.string.music_storage_error), onRetry) }
            if (featured == null) {
                item("simple-shortcuts") { ListeningShortcuts(onSearch, onFavorites) }
                if (onWave != null) item("simple-discovery") {
                    SimpleListeningDiscovery(onWave, waveStarting, waveFailed, emptyList(), stateFor, localCoverFor, repeatedLabels, onPlay)
                }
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
                item("simple-shortcuts") { ListeningShortcuts(onSearch, onFavorites) }
                if (others.isNotEmpty()) {
                    item("simple-heading") {
                        Text(
                            stringResource(R.string.simple_home_more),
                            Modifier.padding(start = 19.dp, top = 14.dp, end = 19.dp, bottom = 5.dp).semantics { heading() },
                            color = palette.textPrimary, fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-.40).sp,
                        )
                    }
                    itemsIndexed(others.take(SIMPLE_DISCOVERY_LEAD_TRACKS), key = { _, it -> it.id }, contentType = { _, _ -> "simple-track" }) { index, recording ->
                        val action = stateFor(recording)
                        ListeningTrackRow(recording, action, repeatedLabels, localCoverFor(recording), index < others.lastIndex && (!hasDiscovery || index < SIMPLE_DISCOVERY_LEAD_TRACKS - 1)) {
                            onPlay(recording, action)
                        }
                    }
                }
                if (hasDiscovery) item("simple-discovery") {
                    SimpleListeningDiscovery(onWave, waveStarting, waveFailed, recommendations, stateFor, localCoverFor, repeatedLabels, onPlay)
                }
                itemsIndexed(rest, key = { _, it -> it.id }, contentType = { _, _ -> "simple-track" }) { index, recording ->
                    val action = stateFor(recording)
                    ListeningTrackRow(recording, action, repeatedLabels, localCoverFor(recording), index < rest.lastIndex) {
                        onPlay(recording, action)
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleListeningDiscovery(
    onWave: (() -> Unit)?, waveStarting: Boolean, waveFailed: Boolean,
    recommendations: List<SimpleRecording>, stateFor: (SimpleRecording) -> SimpleTrackAction,
    localCoverFor: (SimpleRecording) -> SimpleLocalCover?, repeated: Set<Pair<String, String>>,
    onPlay: (SimpleRecording, SimpleTrackAction) -> Unit,
) {
    val palette = beyGramPalette()
    val shape = styledShape(18.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(shape).background(palette.surface2).testTag("simple-discovery"),
    ) {
        if (onWave != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp)
                    .clickable(enabled = !waveStarting, role = Role.Button, onClick = onWave)
                    .testTag("simple-personal-wave")
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (waveStarting) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = palette.accent, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Waves, null, tint = palette.accent, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.yandex_wave_title), color = palette.textPrimary,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(when {
                        waveStarting -> R.string.yandex_wave_starting
                        waveFailed -> R.string.yandex_wave_failed
                        else -> R.string.simple_home_wave_source
                    }), color = palette.textSecondary, fontSize = 13.sp)
                }
                if (!waveStarting) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (recommendations.isNotEmpty()) {
            if (onWave != null) Box(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(.5.dp).background(palette.divider),
            )
            Text(
                stringResource(R.string.simple_home_known_artists), color = palette.textPrimary,
                fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 3.dp).semantics { heading() },
            )
            recommendations.forEachIndexed { index, recording ->
                val action = stateFor(recording)
                ListeningTrackRow(recording, action, repeated, localCoverFor(recording), index < recommendations.lastIndex) {
                    onPlay(recording, action)
                }
            }
        }
    }
}

@Composable
private fun ListeningShortcuts(onSearch: () -> Unit, onFavorites: () -> Unit) {
    val palette = beyGramPalette()
    val shape = styledShape(14.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val scale = LocalDensity.current.fontScale
        val stack = (maxWidth < 300.dp && scale >= 1.4f) || scale >= 1.7f
        val search: @Composable (Modifier) -> Unit = { modifier ->
            Row(
                modifier.heightIn(min = 48.dp).clip(shape).background(palette.surface2)
                    .clickable(role = Role.Button, onClick = onSearch).testTag("simple-home-find")
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.simple_home_find), color = palette.textPrimary, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        val favorites: @Composable (Modifier) -> Unit = { modifier ->
            Row(
                modifier.heightIn(min = 48.dp).clip(shape)
                    .clickable(role = Role.Button, onClick = onFavorites).testTag("simple-home-favorites")
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.FavoriteBorder, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.music_favorites_title), color = palette.textPrimary, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        if (stack) Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            search(Modifier.fillMaxWidth())
            favorites(Modifier.fillMaxWidth())
        } else Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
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
    val light = palette.screen.luminance() > .5f
    val deep = lerp(palette.screen, palette.accent, if (light) .11f else .17f)
    val gleam = lerp(palette.accent, if (light) Color(0xFFCF70AA) else Color(0xFF71ACC8), .29f)
    val headingText = stringResource(if (action == SimpleTrackAction.Playing) R.string.simple_home_now else R.string.simple_home_feature)
    val unknownArtist = stringResource(R.string.simple_home_artist_hint)
    BoxWithConstraints(
        Modifier.fillMaxWidth().clipToBounds().background(
            Brush.verticalGradient(listOf(palette.screen, deep, palette.screen))
        ).testTag("simple-feature"),
    ) {
        val stageWidth = maxWidth
        val expandedText = LocalDensity.current.fontScale >= 1.45f || stageWidth < 296.dp
        if (!expandedText) {
            ListeningArtworkField(recording.id.hashCode(), cover, deep, gleam)
        }
        Column(Modifier.fillMaxWidth().padding(start = 19.dp, end = 16.dp, top = 17.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(5.dp).background(palette.accent, CircleShape))
                Text(headingText, color = palette.textSecondary, fontSize = 11.sp, lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = .65.sp,
                    modifier = Modifier.padding(end = if (expandedText) 0.dp else stageWidth * .30f).semantics { heading() })
            }
            Spacer(Modifier.height(8.dp))
            val titleGap = if (expandedText) 0.dp else stageWidth * .405f
            Text(
                recording.title, Modifier.padding(end = titleGap),
                color = palette.textPrimary, fontSize = 31.sp, lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.0).sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Column(Modifier.padding(end = titleGap)) {
                Byline(recording, repeated, palette.textSecondary, missingArtist = unknownArtist)
            }
            Spacer(Modifier.height(12.dp))
            val buttonText = stringResource(action.labelResource)
            val actionLabel = stringResource(R.string.simple_home_named_action, buttonText, recording.title)
            val interactive = action != SimpleTrackAction.Loading && action != SimpleTrackAction.InPlayer
            Row(
                Modifier.heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (interactive) palette.accent else palette.surface2)
                    .clickable(enabled = interactive, role = Role.Button, onClickLabel = actionLabel, onClick = onTap)
                    .testTag("simple-feature-action").padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                TrackActionIcon(action, if (interactive) palette.onAccent else palette.textPrimary, 19.dp)
                Text(buttonText, color = if (interactive) palette.onAccent else palette.textPrimary,
                    fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp)
            }
            if (action == SimpleTrackAction.Retry) Text(
                stringResource(R.string.simple_home_play_failed), color = palette.danger,
                fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Real cover or engraving touches the trailing edge: no separate picture frame inside a feature card. */
@Composable
private fun BoxScope.ListeningArtworkField(seed: Int, cover: SimpleLocalCover?, base: Color, gleam: Color) {
    val bitmap = rememberListeningArtwork(cover)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        Modifier.matchParentSize().wrapContentWidth(Alignment.End).fillMaxWidth(.56f).fillMaxHeight()
            .clipToBounds()
            // Isolate masking to the sleeve. A colored scrim made the boundary visible on light themes.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val faint = Color.Black.copy(alpha = .21f)
                val strong = Color.Black.copy(alpha = .90f)
                val horizontal = if (isRtl) Brush.horizontalGradient(
                    0f to Color.Black, .33f to strong, .77f to faint, 1f to Color.Transparent,
                ) else Brush.horizontalGradient(
                    0f to Color.Transparent, .23f to faint, .67f to strong, 1f to Color.Black,
                )
                val vertical = Brush.verticalGradient(
                    0f to Color.Transparent, .25f to Color.Black, .68f to Color.Black, 1f to Color.Transparent,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(horizontal, blendMode = BlendMode.DstIn)
                    drawRect(vertical, blendMode = BlendMode.DstIn)
                }
            },
    ) {
        if (bitmap == null) {
            ArtworkEngraving(seed, gleam, base, prominent = true, modifier = Modifier.matchParentSize())
        } else {
            Image(bitmap, null, Modifier.matchParentSize().testTag("simple-cached-cover"), contentScale = ContentScale.Crop)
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

/** Already-loaded local album art only; all decoding is bounded and off the UI thread. */
@Composable
private fun rememberListeningArtwork(cover: SimpleLocalCover?): androidx.compose.ui.graphics.ImageBitmap? {
    val bitmap: Bitmap? = if (cover == null) null else key(cover) {
        produceState<Bitmap?>(null, cover) {
            value = withContext(Dispatchers.IO) { loadTrackArtwork(cover.path, cover.audio) }
        }.value
    }
    return remember(bitmap) { bitmap?.asImageBitmap() }
}

@Composable
private fun SignalArtwork(seed: Int, cover: SimpleLocalCover?, modifier: Modifier, prominent: Boolean) {
    val palette = beyGramPalette()
    val mode = Math.floorMod(seed, 3)
    val glow = lerp(palette.accent, when (mode) {
        0 -> Color(0xFFFF8DBE)
        1 -> Color(0xFF88F2E0)
        else -> Color(0xFFABA7FF)
    }, .66f)
    val dark = lerp(Color(0xFF151629), glow, .16f)
    val shape = styledShape(if (prominent) 14.dp else 8.dp)
    val artwork = rememberListeningArtwork(cover)
    Box(modifier.clip(shape).background(dark).border(.65.dp, glow.copy(alpha = .31f), shape)) {
        if (artwork != null) {
            Image(artwork, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        } else ArtworkEngraving(seed, glow, dark, prominent, Modifier.matchParentSize())
    }
}

/** Static and deterministic. Paths live in the draw cache, not rebuilt while tracks scroll past. */
@Composable
private fun ArtworkEngraving(seed: Int, glow: Color, canvas: Color, prominent: Boolean, modifier: Modifier) {
    val pale = lerp(glow, Color.White, .46f)
    val phase = Math.floorMod(seed, 59) * .108
    val flavour = Math.floorMod(seed, 13)
    val motif = if (prominent) 0 else Math.floorMod(seed, 3)
    Box(modifier.testTag("simple-signal-art").drawWithCache {
        val w = size.width
        val h = size.height
        val field = Brush.radialGradient(listOf(glow.copy(alpha = .76f), canvas, canvas.copy(alpha = .40f)),
            center = Offset(w * .77f, h * .41f), radius = (w.coerceAtLeast(h) * .81f).coerceAtLeast(1f))
        val strands = if (prominent) 25 else 7
        val waves = if (motif != 0) emptyList() else List(strands) { i ->
            val t = i.toFloat() / (strands - 1)
            val path = Path()
            repeat(44) { j ->
                val x = j / 43f
                val rising = (x - .35f) * if (flavour % 2 == 0) .24f else -.17f
                val wave = sin(x * (5.3 + flavour * .18) + t * 1.25 + phase).toFloat()
                val overtone = sin(x * (13.5 + flavour * .17) - t * 2.2 + phase).toFloat()
                val y = .35f + .41f * t + rising + wave * (.095f + .075f * x) + overtone * .043f
                if (j == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h)
            }
            path to lerp(glow, pale, t).copy(alpha = .42f + t * .46f)
        }
        val thin = Stroke((if (prominent) 1.0.dp else .64.dp).toPx())
        onDrawBehind {
            drawRect(field)
            when (motif) {
                1 -> {
                    val focus = Offset(w * (.27f + flavour * .017f), h * .66f)
                    repeat(7) { i ->
                        drawCircle(lerp(glow, pale, i / 6f).copy(alpha = .64f),
                            radius = w * (.12f + i * .092f), center = focus, style = thin)
                    }
                    drawCircle(pale, radius = 1.4.dp.toPx(), center = focus)
                }
                2 -> {
                    repeat(8) { i ->
                        val step = h * (.14f + i * .115f)
                        drawLine(lerp(glow, pale, i / 7f).copy(alpha = .72f),
                            Offset(w * .05f, step), Offset(w * .94f, step - h * .39f),
                            strokeWidth = if (i == 4) 1.5.dp.toPx() else .64.dp.toPx())
                    }
                    drawCircle(pale.copy(alpha = .74f), radius = w * .17f,
                        center = Offset(w * .68f, h * .54f), style = thin)
                }
                else -> waves.forEach { (path, ink) -> drawPath(path, ink, style = thin) }
            }
            if (prominent) {
                val gridInk = pale.copy(alpha = .11f)
                repeat(7) { i ->
                    val x = w * (.12f + i * .125f)
                    drawLine(gridInk, Offset(x, h * .04f), Offset(x, h * .87f), .45.dp.toPx())
                }
                repeat(6) { i ->
                    val y = h * (.10f + i * .14f)
                    drawLine(gridInk, Offset(w * .06f, y), Offset(w, y), .45.dp.toPx())
                }
                val p = Offset(w * .78f, h * .63f)
                drawCircle(pale.copy(alpha = .46f), radius = w * .115f, center = p, style = Stroke(.70.dp.toPx()))
                drawCircle(pale.copy(alpha = .86f), radius = 2.dp.toPx(), center = p)
            }
        }
    })
}
