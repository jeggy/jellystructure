package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import dev.jellystructure.ravilo.ui.music.writeFailedToast
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.DiscoverDetail
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** DEB-5835 (FR-8) — the line under a failed Request, from the server's [AcquisitionRecord.reasonCode]; the English `reason`
 *  is never drawn. Null (no code, an older server, an unknown value) draws no line. */
internal fun requestReasonKey(code: String?): String? = when (code) {
    "not_allowed" -> "request.reason.not_allowed"
    "not_set_up" -> "request.reason.not_set_up"
    "language_not_set_up" -> "request.reason.language"
    "request_failed" -> "request.reason.failed"
    else -> null
}

/** DEB-5835 (FR-8) — what stands where Request stands: the button that sends, Retry (only when the server says it can be
 *  sent again), the non-pressable status label (so focus still has somewhere to land), or "Requests are off". */
internal enum class RequestButton { REQUEST, RETRY, STATUS, NOT_ALLOWED }

/** [canRequest] is [DiscoverDetail.canRequest]: null from an older server, which reads as today. */
internal fun requestButtonFor(a: AcquisitionRecord, canRequest: Boolean?): RequestButton = when {
    a.status == AcquisitionStatus.FAILED -> if (a.retryable) RequestButton.RETRY else RequestButton.STATUS
    canRequest == false -> RequestButton.NOT_ALLOWED
    else -> RequestButton.REQUEST
}

sealed class DiscoverDetailState {
    data object Loading : DiscoverDetailState()
    data class Loaded(val detail: DiscoverDetail) : DiscoverDetailState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : DiscoverDetailState()
}

/** R171 — the dedicated Request detail (separate from the R13 library detail), replacing the retired
 *  R49 chart Discover detail. Addressed by mediaType+tmdbId — Request rows have no rank concept.
 *
 *  [onLocalAcquisition]: bug fix — this store only patched its own state on request/language-change, so
 *  the Request tab's grid (or the Seerr search grid) you navigated here from never learned the item
 *  had been requested, and showed no badge at all on Back. Both grids already subscribe to the app's
 *  shared live-acquisition flow for server-pushed updates ([DiscoverStore]/[SeerrSearchStore]
 *  `applyAcquisition`) — forwarding this store's own locally-made changes into that same flow reaches
 *  them for free, regardless of which screen this detail was opened from. */
class DiscoverDetailStore(
    private val apiClient: TvApiClient,
    private val mediaType: String,
    private val tmdbId: Int,
    private val onLocalAcquisition: (AcquisitionRecord) -> Unit = {},
    /** DEB-5835 (FR-8) — a request that got no answer: FR-5's toast. The button stays, so the press can be repeated. */
    private val onRequestFailed: (Throwable?) -> Unit = { writeFailedToast(it) },
) {
    private val requesting = MutableStateFlow(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<DiscoverDetailState>(DiscoverDetailState.Loading)
    val state: StateFlow<DiscoverDetailState> = _state.asStateFlow()

    init { load() }

    fun load() {
        scope.launch {
            _state.value = runCatching { DiscoverDetailState.Loaded(apiClient.getDiscoverItem(mediaType, tmdbId)) }
                .getOrElse { DiscoverDetailState.Error(it.message ?: "", loadErrorKindOf(it)) }
        }
    }

    fun applyAcquisition(rec: AcquisitionRecord) {
        val cur = (_state.value as? DiscoverDetailState.Loaded)?.detail ?: return
        val matches = (rec.tmdbId != null && rec.tmdbId == cur.entry.tmdbId) || rec.itemKey == cur.acquisition.itemKey
        if (matches) _state.value = DiscoverDetailState.Loaded(cur.copy(acquisition = rec))
    }

    /** Phase 139 — [language] is the viewer's explicit pick from [dev.jellystructure.ravilo.ui.components.RequestLanguagePicker];
     *  null lets the server resolve it (per-viewer default → kids default → catalog default) — the
     *  no-popup path when the catalog has 0-1 languages. A second press while one is in flight is ignored (DEB-5835, FR-8). */
    fun request(language: String? = null) {
        val cur = (_state.value as? DiscoverDetailState.Loaded)?.detail ?: return
        if (!requesting.compareAndSet(false, true)) return
        scope.launch {
            try {
                runCatching { apiClient.requestDiscover(mediaType, tmdbId, cur.entry.title, language) }
                    .onSuccess { applyAcquisition(it); onLocalAcquisition(it) }
                    .onFailure { if (it is CancellationException) throw it; onRequestFailed(it) }
            } finally { requesting.value = false }
        }
    }

    /** Phase 139 §E — switch a still-waiting request to a different language; re-loads on success so
     *  the fresh acquisition record (new flag/waiting-state) replaces the stale one. */
    fun changeLanguage(language: String) {
        scope.launch {
            if (runCatching { apiClient.changeRequestLanguage(mediaType, tmdbId, language) }.getOrDefault(false)) {
                // Not load() — that launches its own coroutine and would race with the read below.
                val loaded = runCatching { DiscoverDetailState.Loaded(apiClient.getDiscoverItem(mediaType, tmdbId)) }
                    .getOrElse { DiscoverDetailState.Error(it.message ?: "", loadErrorKindOf(it)) }
                _state.value = loaded
                (loaded as? DiscoverDetailState.Loaded)?.detail?.acquisition?.let { onLocalAcquisition(it) }
            }
        }
    }
}
