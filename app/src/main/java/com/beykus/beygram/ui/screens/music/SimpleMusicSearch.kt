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
import com.beykus.beygram.data.yandex.YandexAccountIdentity
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SimpleSearchTarget(
    val source: ProviderSource, val uid: String?, val generation: Long?,
    val available: () -> Boolean,
    val search: suspend (String, Int) -> ProviderResult<List<ProviderTrack>>,
)

internal fun filterSimpleMusic(items: List<SimpleRecording>, text: String): List<SimpleRecording> =
    if (text.isBlank()) emptyList() else items.filter { item ->
        item.title.contains(text.trim(), ignoreCase = true) || item.artist.contains(text.trim(), ignoreCase = true)
    }

/** Search input stays on device until submit. Only the exact visible destination list can be contacted. */
internal class SimpleSearchBudget {
    val gate = Mutex()
    private val deadlines = mutableMapOf<Pair<ProviderSource, String?>, Long>()
    fun blocked(target: SimpleSearchTarget, now: Long): Boolean {
        deadlines.entries.removeAll { it.value <= now }
        return (deadlines[target.source to target.uid] ?: 0L) > now
    }
    fun hold(target: SimpleSearchTarget, now: Long, retryAfter: Long?) {
        val key = target.source to target.uid
        val wait = maxOf(60_000L, retryAfter ?: 0L).coerceAtMost(Long.MAX_VALUE - now)
        deadlines[key] = maxOf(deadlines[key] ?: 0L, now + wait)
    }
}
// Only transport admission survives closing Search. Never keep query text or returned tracks here.
private val simpleMusicBudget = SimpleSearchBudget()

internal class SimpleSearchSession(
    private val budget: SimpleSearchBudget = SimpleSearchBudget(),
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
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
                    if (!target.available() || budget.blocked(target, now())) {
                        incomplete = true
                        continue
                    }
                    val result = try {
                        withTimeoutOrNull(6_000) {
                            budget.gate.withLock {
                                if (budget.blocked(target, now())) return@withLock null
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
                                budget.hold(target, now(), result.retryAfterMs)
                            }
                        }
                        is ProviderResult.Success -> {
                            if (!target.available()) { incomplete = true; continue }
                            val rows = result.value.asSequence().filter {
                                it.source == target.source && it.isAvailable && it.trackId.isNotBlank()
                            }.take(12).map { SimpleRecording.Catalog(it, target.uid, target.generation) }.toList()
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
    recordings: List<SimpleRecording>, login: YandexAccountIdentity?, yandex: YandexMusicProvider?, soundCloud: MusicProvider?,
    onClose: () -> Unit, stateFor: (SimpleRecording) -> SimpleTrackAction,
    onPlay: (SimpleRecording, SimpleTrackAction) -> Unit, bottomBar: @Composable () -> Unit,
) {
    val session = remember { SimpleSearchSession(simpleMusicBudget) }
    DisposableEffect(session) { onDispose { session.close() } }
    val scope = rememberCoroutineScope()
    val targets = remember(login, yandex, soundCloud) {
        buildList {
            if (login != null && yandex != null) add(SimpleSearchTarget(ProviderSource.Yandex, login.uid, login.generation,
                { yandex.accountIdentity() == login }, { query, limit -> yandex.searchForLogin(login, query, limit) }))
            if (soundCloud != null && soundCloud.state.value is MusicProviderState.SignedIn) add(
                SimpleSearchTarget(ProviderSource.SoundCloud, null, null,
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
                val action = stateFor(row)
                val label = stringResource(R.string.simple_home_named_action, stringResource(action.labelResource), row.title)
                Column(Modifier.fillMaxWidth().clickable(
                    enabled = action != SimpleTrackAction.InPlayer && action != SimpleTrackAction.Loading,
                    role = Role.Button, onClickLabel = label, onClick = { onPlay(row, action) },
                ).heightIn(min = 58.dp).padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text(row.title, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Byline(row, repeated)
                    val status = when (action) {
                        SimpleTrackAction.InPlayer, SimpleTrackAction.Loading -> action.labelResource
                        SimpleTrackAction.Retry -> R.string.simple_home_play_failed
                        else -> null
                    }
                    if (status != null) Text(stringResource(status), color = palette.textSecondary, fontSize = 13.sp)
                }
            }
        }
    }
}
