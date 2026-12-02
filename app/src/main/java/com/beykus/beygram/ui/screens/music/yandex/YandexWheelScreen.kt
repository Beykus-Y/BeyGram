package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.musicCard
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The `wheel` reference of the wheel page, a plain string the shared navigation keeps, as for landing pages. */
internal object YandexWheelRef {
    const val MAIN = "wheel"
}

/**
 * The wave wheel (DEV): the cards the server offers for «Моя волна», requested with active wave [seeds]. Only wave
 * cards with seeds are listed; control cards (`CONTROL_ACCENT`) are filtered out. Tapping a card starts the wave
 * from that card's own seeds and sends best-effort `CLICK` wheel feedback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexWheelScreen(
    provider: MusicProvider?,
    onBack: () -> Unit,
    seeds: List<String> = listOf(YandexWave.MY_WAVE_SEED),
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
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
    val failed = failure
    val untitled = stringResource(R.string.yandex_wheel_card_untitled)

    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = { MusicCollectionTopBar(title = stringResource(R.string.yandex_wheel_title), onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        ) {
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed != null -> item(key = "failure") {
                    MusicRetryRow(
                        text = stringResource(R.string.yandex_wheel_error),
                        onRetry = { attempt += 1 },
                    )
                }
                cards.isEmpty() -> item(key = "empty") {
                    MusicEmptyText(stringResource(R.string.yandex_wheel_empty))
                }
                else -> itemsIndexed(cards, key = { _, card -> card.id }) { index, card ->
                    WheelCardRow(
                        card = card,
                        untitled = untitled,
                        onClick = {
                            val yandex = provider as? YandexMusicProvider ?: return@WheelCardRow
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
                    )
                }
            }
        }
    }
}

@Composable
private fun WheelCardRow(card: YandexWheelItem, untitled: String, onClick: () -> Unit) {
    val palette = beyGramPalette()
    val accent = remember(card.accentColor) { parseHexColor(card.accentColor) }
    Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 5.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .musicCard()
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (accent != null) {
                Box(
                    Modifier
                        .size(width = 4.dp, height = 48.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )
                Spacer(Modifier.width(10.dp))
            }
            TrackArtwork(
                artworkPath = rememberProviderCover(card.coverUrl),
                audioPath = null,
                modifier = Modifier.size(52.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 24.dp,
                cornerRadius = if (card.isArtistCover) 26.dp else 12.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    card.title ?: untitled,
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                card.description?.let {
                    Text(
                        it,
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(22.dp),
            )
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
