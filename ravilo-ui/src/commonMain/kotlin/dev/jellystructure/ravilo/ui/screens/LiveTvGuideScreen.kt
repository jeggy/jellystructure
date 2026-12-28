package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.components.EmptyState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.components.skeleton
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.RadioMarkInline
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.components.rememberChipLook
import dev.jellystructure.ravilo.ui.components.ChipLabel
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.LiveTvChannel
import dev.jellystructure.shared.tv.LiveTvGuideProgram
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val PX_PER_MINUTE = 4.4f
private const val CHANNEL_COL_WIDTH_DP = 140
private const val CHANNEL_COL_SPACER_DP = 2

/** DEB-9834 (FR-7) — on the TV the channel column's logo and number sit one 48 dp edge in; the column's fill still
 *  starts at the screen's edge, so it grows by the difference between that edge and the 10 dp it was padded by. */
private fun guideColWidthDp(tv: Boolean, edgeDp: Float): Float = if (tv) CHANNEL_COL_WIDTH_DP + edgeDp - 10f else CHANNEL_COL_WIDTH_DP.toFloat()
// Bug fix: below this rendered cell width (~25min at PX_PER_MINUTE), the program cell drops its time
// range label entirely rather than wrapping/truncating it into unreadable fragments — see the call
// site's doc comment.
private const val TIME_LABEL_MIN_WIDTH_DP = 110f
// User request ("too many '...' shown"): below this width (~13min at PX_PER_MINUTE) even a single
// ellipsized word is a near-useless 2-3 letter fragment — e.g. a real DR Ramasjang block of ~10min
// segments rendered "Ma…", "Gal…" back to back. Below it the cell shows no text at all (just its
// colored/isNow fill), still focusable/selectable — the details overlay always has the full title.
// DEB-10679 (FR-1) — superseded: a cell always shows its title, ellipsized; see tv-guide-a-short-programme-shows-its-title.
internal fun guideCellShowsTitle(cellWidthDp: Float): Boolean = cellWidthDp > 0f

/** DEB-10679 (FR-2) — the line above the grid for the focused programme. */
internal fun guideFocusedLine(p: LiveTvGuideProgram): String = "${p.name}  ${formatGuideTime(p.startMs)}–${formatGuideTime(p.endMs)}"

/**
 * Computes which item (index 0 = the very first rendered cell, whatever it is — a gap spacer or a
 * real program/tick) and intra-item pixel offset corresponds to [targetMinutes] (minutes since a
 * shared origin), given every cell's actual RENDERED width in minutes in order, starting at the
 * origin. Shared by [GuideChannelRow] (program cells + gap spacers) and [GuideTimeRuler] (a leading
 * gap + uniform 60min ticks) so both position identically for the same target.
 */
private fun scrollTarget(itemWidthsMin: List<Float>, targetMinutes: Float): Pair<Int, Int> {
    if (itemWidthsMin.isEmpty()) return 0 to 0
    var cursor = 0f
    for ((i, w) in itemWidthsMin.withIndex()) {
        if (targetMinutes < cursor + w || i == itemWidthsMin.lastIndex) {
            val px = ((targetMinutes - cursor).coerceAtLeast(0f) * PX_PER_MINUTE).toInt()
            return i to px
        }
        cursor += w
    }
    return itemWidthsMin.lastIndex to 0
}

/** A guide row's timeline as a flat, gap-aware cell list — real EPG data can have scheduling gaps
 *  between two programs on the same channel (channel off-air / no data), and simply butting the
 *  next program up against the previous one (the old behaviour) silently "compresses away" that gap,
 *  which desyncs the cumulative layout position from real clock time for every cell after it. Each
 *  gap becomes its own spacer cell so the rendered layout and [scrollTarget]'s position math always
 *  agree, and both are anchored at [originMs] (so a leading gap before the very first item falls out
 *  of the same loop, no special-cased "index 0 is the lead spacer" branch needed elsewhere). */
private sealed class GuideCell {
    data class Prog(val program: LiveTvGuideProgram) : GuideCell()
    data class Gap(val minutes: Float) : GuideCell()
}

/**
 * Bug fix ("navigation is very jumpy"): every row used to react to a plain `Float` minutes value by
 * instantly `scrollToItem`-ing to it, for BOTH a continuous touch-drag (many tiny deltas per frame —
 * instant tracking is exactly right there, it IS the drag) and a discrete D-pad focus jump (one big
 * step per keypress — instant here reads as a hard teleport, not a glide). [animate] tells every row's
 * collector which of the two just happened so it can pick the matching motion — `scrollToItem` for a
 * drag delta (1:1 with the finger, an animation would only lag behind it) and `animateScrollToItem`
 * for a focus jump (a short, smooth glide instead of a snap). The initial on-load positioning also
 * sets `animate = false` — there's no prior on-screen position to glide from.
 */
private data class GuideViewport(val minutes: Float, val animate: Boolean)

// DEB-10005 (FR-15) — the key of each control Back can return to: a programme's cell (FR-1), a channel's name, a
// guide-less station's Live radio block.
private fun guideCellKey(p: LiveTvGuideProgram): String = "${p.channelId}-${p.startMs}"
private fun guideChannelKey(channelId: String): String = "ch:$channelId"
private fun guideLiveBlockKey(channelId: String): String = "live:$channelId"

// DEB-10017 (FR-5) — the line runs to [endMs], the guide's last hour, like every other line: after its last programme
// it is one more stretch with no listing. A line that stopped at its last programme could not be scrolled past it, so
// it was held there, under hours it does not belong to, while the ruler and the other lines moved on.
private fun buildGuideCells(programs: List<LiveTvGuideProgram>, originMs: Long, endMs: Long): List<GuideCell> = buildList {
    var cursor = originMs
    for (p in programs) {
        if (p.startMs > cursor) add(GuideCell.Gap((p.startMs - cursor) / 60_000f))
        add(GuideCell.Prog(p))
        cursor = maxOf(cursor, p.endMs)
    }
    if (endMs > cursor) add(GuideCell.Gap((endMs - cursor) / 60_000f))
}

// DEB-10787 (tv-guide-right-from-channel FR-4) — a cell is as wide as its programme is long, to the second. It was cut to
// whole minutes, so a line of 9 min 54 s programmes drew each cell 54 s too narrow and, 25 cells in, stood two cells ahead
// of the clock the viewport is measured in: Left found the previous programme "already in view", moved nothing, and the
// cell it asked for was scrolled off and never drawn. One minute is still the least a cell is given.
private fun guideCellMinutes(p: LiveTvGuideProgram): Float = ((p.endMs - p.startMs) / 60_000f).coerceAtLeast(1f)

/** DEB-10017 (FR-4) — a move along a line to a programme that is not drawn yet: the control it left, and the wait for the cell. */
private class GuideLineMove {
    var from: String? = null
    var job: Job? = null
}

// Bug fix: program cells showed only the title, no start/end time at all — reported as "missing
// timestamps" after the guide was made reachable (the "See All"/"TV Guide" link fix). Matches
// AppBar's ClockDisplay formatting (24h HH:mm, device-local time zone). Not private: Home's On Now
// row (HomeScreen.kt) reuses it for the same "current program's time range" display.
fun formatGuideTime(epochMs: Long): String {
    val t = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}

/**
 * Phase R177 §C — the full-schedule EPG guide: one horizontally-scrollable row of programs per
 * channel (sticky channel column), category filter chips (channel-level — addendum B, Jellyfin has
 * no per-program category data), a "now" line per row (the current program is highlighted with its
 * live elapsed progress). Selecting a program cell opens a details overlay for that specific
 * program (title/time/channel) with an explicit "Watch Live" action — selecting the channel column
 * itself still tunes immediately, matching the spec's own framing (§C1: "you watch live, not the
 * future slot") for that entry point.
 */
@Composable
fun LiveTvGuideScreen(
    store: LiveTvGuideStore,
    displayName: String,
    onBack: () -> Unit,
    onTuneChannel: (LiveTvChannel) -> Unit,
    onNavSelect: (Int) -> Unit = {},
    onProfile: () -> Unit = {},
    onSearch: () -> Unit = {},
    now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    val colors = RaviloTheme.colors
    // DEB-10005 (FR-15) — the place a channel was tuned from, when this page is built again on Back from the player.
    // The guide is then drawn as it was left and is not loaded again. Any other arrival loads, as it always did, and
    // says so before the first frame: the store is kept by the app, so it may still hold the guide of an earlier visit.
    val back = remember { store.takePlace().also { if (it == null) store.load() } }
    val state by store.state.collectAsState()

    var selectedCategory by remember { mutableStateOf(back?.category) }
    val navItems = raviloNavItems()
    val navBarFR = remember { FocusRequester() }
    // Hoisted out of the Loaded branch (unlike most of its other state) so the details overlay below
    // — which must render on top of the AppBar, i.e. as a sibling declared after it — can both set it
    // (from inside Loaded) and read it (from outside).
    val firstChannelFR = remember { FocusRequester() }
    var focusedProgram by remember { mutableStateOf<LiveTvGuideProgram?>(null) }
    var selectedProgram by remember { mutableStateOf<Pair<LiveTvChannel, LiveTvGuideProgram>?>(null) }
    // DEB-9834 (FR-1) — the one cell that opened the details carries this requester, so Back returns to it, not to channel 1.
    // DEB-10005 (FR-15) — after Back from the player it is the control that tuned: that cell, a channel's name or a Live radio block.
    val returnFR = remember { FocusRequester() }
    var returnKey by remember { mutableStateOf(back?.control) }
    val rowsState = rememberLazyListState(back?.rows?.index ?: 0, back?.rows?.offset ?: 0)
    var viewport by remember { mutableStateOf(GuideViewport(back?.viewportMinutes ?: 0f, animate = false)) }
    val keepViewport = remember { booleanArrayOf(back != null) }
    val returnFocus = remember { booleanArrayOf(back != null) }
    // Back puts the highlight on a control the viewer already had it on. The grid was left showing it, so that focus
    // moves nothing (FR-1: "the guide does not scroll"); a cell wider than the window would otherwise slide to its end.
    val returning = remember { booleanArrayOf(false) }
    suspend fun focusReturnControl(maxFrames: Int = 30): Boolean {
        returning[0] = true
        try { return returnFR.requestFocusAwaiting(maxFrames) } finally { returning[0] = false }
    }
    fun tune(channel: LiveTvChannel, control: String) {
        store.leaveAt(GuidePlace(control, selectedCategory, ListScroll(rowsState.firstVisibleItemIndex, rowsState.firstVisibleItemScrollOffset), viewport.minutes))
        onTuneChannel(channel)
    }
    // DEB-9834 (FR-2) — channel 1's on-now cell, and a Down pressed on the bar while the guide still loads.
    val firstNowCellFR = remember { FocusRequester() }
    var downWhileLoading by remember { mutableStateOf(false) }
    // DEB-10006 (FR-R280-3) — the failure card's first button, so Down from the bar has the card to go back to.
    val failureFR = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val edgeDp = raviloHPad.value
    val colWidthDp = guideColWidthDp(tv, edgeDp)

    // Give the bar initial focus so Back works even during Loading/Error (matches ChannelScreen);
    // the Loaded branch below re-routes focus onto the first channel row once data is in.
    // DEB-10005 (FR-15) — not on a return: the rows are there on the first frame, and the ring would blink on the bar.
    LaunchedEffect(Unit) { if (back == null) runCatching { navBarFR.requestFocus() } }

    Box(modifier = Modifier.fillMaxSize().background(colors.background).dpadFocusable(onBack = onBack)) {
        // DEB-2349 (FR-5) — the guide (or the error) fades in once over the spinner; the app bar and the details overlay do not.
        Box(Modifier.fillMaxSize().fadeInOnLoad(loading = state is LiveTvGuideState.Loading)) {
            when (val s = state) {
                is LiveTvGuideState.Loading -> GuideLoadingRows()
                is LiveTvGuideState.Error -> LoadErrorState(s.kind, onRetry = { store.load() }, onBack = onBack, primaryFocus = failureFR)
                is LiveTvGuideState.Loaded -> if (s.channels.isEmpty()) {
                    // DEB-9834 (FR-3) — an answer with no channel says so; a failed load stays LoadErrorState.
                    Column(modifier = Modifier.fillMaxSize().padding(top = 88.dp)) {
                        Text(
                            str("livetv.guide"),
                            color = colors.text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = if (tv) edgeDp.dp else 28.dp),
                        )
                        EmptyState(title = str("livetv.empty"))
                    }
                } else {
                    val categories = remember(s.channels) { s.channels.map { it.category }.filter { it.isNotBlank() }.distinct().sorted() }
                    val visibleChannels = remember(s.channels, selectedCategory) {
                        if (selectedCategory == null) s.channels else s.channels.filter { it.category == selectedCategory }
                    }
                    // DEB-11042 — "now" moves once a minute, on the minute: the on-now cell, its progress and Right from a
                    // channel follow it. The timeline's origin and first scroll stay on the moment the guide opened.
                    val openedMs = remember(s.programs) { now() }
                    var nowMs by remember { mutableStateOf(openedMs) }
                    LaunchedEffect(s.programs) {
                        nowMs = now()
                        while (true) {
                            delay(60_000L - nowMs.mod(60_000L))
                            nowMs = now()
                        }
                    }

                    // Bug fix history — three rounds, each surfaced by the next: each channel's program row
                    // used to scroll independently (dragging one row left every other row showing whatever
                    // time slice it happened to be at, not one shared timeline). Fixed by anchoring every
                    // row to the same guideOriginMs (the earliest program start across the whole grid) and
                    // fanning drag deltas out to every row's LazyListState via scrollBy — which then
                    // resurfaced as a subtler desync once the guide's range grew to 4h back/2 days forward:
                    // rows with many short programs (DRTV's ~15min TVA segments, each stretched to a 90dp
                    // floor) accumulated MORE rendered pixels per real hour than rows with long programs
                    // (DR1), so equal scrollBy deltas covered different amounts of real time per row. Fixed
                    // by replacing per-row relative scrollBy with one canonical `viewportStartMinutes`
                    // (minutes since guideOriginMs, the single source of truth for "what time is the left
                    // edge showing") — each row (GuideChannelRow) computes, from its OWN programs list,
                    // exactly which item + pixel-offset represents that real clock time and calls
                    // `scrollToItem` to jump there directly, never an accumulated-and-clamped delta. That in
                    // turn surfaced the root cause of the pixel-vs-time mismatch itself: real EPG scheduling
                    // gaps between two programs on the same channel weren't rendered as space at all (see
                    // buildGuideCells), and the 90dp stretch floor made a "minute" mean a different number of
                    // pixels in different rows. Both are fixed now: every gap is its own spacer cell, and no
                    // cell is ever wider than duration*PX_PER_MINUTE — so PX_PER_MINUTE means the exact same
                    // thing in every row, and the hour ruler below lines up with all of them unconditionally.
                    val guideOriginMs = remember(s.programs) { s.programs.minOfOrNull { it.startMs } ?: openedMs }
                    val maxEndMs = remember(s.programs) { s.programs.maxOfOrNull { it.endMs } ?: (guideOriginMs + 3_600_000L) }
                    val density = LocalDensity.current.density
                    val screenWidthPx = LocalWindowInfo.current.containerSize.width
                    val viewportWidthMinutes = remember(screenWidthPx, density, colWidthDp) {
                        ((screenWidthPx / density) - colWidthDp - CHANNEL_COL_SPACER_DP)
                            .coerceAtLeast(0f) / PX_PER_MINUTE
                    }
                    // DEB-10017 (FR-5) — the furthest the left edge goes is one screen before the guide's last minute, which
                    // is where the longest line has always stopped: its last programme ends on the screen's right edge.
                    // It used to be that last minute itself, a screen further than any line could follow.
                    val maxViewportMinutes = remember(guideOriginMs, maxEndMs, viewportWidthMinutes) {
                        ((maxEndMs - guideOriginMs) / 60_000f - viewportWidthMinutes).coerceAtLeast(0f)
                    }
                    val sharedScrollableState = rememberScrollableState { delta ->
                        viewport = GuideViewport(
                            (viewport.minutes - delta / PX_PER_MINUTE).coerceIn(0f, maxViewportMinutes),
                            animate = false,
                        )
                        delta
                    }
                    // Bug fix: D-pad LEFT/RIGHT used to rely on Compose's native "scroll the focused item
                    // into view" behaviour on a per-program-cell focus target — that only scrolls the ONE
                    // focused row's own LazyListState, never touches viewportStartMinutes, so every other
                    // row froze in place (confirmed: worked correctly on mobile, where dragging a row
                    // instead drives sharedScrollableState above, which every row already reacts to via its
                    // own LaunchedEffect/scrollToItem — see the extensive fix history in the Loaded branch
                    // below). Rather than intercepting LEFT/RIGHT (which would still need native focus
                    // search to actually move between program cells), every cell reports its own start time
                    // whenever it gains focus — native search still drives which cell focuses next, this
                    // just keeps the shared canonical state (and therefore every other row) truthful about
                    // where the newly-focused cell actually is. animate = true here (see GuideViewport) is
                    // the fix for the follow-up "jumpy" report: a focus move is a discrete jump, not a drag.
                    //
                    // Second bug fix ("navigating left just goes into the channel logo"): this used to set
                    // viewport.minutes = startMinutes unconditionally — the focused cell's own start ALWAYS
                    // became the viewport's left edge, on every single focus move. That pins whichever cell
                    // is focused to be the leftmost one on screen, permanently — there is never a cell to
                    // its left within the visible (or even composed/lazy-loaded) window, so LEFT has nothing
                    // to land on except the channel column. Fixed by only moving the viewport when the
                    // newly-focused cell is actually clipped, and only by the minimum amount to reveal it —
                    // the same "don't move a fully-visible tile, reveal a clipped one at the edge" pattern
                    // StaticContentRow's own BringIntoViewSpec already uses (ContentRow.kt), just computed
                    // in minutes instead of pixels since that's this screen's own canonical unit.
                    fun onCellFocused(startMinutes: Float, endMinutes: Float) {
                        if (returning[0]) return   // DEB-10005 — Back to a cell: the grid stays as it was left
                        val visibleStart = viewport.minutes
                        val visibleEnd = visibleStart + viewportWidthMinutes
                        val newStart = when {
                            startMinutes < visibleStart -> startMinutes
                            endMinutes > visibleEnd -> endMinutes - viewportWidthMinutes
                            else -> return // already fully visible — don't move anything
                        }
                        viewport = GuideViewport(newStart.coerceIn(0f, maxViewportMinutes), animate = true)
                    }

                    // User request: open on the start of the OLDEST currently-active program (across every
                    // channel), with a 10min lead-in so its start isn't flush against the left edge — "now"
                    // then sits close to (but not necessarily at) the left, depending on which channel's
                    // current program started earliest. Capped at 1h before "now": a long-running program
                    // (e.g. a 3h movie) shouldn't drag the whole guide back that far just because it's still
                    // playing. Falls back to "now" itself if nothing is currently active in the fetched
                    // window (shouldn't normally happen since the guide always spans "now").
                    val oldestActiveStartMs = remember(s.programs) {
                        val oldest = s.programs.filter { openedMs in it.startMs until it.endMs }.minOfOrNull { it.startMs } ?: openedMs
                        maxOf(oldest, openedMs - 3_600_000L)
                    }
                    LaunchedEffect(guideOriginMs, oldestActiveStartMs) {
                        // DEB-10005 (FR-15) — a return keeps the time the grid was left at; this first run is spent on it.
                        if (keepViewport[0]) { keepViewport[0] = false; return@LaunchedEffect }
                        viewport = GuideViewport(
                            ((oldestActiveStartMs - guideOriginMs) / 60_000f - 10f).coerceIn(0f, maxViewportMinutes),
                            animate = false,
                        )
                    }

                    // This screen had no initial-focus target — every other screen requests focus onto
                    // a nav bar / first cell on load, but this one never did, so a D-pad landing here had
                    // nothing to move focus away from the (non-directional) root box: LEFT/RIGHT/DOWN were
                    // all silently swallowed. Land on the first channel's row like BrowseScreen's firstCellFR.
                    LaunchedEffect(visibleChannels.isNotEmpty()) {
                        if (visibleChannels.isNotEmpty()) {
                            // DEB-10005 (FR-15) — Back from the player: the highlight goes to the control that tuned, once.
                            // If it cannot take it, the first channel's name does, and the list goes to the top to have
                            // that row; the bar is the last resort, since it was not given focus on this arrival.
                            if (returnFocus[0]) {
                                returnFocus[0] = false
                                if (focusReturnControl()) return@LaunchedEffect
                                rowsState.scrollToItem(0)
                                if (!firstChannelFR.requestFocusAwaiting()) runCatching { navBarFR.requestFocus() }
                                return@LaunchedEffect
                            }
                            // DEB-9834 (FR-2) — a Down pressed during the load lands on channel 1's on-now cell, as it
                            // would have with the rows there; without one, arrival puts focus where it always did.
                            val landed = downWhileLoading && firstNowCellFR.requestFocusAwaiting()
                            downWhileLoading = false
                            if (!landed) firstChannelFR.requestFocusAwaiting()   // R236 FR-R236-5 / DEB-4291 — the row is lazy
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize().padding(top = 88.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = if (tv) edgeDp.dp else 28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(str("livetv.guide"), color = colors.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            val fp = focusedProgram
                            if (fp != null) {
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    guideFocusedLine(fp), color = colors.textSecondary, fontSize = 16.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (categories.isNotEmpty()) {
                            LazyRow(
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = if (tv) edgeDp.dp else 28.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item(key = "__all") {
                                    CategoryChip(str("browse.all").ifBlank { "All" }, selectedCategory == null) { selectedCategory = null }
                                }
                                items(categories, key = { it }) { cat ->
                                    CategoryChip(cat, selectedCategory == cat) { selectedCategory = cat }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        // User request: hour markers above the first channel row, scrolling in lockstep with
                        // every program row (same viewportStartMinutes/scrollableState every row reacts to).
                        GuideTimeRuler(
                            guideOriginMs = guideOriginMs,
                            maxEndMs = maxEndMs,
                            viewport = { viewport },
                            scrollableState = sharedScrollableState,
                            colWidthDp = colWidthDp,
                            tv = tv,
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(
                            state = rowsState,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 60.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(visibleChannels, key = { _, ch -> ch.channelId }) { index, ch ->
                                GuideChannelRow(
                                    channel = ch,
                                    programs = s.programs.filter { it.channelId == ch.channelId }.sortedBy { it.startMs },
                                    nowMs = nowMs,
                                    guideOriginMs = guideOriginMs,
                                    guideEndMs = maxEndMs,
                                    viewport = { viewport },
                                    scrollableState = sharedScrollableState,
                                    onTune = { control -> tune(ch, control) },
                                    onCellFocused = ::onCellFocused,
                                    onProgramFocused = { focusedProgram = it },
                                    onProgramBlurred = { if (focusedProgram == it) focusedProgram = null },
                                    onProgramSelect = { p -> returnKey = guideCellKey(p); selectedProgram = ch to p },
                                    channelFocusRequester = if (index == 0) firstChannelFR else null,
                                    nowCellFocusRequester = if (index == 0) firstNowCellFR else null,
                                    returnKey = returnKey,
                                    returnFocusRequester = returnFR,
                                    colWidthDp = colWidthDp,
                                    edgeDp = edgeDp,
                                    tv = tv,
                                )
                            }
                        }
                    }
                }
            }
        }
        AppBar(
            navItems = navItems,
            activeNav = -1,   // the guide isn't one of the section tabs → no tab highlighted
            onNavSelect = onNavSelect,
            navFR = navBarFR,
            // DEB-4284 — Down from the bar goes back into the guide, onto the first channel row, as it does on
            // Movies, Series and Discover. No onDown left the key with nowhere to go: focus sat on the tab.
            // A guide with no channels has nothing to take it, so focus stays on the bar (Back still works).
            onDown = {
                when (state) {
                    is LiveTvGuideState.Loading -> downWhileLoading = true   // DEB-9834 (FR-2) — kept until the rows arrive
                    // DEB-10006 (FR-R280-3) — a failed load has no grid: its card is the page, and the key went nowhere.
                    is LiveTvGuideState.Error -> runCatching { failureFR.requestFocus() }
                    is LiveTvGuideState.Loaded -> runCatching { firstChannelFR.requestFocus() }
                }
            },
            onProfile = onProfile,
            onSearch = onSearch,
            scrolled = true,
        )
        selectedProgram?.let { (channel, program) ->
            ProgramDetailsOverlay(
                channel = channel,
                program = program,
                onWatchLive = {
                    selectedProgram = null
                    tune(channel, returnKey ?: guideChannelKey(channel.channelId))   // DEB-10005 (FR-15) — Back returns to the cell that opened the details
                },
                onDismiss = {
                    selectedProgram = null
                    // DEB-9834 (FR-1) — back to the cell that opened the details (only that cell carries the
                    // requester, so no per-lazy-item requester exists); the first channel row is the fallback
                    // when that cell is gone.
                    scope.launch { if (!focusReturnControl(maxFrames = 5)) runCatching { firstChannelFR.requestFocus() } }
                },
            )
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onSelect: () -> Unit) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    // DEB-11330 (FR-3) — the guide's category chip is a chip that filters: FR-3's face, ✓ when chosen. Elsewhere it is the pill it was.
    val shape = RoundedCornerShape(20.dp)
    val look = rememberChipLook(focused, selected, shape, colors, if (selected) colors.accent else colors.surfaceVariant)
    Box(
        modifier = Modifier
            .then(look.surface)
            .dpadFocusable(onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onSelect)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        ChipLabel(look, label, if (selected) colors.onAccent else colors.text, FontWeight.Medium, 13.sp)
    }
}

/**
 * Hour-marker ruler shown once, above the channel list — user request, so the guide's time columns
 * have a clear "top of the hour" reference. Ticks start at the first ROUND hour at/after
 * [guideOriginMs] (there's nothing to show for the partial hour before that — the guide can't scroll
 * earlier than its own origin) and run every 60min through [maxEndMs]. Shares [scrollTarget] with
 * [GuideChannelRow] so both always land on the exact same clock position for a given viewport target —
 * ticks are uniformly 60min wide (well over the 90dp min-width floor, so no stretching/rounding
 * mismatch versus program cells to account for).
 */
@Composable
private fun GuideTimeRuler(
    guideOriginMs: Long,
    maxEndMs: Long,
    viewport: () -> GuideViewport,
    scrollableState: ScrollableState,
    colWidthDp: Float,
    tv: Boolean,
) {
    val colors = RaviloTheme.colors
    val firstTickMs = remember(guideOriginMs) {
        val hourMs = (guideOriginMs / 3_600_000L) * 3_600_000L
        if (hourMs == guideOriginMs) hourMs else hourMs + 3_600_000L
    }
    val tickCount = remember(firstTickMs, maxEndMs) {
        (((maxEndMs - firstTickMs).coerceAtLeast(0L)) / 3_600_000L).toInt() + 1
    }
    val leadingGapMin = remember(firstTickMs, guideOriginMs) { ((firstTickMs - guideOriginMs) / 60_000L).coerceAtLeast(0L) }
    val itemWidthsMin = remember(tickCount, leadingGapMin) {
        buildList { if (leadingGapMin > 0) add(leadingGapMin.toFloat()); repeat(tickCount) { add(60f) } }
    }
    val listState = rememberLazyListState()
    // Bug fix: scrollTarget's offset is computed in the same dp-per-minute units as PX_PER_MINUTE
    // (used everywhere else via Modifier.width(X.dp), which Compose auto-converts to real device
    // pixels at layout time) — but LazyListState.scrollToItem's scrollOffset param wants real device
    // PIXELS directly, not dp. Confirmed live: rows needing a large intra-item offset (DR2, ~30min
    // into "Seneste nyt fra TVA") rendered ~30min later than the ruler/other rows on a ~2x-density
    // screen, while offset-0 cases (an item's own start, e.g. DR1's Wimbledon) were unaffected — this
    // only shows up once the offset itself is large enough to notice, exactly the density-vs-dp gap.
    val density = LocalDensity.current.density

    // Bug fix ("navigation is very jumpy"): scrollToItem is an instant teleport — fine for a touch
    // drag (many tiny deltas already tracking the finger 1:1) but a hard cut for a D-pad focus jump
    // (one big discrete step). animateScrollToItem glides instead; see GuideViewport's doc comment.
    LaunchedEffect(listState, itemWidthsMin, density) {
        snapshotFlow(viewport).collectLatest { v ->
            val (idx, px) = scrollTarget(itemWidthsMin, v.minutes)
            if (v.animate) listState.animateScrollToItem(idx, (px * density).toInt())
            else listState.scrollToItem(idx, (px * density).toInt())
        }
    }

    Row(modifier = Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width((colWidthDp + CHANNEL_COL_SPACER_DP).dp).fillMaxHeight())
        LazyRow(
            state = listState,
            userScrollEnabled = false,
            modifier = Modifier.fillMaxSize().scrollable(scrollableState, Orientation.Horizontal),
        ) {
            if (leadingGapMin > 0) {
                item(key = "__lead") { Spacer(Modifier.width((leadingGapMin * PX_PER_MINUTE).dp).fillMaxHeight()) }
            }
            items(tickCount, key = { it }) { i ->
                Box(Modifier.width((60 * PX_PER_MINUTE).dp).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    Text(
                        formatGuideTime(firstTickMs + i * 3_600_000L),
                        color = colors.textDim, fontSize = if (tv) 12.sp else 11.sp, fontWeight = FontWeight.Medium,
                    )
                }
            }
            // DEB-10017 (FR-5) — one screen of nothing after the last hour, as every line has: the ruler is never the one
            // that cannot be scrolled to where the lines are.
            item(key = "__tail") { Spacer(Modifier.fillParentMaxWidth().fillMaxHeight()) }
        }
    }
}

/** DEB-2628 FR-7: a radio name stays on one line and ends in an ellipsis; the glyph line sits under it. */
@Composable
internal fun GuideChannelName(name: String, isRadio: Boolean, onTextLayout: (TextLayoutResult) -> Unit = {}) {
    Text(
        name, color = RaviloTheme.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        maxLines = if (isRadio) 1 else 2, softWrap = !isRadio, overflow = TextOverflow.Ellipsis, onTextLayout = onTextLayout,
    )
}

@Composable
private fun GuideChannelRow(
    channel: LiveTvChannel,
    programs: List<LiveTvGuideProgram>,
    nowMs: Long,
    guideOriginMs: Long,
    guideEndMs: Long,
    viewport: () -> GuideViewport,
    scrollableState: ScrollableState,
    onTune: (control: String) -> Unit,
    onCellFocused: (Float, Float) -> Unit,
    onProgramFocused: (LiveTvGuideProgram) -> Unit = {},
    onProgramBlurred: (LiveTvGuideProgram) -> Unit = {},
    onProgramSelect: (LiveTvGuideProgram) -> Unit,
    channelFocusRequester: FocusRequester? = null,
    nowCellFocusRequester: FocusRequester? = null,
    returnKey: String? = null,
    returnFocusRequester: FocusRequester? = null,
    colWidthDp: Float = CHANNEL_COL_WIDTH_DP.toFloat(),
    edgeDp: Float = 0f,
    tv: Boolean = false,
) {
    val colors = RaviloTheme.colors
    val listState = rememberLazyListState()
    // DEB-9897 — Right from the channel lands on what is on now, not on the row's first (possibly long over) cell.
    val nowFR = nowCellFocusRequester ?: remember { FocusRequester() }
    // DEB-10004 (DEB-9897 FR-3) — Right from the name is decided by this line alone: what is on now, else the line's next
    // programme, else nothing. It is never left to the focus search, which takes a cell of another line when none of this
    // one is drawn.
    val rightTarget = remember(programs, nowMs) {
        programs.firstOrNull { nowMs in it.startMs until it.endMs } ?: programs.firstOrNull { it.startMs > nowMs }
    }
    // DEB-10017 (FR-4) — and so are Right and Left from a programme: the line's next and previous one, in order of start
    // time. The focus search finds only what is drawn, and the cell after one that ends on the screen's edge never is.
    // Every drawn cell has its own requester, by its programme's start; a programme that has none is not drawn.
    val nameFR = channelFocusRequester ?: remember { FocusRequester() }
    val liveFR = remember { FocusRequester() }
    val cellFRs = remember { HashMap<Long, FocusRequester>() }
    val scope = rememberCoroutineScope()
    val move = remember { GuideLineMove() }
    fun moveTo(target: LiveTvGuideProgram, from: String) {
        move.job?.cancel()
        move.from = from
        if (cellFRs[target.startMs]?.tryRequestFocus() == true) return
        // Not drawn: show it, as for any cell that takes focus, then take it. A key that comes again meanwhile finds
        // focus still on [from] and asks for this same programme, so a held key never passes over one.
        onCellFocused((target.startMs - guideOriginMs) / 60_000f, (target.endMs - guideOriginMs) / 60_000f)
        move.job = scope.launch {
            repeat(120) {
                withFrameNanos {}
                if (cellFRs[target.startMs]?.tryRequestFocus() == true) return@launch
            }
        }
    }
    // Focus left [control] by another key before the programme was there to take it: that programme no longer does.
    fun leaves(control: String) { if (move.from == control) move.job?.cancel() }
    // DEB-9834 (FR-1) / DEB-10005 (FR-15) — the one control Back returns to carries the return requester beside its own.
    fun Modifier.returnsHere(control: String): Modifier =
        if (returnFocusRequester != null && control == returnKey) focusRequester(returnFocusRequester) else this
    Row(modifier = Modifier.fillMaxWidth().height(78.dp), verticalAlignment = Alignment.CenterVertically) {
        // Sticky-ish channel column (not a true pinned-column grid — see the R177 status note on scope).
        // Its own focus target, independent of the program cells below — selecting it tunes this
        // channel immediately (no details popup), a quick "just watch this channel" path alongside
        // the cells' richer per-program flow.
        var chFocused by rememberFocusVisual()
        // DEB-11330 (FR-5) — on the TV the channel cell is the white face in focus (the name, number and category `faceInk`); it does not grow.
        val chLook = rememberRowLook(chFocused, RoundedCornerShape(6.dp), colors, colors.surface,
            Modifier.background(if (chFocused) colors.surfaceVariant else colors.surface, RoundedCornerShape(6.dp)).focusRing(chFocused, RoundedCornerShape(6.dp), colors.focusRing, 2.dp))
        Row(
            modifier = Modifier.width(colWidthDp.dp).fillMaxSize()
                // DEB-9897 — the on-now cells are accentDim; a focused channel is a ring on a lifted fill, never the same purple.
                .then(chLook.surface)
                .then(if (channelFocusRequester == null) Modifier.focusRequester(nameFR) else Modifier)
                .returnsHere(guideChannelKey(channel.channelId))
                .dpadFocusable(
                    focusRequester = channelFocusRequester,
                    onFocused = { chFocused = true }, onBlurred = { chFocused = false; leaves(guideChannelKey(channel.channelId)) },
                    onSelect = { onTune(guideChannelKey(channel.channelId)) },
                    onRight = {
                        if (rightTarget != null) moveTo(rightTarget, guideChannelKey(channel.channelId))
                        else if (programs.isEmpty() && channel.isRadio) liveFR.tryRequestFocus()
                    },
                )
                .padding(start = if (tv) edgeDp.dp else 10.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // User request: channel logos alongside the name.
            // DEB-10007 (FR-7) — an empty `logo_url` is no logo: no image slot and no gap, so the number starts on the edge.
            val logoUrl = channel.logoUrl
            if (!logoUrl.isNullOrBlank()) {
                // Bug fix: a fixed square slot squashed a wide wordmark logo (e.g. a 3.2:1
                // horizontal lockup) down to an illegible sliver — height-constrained, width
                // follows the image's own aspect ratio (capped to protect this row's layout).
                // DEB-11472 (DEB-11330 FR-5, am.) — only a mark on a transparent ground is re-inked; an opaque tile keeps its colours on the face.
                var logoIsMark by remember(logoUrl) { mutableStateOf(false) }
                RemoteImage(
                    url = logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(32.dp).widthIn(max = 96.dp).then(if (logoIsMark) chLook.ink() else Modifier),
                    onLogoKind = { logoIsMark = it },
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(verticalArrangement = Arrangement.Center, modifier = chLook.ink()) {
                Text("${channel.number}", color = colors.textSecondary, fontSize = if (tv) 12.sp else 11.sp)
                GuideChannelName(channel.name, channel.isRadio)
                // DEB-2658 (DEB-2628 FR-7) — a station carries the radio mark on the category line UNDER the name, never after it: the
                // column has about 128 px for a name, and a glyph beside it would cost the name its last letters.
                if (channel.isRadio) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioMarkInline(colors.textSecondary, 12.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(channel.category.ifBlank { str("radio.label") }, color = colors.textDim, fontSize = if (tv) 12.sp else 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.width(CHANNEL_COL_SPACER_DP.dp))
        if (programs.isEmpty() && channel.isRadio) {
            // DEB-2658 (DEB-2628 FR-7) — a station with no guide is ONE block across the whole window reading *Live radio*; selecting it tunes the station.
            var bFocused by rememberFocusVisual()
            val bLook = rememberRowLook(bFocused, RoundedCornerShape(6.dp), colors, colors.accentDim,
                Modifier.background(colors.accentDim, RoundedCornerShape(6.dp)).focusRing(bFocused, RoundedCornerShape(6.dp), colors.focusRing, 2.dp))
            Row(
                Modifier.fillMaxSize()
                    .then(bLook.surface)
                    .focusRequester(liveFR)
                    .returnsHere(guideLiveBlockKey(channel.channelId))
                    .dpadFocusable(
                        onFocused = { bFocused = true }, onBlurred = { bFocused = false }, onSelect = { onTune(guideLiveBlockKey(channel.channelId)) },
                        // DEB-10017 (FR-4) — the block is its line's only cell: Left is the station's name, Right is nothing.
                        onLeft = { nameFR.tryRequestFocus() }, onRight = {},
                    )
                    .padding(horizontal = 14.dp)
                    .then(bLook.ink()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(str("radio.live_radio"), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(str("radio.live_badge"), color = Color(0xFFE0263B), fontSize = if (tv) 12.sp else 10.sp, fontWeight = FontWeight.Bold)
            }
        } else if (programs.isEmpty()) {
            Box(Modifier.fillMaxSize().background(colors.surfaceVariant), contentAlignment = Alignment.CenterStart) {
                Text(str("livetv.no_programs"), color = colors.textDim, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
        } else {
            // Bug fix: real EPG data can have scheduling gaps between two programs on the same
            // channel — the old code only ever accounted for the gap BEFORE the first program (a
            // leading spacer), silently butting every subsequent program up against the previous one
            // regardless of any real gap between them. Confirmed live: DR2's row didn't line up with
            // the new hour ruler (its 14:00 program rendered well to the right of the ruler's "14:00"
            // mark) because of an unaccounted-for gap earlier in its schedule. buildGuideCells turns
            // every gap (including the leading one) into its own spacer cell, so the rendered layout
            // and scrollTarget's position math are always the same list, in the same order.
            val cells = remember(programs, guideOriginMs, guideEndMs) { buildGuideCells(programs, guideOriginMs, guideEndMs) }
            // Second bug fix: cells used to have a widthIn(min = 90.dp) floor so very short programs
            // stayed legible/tappable — but stretching a cell wider than duration*PX_PER_MINUTE means
            // this row now needs MORE pixels per real minute than every other row, permanently
            // shifting everything after that cell out of alignment with the ruler and other channels
            // (confirmed live: DRTV/DR Ramasjang's many short segments drifted them out of sync over a
            // long scroll — the very first version of this bug, before the gap fix above). Every cell
            // must render at exactly duration*PX_PER_MINUTE, no floor, so PX_PER_MINUTE means the same
            // thing in every row — a short program just renders as a narrow, possibly textless sliver,
            // same as a real EPG grid.
            val itemWidthsMin = remember(cells) {
                cells.map { cell ->
                    when (cell) {
                        is GuideCell.Gap -> cell.minutes
                        is GuideCell.Prog -> guideCellMinutes(cell.program)
                    }
                }
            }

            // Third bug fix: even with gap-aware cells and no width stretch, rows needing a large
            // intra-item scroll offset (DR2, ~100min into "Seneste nyt fra TVA" to reach 14:00) still
            // rendered later than the ruler on a real device (confirmed live, ~30min off on a ~2x
            // density screen) — offset-zero cases (an item's own start, e.g. DR1's Wimbledon) were
            // unaffected, exactly the signature of a dp-vs-pixel unit mismatch: scrollTarget's offset
            // is computed in the same dp-per-minute units as PX_PER_MINUTE (used everywhere else via
            // Modifier.width(X.dp), which Compose auto-converts to real device pixels at layout time),
            // but LazyListState.scrollToItem's scrollOffset param wants real device pixels directly.
            val density = LocalDensity.current.density

            // Bug fix ("navigation is very jumpy") — see GuideViewport's doc comment: instant for a
            // drag delta, animated for a discrete D-pad focus jump.
            LaunchedEffect(listState, itemWidthsMin, density) {
                snapshotFlow(viewport).collectLatest { v ->
                    val (idx, px) = scrollTarget(itemWidthsMin, v.minutes)
                    if (v.animate) listState.animateScrollToItem(idx, (px * density).toInt())
                    else listState.scrollToItem(idx, (px * density).toInt())
                }
            }

            // Second half of the same fix: Compose's native "scroll the focused item into view" would
            // otherwise ALSO move this row the moment a cell inside it focuses — racing the animated
            // scroll above (which already computes the exact right target from real program data) on
            // the very row that just received focus, and being the one row where the janky "double
            // motion" was most visible. A no-op BringIntoViewSpec (never reports work left to do) mutes
            // that native pass everywhere in this row; touch-drag and D-pad focus jumps both still move
            // it, just through the one deliberate path above.
            @OptIn(ExperimentalFoundationApi::class)
            val noOpBringIntoView = remember {
                object : BringIntoViewSpec {
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
                }
            }
            @OptIn(ExperimentalFoundationApi::class)
            CompositionLocalProvider(LocalBringIntoViewSpec provides noOpBringIntoView) {
            LazyRow(
                state = listState,
                // The shared scrollableState drives scrolling — a row's own drag gesture would fight
                // the canonical viewportStartMinutes and desync from the others. No inter-item spacing
                // here (unlike the old spacedBy(2.dp)) — any visible gap must be its own Gap cell so it
                // counts towards scrollTarget's position math; an unaccounted-for 2dp per boundary would
                // silently drift over a row with hundreds of cells, the same class of bug as the gap fix.
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize().scrollable(scrollableState, Orientation.Horizontal),
            ) {
                itemsIndexed(cells, key = { i, cell ->
                    when (cell) { is GuideCell.Prog -> "${cell.program.channelId}-${cell.program.startMs}"; is GuideCell.Gap -> "gap-$i" }
                }) { _, cell ->
                    if (cell is GuideCell.Gap) {
                        Spacer(Modifier.width((cell.minutes * PX_PER_MINUTE).dp).fillMaxHeight())
                        return@itemsIndexed
                    }
                    val p = (cell as GuideCell.Prog).program
                    val isNow = nowMs in p.startMs until p.endMs
                    val cellWidthDp = guideCellMinutes(p) * PX_PER_MINUTE
                    // Bug fix: short programs (a real, common case — e.g. DR Ramasjang's ~15min
                    // segments) render as narrow cells by design (no width floor — see the comment
                    // above buildGuideCells' caller on why one cell must never be wider than its own
                    // duration*PX_PER_MINUTE). Neither Text had line/overflow limits, so on a narrow
                    // cell both the time range and the title wrapped onto several lines, breaking mid-
                    // word ("Gala"/"ktisk", "08:40"/"-08:5"/"0") instead of the "narrow, possibly
                    // textless sliver" already described (but not actually implemented) in the comment
                    // two screens up. Below TIME_LABEL_MIN_WIDTH_DP the time range (the less useful of
                    // the two — the ruler above already conveys roughly when a cell starts) is dropped
                    // entirely rather than wrapped or truncated into unreadable fragments; both texts
                    // are always capped to a single rendered line each with an ellipsis, never a wrap.
                    val showTimeLabel = cellWidthDp >= TIME_LABEL_MIN_WIDTH_DP
                    val showText = guideCellShowsTitle(cellWidthDp)
                    // User request: each cell is focusable/selectable again (selecting opens the
                    // details overlay for this specific program — see onProgramSelect). UP/DOWN is left to
                    // Compose's native focus search (the row's own scroll-into-view is muted above,
                    // onCellFocused's animated jump handles revealing the cell instead) — onCellFocused
                    // below is what keeps every OTHER row's viewport truthful about wherever focus lands.
                    // DEB-10017 (FR-4) — LEFT/RIGHT are not the search's any more: see moveTo above.
                    var pFocused by rememberFocusVisual()
                    val cellFR = remember { FocusRequester() }
                    DisposableEffect(p.startMs) {
                        cellFRs[p.startMs] = cellFR
                        onDispose { if (cellFRs[p.startMs] === cellFR) cellFRs.remove(p.startMs) }
                    }
                    var cellLeftPx by remember { mutableStateOf(0f) }
                    // DEB-11330 (FR-5) — on the TV a cell rests on `surfaceVariant` (`accentDim` while airing) and is the white face in focus, with its text and bar `faceInk`.
                    // Cells abut, so none grows.
                    val cellLook = rememberRowLook(pFocused, RoundedCornerShape(6.dp), colors, if (isNow) colors.accentDim else colors.surfaceVariant,
                        Modifier.background(if (isNow) colors.accentDim else colors.surfaceVariant, RoundedCornerShape(6.dp)).focusRing(pFocused, RoundedCornerShape(6.dp), colors.focusRing, 2.dp))
                    val onFace = cellLook.tv && pFocused
                    val startMinutes = remember(p.startMs, guideOriginMs) { (p.startMs - guideOriginMs) / 60_000f }
                    val endMinutes = remember(p.endMs, guideOriginMs) { (p.endMs - guideOriginMs) / 60_000f }
                    Box(
                        modifier = Modifier
                            .width(cellWidthDp.dp).fillMaxSize()
                            .then(cellLook.surface)
                            .focusRequester(cellFR)
                            .returnsHere(guideCellKey(p))
                            .dpadFocusable(
                                focusRequester = if (isNow) nowFR else null,
                                onFocused = { pFocused = true; onProgramFocused(p); onCellFocused(startMinutes, endMinutes) },
                                onBlurred = { pFocused = false; onProgramBlurred(p); leaves(guideCellKey(p)) },
                                onSelect = { onProgramSelect(p) },
                                onRight = { programs.firstOrNull { it.startMs > p.startMs }?.let { moveTo(it, guideCellKey(p)) } },
                                onLeft = {
                                    val previous = programs.lastOrNull { it.startMs < p.startMs }
                                    if (previous != null) moveTo(previous, guideCellKey(p))
                                    else { move.job?.cancel(); nameFR.tryRequestFocus() }
                                },
                            )
                            // R259 — where this cell's left edge sits in the row's viewport (negative = scrolled
                            // off to the left). Read in the layout phase only, below.
                            .onGloballyPositioned { cellLeftPx = it.positionInParent().x }
                            .padding(horizontal = if (cellWidthDp < 24f) 1.dp else 6.dp, vertical = 8.dp)
                            .then(cellLook.ink()),
                    ) {
                        // R259 — a programme that began before the visible window (DR2's 13:00–18:15 block at
                        // 16:20, stue TV 2026-09-17) drew as an UNTITLED slab: its label was at the cell's own
                        // start, hours off-screen. The label is pinned to the visible part of the cell, and
                        // measured against the width that is left, so the ellipsis is still honest.
                        Column(
                            Modifier.layout { measurable, constraints ->
                                val shift = guideLabelShiftPx(cellLeftPx, constraints.maxWidth, GUIDE_LABEL_MIN_WIDTH_DP.dp.roundToPx())
                                val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth - shift).coerceAtLeast(0)))
                                layout(placeable.width + shift, placeable.height) { placeable.place(shift, 0) }
                            },
                        ) {
                            if (showText) {
                                if (showTimeLabel) {
                                    Text(
                                        "${formatGuideTime(p.startMs)}–${formatGuideTime(p.endMs)}",
                                        color = colors.textDim, fontSize = if (tv) 12.sp else 10.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    p.name, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                    maxLines = if (showTimeLabel) 2 else 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isNow) {
                                val progress = ((nowMs - p.startMs).toFloat() / (p.endMs - p.startMs).toFloat()).coerceIn(0f, 1f)
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(3.dp).background(if (onFace) colors.faceInk.copy(alpha = 0.25f) else colors.progressBg, RoundedCornerShape(2.dp))) {
                                    Box(Modifier.fillMaxWidth(progress).height(3.dp).background(if (onFace) colors.faceInk else colors.progressFill, RoundedCornerShape(2.dp)))
                                }
                            }
                        }
                    }
                }
                // DEB-10017 (FR-5) — one screen of nothing after the guide's last hour, so no line is ever the one that
                // cannot be scrolled to where the others are: not at the far end, and not after the window has grown.
                item(key = "__tail") { Spacer(Modifier.fillParentMaxWidth().fillMaxHeight()) }
            }
            }
        }
    }
}

/**
 * User request — selecting a program cell opens this instead of tuning directly: title/time/channel
 * plus an explicit "Watch Live" action, so browsing the guide with the D-pad doesn't blow past a
 * program you meant to look at and immediately jump the channel. Back dismisses without tuning.
 */
@Composable
private fun ProgramDetailsOverlay(
    channel: LiveTvChannel,
    program: LiveTvGuideProgram,
    onWatchLive: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val watchLiveFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { watchLiveFR.requestFocus() } }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .dpadFocusable(onBack = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(480.dp)
                .background(colors.surface, RoundedCornerShape(16.dp))
                .padding(28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val logoUrl = channel.logoUrl
                if (!logoUrl.isNullOrBlank()) {
                    RemoteImage(
                        url = logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(28.dp).widthIn(max = 84.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("${channel.number}  ${channel.name}", color = colors.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(14.dp))
            Text(program.name, color = colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "${formatGuideTime(program.startMs)}–${formatGuideTime(program.endMs)}",
                color = colors.textDim, fontSize = 14.sp,
            )
            Spacer(Modifier.height(24.dp))
            var wlFocused by rememberFocusVisual()
            Box(
                modifier = Modifier
                    .background(if (wlFocused) colors.accent else colors.accentDim, RoundedCornerShape(10.dp))
                    .dpadFocusable(
                        focusRequester = watchLiveFR,
                        onFocused = { wlFocused = true }, onBlurred = { wlFocused = false },
                        onSelect = onWatchLive,
                    )
                    .padding(horizontal = 22.dp, vertical = 13.dp),
            ) {
                Text(
                    str("livetv.watch_live"),
                    color = if (wlFocused) colors.onAccent else colors.text,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// 48, not 120: at 120 a cell mostly scrolled off showed the MIDDLE of its title ("m den … gefamilie",
// stue TV 2026-09-17) because the shift stopped short of the visible edge.
private const val GUIDE_LABEL_MIN_WIDTH_DP = 48

/**
 * R259 — how far (px) a guide cell's label moves right so it stays inside the visible window.
 * [cellLeftPx] is the cell's left edge in the row viewport (negative once scrolled off-screen);
 * [innerWidthPx] the label's available width; the label never gets less than [minLabelPx] of room,
 * so a cell that is almost entirely gone keeps its label at its tail rather than squeezing it to nothing.
 */
internal fun guideLabelShiftPx(cellLeftPx: Float, innerWidthPx: Int, minLabelPx: Int): Int {
    if (cellLeftPx >= 0f) return 0
    val maxShift = (innerWidthPx - minLabelPx).coerceAtLeast(0)
    return (-cellLeftPx).toInt().coerceIn(0, maxShift)
}

internal const val GUIDE_SKELETON = "guide-skeleton"

/** DEB-5837 FR-2 — channel rows at the loaded row height (78 dp): a channel block, then programme blocks. */
@Composable
internal fun GuideLoadingRows() {
    val brush = dev.jellystructure.ravilo.ui.components.rememberShimmerBrush()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().testTag(GUIDE_SKELETON)) {
        val rows = maxOf(1, (maxHeight / 78.dp).toInt() + 1)
        Column(Modifier.fillMaxWidth().padding(top = RaviloDimens.appBarHeight)) {
            repeat(rows) {
                Row(Modifier.fillMaxWidth().height(78.dp).padding(horizontal = raviloHPad, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(120.dp).fillMaxHeight().skeleton(RoundedCornerShape(10.dp), brush))
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f).fillMaxHeight().skeleton(RoundedCornerShape(10.dp), brush))
                }
            }
        }
    }
}
