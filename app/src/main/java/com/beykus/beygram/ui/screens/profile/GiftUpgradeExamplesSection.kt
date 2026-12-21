package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.GiftUpgradeExamples
import com.beykus.beygram.domain.model.ReceivedGiftItem
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun ReceivedGiftItem.upgradeExampleId(isSelf: Boolean): Long? =
    regularGiftId?.takeIf { it > 0 && isSelf && id.isNotBlank() && canBeUpgraded && !isUpgraded && !wasRefunded }

private sealed interface ExampleState {
    data object Hidden : ExampleState
    data object Loading : ExampleState
    data object Unavailable : ExampleState
    data class Loaded(val examples: GiftUpgradeExamples) : ExampleState
}

/** Explicit, bounded read; no purchase, provisional combination or extra animated preview. */
@Composable
internal fun GiftUpgradeExamplesSection(
    giftId: Long,
    receivedGiftId: String,
    load: suspend (Long) -> Result<GiftUpgradeExamples>,
) = key(giftId, receivedGiftId) {
    var state by remember { mutableStateOf<ExampleState>(ExampleState.Hidden) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (val current = state) {
            ExampleState.Hidden, ExampleState.Unavailable -> {
                if (current == ExampleState.Unavailable) {
                    Text(
                        stringResource(R.string.gifts_upgrade_samples_unavailable),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                TextButton(
                    onClick = {
                        if (state == ExampleState.Hidden || state == ExampleState.Unavailable) {
                            state = ExampleState.Loading
                            scope.launch {
                                val examples = try {
                                    withTimeoutOrNull(8_500) { load(giftId).getOrNull() }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                }
                                currentCoroutineContext().ensureActive()
                                state = if (examples == null || examples.isEmpty) ExampleState.Unavailable
                                else ExampleState.Loaded(examples)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (current == ExampleState.Hidden) R.string.gifts_upgrade_samples else R.string.common_retry))
                }
            }
            ExampleState.Loading -> Text(
                stringResource(R.string.a11y_state_loading),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            is ExampleState.Loaded -> Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(stringResource(R.string.gifts_upgrade_samples_note))
                val examples = current.examples
                listOf(
                    R.string.gifts_attr_model to examples.models,
                    R.string.gifts_attr_symbol to examples.symbols,
                ).forEach { (label, names) ->
                    if (names.isNotEmpty()) {
                        Text(stringResource(label))
                        Text(names.joinToString(" · "))
                    }
                }
                if (examples.backdrops.isNotEmpty()) {
                    Text(stringResource(R.string.gifts_attr_backdrop))
                    examples.backdrops.forEach { name ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            examples.backdropColors[name]?.let { GiftUpgradeBackdropSwatch(it) }
                            Text(name)
                        }
                    }
                }
            }
        }
    }
}

/** A quiet static color example, not an asset download or a possible completed gift. */
@Composable
private fun GiftUpgradeBackdropSwatch(colors: GiftUpgradeExamples.BackdropColors) {
    val palette = beyGramPalette()
    val shape = RoundedCornerShape(6.dp)
    val brush = remember(colors) {
        Brush.radialGradient(
            listOf(Color(0xFF000000L or colors.centerRgb.toLong()), Color(0xFF000000L or colors.edgeRgb.toLong())),
        )
    }
    Box(
        Modifier.size(width = 34.dp, height = 22.dp).clip(shape).background(brush)
            .border(1.dp, palette.divider, shape)
            .testTag("gift_upgrade_backdrop_swatch")
            .clearAndSetSemantics { hideFromAccessibility() },
    )
}
