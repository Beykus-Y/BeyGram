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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.GlassNotice
import com.beykus.beygram.ui.components.GlassScreenScaffold
import com.beykus.beygram.ui.components.NoticeTone
import com.beykus.beygram.ui.components.Switch
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.profile.ProfileToolbar
import com.beykus.beygram.ui.speech.downloadFailureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun SpeechSettingsScreen(onBack: () -> Unit, openLanguageOnEntry: Boolean = false, secure: Boolean = false) {
    val context = LocalContext.current
    val service = remember(context) { SpeechService.get(context) }
    val settings by service.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var supported by remember { mutableStateOf<Boolean?>(null) }
    var installed by remember { mutableStateOf(emptySet<String>()) }
    var pending by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<SpeechError?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(service) {
        supported = service.isSupported()
        installed = service.models.installed()
    }

    fun changeModel(model: SpeechModel) {
        if (job?.isActive == true) return
        val remove = model.id in installed
        error = null
        failed = null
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
                failed = model.id
            } catch (_: Exception) {
                error = SpeechError.Storage
                failed = model.id
            } finally {
                pending = null
            }
        }
    }

    SpeechSettingsContent(
        settings, service.models.models, supported, installed, pending, progress, error, failed, onBack,
        onEnabled = { value -> service.settings.update { it.copy(enabled = value) } },
        onNetwork = { value -> service.settings.update { it.copy(unmeteredOnly = value) } },
        onHighlight = { value -> service.settings.update { it.copy(highlight = value) } },
        onDictation = { value -> service.settings.update { it.copy(dictation = value) } },
        onMusicVoiceCommands = { value -> service.settings.update { it.copy(musicVoiceCommands = value) } },
        onLanguage = { value -> service.settings.update { it.copy(language = value) } },
        onModel = ::changeModel,
        onCancel = { job?.cancel() },
        openLanguageOnEntry = openLanguageOnEntry,
        secure = secure,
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
    failed: String?,
    onBack: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onNetwork: (Boolean) -> Unit,
    onLanguage: (SpeechLanguage) -> Unit,
    onModel: (SpeechModel) -> Unit,
    onCancel: () -> Unit,
    onHighlight: (Boolean) -> Unit = {},
    onDictation: (Boolean) -> Unit = {},
    onMusicVoiceCommands: ((Boolean) -> Unit)? = null,
    openLanguageOnEntry: Boolean = false,
    secure: Boolean = false,
) {
    val design = LocalDesignSystem.current
    val palette = beyGramPalette()
    val locale = LocalContext.current.resources.configuration.locales[0]
    fun languageName(code: String): String = Locale.forLanguageTag(code).getDisplayLanguage(locale)
        .replaceFirstChar { it.titlecase(locale) }
    var chooseLanguage by rememberSaveable { mutableStateOf(openLanguageOnEntry) }
    var chosenCode by rememberSaveable(settings.language.code) { mutableStateOf(settings.language.code) }
    if (chooseLanguage) {
        val codes = models.flatMap { it.languages }.distinct().sortedBy(::languageName)
        BeyGramDialog(
            title = stringResource(R.string.bg_speech_language),
            secure = secure,
            onDismissRequest = { chooseLanguage = false },
            confirmText = stringResource(R.string.search_filter_apply),
            onConfirm = {
                val model = models.filter { chosenCode in it.languages }.firstOrNull { it.id == settings.language.modelId }
                    ?: models.firstOrNull { chosenCode in it.languages && it.id in installed }
                    ?: models.firstOrNull { chosenCode in it.languages }
                if (model != null) onLanguage(SpeechLanguage(model.id, chosenCode))
                chooseLanguage = false
            },
            dismissText = stringResource(R.string.common_cancel),
            content = {
                Column(Modifier.selectableGroup()) {
                    for (code in codes) {
                        val selected = code == chosenCode
                        Row(
                            Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { chosenCode = code }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(languageName(code), color = palette.textPrimary)
                        }
                    }
                }
            },
        )
    }
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().glassScreenBackground(design, palette.screen)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        toolbar = { ProfileToolbar(stringResource(R.string.bg_speech_title), onBack) },
    ) { chrome ->
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(chrome.top))
            Text(stringResource(R.string.bg_speech_intro), Modifier.padding(horizontal = 20.dp),
                color = palette.textSecondary, fontSize = 14.sp)
            if (supported == false) {
                Text(stringResource(R.string.bg_speech_unsupported), Modifier.padding(horizontal = 20.dp), color = palette.danger)
            }
            SettingsGroup(stringResource(R.string.bg_speech_preferences)) {
                SpeechSwitch(R.string.bg_speech_enabled, settings.enabled, supported == true, onEnabled)
                SpeechSwitch(
                    R.string.bg_speech_dictation,
                    settings.dictation,
                    supported == true && settings.enabled,
                    onDictation,
                    helper = R.string.bg_speech_dictation_behavior,
                )
                SpeechSwitch(R.string.bg_speech_highlight, settings.highlight, supported == true && settings.enabled, onHighlight)
                onMusicVoiceCommands?.let { change ->
                    SpeechSwitch(
                        R.string.music_voice_opt_in, settings.musicVoiceCommands, supported == true && settings.enabled,
                        change, helper = R.string.music_voice_opt_in_detail,
                    )
                }
                SettingsLink(Icons.Rounded.Translate, stringResource(R.string.bg_speech_language),
                    onClick = { chooseLanguage = true }, subtitle = languageName(settings.language.code))
            }
            SettingsGroup(stringResource(R.string.bg_speech_language_downloads)) {
                SpeechSwitch(R.string.bg_speech_unmetered, settings.unmeteredOnly, pending == null, onNetwork)
                error?.let { reason ->
                    // The failure appears on its own after the row has reverted to its idle label: announce it
                    // politely and keep the recovery inside the notice, as the chat error surfaces do. The wash
                    // rides the group card it sits on instead of opening a second pane of glass.
                    GlassNotice(
                        tone = NoticeTone.Danger,
                        onGlassPlane = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(reason.messageResource), fontSize = 13.sp,
                            modifier = Modifier.weight(1f).errorAnnouncement())
                        models.firstOrNull { it.id == failed }?.let { model ->
                            TextButton(onClick = { onModel(model) }, enabled = pending == null) {
                                Text(stringResource(R.string.common_retry), color = palette.accent,
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                models.forEach { model ->
                    SettingsRowDivider(startInset = 20.dp)
                    val available = model.id in installed
                    val busy = pending == model.id
                    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp)) {
                        Text(model.languages.joinToString(", ", transform = ::languageName), color = palette.textPrimary)
                        val summary = when {
                            busy && !available -> stringResource(R.string.bg_speech_download_percent, (progress * 100).toInt())
                            available -> stringResource(R.string.bg_speech_downloaded_size, model.installedMiB)
                            else -> stringResource(R.string.bg_speech_sizes, model.downloadMiB, model.installedMiB)
                        }
                        Text(summary, color = palette.textSecondary, fontSize = 13.sp)
                        if (busy && !available) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                        TextButton(
                            onClick = { if (busy && !available) onCancel() else onModel(model) },
                            enabled = busy && !available || supported == true && pending == null,
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            val label = when {
                                busy && !available -> R.string.common_cancel
                                available -> R.string.bg_speech_remove
                                else -> R.string.bg_speech_download
                            }
                            Text(stringResource(label))
                        }
                    }
                }
            }
            Spacer(Modifier.height(chrome.bottom))
        }
    }
}

@Composable
private fun SpeechSwitch(
    @StringRes label: Int,
    checked: Boolean,
    enabled: Boolean,
    change: (Boolean) -> Unit,
    @StringRes helper: Int? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), color = beyGramPalette().textPrimary)
            helper?.let { Text(stringResource(it), color = beyGramPalette().textSecondary, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}

private val SpeechError.messageResource: Int
    get() = downloadFailureText ?: when (this) {
        SpeechError.Unsupported -> R.string.bg_speech_unsupported
        else -> R.string.bg_speech_download_error
    }
