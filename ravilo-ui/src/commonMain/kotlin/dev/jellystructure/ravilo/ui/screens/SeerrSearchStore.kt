package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.SeerrSearchResults
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class SeerrSearchState {
    data object Loading : SeerrSearchState()
    data class Loaded(val results: SeerrSearchResults) : SeerrSearchState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SeerrSearchState()
}

/**
 * R171 — search scoped to the Seerr catalogue only (FR-R171-3), a parallel to [SearchStore] rather than
 * an extension of it: results are request tiles (with a live status badge), never local library items,
 * so they need their own state machine and result type ([DiscoverEntry], not `MediaCard`).
 */
class SeerrSearchStore internal constructor(private val searchSeerr: suspend (String) -> SeerrSearchResults) {
    constructor(apiClient: TvApiClient) : this({ q -> apiClient.searchSeerr(q) })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<SeerrSearchState>(SeerrSearchState.Loaded(SeerrSearchResults("")))
    val state: StateFlow<SeerrSearchState> = _state.asStateFlow()
    private var debounceJob: Job? = null

    @kotlin.concurrent.Volatile private var lastQuery = ""

    /** DEB-5835 (FR-4) — Retry on a failed search asks the same query again. */
    fun retry() = onQuery(lastQuery)

    /** DEB-8493 (FR-3) — the Search page's *See all*: [query] is searched at once, with no 250 ms wait; it was typed already. */
    fun runNow(query: String) {
        lastQuery = query
        debounceJob?.cancel()
        if (query.isBlank()) { _state.value = SeerrSearchState.Loaded(SeerrSearchResults("")); return }
        debounceJob = scope.launch { search(query) }
    }

    private suspend fun search(query: String) {
        _state.value = SeerrSearchState.Loading
        // DEB-5835 (FR-4a) — a replaced query is not a failure and writes nothing.
        val answer = try {
            SeerrSearchState.Loaded(searchSeerr(query))
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            SeerrSearchState.Error(t.message ?: "", loadErrorKindOf(t))
        }
        if (query == lastQuery) _state.value = answer
    }

    fun onQuery(query: String) {
        lastQuery = query
        debounceJob?.cancel()
        if (query.isBlank()) {
            _state.value = SeerrSearchState.Loaded(SeerrSearchResults(""))
            return
        }
        debounceJob = scope.launch {
            delay(250)
            search(query)
        }
    }

    /** Patch every tile whose entry matches this record — server-pushed, no re-pull (same pattern as
     *  [DiscoverStore.applyAcquisition]; harmless no-op if nothing here matches). */
    fun applyAcquisition(rec: AcquisitionRecord) {
        val cur = (_state.value as? SeerrSearchState.Loaded)?.results ?: return
        val items = cur.items.map { e ->
            val matches = (rec.tmdbId != null && rec.tmdbId == e.entry.tmdbId) || rec.itemKey == e.acquisition.itemKey
            if (matches) e.copy(acquisition = rec) else e
        }
        _state.value = SeerrSearchState.Loaded(cur.copy(items = items))
    }
}
