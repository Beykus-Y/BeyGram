package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The `wheel` reference of the wheel page, a plain string the shared navigation keeps, as for landing pages. */
internal object YandexWheelRef {
    const val MAIN = "wheel"
}

/**
 * The wave wheel (DEV): the cards the server offers for «Моя волна», read with its own seeds. Only wave cards with seeds
 * are listed; control cards («Назад к привычному», «Встряхнуть») are never shown as waves. Tapping a card starts the wave
 * from that card's own seeds. An empty answer is an empty wheel; a failed load shows a neutral message and retry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexWheelScreen(
    provider: MusicProvider?,
    onBack: () -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var wheel by remember { mutableStateOf<YandexWheel?>(null) }
    var failure by remember { mutableStateOf<MusicProviderFailure?>(null) }

    LaunchedEffect(provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null) {
            wheel = null
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        when (val result = withContext(Dispatchers.IO) { yandex.wheel(listOf(YandexWave.MY_WAVE_SEED)) }) {
            is ProviderResult.Success -> wheel = result.value
            is ProviderResult.Failure -> {
                wheel = null
                failure = result.failure
            }
        }
        loading = false
    }

    val cards = wheel?.playableWaves.orEmpty()
    val failed = failure
    val untitled = stringResource(R.string.yandex_wheel_card_untitled)

    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = { MusicCollectionTopBar(title = stringResource(R.string.yandex_wheel_title), onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(Modifier.fillMaxSize().padding(innerPadding)) {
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
                else -> items(cards, key = { card -> card.id }) { card ->
                    WheelCardRow(
                        card = card,
                        untitled = untitled,
                        onClick = {
                            val yandex = provider as? YandexMusicProvider ?: return@WheelCardRow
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
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(card.title ?: untitled, color = palette.textPrimary, fontSize = 15.sp)
        card.description?.let { Text(it, color = palette.textSecondary, fontSize = 13.sp) }
    }
}
