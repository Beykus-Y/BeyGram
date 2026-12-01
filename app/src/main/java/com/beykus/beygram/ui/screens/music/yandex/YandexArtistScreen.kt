package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexArtistPage
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.shareYandexSubscriptionDiagnostics
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicGroupHeading
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The `artist:<id>` reference of an artist page: a plain string the shared navigation keeps, as for collections. */
internal object YandexArtistRef {
    private const val PREFIX = "artist:"

    fun artist(id: String): String = PREFIX + id

    fun parseId(ref: String): String? =
        if (ref.startsWith(PREFIX)) ref.removePrefix(PREFIX).takeIf { it.isNotBlank() } else null
}

private const val ARTIST_LIMIT = 20
private const val ALBUM_LIMIT = 200

/**
 * The artist page (DEV): popular tracks, albums and similar artists. An album opens its collection screen, a similar
 * artist opens this page again. A failed load shows a neutral message and a redacted diagnostics share. A tap on an
 * available popular track plays the popular list from that track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexArtistScreen(
    artistId: String,
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember(artistId) { mutableStateOf(0) }
    var loading by remember(artistId) { mutableStateOf(true) }
    var page by remember(artistId) { mutableStateOf<YandexArtistPage?>(null) }
    var failure by remember(artistId) { mutableStateOf<MusicProviderFailure?>(null) }
    var diagnosticsError by remember(artistId) { mutableStateOf<String?>(null) }
    // The full studio list, once it loads; the page's popular slice of albums stays when it does not.
    var fullAlbums by remember(artistId) { mutableStateOf<List<ProviderAlbum>?>(null) }

    LaunchedEffect(artistId, provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null) {
            page = null
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        diagnosticsError = null
        fullAlbums = null
        when (val result = withContext(Dispatchers.IO) { yandex.artistPage(artistId, ARTIST_LIMIT) }) {
            is ProviderResult.Success -> {
                page = result.value
                fullAlbums = (withContext(Dispatchers.IO) { yandex.artistAlbums(artistId, ALBUM_LIMIT) } as? ProviderResult.Success)?.value
            }
            is ProviderResult.Failure -> {
                page = null
                failure = result.failure
            }
        }
        loading = false
    }

    val current = page
    val failed = failure
    val albums = fullAlbums ?: current?.albums.orEmpty()
    // Counts and the failure name only: no ids, tokens or account data reach the share.
    val summary = "Artist page: failure ${failed?.name ?: "none"}, " +
        "popular tracks ${current?.popularTracks?.size ?: 0}, albums ${albums.size}, " +
        "similar artists ${current?.similarArtists?.size ?: 0}"

    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = {
            MusicCollectionTopBar(
                title = current?.name ?: stringResource(R.string.yandex_artist_title),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed != null -> {
                    item(key = "failure") {
                        MusicRetryRow(
                            text = stringResource(R.string.yandex_artist_error),
                            onRetry = { attempt += 1 },
                        )
                    }
                    item(key = "diagnostics") {
                        TextButton(onClick = {
                            scope.launch { diagnosticsError = shareYandexSubscriptionDiagnostics(context, summary) }
                        }) {
                            Text(stringResource(R.string.yandex_artist_diagnostics), color = palette.textSecondary)
                        }
                    }
                    diagnosticsError?.let { message ->
                        item(key = "diagnostics-error") {
                            Text(
                                message,
                                color = palette.danger,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                current != null -> {
                    if (current.listeners != null || current.bio != null) {
                        item(key = "about") {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                current.listeners?.let {
                                    Text(
                                        stringResource(R.string.yandex_artist_listeners, NumberFormat.getInstance().format(it)),
                                        color = palette.textSecondary,
                                        fontSize = 13.sp,
                                    )
                                }
                                current.bio?.let { bio ->
                                    Text(
                                        stringResource(R.string.yandex_artist_about),
                                        color = palette.textPrimary,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                    Text(
                                        bio,
                                        color = palette.textSecondary,
                                        fontSize = 14.sp,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (current.popularTracks.isNotEmpty()) {
                        item(key = "popular-heading") {
                            MusicGroupHeading(title = stringResource(R.string.yandex_artist_popular))
                        }
                        itemsIndexed(current.popularTracks, key = { _, track -> track.key }) { index, track ->
                            // A tap plays the popular list from that track, as a collection does; unavailable rows do not play.
                            ProviderTrackRow(
                                track = track,
                                onClick = if (track.isAvailable) {
                                    { ProviderArtwork.playTracks(context, current.popularTracks, index) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    if (albums.isNotEmpty()) {
                        item(key = "albums-heading") {
                            MusicGroupHeading(title = stringResource(R.string.yandex_artist_albums))
                        }
                        items(albums, key = { "album-${it.id}" }) { album ->
                            ArtistLinkRow(
                                title = album.title,
                                subtitle = listOfNotNull(
                                    album.artists.joinToString(", ").takeIf { it.isNotBlank() },
                                    album.year?.toString(),
                                ).joinToString(" · ").ifBlank { null },
                                onClick = { onOpenCollection(YandexCollectionRef.album(album.id)) },
                            )
                        }
                    }
                    if (current.similarArtists.isNotEmpty()) {
                        item(key = "similar-heading") {
                            MusicGroupHeading(title = stringResource(R.string.yandex_artist_similar))
                        }
                        items(current.similarArtists, key = { "artist-${it.id}" }) { similar ->
                            ArtistLinkRow(
                                title = similar.name,
                                subtitle = null,
                                onClick = { onOpenCollection(YandexArtistRef.artist(similar.id)) },
                            )
                        }
                    }
                    if (current.popularTracks.isEmpty() && albums.isEmpty() && current.similarArtists.isEmpty() &&
                        current.listeners == null && current.bio == null
                    ) {
                        item(key = "empty") { MusicEmptyText(stringResource(R.string.yandex_artist_empty)) }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun ArtistLinkRow(title: String, subtitle: String?, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(title, color = palette.textPrimary, fontSize = 15.sp)
        subtitle?.let { Text(it, color = palette.textSecondary, fontSize = 13.sp) }
    }
}
