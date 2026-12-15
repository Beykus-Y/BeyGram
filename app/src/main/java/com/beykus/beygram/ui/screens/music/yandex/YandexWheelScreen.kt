package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexWave
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.data.yandex.YandexWheel
import com.beykus.beygram.data.yandex.YandexWheelItem
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicAcousticStage
import com.beykus.beygram.ui.screens.music.MusicEditorialSectionHeader
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
import com.beykus.beygram.ui.screens.music.compactAlbumColumns
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The `wheel` reference of the wheel page, a plain string the shared navigation keeps, as for landing pages. */
internal object YandexWheelRef {
    const val MAIN = "wheel"
}

private val WheelFallbackAccents = listOf(
    Color(0xFF7C4DFF),
    Color(0xFF00B4D8),
    Color(0xFFEC4899),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFF6366F1),
)

/**
 * The wave wheel (DEV): an interactive Orbital Mood & Genre Constellation over a dynamic AGSL [MusicAcousticStage].
 * Tapping satellite nodes rotates the constellation and morphs the stage aurora; tapping "Запустить волну" or a
 * mood deck card starts the wave from that item's seeds and sends best-effort `CLICK` wheel feedback.
 */
@Composable
internal fun YandexWheelScreen(
    provider: MusicProvider?,
    onBack: () -> Unit,
    seeds: List<String> = listOf(YandexWave.MY_WAVE_SEED),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var wheel by remember { mutableStateOf<YandexWheel?>(null) }
    var failure by remember { mutableStateOf<MusicProviderFailure?>(null) }
    val requestSeeds = remember(seeds) { seeds.ifEmpty { listOf(YandexWave.MY_WAVE_SEED) } }

    LaunchedEffect(provider, requestSeeds, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null) {
            wheel = null
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        when (val result = withContext(Dispatchers.IO) { yandex.wheel(requestSeeds) }) {
            is ProviderResult.Success -> wheel = result.value
            is ProviderResult.Failure -> {
                wheel = null
                failure = result.failure
            }
        }
        loading = false
    }

    val cards = wheel?.playableWaves.orEmpty()
    val wheelId = wheel?.wheelId
    val untitled = stringResource(R.string.yandex_wheel_card_untitled)

    YandexWheelContent(
        loading = loading,
        failed = failure != null,
        cards = cards,
        untitled = untitled,
        onRetry = { attempt += 1 },
        onLaunchWave = { index, card ->
            val yandex = provider as? YandexMusicProvider ?: return@YandexWheelContent
            if (!wheelId.isNullOrBlank()) {
                scope.launch(Dispatchers.IO) {
                    yandex.wheelFeedback(
                        wheelId = wheelId,
                        eventType = "CLICK",
                        itemType = card.type,
                        itemId = card.id,
                        position = index,
                    )
                }
            }
            YandexWaveLauncher.start(
                context = context,
                provider = yandex,
                seeds = card.seeds,
                subtitle = card.title ?: untitled,
                startTrack = null,
                isCurrent = { true },
                onDone = { _: MusicProviderFailure? -> },
            )
        },
        onBack = onBack,
    )
}

@Composable
internal fun YandexWheelContent(
    loading: Boolean,
    failed: Boolean,
    cards: List<YandexWheelItem>,
    untitled: String,
    onRetry: () -> Unit,
    onLaunchWave: (Int, YandexWheelItem) -> Unit,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    coverForUrl: @Composable (String?) -> String? = { rememberProviderCover(it) },
    bottomBar: (@Composable () -> Unit)? = null,
    deterministicTimeSec: Float? = null,
) {
    val palette = beyGramPalette()
    var selectedIndex by remember(cards.size) { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0))

    MusicSubscreenScaffold(
        title = stringResource(R.string.yandex_wheel_title),
        onBack = onBack,
        listState = listState,
        bottomBar = bottomBar,
    ) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            when {
                loading -> item(key = "loading") {
                    Spacer(Modifier.height(insets.top + 12.dp))
                    MusicLoadingRow()
                }
                failed -> item(key = "failure") {
                    Spacer(Modifier.height(insets.top + 12.dp))
                    MusicRetryRow(
                        text = stringResource(R.string.yandex_wheel_error),
                        onRetry = onRetry,
                    )
                }
                cards.isEmpty() -> item(key = "empty") {
                    Spacer(Modifier.height(insets.top + 12.dp))
                    MusicEmptyText(stringResource(R.string.yandex_wheel_empty))
                }
                else -> {
                    item(key = "wheel-orbital-stage") {
                        WheelOrbitalStage(
                            topInset = insets.top,
                            cards = cards,
                            selectedIndex = safeIndex,
                            untitled = untitled,
                            onSelectIndex = { selectedIndex = it },
                            onLaunchWave = onLaunchWave,
                            coverForUrl = coverForUrl,
                            deterministicTimeSec = deterministicTimeSec,
                        )
                    }
                    item(key = "wheel-deck-header") {
                        MusicEditorialSectionHeader(
                            title = stringResource(R.string.music_wheel_all_moods),
                            count = cards.size,
                        )
                    }
                    item(key = "wheel-deck-grid") {
                        BoxWithConstraints(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = MusicScreenGutter, vertical = 4.dp)
                        ) {
                            val columns = compactAlbumColumns(maxWidth)
                            val rows = (cards.size + columns - 1) / columns
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (r in 0 until rows) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        for (c in 0 until columns) {
                                            val idx = r * columns + c
                                            Box(Modifier.weight(1f)) {
                                                if (idx < cards.size) {
                                                    val card = cards[idx]
                                                    val accent = remember(card.accentColor, idx) {
                                                        parseHexColor(card.accentColor)
                                                            ?: WheelFallbackAccents[idx % WheelFallbackAccents.size]
                                                    }
                                                    WheelMoodDeckCard(
                                                        card = card,
                                                        untitled = untitled,
                                                        accent = accent,
                                                        selected = idx == safeIndex,
                                                        coverPath = coverForUrl(card.coverUrl),
                                                        onClick = {
                                                            selectedIndex = idx
                                                            onLaunchWave(idx, card)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WheelOrbitalStage(
    topInset: Dp,
    cards: List<YandexWheelItem>,
    selectedIndex: Int,
    untitled: String,
    onSelectIndex: (Int) -> Unit,
    onLaunchWave: (Int, YandexWheelItem) -> Unit,
    coverForUrl: @Composable (String?) -> String?,
    deterministicTimeSec: Float?,
) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f
    val density = LocalDensity.current
    val focused = cards[selectedIndex]
    val targetAccent = remember(focused.accentColor, selectedIndex) {
        parseHexColor(focused.accentColor)
            ?: WheelFallbackAccents[selectedIndex % WheelFallbackAccents.size]
    }
    val animatedAccent by animateColorAsState(targetValue = targetAccent, label = "wheelAccent")
    val secondaryAurora = remember(animatedAccent, palette.accentSoft) {
        lerp(animatedAccent, palette.accentSoft, 0.45f)
    }
    val tertiaryAurora = remember(animatedAccent, darkTheme) {
        lerp(animatedAccent, if (darkTheme) Color(0xFF38BDF8) else Color(0xFFEC4899), 0.35f)
    }

    val satelliteCards = remember(cards) { cards.take(6) }
    val orbitStepDeg = if (satelliteCards.isNotEmpty()) 360f / satelliteCards.size else 60f
    val targetRotation = -selectedIndex * orbitStepDeg
    val orbitRotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "wheelOrbitRotation",
    )

    Box(Modifier.fillMaxWidth()) {
        MusicAcousticStage(
            primary = animatedAccent,
            secondary = secondaryAurora,
            tertiary = tertiaryAurora,
            canvasColor = palette.screen,
            darkTheme = darkTheme,
            active = true,
            animate = deterministicTimeSec == null,
            deterministicTimeSec = deterministicTimeSec,
            modifier = Modifier.matchParentSize(),
        )

        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = topInset + 10.dp, start = MusicScreenGutter, end = MusicScreenGutter, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(palette.surface.copy(alpha = 0.72f))
                    .border(0.75.dp, palette.divider.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(animatedAccent))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.music_wheel_eyebrow),
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(10.dp))

            // Interactive Orbital Constellation Dial
            BoxWithConstraints(
                Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val dialSize = (maxWidth - 16.dp).coerceIn(220.dp, 288.dp)
                val orbitRadiusDp = dialSize * 0.355f
                val orbitRadiusPx = with(density) { orbitRadiusDp.toPx() }
                val nodeSize = if (maxWidth < 340.dp) 42.dp else 48.dp
                val centerSize = if (maxWidth < 340.dp) 88.dp else 104.dp

                Box(Modifier.size(dialSize), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(
                            color = animatedAccent.copy(alpha = if (darkTheme) 0.24f else 0.28f),
                            radius = orbitRadiusPx,
                            center = c,
                            style = Stroke(width = 1.25.dp.toPx()),
                        )
                        drawCircle(
                            color = palette.divider.copy(alpha = 0.32f),
                            radius = orbitRadiusPx * 0.68f,
                            center = c,
                            style = Stroke(width = 0.8.dp.toPx()),
                        )
                        satelliteCards.forEachIndexed { idx, _ ->
                            val angleRad = ((idx * orbitStepDeg + orbitRotation - 90f) * PI / 180.0).toFloat()
                            val end = Offset(
                                c.x + cos(angleRad) * orbitRadiusPx,
                                c.y + sin(angleRad) * orbitRadiusPx,
                            )
                            drawLine(
                                color = if (idx == selectedIndex) {
                                    animatedAccent.copy(alpha = 0.65f)
                                } else {
                                    palette.divider.copy(alpha = 0.28f)
                                },
                                start = c,
                                end = end,
                                strokeWidth = if (idx == selectedIndex) 1.5.dp.toPx() else 0.75.dp.toPx(),
                            )
                        }
                    }

                    // Center Focused Wave Medallion
                    Box(
                        Modifier
                            .size(centerSize + 14.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(animatedAccent.copy(alpha = 0.38f), Color.Transparent)
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(centerSize)
                                .shadow(12.dp, CircleShape, ambientColor = animatedAccent)
                                .clip(CircleShape)
                                .border(2.5.dp, animatedAccent, CircleShape)
                                .clickable(role = Role.Button) { onLaunchWave(selectedIndex, focused) },
                        ) {
                            TrackArtwork(
                                artworkPath = coverForUrl(focused.coverUrl),
                                audioPath = null,
                                modifier = Modifier.fillMaxSize(),
                                background = animatedAccent.copy(alpha = 0.24f),
                                tint = animatedAccent,
                                symbolSize = 36.dp,
                                cornerRadius = centerSize / 2,
                            )
                        }
                    }

                    // Orbiting Satellite Mood/Genre Nodes
                    satelliteCards.forEachIndexed { idx, sat ->
                        val angleRad = ((idx * orbitStepDeg + orbitRotation - 90f) * PI / 180.0).toFloat()
                        val ox = (cos(angleRad) * orbitRadiusPx).roundToInt()
                        val oy = (sin(angleRad) * orbitRadiusPx).roundToInt()
                        val satAccent = remember(sat.accentColor, idx) {
                            parseHexColor(sat.accentColor)
                                ?: WheelFallbackAccents[idx % WheelFallbackAccents.size]
                        }
                        val isSelected = idx == selectedIndex
                        Box(
                            Modifier
                                .offset { IntOffset(ox, oy) }
                                .size(nodeSize)
                                .shadow(if (isSelected) 6.dp else 2.dp, CircleShape)
                                .clip(CircleShape)
                                .background(palette.surface)
                                .border(
                                    width = if (isSelected) 2.2.dp else 1.dp,
                                    color = if (isSelected) satAccent else palette.divider.copy(alpha = 0.7f),
                                    shape = CircleShape,
                                )
                                .clickable(role = Role.Button) { onSelectIndex(idx) },
                            contentAlignment = Alignment.Center,
                        ) {
                            TrackArtwork(
                                artworkPath = coverForUrl(sat.coverUrl),
                                audioPath = null,
                                modifier = Modifier.fillMaxSize(),
                                background = satAccent.copy(alpha = 0.22f),
                                tint = satAccent,
                                symbolSize = 18.dp,
                                cornerRadius = nodeSize / 2,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = focused.title ?: untitled,
                color = palette.textPrimary,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            focused.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = desc,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            Spacer(Modifier.height(14.dp))

            val onButtonInk = if (animatedAccent.luminance() > 0.55f) Color(0xFF111015) else Color.White
            Row(
                Modifier
                    .heightIn(min = 44.dp)
                    .shadow(6.dp, CircleShape, ambientColor = animatedAccent.copy(alpha = 0.4f))
                    .clip(CircleShape)
                    .background(animatedAccent)
                    .clickable(role = Role.Button) { onLaunchWave(selectedIndex, focused) }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = onButtonInk, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.music_wheel_launch),
                    color = onButtonInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WheelMoodDeckCard(
    card: YandexWheelItem,
    untitled: String,
    accent: Color,
    selected: Boolean,
    coverPath: String?,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = styledShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 106.dp)
            .clip(shape)
            .glassCard(design, palette.surface.copy(alpha = 0.84f), palette.textSecondary, shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = if (selected) 0.24f else 0.12f),
                        Color.Transparent,
                    )
                )
            )
            .then(
                if (selected) Modifier.border(1.5.dp, accent, shape)
                else Modifier
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TrackArtwork(
                    artworkPath = coverPath,
                    audioPath = null,
                    modifier = Modifier.size(44.dp),
                    background = accent.copy(alpha = 0.24f),
                    tint = accent,
                    symbolSize = 20.dp,
                    cornerRadius = 22.dp,
                )
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Waves else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = card.title ?: untitled,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            card.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = desc,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun parseHexColor(raw: String?): Color? {
    val hex = raw?.trim()?.removePrefix("#") ?: return null
    val parsed = hex.toLongOrNull(16) ?: return null
    return when (hex.length) {
        6 -> Color((0xFF000000L or parsed).toInt())
        8 -> Color(parsed.toInt())
        else -> null
    }
}
