package com.beykus.beygram.ui.screens.music.yandex

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.yandex.YandexWave
import com.beykus.beygram.data.yandex.YandexWaveCatalog
import com.beykus.beygram.data.yandex.YandexWaveSettingGroup
import com.beykus.beygram.data.yandex.YandexWaveSettings
import com.beykus.beygram.data.yandex.titlesFor
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.music.MusicChoiceChip

/** The label of each option of the «Моя волна» settings. The default of a group reads as «any». */
internal fun YandexWaveSettings.Activity.labelRes(): Int = when (this) {
    YandexWaveSettings.Activity.NONE -> R.string.yandex_wave_settings_default
    YandexWaveSettings.Activity.WORK -> R.string.yandex_wave_activity_work
    YandexWaveSettings.Activity.FOCUS -> R.string.yandex_wave_activity_focus
    YandexWaveSettings.Activity.WORKOUT -> R.string.yandex_wave_activity_workout
    YandexWaveSettings.Activity.RELAX -> R.string.yandex_wave_activity_relax
}

internal fun YandexWaveSettings.Mood.labelRes(): Int = when (this) {
    YandexWaveSettings.Mood.DEFAULT -> R.string.yandex_wave_settings_default
    YandexWaveSettings.Mood.CALM -> R.string.yandex_wave_mood_calm
    YandexWaveSettings.Mood.ENERGETIC -> R.string.yandex_wave_mood_energetic
}

internal fun YandexWaveSettings.Language.labelRes(): Int = when (this) {
    YandexWaveSettings.Language.DEFAULT -> R.string.yandex_wave_settings_default
    YandexWaveSettings.Language.RUSSIAN -> R.string.yandex_wave_language_russian
    YandexWaveSettings.Language.FOREIGN -> R.string.yandex_wave_language_foreign
}

internal fun YandexWave.Diversity.labelRes(): Int = when (this) {
    YandexWave.Diversity.DEFAULT -> R.string.yandex_wave_diversity_default
    YandexWave.Diversity.DISCOVER -> R.string.yandex_wave_diversity_discover
    YandexWave.Diversity.POPULAR -> R.string.yandex_wave_diversity_popular
}

/** The one-line summary of the settings on the card and in the player; with every group at its default it reads «По вашему вкусу». */
internal fun waveSummary(
    context: Context,
    settings: YandexWaveSettings,
    serverCatalog: YandexWaveCatalog? = null,
    serverChoice: Map<String, String> = emptyMap(),
): String {
    val covered = serverCatalog?.groups?.map { it.id }.orEmpty().toSet()
    val parts = buildList {
        if ("contexts" !in covered && "activity" !in covered && settings.activity != YandexWaveSettings.Activity.NONE) {
            add(context.getString(settings.activity.labelRes()))
        }
        if ("moodEnergy" !in covered && "mood" !in covered && settings.mood != YandexWaveSettings.Mood.DEFAULT) {
            add(context.getString(settings.mood.labelRes()))
        }
        if ("diversity" !in covered && "character" !in covered && settings.character != YandexWave.Diversity.DEFAULT) {
            add(context.getString(settings.character.labelRes()))
        }
        if ("language" !in covered && settings.language != YandexWaveSettings.Language.DEFAULT) {
            add(context.getString(settings.language.labelRes()))
        }
        if (serverCatalog != null) {
            addAll(serverCatalog.titlesFor(serverChoice))
        }
    }
    return if (parts.isEmpty()) context.getString(R.string.yandex_wave_summary_default) else parts.joinToString(" · ")
}

/**
 * The settings of «Моя волна»: dynamic server groups when available (DEV) with static fallback for uncovered groups,
 * «Сбросить» and «Слушать». Nothing is saved before «Слушать», which saves the choice and starts the radio with it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexWaveSettingsSheet(
    initial: YandexWaveSettings,
    /** Server groups from the cached catalog (DEV only). Empty keeps the sheet as it was. */
    serverGroups: List<YandexWaveSettingGroup> = emptyList(),
    serverChoice: Map<String, String> = emptyMap(),
    onListen: (YandexWaveSettings, Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = beyGramPalette()
    var draft by remember(initial) { mutableStateOf(initial) }
    var choice by remember(serverChoice) { mutableStateOf(serverChoice) }
    val coveredIds = remember(serverGroups) { serverGroups.map { it.id }.toSet() }
    BeyGramSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.yandex_wave_settings_title),
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            if ("contexts" !in coveredIds && "activity" !in coveredIds) {
                SettingGroup(stringResource(R.string.yandex_wave_settings_activity)) {
                    YandexWaveSettings.Activity.entries.forEach { value ->
                        SettingChip(stringResource(value.labelRes()), selected = draft.activity == value) {
                            draft = draft.copy(activity = value)
                        }
                    }
                }
            }
            if ("moodEnergy" !in coveredIds && "mood" !in coveredIds) {
                SettingGroup(stringResource(R.string.yandex_wave_settings_mood)) {
                    YandexWaveSettings.Mood.entries.forEach { value ->
                        SettingChip(stringResource(value.labelRes()), selected = draft.mood == value) {
                            draft = draft.copy(mood = value)
                        }
                    }
                }
            }
            if ("diversity" !in coveredIds && "character" !in coveredIds) {
                SettingGroup(stringResource(R.string.yandex_wave_settings_character)) {
                    YandexWave.Diversity.entries.forEach { value ->
                        SettingChip(stringResource(value.labelRes()), selected = draft.character == value) {
                            draft = draft.copy(character = value)
                        }
                    }
                }
            }
            if ("language" !in coveredIds) {
                SettingGroup(stringResource(R.string.yandex_wave_settings_language)) {
                    YandexWaveSettings.Language.entries.forEach { value ->
                        SettingChip(stringResource(value.labelRes()), selected = draft.language == value) {
                            draft = draft.copy(language = value)
                        }
                    }
                }
            }
            serverGroups.forEach { group ->
                val title = if (group.id == "contexts" && group.title == "contexts") {
                    stringResource(R.string.yandex_wave_settings_activity)
                } else {
                    group.title
                }
                SettingGroup(title) {
                    val hasUnspecified = group.values.any { it.unspecified }
                    if (!hasUnspecified) {
                        SettingChip(
                            label = stringResource(R.string.yandex_wave_settings_default),
                            selected = choice[group.id] == null,
                        ) {
                            choice = choice - group.id
                        }
                    }
                    group.values.forEach { value ->
                        val selected = choice[group.id] == value.id || (value.unspecified && choice[group.id] == null)
                        SettingChip(value.title, selected = selected) {
                            choice = if (value.unspecified || choice[group.id] == value.id) {
                                choice - group.id
                            } else {
                                choice + (group.id to value.id)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    draft = YandexWaveSettings.DEFAULTS
                    choice = emptyMap()
                }) {
                    Text(stringResource(R.string.yandex_wave_settings_reset), color = palette.textSecondary)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onListen(draft, choice) }) { Text(stringResource(R.string.yandex_wave_settings_listen)) }
            }
        }
    }
}

@Composable
private fun SettingGroup(title: String, content: @Composable () -> Unit) {
    val palette = beyGramPalette()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = palette.textSecondary, fontSize = 13.sp)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}


@Composable
private fun SettingChip(label: String, selected: Boolean, onClick: () -> Unit) {
    MusicChoiceChip(label = label, selected = selected, onClick = onClick)
}
