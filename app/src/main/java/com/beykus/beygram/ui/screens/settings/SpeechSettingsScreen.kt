package com.beykus.beygram.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechException
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechModel
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.speech.SpeechSettings
import com.beykus.beygram.ui.components.GlassScreenScaffold
import com.beykus.beygram.ui.components.Switch
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.design.listGroupShape
import com.beykus.beygram.ui.screens.profile.ProfileToolbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun SpeechSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val service = remember(context) { SpeechService.get(context) }
    val settings by service.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var supported by remember { mutableStateOf<Boolean?>(null) }
    var installed by remember { mutableStateOf(emptySet<String>()) }
    var pending by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<SpeechError?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(service) {
        supported = service.isSupported()
        installed = service.models.installed()
    }

    fun changeModel(model: SpeechModel) {
        if (job?.isActive == true) return
        val remove = model.id in installed
        error = null
        pending = model.id
        progress = 0f
        job = scope.launch {
            try {
                if (remove) service.models.delete(model)
                else service.models.download(model, settings.unmeteredOnly) { progress = it }
                installed = service.models.installed()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: SpeechException) {
                error = failure.reason
            } catch (_: Exception) {
                error = SpeechError.Storage
            } finally {
                pending = null
            }
        }
    }

    SpeechSettingsContent(
        settings, service.models.models, supported, installed, pending, progress, error, onBack,
        onEnabled = { value -> service.settings.update { it.copy(enabled = value) } },
        onNetwork = { value -> service.settings.update { it.copy(unmeteredOnly = value) } },
        onHighlight = { value -> service.settings.update { it.copy(highlight = value) } },
        onDictation = { value -> service.settings.update { it.copy(dictation = value) } },
        onLanguage = { value -> service.settings.update { it.copy(language = value) } },
        onModel = ::changeModel,
        onCancel = { job?.cancel() },
    )
}

@Composable
internal fun SpeechSettingsContent(
    settings: SpeechSettings,
    models: List<SpeechModel>,
    supported: Boolean?,
    installed: Set<String>,
    pending: String?,
    progress: Float,
    error: SpeechError?,
    onBack: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onNetwork: (Boolean) -> Unit,
    onLanguage: (SpeechLanguage) -> Unit,
    onModel: (SpeechModel) -> Unit,
    onCancel: () -> Unit,
    onHighlight: (Boolean) -> Unit = {},
    onDictation: (Boolean) -> Unit = {},
) {
    val design = LocalDesignSystem.current
    val palette = beyGramPalette()
    val locale = LocalContext.current.resources.configuration.locales[0]
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        toolbar = { ProfileToolbar(stringResource(R.string.bg_speech_title), onBack) },
    ) { chrome ->
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(chrome.top))
            Text(stringResource(R.string.bg_speech_intro), color = palette.textSecondary, fontSize = 14.sp)
            if (supported == false) {
                Text(stringResource(R.string.bg_speech_unsupported), color = palette.danger)
            }
            SpeechSettingsCard {
                SpeechSwitch(R.string.bg_speech_enabled, settings.enabled, supported == true, onEnabled)
                SpeechSwitch(R.string.bg_speech_highlight, settings.highlight, supported == true && settings.enabled, onHighlight)
                SpeechSwitch(R.string.bg_speech_dictation, settings.dictation, supported == true && settings.enabled, onDictation)
                SpeechSwitch(R.string.bg_speech_unmetered, settings.unmeteredOnly, pending == null, onNetwork)
            }
            error?.let { Text(stringResource(it.messageResource), color = palette.danger) }
            Text(stringResource(R.string.bg_speech_language), color = palette.textSecondary, fontSize = 14.sp)
            models.forEach { model ->
                SpeechSettingsCard {
                    Column(Modifier.selectableGroup()) {
                        model.languages.forEach { code ->
                            val choice = SpeechLanguage(model.id, code)
                            val chosen = settings.language == choice
                            Row(
                                Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { onLanguage(choice) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RadioButton(selected = chosen, onClick = null)
                                Text(Locale.forLanguageTag(code).getDisplayName(locale), color = palette.textPrimary)
                            }
                        }
                    }
                    val downloadBytes = model.recognizer.compressedBytes + model.vad.compressedBytes
                    val diskBytes = model.recognizer.bytes + model.vad.bytes
                    Text(
                        stringResource(R.string.bg_speech_sizes, (downloadBytes + 1_048_575) / 1_048_576,
                            (diskBytes + 1_048_575) / 1_048_576),
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                    )
                    if (pending == model.id) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
                    } else {
                        TextButton(onClick = { onModel(model) }, enabled = supported == true && pending == null) {
                            Text(stringResource(if (model.id in installed) R.string.bg_speech_remove else R.string.bg_speech_download))
                        }
                    }
                }
            }
            Spacer(Modifier.height(chrome.bottom))
        }
    }
}

@Composable
private fun SpeechSwitch(@StringRes label: Int, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), color = beyGramPalette().textPrimary)
        Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}

@Composable
private fun SpeechSettingsCard(content: @Composable () -> Unit) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth().glassCard(LocalDesignSystem.current, groupSurfaceColor(), palette.textSecondary, listGroupShape())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

private val SpeechError.messageResource: Int
    get() = when (this) {
        SpeechError.Unsupported -> R.string.bg_speech_unsupported
        SpeechError.Network, SpeechError.MeteredNetwork -> R.string.bg_speech_network
        SpeechError.Storage -> R.string.bg_speech_storage
        SpeechError.Integrity, SpeechError.ModelIncompatible -> R.string.bg_speech_corrupt
        else -> R.string.bg_speech_download_error
    }
