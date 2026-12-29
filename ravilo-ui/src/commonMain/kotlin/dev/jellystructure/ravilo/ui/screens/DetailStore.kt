package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import dev.jellystructure.ravilo.ui.components.classifyLoadFailure
import dev.jellystructure.ravilo.ui.seams.PageAttempt
import dev.jellystructure.ravilo.ui.seams.PageRetry
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import dev.jellystructure.ravilo.ui.music.writeFailedToast
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class MovieDetailState {
    data object Loading : MovieDetailState()
    data class Loaded(val detail: MovieDetail) : MovieDetailState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : MovieDetailState()
}

sealed class SeriesDetailState {
    data object Loading : SeriesDetailState()
    data class Loaded(val detail: SeriesDetail) : SeriesDetailState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SeriesDetailState()
}

/**
 * DEB-5835 (FR-6) — a detail toggle shows its new state at once and takes it back when the server does not agree.
 * [pending] holds the controls awaiting an answer: a second press on one of them is ignored. [optimistic] patches the
 * overlay before the write; on success [onServer] takes the server's answer (and publishes), on failure the overlay
 * keys go back to exactly what they held and [onFailed] says why (FR-5's toast).
 */
internal fun CoroutineScope.optimisticToggle(
    pending: MutableSet<String>,
    key: String,
    overlay: MutableStateFlow<Map<String, CardPlayState>>,
    touched: List<String>,
    optimistic: (CardPlayState?) -> CardPlayState,
    write: suspend () -> Map<String, CardPlayState>?,
    onFailed: (Throwable?) -> Unit,
    onServer: (Map<String, CardPlayState>) -> Unit,
) {
    if (!pending.add(key)) return
    val before = overlay.value
    overlay.value = before + touched.associateWith { optimistic(before[it]) }
    launch {
        val result = try { Result.success(write()) } catch (e: CancellationException) { pending.remove(key); throw e } catch (e: Throwable) { Result.failure(e) }
        pending.remove(key)
        val answer = result.getOrNull()
        if (answer != null) {
            overlay.value += answer
            onServer(answer)
        } else {
            // Back to what each key held before the press: put it back, or remove it if it held nothing.
            overlay.value = overlay.value.toMutableMap().also { m ->
                touched.forEach { id -> before[id]?.let { m[id] = it } ?: m.remove(id) }
            }
            onFailed(result.exceptionOrNull())
        }
    }
}

/**
 * DEB-5840 (FR-6, DEB-10669) — `PUT /tv/favorite` answers with Jellyfin's user data alone: no `in_continue`, `continue_hidden` or
 * `continue_episode_id`, which only the playstate read adds. Taking that answer whole dropped them, so the More control vanished
 * after My List was pressed. The answer is what the server says about the favourite; the Continue state is carried over from the
 * entry it replaces.
 */
internal fun CardPlayState.keepingContinueFrom(previous: CardPlayState?): CardPlayState =
    if (previous == null) this
    else copy(inContinue = previous.inContinue, continueHidden = previous.continueHidden, continueEpisodeId = continueEpisodeId ?: previous.continueEpisodeId)

class MovieDetailStore(
    private val apiClient: TvApiClient,
    private val onWriteFailed: (Throwable?) -> Unit = { writeFailedToast(it) },
) {
    private val pendingToggles = HashSet<String>()
    /** DEB-5839 (FR-1) — the control that opened a cast face, a related title or a genre chip, so Back lands on it. */
    val returnTarget = DetailReturnTarget()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** 309 (FR-309-6) — the speed test and the early encode while the page is read. */
    val prewarm = DetailPrewarm(apiClient)
    private val _state = MutableStateFlow<MovieDetailState>(MovieDetailState.Loading)
    /**
     * DEB-5839 (FR-4) — the tile this page was opened from, verbatim, for the header of a FIRST load only. Cleared the
     * moment the detail (or an error) lands, so it can never outlive the answer it stands in for.
     */
    private val _openingCard = MutableStateFlow<MediaCard?>(null)
    val openingCard: StateFlow<MediaCard?> = _openingCard.asStateFlow()
    private var openedWith: MediaCard? = null
    val state: StateFlow<MovieDetailState> = _state.asStateFlow()
    /** R84: phase-2 overlay — empty until /api/tv/playstate returns after the catalog paint. */
    private val _playstateOverlay = MutableStateFlow<Map<String, CardPlayState>>(emptyMap())
    val playstateOverlay: StateFlow<Map<String, CardPlayState>> = _playstateOverlay.asStateFlow()
    private var loadJob: Job? = null
    private var currentId: String? = null
    // R207 — a cancelled loadJob's `runCatching` catches its own CancellationException and keeps
    // running, so without this guard a stale job's Error/Loaded write can land AFTER a newer job's
    // and silently clobber it. Bump on every load(); a coroutine only writes _state if its own
    // generation is still current when it resumes.
    private var loadGen = 0
    private var failureRetryable = false

    /** DEB-6552 (DEB-4390, FR-7) — a failed first load is tried again, quietly, while this page is in the stack. */
    private val pageRetry = PageRetry(scope, isError = { _state.value is MovieDetailState.Error }, attempt = {
        val id = currentId
        if (id == null) PageAttempt.VERDICT else {
            val gen = loadGen
            val r = runCatching { apiClient.getMovie(id) }
            currentCoroutineContext().ensureActive()
            val detail = r.getOrNull()
            if (detail != null) {
                if (gen == loadGen && _state.value is MovieDetailState.Error) { _openingCard.value = null; _state.value = MovieDetailState.Loaded(detail); readPlaystate(id) }
                PageAttempt.LOADED
            }
            else if (classifyLoadFailure(r.exceptionOrNull()).retryable) PageAttempt.RETRY else PageAttempt.VERDICT
        }
    })

    /** DEB-6552 (FR-7) — the navigation stack holds this page (or no longer does). */
    fun setInStack(inStack: Boolean) = pageRetry.update(inStack, failureRetryable)

    /** R40/R84: when this id is already loaded (retained store, re-entry), keep it on screen and
     *  refresh silently — no Loading flash. First load (or a new id) shows Loading normally. */
    fun load(id: String, card: MediaCard? = null) {
        if (currentId == id && _state.value is MovieDetailState.Loaded) { refreshSilent(id); return }
        currentId = id
        loadJob?.cancel()
        pageRetry.cancel()
        val gen = ++loadGen
        _playstateOverlay.value = emptyMap()
        openedWith = card
        _openingCard.value = card
        _state.value = MovieDetailState.Loading
        loadJob = scope.launch {
            val result = runCatching { apiClient.getMovie(id) }
            if (gen != loadGen) return@launch
            _openingCard.value = null
            val detail = result.getOrNull()
            if (detail != null) {
                _state.value = MovieDetailState.Loaded(detail)
                // Phase 2: fetch per-user playstate after catalog paints (fast, single item)
                runCatching { apiClient.getPlaystate(listOf(id)) }.getOrNull()
                    ?.let { _playstateOverlay.value = it }
            } else {
                val cause = result.exceptionOrNull()
                failureRetryable = classifyLoadFailure(cause).retryable
                _state.value = MovieDetailState.Error(cause?.message ?: "", loadErrorKindOf(cause))
                pageRetry.update(retryable = failureRetryable)
            }
        }
    }

    /** R207 — retry from the Error state's Retry button. */
    fun retry() { currentId?.let { load(it, openedWith) } }

    /** R351 (FR-R351-7) — re-entry keeps what is on screen until the new answers arrive; a failed read keeps it. */
    private fun refreshSilent(id: String) {
        loadJob?.cancel()
        loadJob = scope.launch {
            runCatching { apiClient.getMovie(id) }.getOrNull()?.let { _state.value = MovieDetailState.Loaded(it) }
            readPlaystate(id)
        }
    }

    /** R351 (FR-R351-7) — `home_changed` while this page is in the stack: read its playstate again. */
    fun onHomeChanged() {
        val id = currentId ?: return
        if (_state.value !is MovieDetailState.Loaded) return
        scope.launch { readPlaystate(id) }
    }

    /** `getPlaystate` answers an empty map when the read fails: that never replaces what the page shows. */
    private suspend fun readPlaystate(id: String) {
        runCatching { apiClient.getPlaystate(listOf(id)) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }?.let { _playstateOverlay.value = it }
    }

    /** R142: mark this movie played/unplayed; patch the overlay from the server-returned authoritative state. */
    fun setPlayed(played: Boolean) {
        val id = currentId ?: return
        scope.optimisticToggle(
            pendingToggles, "played:$id", _playstateOverlay, listOf(id),
            optimistic = { (it ?: CardPlayState()).copy(played = played) },
            write = { apiClient.setPlayed(id, played) },
            onFailed = onWriteFailed,
            onServer = { WatchedBus.publish(it) },  // R147: flip this title's tiles on Home/Browse/Search instantly
        )
    }

    /** Bug fix — "My List": the button existed with no write-through behind it at all. Same
     *  read-after-write pattern as [setPlayed]. */
    fun setFavorite(favorite: Boolean, onSaved: () -> Unit = {}) {
        val id = currentId ?: return
        scope.optimisticToggle(
            pendingToggles, "favorite:$id", _playstateOverlay, listOf(id),
            optimistic = { (it ?: CardPlayState()).copy(favorite = favorite) },
            write = { apiClient.setFavorite(id, favorite)?.let { mapOf(id to it.keepingContinueFrom(_playstateOverlay.value[id])) } },
            onFailed = onWriteFailed,
            onServer = { onSaved() },
        )
    }

    /** DEB-5840 — test seam: the overlay a page reads after its playstate arrives. */
    internal fun seedOverlayForTest(id: String, playstate: CardPlayState) { _playstateOverlay.value = _playstateOverlay.value + (id to playstate) }

    /**
     * DEB-5840 (FR-6) — take this film out of the viewer's Continue Watching row ([hidden] true) or put it back. Like Mark Watched
     * under DEB-5835 FR-6: the page shows the new state at once, a second press is ignored until the server answers, the answer
     * replaces it, and a failure puts it back and says why. [onSaved] runs on a success only (the page's toast).
     */
    fun setContinueHidden(hidden: Boolean, onSaved: () -> Unit = {}) {
        val id = currentId ?: return
        scope.optimisticToggle(
            pendingToggles, "continue:$id", _playstateOverlay, listOf(id),
            optimistic = { (it ?: CardPlayState()).copy(inContinue = !hidden, continueHidden = hidden) },
            write = { mapOf(id to apiClient.setContinueHidden(id, hidden)) },
            onFailed = onWriteFailed,
            onServer = { onSaved() },
        )
    }
}

class SeriesDetailStore(
    private val apiClient: TvApiClient,
    private val onWriteFailed: (Throwable?) -> Unit = { writeFailedToast(it) },
) {
    private val pendingToggles = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** 309 (FR-309-6) — the speed test and the early encode of the episode Play would play. */
    val prewarm = DetailPrewarm(apiClient)
    /** R350 (FR-R350-2) — the control that started playback, so Back from the player lands on it. */
    val returnTarget = SeriesReturnTarget()
    private val _state = MutableStateFlow<SeriesDetailState>(SeriesDetailState.Loading)
    /**
     * DEB-5839 (FR-4) — the tile this page was opened from, verbatim, for the header of a FIRST load only. Cleared the
     * moment the detail (or an error) lands, so it can never outlive the answer it stands in for.
     */
    private val _openingCard = MutableStateFlow<MediaCard?>(null)
    val openingCard: StateFlow<MediaCard?> = _openingCard.asStateFlow()
    private var openedWith: MediaCard? = null
    val state: StateFlow<SeriesDetailState> = _state.asStateFlow()
    /** R84: phase-2 overlay — empty until /api/tv/playstate returns after the catalog paint. */
    private val _playstateOverlay = MutableStateFlow<Map<String, CardPlayState>>(emptyMap())
    val playstateOverlay: StateFlow<Map<String, CardPlayState>> = _playstateOverlay.asStateFlow()
    private var loadJob: Job? = null
    private var currentId: String? = null
    // R207 — see MovieDetailStore's identical doc comment: guards against a stale cancelled job's
    // write landing after a newer job's and clobbering it.
    private var loadGen = 0
    private var failureRetryable = false

    /** DEB-6552 (DEB-4390, FR-7) — a failed first load is tried again, quietly, while this page is in the stack. */
    private val pageRetry = PageRetry(scope, isError = { _state.value is SeriesDetailState.Error }, attempt = {
        val id = currentId
        if (id == null) PageAttempt.VERDICT else {
            val gen = loadGen
            val r = runCatching { apiClient.getSeries(id) }
            currentCoroutineContext().ensureActive()
            val detail = r.getOrNull()
            if (detail != null) {
                if (gen == loadGen && _state.value is SeriesDetailState.Error) { _openingCard.value = null; _state.value = SeriesDetailState.Loaded(detail); readPlaystate() }
                PageAttempt.LOADED
            }
            else if (classifyLoadFailure(r.exceptionOrNull()).retryable) PageAttempt.RETRY else PageAttempt.VERDICT
        }
    })

    /** DEB-6552 (FR-7) — the navigation stack holds this page (or no longer does). */
    fun setInStack(inStack: Boolean) = pageRetry.update(inStack, failureRetryable)

    /** R40/R84: re-entry with the same id keeps the cached detail and refreshes silently (no flash). */
    fun load(id: String, card: MediaCard? = null) {
        if (currentId == id && _state.value is SeriesDetailState.Loaded) { refreshSilent(id); return }
        currentId = id
        loadJob?.cancel()
        pageRetry.cancel()
        val gen = ++loadGen
        _playstateOverlay.value = emptyMap()
        openedWith = card
        _openingCard.value = card
        _state.value = SeriesDetailState.Loading
        loadJob = scope.launch {
            val result = runCatching { apiClient.getSeries(id) }
            if (gen != loadGen) return@launch
            _openingCard.value = null
            val detail = result.getOrNull()
            if (detail != null) {
                _state.value = SeriesDetailState.Loaded(detail)
                // Phase 2: fetch per-episode playstate after catalog paints; keyed by episode Jellyfin id.
                // Bug fix: the series' OWN id was never included here, so its series-level `favorite` flag
                // (My List) had nowhere to come from — added alongside the episodes in the same bulk call.
                val epIds = detail.seasons.flatMap { it.episodes }.map { it.id } + detail.card.id
                if (epIds.isNotEmpty()) {
                    runCatching { apiClient.getPlaystate(epIds) }.getOrNull()
                        ?.let { _playstateOverlay.value = it }
                }
            } else {
                val cause = result.exceptionOrNull()
                failureRetryable = classifyLoadFailure(cause).retryable
                _state.value = SeriesDetailState.Error(cause?.message ?: "", loadErrorKindOf(cause))
                pageRetry.update(retryable = failureRetryable)
            }
        }
    }

    /** R207 — retry from the Error state's Retry button. */
    fun retry() { currentId?.let { load(it, openedWith) } }

    /**
     * R351 (FR-R351-7) — re-entry keeps the page as it is until the new answers arrive. It used to empty the overlay
     * first and fill it only if both reads succeeded, so a failed read (a cast failing on the TV, 2026-10-02) left the
     * page without its progress lines until the next visit. A failed read now keeps the old detail and overlay.
     */
    private fun refreshSilent(id: String) {
        loadJob?.cancel()
        loadJob = scope.launch {
            runCatching { apiClient.getSeries(id) }.getOrNull()?.let { _state.value = SeriesDetailState.Loaded(it) }
            readPlaystate()
        }
    }

    /** R351 (FR-R351-7) / R343 (FR-R343-12) — `home_changed` while this page is in the stack: read its playstate again,
     *  so a page under the remote, or right after a Start over's stop, follows what the server now knows. */
    fun onHomeChanged() {
        if (_state.value !is SeriesDetailState.Loaded) return
        scope.launch { readPlaystate() }
    }

    /** R352 (FR-R352-8) — a `playstate_changed` patch (a background refresh saw an episode change, e.g. marked in
     *  Jellyfin's own UI): this series' episodes take it in place. The series' own row is left alone — the patch carries
     *  no `continue_episode_id`, which only the playstate route adds. */
    fun onPlaystatePatch(patch: Map<String, CardPlayState>) {
        val detail = (_state.value as? SeriesDetailState.Loaded)?.detail ?: return
        val mine = detail.seasons.flatMap { it.episodes }.mapTo(HashSet()) { it.id }
        val hit = patch.filterKeys { it in mine }
        if (hit.isNotEmpty()) _playstateOverlay.value = _playstateOverlay.value + hit
    }

    /** `getPlaystate` answers an empty map when the read fails: that never replaces what the page shows. */
    private suspend fun readPlaystate() {
        val detail = (_state.value as? SeriesDetailState.Loaded)?.detail ?: return
        val epIds = detail.seasons.flatMap { it.episodes }.map { it.id } + detail.card.id
        runCatching { apiClient.getPlaystate(epIds) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }?.let { _playstateOverlay.value = it }
    }

    /** R142: toggle one episode's played state; patch the overlay from the server result. */
    fun setEpisodePlayed(episodeId: String, played: Boolean, episodeIds: List<String> = emptyList()) {
        scope.optimisticToggle(
            pendingToggles, "played:$episodeId", _playstateOverlay, listOf(episodeId) + episodeIds,
            optimistic = { (it ?: CardPlayState()).copy(played = played) },
            write = { apiClient.setPlayed(episodeId, played, episodeIds) },
            onFailed = onWriteFailed,
            onServer = { WatchedBus.publish(it) },  // R147: also flips the series tile if this completes/uncompletes it
        )
    }

    /** Bug fix — "My List": My List/Favorite is series-level, not per-episode — always writes
     *  [currentId] (the series' own id), same read-after-write pattern as [setEpisodePlayed]. */
    fun setFavorite(favorite: Boolean, onSaved: () -> Unit = {}) {
        val id = currentId ?: return
        scope.optimisticToggle(
            pendingToggles, "favorite:$id", _playstateOverlay, listOf(id),
            optimistic = { (it ?: CardPlayState()).copy(favorite = favorite) },
            write = { apiClient.setFavorite(id, favorite)?.let { mapOf(id to it.keepingContinueFrom(_playstateOverlay.value[id])) } },
            onFailed = onWriteFailed,
            onServer = { onSaved() },
        )
    }

    /** DEB-10669 — test seam, as [MovieDetailStore.seedOverlayForTest]. */
    internal fun seedOverlayForTest(id: String, playstate: CardPlayState) { _playstateOverlay.value = _playstateOverlay.value + (id to playstate) }

    /** DEB-5840 (FR-6) — as [MovieDetailStore.setContinueHidden]: the hide is on the series, never an episode (FR-1). */
    fun setContinueHidden(hidden: Boolean, onSaved: () -> Unit = {}) {
        val id = currentId ?: return
        scope.optimisticToggle(
            pendingToggles, "continue:$id", _playstateOverlay, listOf(id),
            optimistic = { (it ?: CardPlayState()).copy(inContinue = !hidden, continueHidden = hidden) },
            write = { mapOf(id to apiClient.setContinueHidden(id, hidden)) },
            onFailed = onWriteFailed,
            onServer = { onSaved() },
        )
    }
}
