package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.yandex.YandexQ2v
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicAcousticStage
import com.beykus.beygram.ui.screens.music.MusicChoiceChip
import com.beykus.beygram.ui.screens.music.MusicScreenGutter

/**
 * State of the «Волна по описанию» composer. The request runs once per explicit tap; the field holds only the text.
 * [Ready] is a confirmed wave waiting for «Слушать», [Failed] keeps the prompt for a retry.
 */
internal sealed interface TextWaveUiState {
    data object Idle : TextWaveUiState

    data object Loading : TextWaveUiState

    /** The service confirmed the prompt: [name] and [description] are its words for the wave. */
    data class Ready(val prompt: String, val name: String, val description: String?) : TextWaveUiState

    /** [messageRes] is a resource string: a rejected prompt has its own explanation, other failures the usual one. */
    data class Failed(val prompt: String, val messageRes: Int) : TextWaveUiState
}

/**
 * The full «BG Lumen» composer: one text seed, example prompts, a visible generation state and the server's name and
 * description before playback. It is a primary surface of the Yandex tab, not a hidden settings row.
 */
@Composable
internal fun YandexTextWaveSheet(
    state: TextWaveUiState,
    initialPrompt: String,
    onCreate: (String) -> Unit,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
    onPromptChange: (String) -> Unit = {},
) {
    var prompt by rememberSaveable { mutableStateOf(initialPrompt) }
    // A result (or a failure) carries the exact words it was requested with; show them again for «Повторить».
    LaunchedEffect(state) {
        when (state) {
            is TextWaveUiState.Ready -> prompt = state.prompt
            is TextWaveUiState.Failed -> prompt = state.prompt
            else -> Unit
        }
    }
    BeyGramSheet(onDismissRequest = onDismiss) {
        YandexTextWaveSheetContent(
            prompt = prompt,
            state = state,
            onPromptChange = { text ->
                if (text.length <= YandexQ2v.MAX_PROMPT_CHARS) {
                    prompt = text
                    onPromptChange(text)
                }
            },
            onCreate = { onCreate(prompt) },
            onPlay = onPlay,
            onEdit = onEdit,
        )
    }
}

/** The sheet body without the modal host, so screenshots render the production layout on a plain test activity. */
@Composable
internal fun YandexTextWaveSheetContent(
    prompt: String,
    state: TextWaveUiState,
    onPromptChange: (String) -> Unit,
    onCreate: () -> Unit,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    previewTimeSec: Float? = null,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val loading = state is TextWaveUiState.Loading
    val focus = remember { FocusRequester() }
    val shape = styledShape(24.dp)
    val secondary = lerp(palette.accent, Color(0xFFEC4899), 0.35f)

    Column(Modifier.fillMaxWidth()) {
        LumenHeader(previewTimeSec = previewTimeSec, loading = loading)

        Column(
            Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(2.dp))

            // The prompt: a warm, rounded field rather than a stock outlined rectangle.
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .glassCard(design, palette.surface.copy(alpha = 0.92f), palette.textSecondary, shape)
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accentInk, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        stringResource(R.string.yandex_text_wave_field_label),
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (prompt.isBlank()) {
                            Text(
                                stringResource(R.string.yandex_text_wave_placeholder),
                                color = palette.textSecondary.copy(alpha = 0.72f),
                                fontSize = 17.sp,
                                lineHeight = 23.sp,
                                maxLines = 2,
                            )
                        }
                        BasicTextField(
                            value = prompt,
                            onValueChange = onPromptChange,
                            enabled = !loading,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 17.sp, lineHeight = 23.sp),
                            cursorBrush = SolidColor(palette.accent),
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focus)
                                .padding(vertical = 8.dp),
                        )
                    }
                    if (prompt.isNotEmpty() && !loading) {
                        IconButton(onClick = { onPromptChange("") }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.yandex_text_wave_clear),
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.yandex_text_wave_hint),
                        color = palette.textSecondary.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${prompt.length} / ${YandexQ2v.MAX_PROMPT_CHARS}",
                        color = palette.textSecondary.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                    )
                }
            }

            // Examples make the feature understandable without reading an explanation.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.yandex_text_wave_examples),
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EXAMPLE_PROMPTS.forEach { example ->
                        val label = stringResource(example)
                        MusicChoiceChip(
                            label = label,
                            selected = prompt.trim() == label,
                            onClick = {
                                onPromptChange(label)
                                if (!loading) runCatching { focus.requestFocus() }
                            },
                        )
                    }
                }
            }

            when (state) {
                TextWaveUiState.Idle -> {
                    LumenPrimaryButton(
                        text = stringResource(R.string.yandex_text_wave_create),
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = prompt.isNotBlank(),
                        onClick = onCreate,
                    )
                }
                TextWaveUiState.Loading -> LumenLoadingStrip()
                is TextWaveUiState.Ready -> LumenReadyCard(
                    name = state.name,
                    description = state.description,
                    onPlay = onPlay,
                    onEdit = onEdit,
                )
                is TextWaveUiState.Failed -> LumenFailureCard(
                    message = stringResource(state.messageRes),
                    onRetry = onCreate,
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LumenHeader(previewTimeSec: Float?, loading: Boolean) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f
    Box(Modifier.fillMaxWidth().height(184.dp).clipToBounds()) {
        MusicAcousticStage(
            primary = palette.accent,
            secondary = palette.accentSoft,
            tertiary = lerp(palette.accent, Color(0xFF38BDF8), 0.35f),
            canvasColor = palette.screen,
            darkTheme = darkTheme,
            active = true,
            animate = previewTimeSec == null,
            deterministicTimeSec = previewTimeSec,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to palette.screen.copy(alpha = 0.18f),
                        1f to palette.screen,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = MusicScreenGutter, end = MusicScreenGutter, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(palette.surface.copy(alpha = 0.7f))
                    .border(0.75.dp, palette.divider.copy(alpha = 0.5f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.GraphicEq, null, tint = palette.accentInk, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.yandex_text_wave_badge),
                    color = palette.accentInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
            }
            Text(
                stringResource(R.string.yandex_text_wave_sheet_title),
                color = palette.textPrimary,
                fontSize = 28.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            )
            Text(
                if (loading) stringResource(R.string.yandex_text_wave_loading_subtitle)
                else stringResource(R.string.yandex_text_wave_sheet_subtitle),
                color = palette.textSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LumenPrimaryButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val brush = if (enabled) {
        Brush.linearGradient(
            listOf(palette.accent, lerp(palette.accent, Color(0xFFEC4899), 0.4f)),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    } else {
        SolidColor(palette.surface2)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(CircleShape)
            .background(brush)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            null,
            tint = if (enabled) palette.onAccent else palette.textSecondary,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text,
            color = if (enabled) palette.onAccent else palette.textSecondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LumenLoadingStrip() {
    val palette = beyGramPalette()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.accentSoft.copy(alpha = 0.5f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.GraphicEq, null, tint = palette.accentInk, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.yandex_text_wave_loading_title),
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.yandex_text_wave_loading_hint),
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun LumenReadyCard(name: String, description: String?, onPlay: () -> Unit, onEdit: () -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = styledShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .glassCard(design, palette.surface.copy(alpha = 0.94f), palette.textSecondary, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.CheckCircle, null, tint = palette.accentInk, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.yandex_text_wave_ready_badge),
                    color = palette.accentInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    name,
                    color = palette.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 22.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        description?.let {
            Text(
                it,
                color = palette.textSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .heightIn(min = 46.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
                    .clickable(role = Role.Button, onClick = onPlay)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = palette.onAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    stringResource(R.string.yandex_text_wave_play),
                    color = palette.onAccent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = onEdit) {
                Text(
                    stringResource(R.string.yandex_text_wave_edit),
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun LumenFailureCard(message: String, onRetry: () -> Unit) {
    val palette = beyGramPalette()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.warningSurface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WarningAmber, null, tint = palette.warningText, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                message,
                color = palette.warningText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .clip(CircleShape)
                .background(palette.surface)
                .border(1.dp, palette.divider, CircleShape)
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.yandex_text_wave_retry),
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private val EXAMPLE_PROMPTS = listOf(
    R.string.yandex_text_wave_example_1,
    R.string.yandex_text_wave_example_2,
    R.string.yandex_text_wave_example_3,
    R.string.yandex_text_wave_example_4,
)