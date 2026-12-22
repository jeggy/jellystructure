package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.components.rememberFadeInOnLoad
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.components.FadeInOnLoadState
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.MusicGlyph
import dev.jellystructure.ravilo.ui.components.MusicIcon
import dev.jellystructure.ravilo.ui.components.OnReselect
import dev.jellystructure.ravilo.ui.components.EmptyState
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.screens.HandsetSheet
import dev.jellystructure.ravilo.ui.seams.reportTextFieldFocus
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicArtistCard
import dev.jellystructure.shared.tv.MusicGenreCount
import dev.jellystructure.shared.tv.MusicList
import dev.jellystructure.shared.tv.MusicPlaylist
import dev.jellystructure.shared.tv.MusicSearch
import dev.jellystructure.shared.tv.MusicTrackItem
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The Browse page's chips, in the strip's order. Audiobooks joins with R323. R339 (FR-R339-1) — the admin's Library →
 *  Music order (287): Artists first, and Artists is the chip shown on arrival ([Dest.MusicBrowse]'s default). */
val MUSIC_CHIPS = listOf("artists", "albums", "songs", "genres", "playlists")

/** A browse list that grows a page at a time as the viewer scrolls to its end. */
class MusicPagedList(
    /** DEB-4091 (FR-5) — the saved first page for this sort: the list starts `Ready(seed)` and [load] refreshes it quietly. */
    seed: MusicList? = null,
    /** DEB-4091 (FR-5) — called with each successful *first-page* answer, to save it; [more] never calls it. */
    private val onFirstPage: (suspend (MusicList) -> Unit)? = null,
    /** DEB-4346 — where the fetches run. A test passes its own thread, so it never waits on the JVM-wide default pool. */
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fetch: suspend (Int) -> MusicList,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _state = MutableStateFlow<Load<MusicList>>(if (seed != null) Load.Ready(seed) else Load.Loading)
    val state: StateFlow<Load<MusicList>> = _state
    private var page = 0
    /** False while the list still shows only its saved copy: paging restarts from the fresh page 0, never the old one. */
    private var refreshed = seed == null
    private var busy = false
    var lastFailure: Throwable? = null
        private set
    fun load() {
        if (busy) return
        busy = true
        if (_state.value is Load.Failed) _state.value = Load.Loading
        scope.launch {
            val answer = runCatching { fetch(0) }
            busy = false
            answer.onSuccess { lastFailure = null; page = 0; refreshed = true; _state.value = Load.Ready(it) }
                .onFailure { lastFailure = it; if (_state.value !is Load.Ready) _state.value = Load.Failed }
            answer.getOrNull()?.let { first -> if (onFirstPage != null) runCatching { onFirstPage.invoke(first) } }
        }
    }
    fun reloadIfFailed() { if (_state.value is Load.Failed) load() }
    fun more() {
        val cur = (_state.value as? Load.Ready)?.value ?: return
        if (!refreshed) { load(); return }   // FR-5 — a saved copy has no page 1 to continue from; try the refresh again
        val have = cur.albums.size + cur.artists.size + cur.tracks.size
        if (busy || have >= cur.total) return
        busy = true
        scope.launch {
            runCatching { fetch(page + 1) }.onSuccess { next ->
                page++
                _state.value = Load.Ready(cur.copy(albums = cur.albums + next.albums, artists = cur.artists + next.artists, tracks = cur.tracks + next.tracks))
            }
            busy = false
        }
    }
}

private val MUSIC_RECOVERABLE_PREFIXES = listOf("mlisten:", "malbum:", "martist:", "mplaylist:")

/** DEB-4091 FR-4 — called by RaviloApp's single socket-open collector for retained stores. */
internal fun recoverMusicEntryStores(registry: Map<String, Any>) {
    registry.forEach { (key, store) ->
        when {
            store is MusicBrowseStore -> store.reloadFailed()
            // DEB-4091 FR-4 — the album, artist and playlist pages' kept loaders too, so Back finds them loaded.
            store is MusicLoader<*> && MUSIC_RECOVERABLE_PREFIXES.any { key.startsWith(it) } -> store.reloadIfFailed()
        }
    }
}

/** DEB-4091 FR-4 — is any retained music entry loader still on its error view? */
internal fun anyMusicEntryFailed(registry: Map<String, Any>): Boolean = registry.any { (key, store) ->
    when {
        store is MusicBrowseStore -> store.hasFailed()
        store is MusicLoader<*> && MUSIC_RECOVERABLE_PREFIXES.any { key.startsWith(it) } -> store.state.value is Load.Failed
        else -> false
    }
}

/**
 * DEB-5623 (DEB-4224, FR-4) — the reload on a socket-open tick is not the last try. The tick can land while the REST
 * client still holds the connections the outage cut, so the first request fails again and the error view stays with
 * nothing left to retry it. Each pass looks again after [delaysMs] and reloads what is still failed; it stops as soon as
 * nothing is. A newer tick cancels the older pass (`collectLatest`).
 */
internal suspend fun recoverMusicEntryStoresWithRetry(registry: Map<String, Any>, delaysMs: List<Long> = MUSIC_RECOVERY_RETRY_MS) {
    println("DEB-5623: socket open, failed music pages=${anyMusicEntryFailed(registry)}")
    recoverMusicEntryStores(registry)
    for (wait in delaysMs) {
        delay(wait)
        if (!anyMusicEntryFailed(registry)) return
        println("DEB-5623: music page still failed ${wait}ms after the socket opened, reloading again")
        recoverMusicEntryStores(registry)
    }
}

internal val MUSIC_RECOVERY_RETRY_MS = listOf(2_000L, 5_000L, 10_000L)

/** DEB-4091 FR-4 — reload only failed lists, genres and playlists; Ready data stays on screen. */
internal fun reloadFailedBrowseLoaders(lists: Collection<MusicPagedList>, genres: MusicLoader<*>, playlists: MusicLoader<*>) {
    lists.forEach { it.reloadIfFailed() }
    genres.reloadIfFailed()
    playlists.reloadIfFailed()
}

/** R321 (FR-R321-6) — Browse = the library + search: lists per chip and sort, the genre drill-in, and the query. */
class MusicBrowseStore(private val api: TvApiClient, private val snapshots: UserMusicSnapshots? = null) {
    /** The music search's call; a test replaces it. */
    internal var searchMusic: suspend (String) -> MusicSearch = { q -> api.searchMusic(q) }
    /** DEB-4091 (FR-5) — read once, when the store is created on a cold start; each list seeds from it only on a matching sort. */
    private val saved = snapshots?.load()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val sorts = MutableStateFlow(mapOf("albums" to "added", "artists" to "title", "songs" to "added"))
    val genre = MutableStateFlow<String?>(null)
    private val lists = HashMap<String, MusicPagedList>()
    fun list(chip: String, sort: String, genre: String?): MusicPagedList = lists.getOrPut("$chip|$sort|$genre") {
        val what = if (chip == "songs") "tracks" else chip
        // FR-5 — the genre drill-in is not saved, only the chip's own list for the sort it was loaded with.
        val seed = if (genre == null) saved?.listFor(chip, sort) else null
        val save: (suspend (MusicList) -> Unit)? = if (genre == null && snapshots != null) ({ l -> snapshots.saveList(chip, sort, l) }) else null
        MusicPagedList(seed, save) { p -> api.browseMusic(what, sort, p, genre) }
    }
    /** R388 — *Play all* / *Shuffle all* for whatever this page lists; one press in flight at a time across the page. */
    val playAll = PlayAll(api)
    val genres = MusicLoader(saved?.genres?.value, snapshots?.let { s -> { g: List<MusicGenreCount> -> s.saveGenres(g) } }) { api.getMusicGenres() }
    val playlists = MusicLoader(saved?.playlists?.value, snapshots?.let { s -> { p: List<MusicPlaylist> -> s.savePlaylists(p) } }) { api.getMusicPlaylists() }
    fun reloadFailed() = reloadFailedBrowseLoaders(lists.values, genres, playlists)
    /** DEB-5623 — any chip of this store on its error view. */
    fun hasFailed() = lists.values.any { it.state.value is Load.Failed } || genres.state.value is Load.Failed || playlists.state.value is Load.Failed

    val query = MutableStateFlow("")
    private val _results = MutableStateFlow<Load<MusicSearch>?>(null)
    val results: StateFlow<Load<MusicSearch>?> = _results
    private var searchJob: Job? = null
    /** DEB-5835 (FR-4) — why the last search failed, for the cause [MusicLoadFailed] names. */
    var searchFailure: Throwable? = null
        private set
    fun retrySearch() = onQuery(query.value)
    fun onQuery(q: String) {
        query.value = q
        searchJob?.cancel()
        if (q.isBlank()) { _results.value = null; return }
        searchJob = scope.launch {
            delay(250)
            // DEB-5835 (FR-4a) — a replaced query is not a failure and writes nothing.
            val answer = try {
                Load.Ready(searchMusic(q))
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                searchFailure = t; Load.Failed
            }
            if (q == query.value) _results.value = answer
        }
    }
    /** DEB-8544 (FR-8) — a sort the chip no longer offers (Artists ▸ *Year*) reads as the one the server answered for it. */
    fun setSort(chip: String, sort: String) { sorts.value = sorts.value + (chip to browseSortFor(chip, sort)) }
}

/**
 * DEB-9941 (R337, FR-R337-5) — whether the computer's Browse page is showing as the search page: a query is typed (the
 * sidebar's field or the page's own), or the rail's Search item opened it with its own field. The header bar is then
 * titled *Search*, as the page is, and not with the chip the results took the place of.
 */
internal fun browseShowsAsSearch(query: String, externalQuery: String?, ownField: Boolean): Boolean =
    query.isNotBlank() || (externalQuery == null && ownField)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MusicBrowseScreen(
    store: MusicBrowseStore,
    chip: String,
    onChip: (String) -> Unit,
    focusInput: Boolean,
    onFocusInputConsumed: () -> Unit,
    onProfile: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onTrackMore: (MusicTrackItem) -> Unit,
    scrollToTopTick: Int,
    /** R323 (FR-R323-1) — the Audiobooks chip, absent without the audiobook library. */
    books: AudiobookStore? = null,
    onResumeBook: (String) -> Unit = {},
    onOpenBook: (String) -> Unit = {},
    onOpenBookAuthor: (String) -> Unit = {},
    /** R337 — the desktop sidebar's search text; null where the page has its own field (a phone, the rail). */
    externalQuery: String? = null,
    /** R337 — the rail's Search item opened this page: its own field shows. */
    ownField: Boolean = false,
) {
    val colors = RaviloTheme.colors
    LaunchedEffect(externalQuery) { if (externalQuery != null) store.onQuery(externalQuery) }
    val query by store.query.collectAsState()
    val bookSort by remember(books) { books?.sort ?: kotlinx.coroutines.flow.MutableStateFlow("added") }.collectAsState()
    val bookView by remember(books) { books?.view ?: kotlinx.coroutines.flow.MutableStateFlow("books") }.collectAsState()
    val results by store.results.collectAsState()
    val sorts by store.sorts.collectAsState()
    val genre by store.genre.collectAsState()
    val list = rememberLazyListState()
    val barCollapsed by dev.jellystructure.ravilo.ui.components.rememberBarCollapsed(list)   // DEB-4270 (FR-15, FR-18)
    val fieldFR = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var sortOpen by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }
    // FR-R321-4 — a re-tap of Browse focuses the field and raises the keyboard (R277's rule: on re-tap, never on arrival).
    LaunchedEffect(focusInput) {
        if (focusInput) {
            runCatching { list.animateScrollToItem(0) }
            if (externalQuery == null) runCatching { fieldFR.requestFocus() }
            keyboard?.show()
            onFocusInputConsumed()
        }
    }
    OnReselect(scrollToTopTick) { runCatching { list.animateScrollToItem(0) } }
    val sortable = query.isBlank() && chip in sorts.keys && !(chip == "albums" && genre != null)
    val bookSortable = query.isBlank() && chip == "audiobooks" && books != null && bookView == "books"

    // R383 (FR-R383-4) — the chip's list state is read here, in the composition, so the rows below can be real lazy items.
    val listChipActive = query.isBlank() && (chip == "albums" || chip == "artists" || chip == "songs")
    val paged = if (listChipActive) store.list(chip, sorts[chip] ?: "added", if (chip == "albums") genre else null) else null
    val pagedState by (paged?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Load<MusicList>>(Load.Loading) }).collectAsState()
    // DEB-2349 (FR-5) — the rows of a chip's list fade in once over the empty loading item; a list already loaded (the viewer
    // comes back to it) does not. Keyed by the list, so each chip, sort and genre has its own.
    val listFade = rememberFadeInOnLoad(loading = pagedState is Load.Loading, key = paged)
    // R388 (FR-R388-1, amended) — the pair is shown while the list loads and absent once it resolves to nothing.
    val playAllRequest = browsePlayAllRequest(chip, sorts, genre, query)
    val selectionEmpty = if (query.isNotBlank()) (results as? Load.Ready)?.value?.let { it.songs.isEmpty() && it.albums.isEmpty() && it.artists.isEmpty() } == true || results is Load.Failed
    else pagedState.let { it is Load.Failed || (it is Load.Ready && it.value.total == 0) }
    val playAllShown = playAllRequest != null && !selectionEmpty
    @Composable fun PlayAllAt(height: Dp) { if (playAllShown) PlayAllControl(playAllRequest!!, store.playAll, height) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
        val gridWidth = maxWidth - raviloHPad * 2
        // R337 (dev review 5) — on the desktop the sidebar is the chip strip, and its search field opens this page as the
        // search page: the page's own field shows only then (or while a query is typed), the chips never.
        val deskFamily = dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily.current == dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP
        LazyColumn(state = list, contentPadding = PaddingValues(top = if (deskFamily) 52.dp else RaviloDimens.appBarHeight + 6.dp, bottom = 24.dp)) {
            if (!deskFamily || (externalQuery == null && (ownField || focusInput || query.isNotBlank()))) item(key = "field") {
                SearchField(query, store::onQuery, fieldFR) { keyboard?.hide() }
            }
            if (deskFamily && query.isNotBlank()) item(key = "search-title") { DeskPageTitle(str("nav.search")) { PlayAllAt(PLAY_ALL_BAR_HEIGHT) } }
            // R337 — the desktop page says its own name (`.h1`), with the sort beside it (the phone's top row holds it there).
            if (deskFamily && query.isBlank() && !ownField) item(key = "title") {
                DeskPageTitle(if (chip == "albums" && genre != null) genre!! else chipLabel(chip)) {
                    when {
                        sortable -> SortPill(str(BROWSE_SORTS.first { it.first == browseSortFor(chip, sorts[chip] ?: "added") }.second)) { sortOpen = true }
                        bookSortable -> SortPill(str(AUDIOBOOK_SORTS.first { it.first == bookSort }.second)) { sortOpen = true }
                    }
                    // R388 — right of the title, after the sort pill where there is one.
                    if (sortable) Spacer(Modifier.width(10.dp))
                    PlayAllAt(PLAY_ALL_BAR_HEIGHT)
                }
                Spacer(Modifier.height(10.dp))
            }
            if (query.isNotBlank()) {
                // DEB-5837 FR-2 — a first query waits as the first group's rows; a later one keeps the results shown.
                if (results == null) item(key = "search-skeleton") { dev.jellystructure.ravilo.ui.components.MusicSearchLoadingRows() }
                else if (results is Load.Failed) item(key = "search-failed") {
                    MusicLoadFailed(store.searchFailure, onRetry = store::retrySearch, takeFocus = false)
                } else searchResults(results, query, expanded, { expanded = it }, onOpenAlbum, onOpenArtist, onTrackMore)
            } else {
                if (!deskFamily) item(key = "chips") {
                    LazyRow(contentPadding = PaddingValues(horizontal = raviloHPad), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                        items(MUSIC_CHIPS + listOfNotNull(if (books != null) "audiobooks" else null), key = { it }) { c -> Chip(chipLabel(c), c == chip) { expanded = null; onChip(c) } }
                    }
                }
                when (chip) {
                    "audiobooks" -> if (books != null) audiobookShelf(books, bookSort, bookView, onResumeBook, onOpenBook, onOpenBookAuthor) else Unit
                    "genres" -> if (genre == null) genresChip(store, maxHeight, gridWidth) { store.genre.value = it; onChip("albums") } else Unit
                    "playlists" -> playlistsChip(store, maxHeight, onOpenPlaylist)
                    else -> {
                        val sort = sorts[chip] ?: "added"
                        val g = if (chip == "albums") genre else null
                        listChip(store.list(chip, sort, g), pagedState, gridWidth, maxHeight, deskFamily, chip, g, { store.genre.value = null; onChip("genres") }, onOpenAlbum, onOpenArtist, onTrackMore,
                            // R388 — the phone's count line and ‹ Genres line carry the control; the desktop's page head does.
                            trailing = if (playAllShown && !deskFamily) ({ PlayAllAt(PLAY_ALL_LINE_HEIGHT) }) else null, fade = listFade, sort = sort)
                    }
                }
            }
        }
        AppBar(
            onProfile = onProfile,
            scrolled = list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0,
            collapsed = barCollapsed,
            // DEB-9941 (R337, FR-R337-5) — the header bar names the page that is showing; the frame only knows the chip.
            title = if (deskFamily && browseShowsAsSearch(query, externalQuery, ownField)) str("nav.search") else null,
            brandBadge = { MusicModeBadge() },
            // FR-R321-6 — the sort pill sits in the top row's page slot.
            handsetTopSlot = when {
                sortable -> ({ SortPill(str(BROWSE_SORTS.first { it.first == browseSortFor(chip, sorts[chip] ?: "added") }.second)) { sortOpen = true } })
                bookSortable -> ({ SortPill(str(AUDIOBOOK_SORTS.first { it.first == bookSort }.second)) { sortOpen = true } })
                // R388 — a search has no sort pill and no count line: the control takes the page slot.
                query.isNotBlank() && playAllShown -> ({ PlayAllAt(PLAY_ALL_BAR_HEIGHT) })
                else -> null
            },
        )
        HandsetSheet(visible = sortOpen, onDismiss = { sortOpen = false }) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp)) {
                if (chip == "audiobooks" && books != null) AUDIOBOOK_SORTS.forEach { (key, label) ->
                    val on = bookSort == key
                    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).tap { books.sort.value = key; sortOpen = false }, verticalAlignment = Alignment.CenterVertically) {
                        Text(str(label), color = if (on) colors.accentSecondary else RaviloTheme.colors.fg, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, fontFamily = Sora)
                    }
                } else browseSortsFor(chip).forEach { (key, label) ->
                    val on = browseSortFor(chip, sorts[chip] ?: "added") == key
                    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).tap { store.setSort(chip, key); sortOpen = false }, verticalAlignment = Alignment.CenterVertically) {
                        Text(str(label), color = if (on) colors.accentSecondary else RaviloTheme.colors.fg, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, fontFamily = Sora)
                    }
                }
            }
        }
    }
}

@Composable
private fun chipLabel(c: String): String = when (c) {
    "albums" -> str("mlib.albums"); "artists" -> str("mlib.artists"); "songs" -> str("mlib.songs"); "genres" -> str("mlib.genres")
    "audiobooks" -> str("mnav.audiobooks"); else -> str("mlib.playlists")
}

@Composable
internal fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    val m = if (on) Modifier.background(colors.accentGradient, RoundedCornerShape(18.dp)) else Modifier.background(colors.surfaceVariant, RoundedCornerShape(18.dp))
    Text(label, color = if (on) colors.onAccent else colors.textSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
        modifier = m.tap(onClick).padding(horizontal = 14.dp, vertical = 9.dp))
}

@Composable
internal fun SortPill(label: String, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    Row(Modifier.border(1.dp, colors.textDim.copy(0.4f), RoundedCornerShape(16.dp)).tap(onClick).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
        Spacer(Modifier.width(4.dp))
        MusicGlyph(MusicIcon.CHEVRON_DOWN, colors.textSecondary, 14.dp)
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, fr: FocusRequester, onSearch: () -> Unit) {
    val colors = RaviloTheme.colors
    Row(
        Modifier.padding(horizontal = raviloHPad).fillMaxWidth().height(50.dp).background(colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MusicGlyph(MusicIcon.SEARCH, colors.textSecondary, 18.dp)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            BasicTextField(
                value = query, onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth().focusRequester(fr).reportTextFieldFocus(),
                textStyle = TextStyle(color = colors.text, fontSize = 15.sp, fontFamily = Sora),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                cursorBrush = SolidColor(colors.accent),
                decorationBox = { inner -> if (query.isEmpty()) Text(str("music.search_ph"), color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora); inner() },
            )
        }
        if (query.isNotEmpty()) Text(str("search.clear"), color = colors.accent, fontSize = 14.sp, fontFamily = Sora, modifier = Modifier.tap { onQuery("") }.padding(vertical = 10.dp, horizontal = 4.dp))
    }
}

// ── FR-R321-6: a query replaces the chips with grouped results ──

private fun LazyListScope.searchResults(
    results: Load<MusicSearch>?,
    query: String,
    expanded: String?,
    onExpand: (String?) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onTrackMore: (MusicTrackItem) -> Unit,
) {
    val r = (results as? Load.Ready)?.value ?: return
    if (r.songs.isEmpty() && r.albums.isEmpty() && r.artists.isEmpty()) {
        item(key = "none") { Box(Modifier.fillMaxWidth().height(160.dp)) { EmptyLine(noResults(query)) } }
        return
    }
    if (r.songs.isNotEmpty()) {
        val shown = if (expanded == "songs") r.songs else r.songs.take(3)
        item(key = "h-songs") { Group(str("mlib.songs"), r.songsTotal, if (r.songsTotal > 3 && expanded != "songs") ({ onExpand("songs") }) else null) }
        itemsIndexed(shown, key = { _, t -> "s-" + t.id }) { i, t ->
            Box(Modifier.padding(horizontal = raviloHPad)) {
                TrackRow(t, showCover = true, onPlay = { MusicPlayback.playQueue(r.songs, i, MusicContext("search", query)) }, onMore = { onTrackMore(t) })
            }
        }
    }
    if (r.albums.isNotEmpty()) {
        val shown = if (expanded == "albums") r.albums else r.albums.take(3)
        item(key = "h-albums") { Group(str("mlib.albums"), r.albumsTotal, if (r.albumsTotal > 3 && expanded != "albums") ({ onExpand("albums") }) else null) }
        items(shown, key = { "a-" + it.id }) { a -> AlbumLine(a) { onOpenAlbum(a.id) } }
    }
    if (r.artists.isNotEmpty()) {
        val shown = if (expanded == "artists") r.artists else r.artists.take(3)
        item(key = "h-artists") { Group(str("mlib.artists"), r.artistsTotal, if (r.artistsTotal > 3 && expanded != "artists") ({ onExpand("artists") }) else null) }
        items(shown, key = { "r-" + it.id }) { a -> ArtistLine(a) { onOpenArtist(a.id) } }
    }
}

@Composable
private fun noResults(q: String) = str("music.no_results", mapOf("q" to q))

@Composable
private fun Group(title: String, total: Int, onSeeAll: (() -> Unit)?) {
    Box(Modifier.padding(horizontal = raviloHPad)) { MusicSectionHeader(title, count = total.toString(), onSeeAll = onSeeAll) }
}

@Composable
private fun AlbumLine(a: MusicAlbumCard, onOpen: () -> Unit) {
    val colors = RaviloTheme.colors
    Row(Modifier.padding(horizontal = raviloHPad, vertical = 5.dp).fillMaxWidth().tap(onOpen), verticalAlignment = Alignment.CenterVertically) {
        MusicCover(a.imageUrl, a.title, Modifier.width(50.dp).height(50.dp), corner = 6.dp, requestedWidth = 140, wordmarkSize = 8)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, fontFamily = Sora, maxLines = 1)
            Text(listOfNotNull(a.artists.joinToString(" & ") { it.name }.ifBlank { null }, a.year?.toString()).joinToString(" · "), color = colors.textSecondary, fontSize = 12.5.sp, fontFamily = Sora, maxLines = 1)
        }
    }
}

@Composable
private fun ArtistLine(a: MusicArtistCard, onOpen: () -> Unit) {
    val colors = RaviloTheme.colors
    Row(Modifier.padding(horizontal = raviloHPad, vertical = 5.dp).fillMaxWidth().tap(onOpen), verticalAlignment = Alignment.CenterVertically) {
        ArtistCircle(a.imageUrl, a.name, Modifier.width(50.dp).height(50.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, fontFamily = Sora, maxLines = 1)
            if (a.albumCount > 0) Text(albumsCount(a.albumCount), color = colors.textSecondary, fontSize = 12.5.sp, fontFamily = Sora)
        }
    }
}

// ── the chips' content ──

internal fun LazyListScope.listChip(
    paged: MusicPagedList,
    state: Load<MusicList>,
    gridWidth: Dp,
    minHeight: Dp,
    desk: Boolean,
    chip: String,
    genre: String?,
    onBackToGenres: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onTrackMore: (MusicTrackItem) -> Unit,
    /** R388 — the *Play all ▾* control, on the *‹ Genres* line of a genre and on the count line of a chip (the phone). */
    trailing: (@Composable () -> Unit)? = null,
    /** DEB-2349 (FR-5) — the rows' fade-in over the loading item; null = none. */
    fade: FadeInOnLoadState? = null,
    /** DEB-8544 (FR-6) — the list's sort: under `played` the album and artist cards carry the viewer's count. */
    sort: String = "added",
) {
    item(key = "load-$chip-$genre") { LaunchedEffect(paged) { paged.load() } }
    if (genre != null) item(key = "genre-back") {
        Row(Modifier.fillMaxWidth().padding(horizontal = raviloHPad, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.heightIn(min = 44.dp).tap(onBackToGenres), verticalAlignment = Alignment.CenterVertically) {
                dev.jellystructure.ravilo.ui.components.ChevronGlyph(dev.jellystructure.ravilo.ui.components.GlyphDirection.LEFT, RaviloTheme.colors.accentSecondary, 14.dp)
                Spacer(Modifier.width(4.dp))
                Text(str("music.all_genres"), color = RaviloTheme.colors.accentSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                Spacer(Modifier.width(10.dp))
                Text(genre, color = RaviloTheme.colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
            }
            Spacer(Modifier.weight(1f))
            trailing?.invoke()
        }
    } else if (!desk) {
        // R388 (amended) — the count line: *30 albums* on the left, the control on the right; a chip with nothing in it
        // has neither.
        val total = ((state as? Load.Ready)?.value?.total)
        if (state is Load.Loading || (total != null && total > 0)) item(key = "count-$chip") {
            Row(Modifier.fillMaxWidth().padding(horizontal = raviloHPad), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when { total == null -> ""; chip == "albums" -> albumsCount(total); chip == "artists" -> artistsCount(total); else -> songsCount(total) },
                    color = RaviloTheme.colors.textDim, fontSize = 12.5.sp, fontFamily = Sora, modifier = Modifier.weight(1f),
                )
                trailing?.invoke()
            }
        }
    }
    // R383 (FR-R383-4, DEB-659) — one lazy item per row. The page used to put every loaded row in ONE item, so a
    // library of 6 000 songs composed all 6 000 (164 k layout nodes, 3 GB footprint on the Mac) and each last row's
    // `more()` pulled the next page in at once. Now only the visible rows compose, and `more()` fires near the end.
    val l = (state as? Load.Ready)?.value
    when {
        state is Load.Failed -> item(key = "list-$chip-$genre") {
            Box(Modifier.fillMaxWidth().height(minHeight)) {
                LoadErrorState(loadErrorKindOf(paged.lastFailure), onRetry = paged::load)
            }
        }
        l == null -> item(key = "list-$chip-$genre") { MusicBrowseLoading(chip, gridWidth, desk, minHeight) }
        // DEB-5837 (FR-5) — the server answered a genre's list with nothing.
        l.albums.isEmpty() && l.artists.isEmpty() && l.tracks.isEmpty() -> item(key = "list-$chip-$genre") { Box(Modifier.fillMaxWidth().height(minHeight)) { EmptyState(str("music.empty_list")) } }
        chip == "albums" -> gridRows(l.albums, gridWidth, desk, 2, 12.dp, "$chip-$genre", { paged.more() }, fade) { a, w -> AlbumCardView(a, w, onOpen = { onOpenAlbum(a.id) }, showYear = true, byPlays = sort == "played") }
        chip == "artists" -> gridRows(l.artists, gridWidth, desk, 3, 12.dp, "$chip-$genre", { paged.more() }, fade) { a, w -> ArtistCardView(a, w, byPlays = sort == "played") { onOpenArtist(a.id) } }
        else -> itemsIndexed(l.tracks, key = { i, t -> "t-$i-${t.id}" }) { i, t ->
            Box(Modifier.fadeInOnLoad(fade).padding(horizontal = raviloHPad)) {
                TrackRow(t, showCover = true, onPlay = { MusicPlayback.playQueue(l.tracks, i, MusicContext("songs", t.title)) }, onMore = { onTrackMore(t) })
            }
            if (i == l.tracks.lastIndex) LaunchedEffect(l.tracks.size) { paged.more() }
        }
    }
}

/** [Grid]'s rows as lazy items: [width] is the page less its padding, and the last row asks for the next page. */
private fun <T> LazyListScope.gridRows(
    items: List<T>, width: Dp, desk: Boolean, columns: Int, gap: Dp, keyBase: String, onEnd: () -> Unit, fade: FadeInOnLoadState?, cell: @Composable (T, Dp) -> Unit,
) {
    // The same arithmetic as Grid: the desktop fits as many 150 dp columns as there is room for, the phone's count is the floor.
    val colGap = if (desk) 18.dp else gap
    val cols = if (desk) maxOf(columns, ((width + colGap) / (150.dp + colGap)).toInt()) else columns
    val w = (width - colGap * (cols - 1)) / cols
    val rows = items.chunked(cols)
    itemsIndexed(rows, key = { r, _ -> "g-$keyBase-$r" }) { r, row ->
        Row(Modifier.fadeInOnLoad(fade).padding(horizontal = raviloHPad).padding(bottom = if (desk) 22.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(colGap)) {
            row.forEach { cell(it, w) }
        }
        if (r == rows.lastIndex) LaunchedEffect(items.size) { onEnd() }
    }
}

/** A grid inside the page's one scrolling column (the chip strip and the field scroll away with it). */
@Composable
internal fun <T> Grid(items: List<T>, columns: Int, gap: Dp, onEnd: () -> Unit, cell: @Composable (T, Dp) -> Unit) {
    val desk = dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily.current == dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(horizontal = raviloHPad).fillMaxWidth()) {
        // R337 — the desktop's grid (`.grid`: as many 150 dp columns as fit, 18 dp between them, 22 dp between rows;
        // the phone's column count is the floor).
        val colGap = if (desk) 18.dp else gap
        val cols = if (desk) maxOf(columns, ((maxWidth + colGap) / (150.dp + colGap)).toInt()) else columns
        val w = (maxWidth - colGap * (cols - 1)) / cols
        Column(verticalArrangement = Arrangement.spacedBy(if (desk) 22.dp else 16.dp)) {
            items.chunked(cols).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(colGap)) { row.forEach { cell(it, w) } }
                if (r == (items.size - 1) / cols) LaunchedEffect(items.size) { onEnd() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.genresChip(store: MusicBrowseStore, minHeight: Dp, gridWidth: Dp, onGenre: (String) -> Unit) {
    item(key = "genres") {
        LaunchedEffect(Unit) { store.genres.load() }
        val state by store.genres.state.collectAsState()
        val g: List<MusicGenreCount> = (state as? Load.Ready)?.value.orEmpty()
        if (state is Load.Failed) {
            Box(Modifier.fillMaxWidth().height(minHeight)) { LoadErrorState(loadErrorKindOf(store.genres.lastFailure), onRetry = store.genres::load) }
            return@item
        }
        if (state is Load.Loading) {
            MusicGenresLoading(minHeight, gridWidth)
            return@item
        }
        val colors = RaviloTheme.colors
        FlowRow(Modifier.padding(horizontal = raviloHPad, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            g.forEach { genre ->
                Row(Modifier.background(colors.surfaceVariant, RoundedCornerShape(18.dp)).tap { onGenre(genre.name) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(genre.name, color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                    Spacer(Modifier.width(6.dp))
                    Text(genre.albumCount.toString(), color = colors.textDim, fontSize = 12.sp, fontFamily = Sora)
                }
            }
        }
    }
}

private fun LazyListScope.playlistsChip(store: MusicBrowseStore, minHeight: Dp, onOpen: (MusicPlaylist) -> Unit) {
    item(key = "playlists") {
        // DEB-2254 (FR-14) — read again whenever a write has changed the lists; the page keeps no copy of its own.
        val version by PlaylistFlow.version.collectAsState()
        LaunchedEffect(version) { store.playlists.load() }
        val state by store.playlists.state.collectAsState()
        val colors = RaviloTheme.colors
        val pl = (state as? Load.Ready)?.value
        Column(Modifier.padding(horizontal = raviloHPad)) {
            // DEB-4091 FR-1 — the action stays above the list, including its loading and failure views.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).dashedBorder(colors.fg.copy(0.22f), 14.dp)
                    .tap { PlaylistFlow.nameIt(PlaylistNameRequest(PlaylistSource.NOTHING, emptyList(), onCreated = onOpen)) }.testTag("playlists-new"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                MusicGlyph(MusicIcon.PLUS, colors.text, 17.dp)
                Text(str("music.new_playlist"), color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
            }
            Spacer(Modifier.height(12.dp))
            when {
                state is Load.Failed -> Box(Modifier.fillMaxWidth().height(minHeight)) {
                    LoadErrorState(loadErrorKindOf(store.playlists.lastFailure), onRetry = store.playlists::load)
                }
                pl == null -> MusicPlaylistsLoading(minHeight)
                pl.isEmpty() -> Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(14.dp)).padding(16.dp)) {
                    Text(str("music.no_playlists"), color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk)
                    Spacer(Modifier.height(4.dp))
                    Text(str("music.no_playlists_hint"), color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                }
                else -> pl.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).tap { onOpen(p) }, verticalAlignment = Alignment.CenterVertically) {
                        Collage(p.covers, p.name, 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = colors.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, fontFamily = Sora, maxLines = 1)
                            Text(songsCount(p.trackCount), color = colors.textSecondary, fontSize = 12.5.sp, fontFamily = Sora)
                        }
                    }
                }
            }
        }
    }
}

/** A playlist's four-cover collage (FR-R321-10). */
@Composable
internal fun Collage(covers: List<String>, title: String, size: Dp) {
    Column(Modifier.width(size).height(size)) {
        for (r in 0..1) Row(Modifier.weight(1f)) {
            for (c in 0..1) MusicCover(covers.getOrNull(r * 2 + c), title, Modifier.weight(1f).fillMaxSize(), corner = 2.dp, requestedWidth = 120, wordmarkSize = 6)
        }
    }
}
