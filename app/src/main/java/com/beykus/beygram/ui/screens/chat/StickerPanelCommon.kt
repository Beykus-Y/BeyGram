package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Suppress("UNCHECKED_CAST")
internal fun <T> PickerLoad<T>.readyValue(): T? = (this as? PickerLoad.Ready<T>)?.value

internal fun <T> PickerLoad<T>.beginRefresh(): PickerLoad<T> =
    if (this is PickerLoad.Ready) this else PickerLoad.Loading

internal fun <T> PickerLoad<T>.failRefresh(message: String): PickerLoad<T> =
    if (this is PickerLoad.Ready) this else PickerLoad.Failed(message)

@Composable
internal fun <T> PickerLoadContent(
    state: PickerLoad<T>,
    onRetry: () -> Unit,
    content: @Composable (T) -> Unit
) {
    when (val current = state) {
        PickerLoad.Loading -> PanelLoading()
        is PickerLoad.Failed -> PanelError(current.message, onRetry)
        is PickerLoad.Ready<*> -> content(current.value as T)
        else -> PanelLoading()
    }
}

@Composable
internal fun PanelLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), color = beyGramPalette().accent, strokeWidth = 2.dp)
    }
}

@Composable
internal fun PanelEmpty(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = beyGramPalette().textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun PanelError(text: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(16.dp).errorAnnouncement(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text, color = beyGramPalette().danger, fontSize = 14.sp, textAlign = TextAlign.Center)
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.common_retry))
        }
    }
}

@Composable
internal fun PanelNotice(text: String) {
    Text(
        text,
        color = beyGramPalette().danger,
        fontSize = 12.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp).errorAnnouncement()
    )
}

@Composable
internal fun PickerMore(loading: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = beyGramPalette().accent, strokeWidth = 2.dp)
        else TextButton(onClick = onClick) { Text(stringResource(R.string.sticker_panel_load_more)) }
    }
}

@Composable
internal fun PaginationError(text: String, onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).errorAnnouncement(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = beyGramPalette().danger, fontSize = 12.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.common_retry))
        }
    }
}

/** Collects a nullable TDLib file; a missing thumbnail never changes the number of remembered states. */
@Composable
internal fun rememberPanelFile(fileId: Int?, observeFile: (Int) -> StateFlow<MediaFileState>): MediaFileState {
    val placeholder = remember { MutableStateFlow(MediaFileState(0)) }
    val flow = remember(fileId) { fileId?.let(observeFile) ?: placeholder }
    val state by flow.collectAsStateWithLifecycle()
    return state
}
