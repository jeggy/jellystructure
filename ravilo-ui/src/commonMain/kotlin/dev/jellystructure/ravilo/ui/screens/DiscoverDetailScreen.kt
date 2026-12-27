package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.DescriptionText
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.components.ArrowRow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalLiveAcquisition
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.RequestLanguagePicker
import dev.jellystructure.ravilo.ui.components.rememberBarCollapsed
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberBelowBarBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import dev.jellystructure.ravilo.ui.components.requestLanguageFlag
import dev.jellystructure.ravilo.ui.components.requestLanguageLabel
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.isDesktopLayout
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverDetail
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.Person

@Composable
fun DiscoverDetailScreen(
    store: DiscoverDetailStore,
    onWatchMovie: (itemId: String, title: String) -> Unit,
    onGoToSeries: (itemId: String) -> Unit,
    onBack: () -> Unit = {},
    /** DEB-9828 (FR-9) — the TV layout's tabs and avatar, as a film's page has them. Null draws no bar on the TV layout. */
    topBar: SearchPageBar? = null,
    /** DEB-9828 (FR-9) — the bar's Search. */
    onSearch: () -> Unit = {},
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()

    val acq = LocalLiveAcquisition.current
    LaunchedEffect(acq) { acq?.collect { store.applyAcquisition(it) } }

    // DEB-2349 (FR-5) — the detail (or the error) fades in once where the empty loading view was.
    Box(Modifier.fillMaxSize().background(colors.background).fadeInOnLoad(loading = state is DiscoverDetailState.Loading)) {
        when (val s = state) {
            is DiscoverDetailState.Loading -> {
                dev.jellystructure.ravilo.ui.components.DetailLoadingShell()
                // DEB-9828 (FR-9) — the bar, drawn as when loaded (a film's loading view does the same).
                SearchPageTopBar(topBar, remember { FocusRequester() }, onDown = {}, onSearch = onSearch)
            }
            is DiscoverDetailState.Error -> LoadErrorState(s.kind, onRetry = { store.load() }, onBack = onBack)
            is DiscoverDetailState.Loaded -> DetailContent(s.detail, store, onWatchMovie, onGoToSeries, topBar, onSearch)
        }
    }
}

/** Phase 139 §A.3 — the picker only ever appears when there's a real choice; 0-1 catalog languages
 *  means every "Request"/"Change language" press resolves server-side with no popup at all. */
private fun DiscoverDetail.hasLanguageChoice(): Boolean = languages.size > 1

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailContent(
    detail: DiscoverDetail,
    store: DiscoverDetailStore,
    onWatchMovie: (String, String) -> Unit,
    onGoToSeries: (String) -> Unit,
    topBar: SearchPageBar?,
    onSearch: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val e = detail.entry
    val a = detail.acquisition
    val actionFR = remember { FocusRequester() }
    val changeLanguageFR = remember { FocusRequester() }

    val scrim = remember(colors.background) {
        Brush.verticalGradient(0f to Color.Transparent, 0.55f to colors.background.copy(alpha = 0.85f), 1f to colors.background)
    }
    val scrollState = rememberScrollState()

    // Phase 139 §A — 0-1 catalog languages resolves server-side with no popup at all; otherwise the
    // popup appears and the chosen id flows into whichever action asked for it (Request vs Change language).
    var pendingAction by remember { mutableStateOf<((String) -> Unit)?>(null) }
    // DEB-9826 (R172 §F) — the popup's focused row leaves the tree when it closes, so focus goes back to the control that
    // opened it, and to the action button when that control is gone. The first run is the page's arrival focus.
    var popupOpener by remember { mutableStateOf(actionFR) }
    LaunchedEffect(pendingAction == null) {
        if (pendingAction == null && !popupOpener.requestFocusAwaiting(maxFrames = 5)) actionFR.requestFocusAwaiting()
    }
    fun withLanguage(action: (String?) -> Unit) {
        if (detail.hasLanguageChoice()) { popupOpener = actionFR; pendingAction = { lang -> action(lang) } } else action(null)
    }

    // DEB-9828 (FR-9, FR-10) — the bar a film's page draws. On the TV layout Up from the request button goes to the bar's
    // Search — by way of Change language while that button is above it, which Up reached before the bar was there — and
    // Down from any of the bar's items comes back to the request button.
    val tvBar = topBar != null && !LocalHandset.current && !isDesktopLayout
    val barSearchFR = remember { FocusRequester() }
    val barScrolled by remember { derivedStateOf { scrollState.value > 0 } }
    val barCollapsed by rememberBarCollapsed(scrollState)
    val toBarSearch: (() -> Unit)? = if (tvBar) ({ runCatching { barSearchFR.requestFocus() } }) else null
    val toChangeLanguage: () -> Unit = { runCatching { changeLanguageFR.requestFocus() } }
    val changeLanguageShown = a.languageStrictWaiting && detail.hasLanguageChoice()
    // The page scrolls as it did; a control that takes focus only never rests under the bar. The cast row keeps its own rule.
    val pageBringIntoView = LocalBringIntoViewSpec.current
    val bringIntoView = if (tvBar) rememberBelowBarBringIntoViewSpec(pageBringIntoView) else pageBringIntoView

    Box(Modifier.fillMaxSize()) {
        // Fixed full-bleed backdrop at top
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            tmdbImg(e.backdropPath)?.let { RemoteImage(it, e.title, Modifier.fillMaxSize()) }
            Box(Modifier.matchParentSize().background(scrim))
        }

        // Scrollable content overlay
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoView) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = raviloHPad)
                .padding(top = 200.dp, bottom = 48.dp),
        ) {
            Text(e.title, color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk)
            Spacer(Modifier.height(6.dp))
            // year · kind · runtime
            val runtimeLabel = detail.runtime?.let { mins ->
                val h = mins / 60; val m = mins % 60
                val base = if (h > 0) "${h}h ${m}m" else "${m}m"
                if (detail.isSeries) "$base / ep" else base
            }
            Text(
                listOfNotNull(e.year?.toString(), str(if (e.mediaKind == MediaKind.SERIES) "discover.kind_series" else "up.movie"), runtimeLabel).joinToString("  ·  "),
                color = colors.textSecondary, fontSize = 14.sp,
            )
            // genre chips
            if (detail.genres.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    detail.genres.take(4).forEach { genre ->
                        Text(
                            genre,
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .background(colors.surfaceVariant, RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            // live status line — discoverStatusLabel already returns null for NOT_REQUESTED (the
            // PrimaryAction button below is the only "Request" affordance). Phase 139 §C — the chosen
            // language's flag rides along every status state.
            val statusText = if (a.languageStrictWaiting) str("request.waiting_for", mapOf("lang" to requestLanguageLabel(detail.languages, a.language).orEmpty()))
                else discoverStatusLabel(a, LocalLang.current)
            if (statusText != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RequestLanguageFlag(requestLanguageFlag(detail.languages, a.language))
                    Text(statusText, color = discoverStatusColor(a.status, colors.accent), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            // DEB-5835 (FR-8) — the line for the server's code, in the viewer's language; the English `reason` is never drawn.
            requestReasonKey(a.reasonCode)?.takeIf { a.status == AcquisitionStatus.FAILED }?.let {
                Spacer(Modifier.height(2.dp))
                Text(str(it), color = colors.textSecondary, fontSize = 13.sp)
            }
            // Phase 139 §D — switch a still-waiting strict request to a different language.
            if (changeLanguageShown) {
                Spacer(Modifier.height(8.dp))
                RaviloButton(str("request.change_language"), focusRequester = changeLanguageFR, style = ButtonStyle.GHOST, onUp = toBarSearch, onSelect = {
                    popupOpener = changeLanguageFR
                    pendingAction = { lang -> store.changeLanguage(lang) }
                })
            }
            Spacer(Modifier.height(14.dp))
            e.overview?.takeIf { it.isNotBlank() }?.let {
                DescriptionText(it, color = colors.textSecondary, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(0.66f))
                Spacer(Modifier.height(18.dp))
            }

            // status-driven primary action
            PrimaryAction(
                detail, actionFR, store, onWatchMovie, onGoToSeries, requestWithLanguage = ::withLanguage,
                onUp = if (tvBar && changeLanguageShown) toChangeLanguage else toBarSearch,
            )

            if (detail.cast.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                CompositionLocalProvider(LocalBringIntoViewSpec provides pageBringIntoView) {
                    // With the bar above, Up from a face is pinned to the request button it has always reached.
                    CastSection(detail.cast.distinctPeople(), upTo = if (tvBar) actionFR else null)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        } // CompositionLocalProvider

        // Over the page, under the language popup — the popup holds focus and covers the whole page.
        SearchPageTopBar(
            topBar, barSearchFR,
            onDown = { runCatching { actionFR.requestFocus() } },
            onSearch = onSearch,
            scrolled = barScrolled,
            collapsed = barCollapsed,
        )

        pendingAction?.let { action ->
            RequestLanguagePicker(
                languages = detail.languages,
                default = detail.defaultLanguage,
                onSelect = { lang -> action(lang); pendingAction = null },
                onDismiss = { pendingAction = null },
            )
        }
    }
}

/** A 28×20dp flag, or nothing (not a globe) — the globe placeholder belongs in the picker rows where
 *  every language including "original" is listed side by side; a bare status line just omits it. */
@Composable
private fun RequestLanguageFlag(flagCode: String?) {
    val drawable = flagCode?.let { dev.jellystructure.ravilo.ui.components.LANG_CC[it.lowercase()] }
    if (drawable != null) {
        androidx.compose.foundation.Image(
            painter = org.jetbrains.compose.resources.painterResource(drawable),
            contentDescription = null,
            modifier = Modifier.size(width = 24.dp, height = 17.dp).clip(RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun PrimaryAction(
    detail: DiscoverDetail,
    fr: FocusRequester,
    store: DiscoverDetailStore,
    onWatchMovie: (String, String) -> Unit,
    onGoToSeries: (String) -> Unit,
    requestWithLanguage: ((String?) -> Unit) -> Unit,
    onUp: (() -> Unit)?,
) {
    val a = detail.acquisition
    val itemId = a.itemId
    val status = discoverStatusLabel(a, LocalLang.current) ?: str("discover.working")
    // DEB-9826 (R172 §F) — what the button says and does is worked out first and drawn by one RaviloButton: a button per state
    // was a new focus target per state, so the answer to a request (Request → Requested) took the highlight off the page.
    val label: String
    var style = ButtonStyle.PRIMARY
    var onSelect: (() -> Unit)? = null
    when {
        // In library (or ≥1 episode): play a movie, or open the proper library series detail.
        itemId != null && (a.status == AcquisitionStatus.AVAILABLE || a.firstAvailable) -> {
            if (detail.entry.mediaKind == MediaKind.SERIES) {
                label = str("discover.go_to_series"); onSelect = { onGoToSeries(itemId) }
            } else {
                label = str("action.watch_now"); onSelect = { onWatchMovie(itemId, detail.entry.title) }
            }
        }
        // In flight — a non-actionable progress button reflecting the live stage.
        a.status == AcquisitionStatus.DOWNLOADING || a.status == AcquisitionStatus.QUEUED ||
            a.status == AcquisitionStatus.REQUESTED || a.status == AcquisitionStatus.IMPORTING -> {
            label = status; style = ButtonStyle.GHOST
        }
        else -> when (requestButtonFor(a, detail.canRequest)) {
            RequestButton.RETRY -> { label = str("discover.retry_request"); onSelect = { requestWithLanguage { lang -> store.request(lang) } } }
            RequestButton.STATUS -> { label = status; style = ButtonStyle.GHOST }
            RequestButton.NOT_ALLOWED -> { label = str("request.not_allowed"); style = ButtonStyle.GHOST }
            RequestButton.REQUEST -> { label = str("action.request"); onSelect = { requestWithLanguage { lang -> store.request(lang) } } }
        }
    }
    RaviloButton(label, focusRequester = fr, style = style, onUp = onUp, onSelect = onSelect)
}

/** DEB-9828 (FR-5) — a cast face's circle on the request detail page, for the test that reads its ring. */
internal const val DISCOVER_CAST_FACE_TAG = "discover-cast-face"

@Composable
private fun CastSection(cast: List<Person>, upTo: FocusRequester?) {
    val colors = RaviloTheme.colors
    // DEB-9828 (FR-5) — the faces took focus and drew nothing, so on the TV the highlight seemed to leave the page. A
    // focused face draws the ring there; on a phone and a computer the faces stay as they were.
    val ringed = LocalLayoutFamily.current == LayoutFamily.TV
    Column {
        Text(str("up.cast"), color = colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        ArrowRow(
            modifier = Modifier.focusRestorer(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(horizontal = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(cast.size, key = { i -> cast[i].id }) { i ->
                val person = cast[i]
                var focused by rememberFocusVisual()
                Column(
                    modifier = Modifier.widthIn(max = 72.dp).onFocusChanged { focused = it.isFocused }
                        .then(if (upTo != null) Modifier.focusProperties { up = upTo } else Modifier)
                        .focusable(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape)
                            .background(colors.surfaceVariant)
                            .focusRing(ringed && focused, CircleShape, colors.focusRing)
                            .testTag(DISCOVER_CAST_FACE_TAG),
                        contentAlignment = Alignment.Center,
                    ) {
                        val imgUrl = person.imageUrl
                    if (imgUrl != null) {
                            RemoteImage(imgUrl, person.name, Modifier.fillMaxSize().clip(CircleShape))
                        } else {
                            Text(
                                person.name.take(2).uppercase(),
                                color = colors.textSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = Sora,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(person.name, color = colors.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = Sora)
                    person.role?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = colors.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = Sora)
                    }
                }
            }
        }
    }
}
