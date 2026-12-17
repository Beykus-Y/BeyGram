package com.beykus.beygram.ui.screens.music

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.*
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SimpleSearchTarget(
    val source: ProviderSource, val uid: String?,
    val available: () -> Boolean,
    val search: suspend (String, Int) -> ProviderResult<List<ProviderTrack>>,
)

internal fun filterSimpleMusic(items: List<SimpleRecording>, text: String): List<SimpleRecording> =
    if (text.isBlank()) emptyList() else items.filter { item ->
        item.title.contains(text.trim(), ignoreCase = true) || item.artist.contains(text.trim(), ignoreCase = true)
    }

/** Search input stays on device until submit. Only the exact visible destination list can be contacted. */
internal class SimpleSearchSession(private val now: () -> Long = SystemClock::elapsedRealtime) {
    var query by mutableStateOf("")
        private set
    var external by mutableStateOf(emptyList<SimpleRecording.Catalog>())
        private set
    var loading by mutableStateOf(false)
        private set
    var submitted by mutableStateOf(false)
        private set
    var incomplete by mutableStateOf(false)
        private set
    private var generation = 0L
    private var request: Job? = null
    private val gate = Mutex()
    private val notBefore = mutableMapOf<ProviderSource, Long>()

    fun edit(value: String) {
        if (value == query) return
        close()
        query = value.take(140)
        external = emptyList()
        submitted = false
        incomplete = false
    }
    fun close() { generation++; request?.cancel(); request = null; loading = false }

    fun submit(scope: CoroutineScope, shown: List<SimpleSearchTarget>) {
        val text = query.trim()
        if (submitted || text.length < 2 || shown.isEmpty()) return
        val id = ++generation
        submitted = true
        loading = true
        request = scope.launch {
            try {
                for (target in shown.distinctBy { it.source }.take(2)) {
                    ensureActive()
                    if (id != generation) break
                    if (!target.available() || (notBefore[target.source] ?: 0L) > now()) {
                        incomplete = true
                        continue
                    }
                    val result = try {
                        withTimeoutOrNull(6_000) {
                            gate.withLock {
                                if (!target.available()) ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
                                else target.search(text, 12)
                            }
                        } ?: ProviderResult.Failure(MusicProviderFailure.Network)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: java.io.IOException) { ProviderResult.Failure(MusicProviderFailure.Network) }
                    ensureActive()
                    if (id != generation) break
                    when (result) {
                        is ProviderResult.Failure -> {
                            incomplete = true
                            if (result.failure == MusicProviderFailure.RateLimited || result.failure == MusicProviderFailure.Unavailable) {
                                // No automatic retries or provider hopping for a failed play. Honor longer Retry-After.
                                val cooldown = maxOf(60_000L, result.retryAfterMs ?: 0L)
                                val t = now()
                                notBefore[target.source] = t + cooldown.coerceAtMost(Long.MAX_VALUE - t)
                            }
                        }
                        is ProviderResult.Success -> {
                            if (!target.available()) { incomplete = true; continue }
                            val rows = result.value.asSequence().filter {
                                it.source == target.source && it.isAvailable && it.trackId.isNotBlank()
                            }.take(12).map { SimpleRecording.Catalog(it, target.uid) }.toList()
                            external = (external + rows).distinctBy { it.id }
                        }
                    }
                }
            } finally { if (id == generation) loading = false }
        }
    }
}

@Composable
internal fun SimpleMusicSearchRoute(
    recordings: List<SimpleRecording>, uid: String?, yandex: MusicProvider?, soundCloud: MusicProvider?,
    onClose: () -> Unit, onPlay: (SimpleRecording) -> Unit, bottomBar: @Composable () -> Unit,
) {
    val session = remember { SimpleSearchSession() }
    DisposableEffect(session) { onDispose { session.close() } }
    val scope = rememberCoroutineScope()
    val targets = remember(uid, yandex, soundCloud) {
        buildList {
            if (!uid.isNullOrBlank() && yandex != null) add(SimpleSearchTarget(ProviderSource.Yandex, uid,
                { (yandex.state.value as? MusicProviderState.SignedIn)?.account?.uid == uid }, yandex::search))
            if (soundCloud != null && soundCloud.state.value is MusicProviderState.SignedIn) add(
                SimpleSearchTarget(ProviderSource.SoundCloud, null,
                    { soundCloud.state.value is MusicProviderState.SignedIn }, soundCloud::search))
        }
    }
    val names = targets.map {
        if (it.source == ProviderSource.SoundCloud) "SoundCloud" else stringResource(R.string.yandex_library_title)
    }.joinToString(", ")
    val local = remember(session.query, recordings) { filterSimpleMusic(recordings, session.query) }
    val results = remember(local, session.external) { (local + session.external).distinctBy { it.id } }
    val repeated = remember(results) { results.groupingBy { it.title.trim().lowercase() to it.artist.trim().lowercase() }
        .eachCount().filterValues { it > 1 }.keys }
    val palette = beyGramPalette()
    val list = rememberLazyListState()
    MusicSubscreenScaffold(stringResource(R.string.music_search_action), onClose, list,
        alwaysShowTitle = true, bottomBar = bottomBar) { insets ->
        LazyColumn(Modifier.fillMaxSize().imePadding(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = insets.top + 6.dp, bottom = insets.bottom + 12.dp)) {
            item("search-controls") {
                OutlinedTextField(value = session.query, onValueChange = session::edit, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("simple-query"),
                    label = { Text(stringResource(R.string.music_search_hint)) })
                if (targets.isNotEmpty() && session.query.trim().length >= 2) {
                    TextButton(onClick = { session.submit(scope, targets) }, enabled = !session.submitted,
                        modifier = Modifier.testTag("simple-submit")) {
                        Text(stringResource(R.string.simple_home_search_external, names))
                    }
                }
                if (session.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (session.incomplete) Text(stringResource(R.string.simple_home_search_partial),
                    color = palette.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
                if (session.query.isNotBlank() && results.isEmpty() && !session.loading) {
                    Text(stringResource(R.string.simple_home_search_empty),
                        color = palette.textSecondary, modifier = Modifier.padding(vertical = 12.dp))
                }
            }
            items(results, key = { it.id }) { row ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onPlay(row) }
                    .heightIn(min = 58.dp).padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text(row.title, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Byline(row, repeated)
                }
            }
        }
    }
}
