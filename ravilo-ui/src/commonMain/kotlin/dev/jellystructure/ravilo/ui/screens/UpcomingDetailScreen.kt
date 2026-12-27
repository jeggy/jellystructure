package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.DescriptionText
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.components.ArrowRow
import androidx.compose.runtime.getValue
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.components.rememberBarCollapsed
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.isDesktopLayout
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.UpcomingItem
import dev.jellystructure.shared.tv.UpcomingStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

sealed class UpcomingDetailState {
    data object Loading : UpcomingDetailState()
    data class Loaded(
        val item: UpcomingItem,
        val genres: List<String> = emptyList(),
        val runtime: Int? = null,
        val cast: List<Person> = emptyList(),
        /** DEB-2078 FR-6 — every episode of the stack this item sits on, in feed order; just [item] when it sits on none. */
        val members: List<UpcomingItem> = listOf(item),
    ) : UpcomingDetailState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : UpcomingDetailState()
}

/**
 * R160 §F / R167 — tries the enriched not-held detail (genres/runtime/cast, a live TMDB lookup)
 * first; on any miss/failure falls back to the plain feed item (the whole feed is cheap and
 * server-cached, so that lookup only fails if the item is genuinely gone) — the not-held path must
 * never render a blank screen (FR-R167-2 #5).
 */
class UpcomingDetailStore(private val apiClient: TvApiClient, private val id: String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<UpcomingDetailState>(UpcomingDetailState.Loading)
    val state: StateFlow<UpcomingDetailState> = _state.asStateFlow()

    init { retry() }

    /** R280 (FR-R280-3) — the load, reachable again, so a failed one is not a dead end. */
    fun retry() {
        _state.value = UpcomingDetailState.Loading
        scope.launch {
            val enriched = runCatching { apiClient.getUpcomingItem(id) }.getOrNull()
            if (enriched != null) {
                // FR-6 — the stack's siblings come from the same feed the list was drawn from; a feed that will not
                // load leaves the single-item page, never a blank one.
                val members = runCatching { stackMembersOf(apiClient.getUpcoming(), enriched.item) }.getOrDefault(listOf(enriched.item))
                _state.value = UpcomingDetailState.Loaded(enriched.item, enriched.genres, enriched.runtime, enriched.cast, members)
                return@launch
            }
            _state.value = runCatching {
                val feed = apiClient.getUpcoming()
                (feed.items + feed.missing).firstOrNull { it.id == id }
                    ?.let { it to stackMembersOf(feed, it) }
                    ?: error("Not found")
            }.fold(
                onSuccess = { (item, members) -> UpcomingDetailState.Loaded(item, members = members) },
                // R280 — a title that is not in the feed is GONE, not an unclassifiable fault; the
                // `error("Not found")` below is thrown by us, so it carries no status to classify.
                onFailure = {
                    val kind = if (it is IllegalStateException) LoadErrorKind.GONE else loadErrorKindOf(it)
                    UpcomingDetailState.Error(it.message ?: "", kind)
                },
            )
        }
    }
}

@Composable
fun UpcomingDetailScreen(
    store: UpcomingDetailStore,
    onBack: () -> Unit = {},
    /** DEB-9828 (FR-9) — the TV layout's tabs and avatar, as a film's page has them. Null draws no bar on the TV layout. */
    topBar: SearchPageBar? = null,
    /** DEB-9828 (FR-9) — the bar's Search. */
    onSearch: () -> Unit = {},
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()

    // Bug fix: this screen never claimed Compose focus anywhere, in any state. This app's only
    // Back-handling is a Compose key-event listener at the nav root (RaviloApp.kt) that requires focus
    // to bubble from — there is no Android-level BackHandler fallback anywhere (by design, R80). An
    // unfocused screen means the hardware Back key never reaches app code at all; it fell straight
    // through to the Activity's default finish(), closing the whole app instead of navigating back.
    // Requested unconditionally (not nested in the Loaded branch below) so Back also works during the
    // brief Loading state. dpadFocusable with no onSelect/onBack just gives the screen a real focus
    // target — it never consumes Back itself, so the key event still bubbles up to pop() normally.
    val rootFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFR.requestFocus() } }

    // DEB-9828 (FR-4) — the page is its own only focus target, so on the TV Down and Up scroll it, a step a press: the
    // schedule and the footer could be reached by touch alone. Only once the page is drawn — the error's buttons keep
    // their arrows — and never on a phone or a computer. Back is not handled here and still bubbles to the root.
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { UPCOMING_DETAIL_SCROLL_STEP.toPx() }
    val scrolls = LocalLayoutFamily.current == LayoutFamily.TV && state is UpcomingDetailState.Loaded
    // Where the running scroll is heading, so a press during it adds a whole step instead of cutting the last one short.
    val heading = remember { mutableFloatStateOf(0f) }
    fun scrollBy(delta: Float) {
        val from = if (scrollState.isScrollInProgress) heading.floatValue else scrollState.value.toFloat()
        heading.floatValue = (from + delta).coerceIn(0f, scrollState.maxValue.toFloat())
        scope.launch { scrollState.animateScrollBy(heading.floatValue - scrollState.value) }
    }

    // DEB-9828 (FR-9, FR-10) — the bar a film's page draws, over the page and its loading view (an error draws none, as
    // a film's does not). On the TV layout an Up at the top of the page goes to the bar's Search — a scrolled page
    // scrolls first, FR-4 — and Down from any of the bar's items comes back to the page, which has not moved.
    val barShown = state !is UpcomingDetailState.Error
    val tvBar = topBar != null && barShown && !LocalHandset.current && !isDesktopLayout
    val barSearchFR = remember { FocusRequester() }
    val barScrolled by remember { derivedStateOf { scrollState.value > 0 } }
    val barCollapsed by rememberBarCollapsed(scrollState)
    fun atTop() = scrollState.value == 0 && !(scrollState.isScrollInProgress && heading.floatValue > 0f)
    val onUp: (() -> Unit)? = when {
        tvBar -> ({ if (atTop()) { runCatching { barSearchFR.requestFocus() } } else scrollBy(-stepPx) })
        scrolls -> ({ scrollBy(-stepPx) })
        else -> null
    }

    // DEB-2349 (FR-5) — the detail (or the error) fades in once over the spinner.
    Box(Modifier.fillMaxSize().background(colors.background).fadeInOnLoad(loading = state is UpcomingDetailState.Loading)) {
        // The page's focus target holds the page and not the bar: an arrow pressed on the bar is never the page's scroll step.
        Box(Modifier.fillMaxSize().dpadFocusable(focusRequester = rootFR, onUp = onUp, onDown = if (scrolls) ({ scrollBy(stepPx) }) else null)) {
            when (val s = state) {
                is UpcomingDetailState.Loading -> dev.jellystructure.ravilo.ui.components.DetailLoadingShell()
                is UpcomingDetailState.Error -> LoadErrorState(s.kind, onRetry = { store.retry() }, onBack = onBack)
                is UpcomingDetailState.Loaded -> UpcomingDetailContent(s.item, s.genres, s.runtime, s.cast, s.members, scrollState)
            }
        }
        if (barShown) SearchPageTopBar(
            topBar, barSearchFR,
            onDown = { runCatching { rootFR.requestFocus() } },
            onSearch = onSearch,
            scrolled = barScrolled,
            collapsed = barCollapsed,
        )
    }
}

/** DEB-9828 (FR-4) — how far one Down or Up scrolls Coming Soon's detail page on the TV. */
internal val UPCOMING_DETAIL_SCROLL_STEP = 120.dp

@Composable
private fun UpcomingDetailContent(item: UpcomingItem, genres: List<String>, runtime: Int?, cast: List<Person>, members: List<UpcomingItem>, scrollState: ScrollState) {
    val colors = RaviloTheme.colors
    val scrim = remember(colors.background) {
        Brush.verticalGradient(0f to Color.Transparent, 0.55f to colors.background.copy(alpha = 0.85f), 1f to colors.background)
    }
    val gradient = remember(item.title) { gradientFor(item.title) }

    // Cross-module `val` properties (item.posterUrl is declared in :shared) aren't smart-cast —
    // bind to a local val first. R167: not-held items have no on-disk posterUrl — fall back to the
    // client-direct-CDN backdrop/poster the *arr calendar carried, then the gradient placeholder.
    val posterUrl = item.posterUrl
    val heroArt = posterUrl ?: item.backdropRemoteUrl ?: item.posterRemoteUrl
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            if (heroArt != null) RemoteImage(heroArt, item.title, Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(gradient))
            Box(Modifier.matchParentSize().background(scrim))
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = raviloHPad)
                .padding(top = 200.dp, bottom = 48.dp),
        ) {
            val kicker = kickerFor(item)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(kicker.second, CircleShape),
                )
                Spacer(Modifier.width(8.dp))
                Text(kicker.first, color = kicker.second, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Text(relativeChip(item), color = colors.textSecondary, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(item.title, color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk)
            Spacer(Modifier.height(6.dp))
            val kindLabel = if (item.kind == MediaKind.MOVIE) str("up.movie") else str("up.episode")
            val epLine = if (item.kind == MediaKind.SERIES && item.season != null && item.episode != null) {
                dev.jellystructure.shared.tv.episodeCode(item.season!!, item.episode!!) + (item.episodeTitle?.let { " · $it" } ?: "")   // R346
            } else null
            // R167 FR-R167-2 #4 — Discover-detail parity: prefer the live TMDB genre list + runtime
            // when the enrichment succeeded; fall back to the single *arr-derived genre otherwise.
            val genreLabel = genres.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: item.genre
            // TMDB answers runtime 0 for a title it has no runtime for yet — unknown, not "0 min".
            val runtimeLabel = upcomingRuntimeMinutes(runtime)?.let { str("up.runtime_min", mapOf("n" to it.toString())) }
            Text(
                upcomingDetailMetaLine(item.year?.toString(), kindLabel, genreLabel, epLine, runtimeLabel),
                color = colors.textSecondary, fontSize = 14.sp,
            )
            Spacer(Modifier.height(14.dp))
            item.synopsis?.takeIf { it.isNotBlank() }?.let {
                DescriptionText(it, color = colors.textSecondary, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(0.66f))
                Spacer(Modifier.height(18.dp))
            }
            if (cast.isNotEmpty()) {
                UpcomingCastRow(cast.distinctPeople())
                Spacer(Modifier.height(18.dp))
            }

            ScheduleGrid(item, members)
            Spacer(Modifier.height(18.dp))
            Text(
                if (item.status == UpcomingStatus.MISSING) str("up.foot_missing") else str("up.foot_upcoming"),
                color = colors.textSecondary.copy(alpha = 0.8f), fontSize = 13.sp,
            )
        }
    }
}

/** R167 FR-R167-2 #4 — a small cast row, the Discover-detail `CastSection` pattern (that composable
 *  is file-private there, so this is a compact local equivalent, not a duplicate of its full styling). */
@Composable
private fun UpcomingCastRow(cast: List<Person>) {
    val colors = RaviloTheme.colors
    Column {
        Text(str("up.cast"), color = colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        ArrowRow(
            state = rememberLazyListState(),
            contentPadding = PaddingValues(horizontal = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(cast.size, key = { i -> cast[i].id }) { i ->
                val person = cast[i]
                Column(modifier = Modifier.widthIn(max = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(colors.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        val imgUrl = person.imageUrl
                        if (imgUrl != null) {
                            RemoteImage(imgUrl, person.name, Modifier.fillMaxSize().clip(CircleShape))
                        } else {
                            Text(person.name.take(2).uppercase(), color = colors.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(person.name, color = colors.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = Sora)
                }
            }
        }
    }
}

@Composable
private fun ScheduleGrid(item: UpcomingItem, members: List<UpcomingItem>) {
    val colors = RaviloTheme.colors
    val isSeries = item.kind == MediaKind.SERIES
    val rows = listOfNotNull(
        (if (isSeries) str("up.air_date") else str("up.release_date")) to dateTextOrRaw(item.date, LocalLang.current),
        item.time?.let { str("up.air_time") to it },
        releaseTypeLabel(item)?.let { str("up.release_type") to it },
        item.network?.let { str("up.network") to it },
    )
    Column(
        Modifier
            .fillMaxWidth(0.5f)
            .background(colors.surface.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(str("up.schedule"), color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        rows.forEach { (label, value) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, color = colors.textSecondary, fontSize = 13.sp)
                Text(value, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        // DEB-2078 FR-6 — a stack lists every one of its episodes under the single-item rows.
        if (members.size >= 2) {
            Spacer(Modifier.height(2.dp))
            members.forEach { m ->
                Text(stackMemberLine(m), color = colors.text, fontSize = 13.sp)
            }
        }
    }
}

/** FR-6 — `S01E01 · {weekday, day month} · {time}`; a part the member lacks is left out. */
@Composable
private fun stackMemberLine(m: UpcomingItem): String {
    val date = runCatching { LocalDate.parse(m.date) }.getOrNull()
    val day = date?.let {
        str("date.weekday_day_month", mapOf("weekday" to weekdayAbbrev(it.dayOfWeek), "day" to it.day.toString(), "month" to monthAbbrev(it.month)))
    } ?: m.date
    val code = if (m.season != null && m.episode != null) dev.jellystructure.shared.tv.episodeCode(m.season!!, m.episode!!) else null
    return listOfNotNull(code, day, m.time).joinToString(" · ")
}

@Composable
private fun kickerFor(item: UpcomingItem): Pair<String, Color> = when {
    item.status == UpcomingStatus.MISSING -> str("up.missing_kicker") to Color(0xFFE0393A)
    item.kind == MediaKind.SERIES && item.season == 1 && item.episode == 1 -> str("up.premiere") to Color(0xFF22A559)
    item.kind == MediaKind.SERIES -> str("up.new_episode") to Color(0xFF3B82F6)
    else -> str("up.premiere") to Color(0xFF22A559)
}

@Composable
private fun relativeChip(item: UpcomingItem): String {
    val date = runCatching { LocalDate.parse(item.date) }.getOrNull() ?: return item.date
    val today = Clock.System.now().toLocalDateTime(TimeZone.UTC).date
    val diff = today.daysUntil(date)
    val isSeries = item.kind == MediaKind.SERIES
    return when {
        diff == 0 -> if (isSeries) str("up.airs_today") else str("up.releases_today")
        diff == 1 -> if (isSeries) str("up.airs_tomorrow") else str("up.releases_tomorrow")
        diff > 1 -> str(if (isSeries) "up.airs_in" else "up.releases_in", mapOf("n" to diff.toString()))
        diff == -1 -> if (isSeries) str("up.aired_yesterday") else str("up.released_yesterday")
        else -> str(if (isSeries) "up.aired_ago" else "up.released_ago", mapOf("n" to (-diff).toString()))
    }
}

@Composable
private fun releaseTypeLabel(item: UpcomingItem): String? =
    releaseTypeLabelKey(item.releaseType, item.dateEstimated)?.let { str(it) } ?: item.releaseType

internal fun upcomingDetailMetaLine(year: String?, kind: String, genre: String?, episodeLine: String?, runtimeLabel: String?): String =
    listOfNotNull(year, kind, genre, episodeLine, runtimeLabel).joinToString("  ·  ")

internal fun upcomingRuntimeMinutes(runtime: Int?): Int? = runtime?.takeIf { it > 0 }
