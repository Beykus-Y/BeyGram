package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack

// The current search surface is not a virtualized vertical list. Bound explicit requests and rows until it is.
internal const val YANDEX_TRACK_SEARCH_PAGE_LIMIT = 6
internal const val YANDEX_TRACK_SEARCH_RESULT_LIMIT = 100

internal data class YandexTrackSearchPage(
    val tracks: List<ProviderTrack>,
    val rawCount: Int,
    val total: Int?,
    val perPage: Int?,
)

/** UI ownership of one explicit track search; re-signing the same uid has a different identity. */
internal data class YandexTrackSearchOwner(val query: String, val account: YandexAccountIdentity) {
    fun matches(query: String, account: YandexAccountIdentity?): Boolean =
        query == this.query && account == this.account
}

/** An explicit page failure keeps previous rows and retries the same page. */
internal data class YandexTrackSearchBrowse(
    val tracks: List<ProviderTrack> = emptyList(),
    val nextPage: Int? = 0,
    val loading: Boolean = false,
    val failure: MusicProviderFailure? = null,
    val limitReached: Boolean = false,
    private val rawCount: Int = 0,
) {
    fun begin(): YandexTrackSearchBrowse =
        if (loading || nextPage == null) this else copy(loading = true, failure = null)

    fun complete(page: Int, response: ProviderResult<YandexTrackSearchPage>): YandexTrackSearchBrowse {
        if (!loading || nextPage != page) return this
        if (response is ProviderResult.Failure) return copy(loading = false, failure = response.failure)
        val result = (response as ProviderResult.Success).value
        val unique = (tracks + result.tracks).distinctBy(ProviderTrack::key)
        val read = rawCount + result.rawCount
        val consumed = result.perPage?.let { page.toLong() * it + result.rawCount } ?: read.toLong()
        val more = result.rawCount > 0 && unique.size > tracks.size &&
            (result.total == null || consumed < result.total.toLong())
        val maxed = unique.size > YANDEX_TRACK_SEARCH_RESULT_LIMIT ||
            (more && (unique.size == YANDEX_TRACK_SEARCH_RESULT_LIMIT || page + 1 >= YANDEX_TRACK_SEARCH_PAGE_LIMIT))
        return copy(
            tracks = unique.take(YANDEX_TRACK_SEARCH_RESULT_LIMIT),
            nextPage = (page + 1).takeIf { more && !maxed },
            loading = false,
            failure = null,
            limitReached = maxed,
            rawCount = read,
        )
    }
}
