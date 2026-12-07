package com.beykus.beygram.ui.screens.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.settings.TRANSLATION_LANGUAGES
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageTranslation
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.flow.StateFlow

/** UI-only state for one message and one target language. Results are cached for the chat visit by the screen. */
internal sealed interface TranslationUiState {
    data object Loading : TranslationUiState
    data class Ready(val translation: MessageTranslation) : TranslationUiState
    data class Failed(val error: String) : TranslationUiState
}

/** Compare only tracked translations, looking through the raw history once without retaining a second cache. */
internal fun changedTranslationSourceIds(
    messages: List<ChatMessage>,
    trackedIds: Set<Long>,
    sources: Map<Long, Pair<String, List<MessageTextEntity>>>,
): Set<Long> {
    if (trackedIds.isEmpty()) return emptySet()
    val unvisited = trackedIds.toMutableSet()
    val changed = trackedIds.toMutableSet()
    for (message in messages) {
        // Match firstOrNull's first occurrence even if an intermediate history snapshot repeats an ID.
        if (!unvisited.remove(message.id)) continue
        val source = sources[message.id]
        if (source != null && source.first == message.text && source.second == message.entities) changed.remove(message.id)
        if (unvisited.isEmpty()) break
    }
    return changed
}

private val translationLanguageLabels = mapOf(
    "en" to R.string.translation_language_en,
    "ru" to R.string.translation_language_ru,
    "uk" to R.string.translation_language_uk,
    "de" to R.string.translation_language_de,
    "fr" to R.string.translation_language_fr,
    "es" to R.string.translation_language_es,
    "it" to R.string.translation_language_it,
    "tr" to R.string.translation_language_tr,
    "zh" to R.string.translation_language_zh,
    "ar" to R.string.translation_language_ar
)

internal data class TranslationLanguageOption(val code: String, @StringRes val label: Int)

internal val translationLanguageOptions: List<TranslationLanguageOption> =
    TRANSLATION_LANGUAGES.mapNotNull { code -> translationLanguageLabels[code]?.let { TranslationLanguageOption(code, it) } }

internal fun translationLanguageLabel(languageCode: String): Int =
    translationLanguageLabels[languageCode] ?: R.string.translation_language_en

/** Target-language picker shared by the message action and the translation settings row. */
@Composable
internal fun TranslationTargetDialog(currentLanguageCode: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val palette = beyGramPalette()
    BeyGramDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.translation_target_title),
        content = {
            Column {
                translationLanguageOptions.forEach { language ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = language.code == currentLanguageCode, role = Role.RadioButton) {
                                onSelect(language.code)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = language.code == currentLanguageCode, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(language.label), color = palette.textPrimary)
                    }
                }
            }
        },
        confirmText = stringResource(R.string.common_cancel),
        onConfirm = onDismiss
    )
}

/**
 * Inline translation under the original text. Loading can be cancelled, a failure can be retried, and a ready result
 * can be hidden without deleting its cached copy for the visit.
 */
@Composable
internal fun TranslationBlock(
    state: TranslationUiState,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    messageId: Long,
    observeCustomEmoji: ((Long) -> StateFlow<CustomEmoji?>)? = null,
    observeFile: ((Int) -> StateFlow<MediaFileState>)? = null,
    downloadFile: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    passive: Boolean = false
) {
    val palette = beyGramPalette()
    Column(modifier.fillMaxWidth().padding(top = 6.dp)) {
        HorizontalDivider(color = palette.divider)
        when (state) {
            TranslationUiState.Loading -> Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), color = palette.accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.translation_translating), color = palette.textSecondary, fontSize = 13.sp,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = onCancel, enabled = !passive) { Text(stringResource(R.string.common_cancel), color = palette.accent) }
            }
            is TranslationUiState.Ready -> Column(Modifier.padding(top = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.translation_translated_to, stringResource(translationLanguageLabel(state.translation.languageCode))),
                        color = palette.accentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, enabled = !passive) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.translation_dismiss), tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp))
                    }
                }
                FormattedMessageText(state.translation.text, state.translation.entities, messageId,
                    observeCustomEmoji = observeCustomEmoji, observeFile = observeFile, downloadFile = downloadFile)
            }
            is TranslationUiState.Failed -> Column(Modifier.padding(top = 6.dp)) {
                Text(state.error, color = palette.danger, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss, enabled = !passive) { Text(stringResource(R.string.common_close), color = palette.textSecondary) }
                    TextButton(onClick = onRetry, enabled = !passive) { Text(stringResource(R.string.common_retry), color = palette.accent) }
                }
            }
        }
    }
}
