package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalGridColumns
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.LocalPortraitGridColumns
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.SeeAllTile
import dev.jellystructure.ravilo.ui.components.StaticContentRow
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TileVariant
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import dev.jellystructure.ravilo.ui.focus.resolveReturn
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.Row as FeedRow
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TimelineBands
import dev.jellystructure.shared.tv.TimelineOnThisDay
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOrder
import dev.jellystructure.shared.tv.TimelinePeople
import dev.jellystructure.shared.tv.offersSeeAll
import dev.jellystructure.shared.tv.PageBand
import dev.jellystructure.shared.tv.TimelineView
import dev.jellystructure.shared.tv.ViewerGroup
import dev.jellystructure.shared.tv.resolveTimelineView
import dev.jellystructure.shared.tv.runtimeParts
import dev.jellystructure.shared.tv.storedWithGroup
import dev.jellystructure.shared.tv.storedWithOrder
import dev.jellystructure.shared.tv.timelineCaption
import dev.jellystructure.shared.tv.timelinePageBands

internal const val TIMELINE_ORDER_TAG = "timeline-order"
internal const val TIMELINE_GROUP_TAG = "timeline-group"
internal const val TIMELINE_PEOPLE_TAG = "timeline-people"
internal const val TIMELINE_CLEAR_TAG = "timeline-clear"

private enum class TimelineControl { ORDER, GROUP, PEOPLE }

/** One line of a header control's list: [key] is what a pick means, [sub] the computed example under a Group value. */
private data class Choice(val key: String, val label: String, val sub: String? = null, val selected: Boolean = false, val person: Person? = null, val count: Int? = null)

/**
 * DEB-11098 (DEB-11072 FR-6, FR-7, FR-14, FR-15) — a Timeline collection's page, drawn in place of [ChannelScreen]'s rows when the
 * collection's layout is Timeline and its feed carries `timeline`. Order, Group and People change the page at once with no request;
 * Order and Group are kept per collection on this device ([TimelinePrefs]), People is not. The TV draws each band as a row; a phone, a
 * computer and the web draw one list of tile rows under headings that stay at the top while their band scrolls.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineBody(
    channel: Channel,
    feed: HomeFeed,
    timeline: TimelineFeed,
    store: ChannelStore,
    listState: LazyListState,
    /** Takes focus on the page's first tile. */
    firstTileFR: FocusRequester,
    /** The Order control; Down from the bar lands here. */
    headerFR: FocusRequester,
    barFR: FocusRequester,
    onItemSelect: (MediaCard) -> Unit,
    onSeeAll: (FeedRow) -> Unit,
) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val tv = isTvPlatform
    var stored by remember(channel.id) { mutableStateOf(TimelinePrefs.get(channel.id)) }
    val view = resolveTimelineView(stored, timeline)
    var picked by remember(channel.id) { mutableStateOf(emptySet<String>()) }
    var open by remember { mutableStateOf<TimelineControl?>(null) }
    val peopleOffered = timeline.people.isNotEmpty()

    val noPeople = str("tl.no_people")
    val bands = remember(timeline, picked, view, lang, channel.name, noPeople) {
        timelinePageBands(timeline.items, timeline.people, picked, view, lang, channel.name, noPeople)
    }
    // FR-9 — On this day: after Continue watching, unaffected by Order and Group, drawn only when it holds a video. A People pick narrows it as it narrows the page.
    val onThisDayTitle = str("tl.on_this_day")
    val onThisDay = remember(timeline, picked) { TimelineOnThisDay.band(TimelinePeople.filter(timeline.items, picked), TimelineOnThisDay.today()) }
    val yearsAgoOf = onThisDay.associate { it.card.id to it.yearsAgo }
    val yearsAgo = str("tl.years_ago", mapOf("n" to "{n}")); val oneYearAgo = str("tl.one_year_ago")
    val shelf = remember(onThisDay, bands, onThisDayTitle) {
        if (onThisDay.isEmpty()) bands
        else listOf(PageBand(TimelineOnThisDay.ID, onThisDayTitle, null, false, onThisDay.map { it.card })) + bands
    }
    val continueRow = remember(feed) { feed.rows.firstOrNull { it.kind == RowKind.CONTINUE && it.items.isNotEmpty() } }
    val oneVideo = str("tl.one_video"); val nVideos = str("tl.n_videos", mapOf("n" to "{n}"))
    val months = str("tl.months").split(',')
    val undated = str("tl.undated")
    val runtimeMin = str("tl.min", mapOf("m" to "{m}")); val runtimeH = str("tl.h", mapOf("h" to "{h}")); val runtimeHMin = str("tl.h_min", mapOf("h" to "{h}", "m" to "{m}"))
    fun caption(c: MediaCard): String {
        val p = runtimeParts(c.runtimeSeconds)
        val rt = p?.let { (h, m) ->
            when { h == 0 -> runtimeMin.replace("{m}", "$m"); m == 0 -> runtimeH.replace("{h}", "$h"); else -> runtimeHMin.replace("{h}", "$h").replace("{m}", "$m") }
        }
        return timelineCaption(c, months, undated, rt)
    }

    // The row order the Back-return resolves against: Continue watching, then the bands.
    val rowOrder = remember(continueRow, shelf) {
        listOfNotNull(continueRow?.let { it.id to it.items.map { c -> c.id } }) + shelf.map { it.id to it.cards.map { c -> c.id } }
    }
    var pendingRestore by remember {
        val rk = store.focusRowKey; val ik = store.focusItemKey
        mutableStateOf(if (!tv || rk == null || ik == null) null else resolveReturn(rowOrder, rk, ik, store.focusRowIndex, store.focusItemIndex))
    }
    val hasTile = shelf.isNotEmpty() || continueRow != null
    LaunchedEffect(Unit) {
        store.focusRowKey = null; store.focusItemKey = null
        if (!tv) return@LaunchedEffect
        val target = pendingRestore
        if (target != null) {
            withFrameNanos { }
            val idx = rowOrder.indexOfFirst { it.first == target.rowKey }
            if (idx >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.key == target.rowKey }) runCatching { listState.scrollToItem(1 + idx) }
            kotlinx.coroutines.delay(1_000)
            if (pendingRestore == target) pendingRestore = null
            return@LaunchedEffect
        }
        // FR-7 — the first tile: Continue watching, then the first band; the header's control when there is none.
        if (!(hasTile && firstTileFR.requestFocusAwaiting()) && !headerFR.requestFocusAwaiting(maxFrames = 5)) runCatching { barFR.requestFocus() }
    }

    // Focus returns to the control that opened a list.
    val orderFR = headerFR
    val groupFR = remember { FocusRequester() }
    val peopleFR = remember { FocusRequester() }
    val clearFR = remember { FocusRequester() }
    var lastOpened by remember { mutableStateOf<TimelineControl?>(null) }
    LaunchedEffect(open) {
        if (open == null) {
            when (lastOpened) {
                TimelineControl.ORDER -> orderFR; TimelineControl.GROUP -> groupFR; TimelineControl.PEOPLE -> peopleFR; null -> null
            }?.let { withFrameNanos { }; runCatching { it.requestFocus() } }
        } else lastOpened = open
    }

    fun setOrder(o: TimelineOrder) { val s = storedWithOrder(stored, o); stored = s; TimelinePrefs.set(channel.id, s) }
    fun setGroup(g: ViewerGroup) { val s = storedWithGroup(stored, g); stored = s; TimelinePrefs.set(channel.id, s) }

    val rowGap = raviloRowGap
    val tileRowVariant = TileVariant.LANDSCAPE
    val browseCols = if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current
    val cols = (browseCols * 2 / 3).coerceAtLeast(2)

    @Composable
    fun TileFor(band: PageBand, card: MediaCard, fr: FocusRequester?, onSelect: () -> Unit) {
        val ago = if (band.id == TimelineOnThisDay.ID) yearsAgoOf[card.id] else null
        Tile(
            title = card.title,
            subtitle = if (ago == null) caption(card) else if (ago == 1) oneYearAgo else yearsAgo.replace("{n}", "$ago"),
            posterUrl = card.backdropUrl ?: card.posterUrl,
            variant = tileRowVariant,
            progressPct = card.progressPct ?: 0f,
            watched = card.watched,
            downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),
            focusRequester = fr,
            onSelect = onSelect,
        )
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 60.dp, bottom = 240.dp),
        ) {
            item(key = "timeline-header") {
                TimelineHeader(
                    title = channel.name, tv = tv, view = view, picked = picked, people = timeline.people, peopleOffered = peopleOffered,
                    orderFR = orderFR, groupFR = groupFR, peopleFR = peopleFR, clearFR = clearFR, barFR = barFR,
                    downFR = if (hasTile) firstTileFR else null,
                    onOpen = { open = it }, onClear = { picked = emptySet() },
                )
            }
            if (continueRow != null) {
                item(key = continueRow.id) {
                    Spacer(Modifier.height(rowGap))
                    StaticContentRow(
                        title = continueRow.title, items = continueRow.items, itemKey = { it.id },
                        trailingItem = if (continueRow.offersSeeAll()) ({
                            SeeAllTile(count = continueRow.seedTotalCount ?: continueRow.items.size, variant = tileRowVariant, onSelect = { onSeeAll(continueRow) })
                        }) else null,
                        rowFocusRequester = firstTileFR,
                        restoreItemKey = pendingRestore?.takeIf { it.rowKey == continueRow.id }?.itemKey, onRestored = { pendingRestore = null },
                    ) { idx, card, fr ->
                        Tile(
                            title = card.title, subtitle = card.nextUpLabel, posterUrl = card.backdropUrl ?: card.posterUrl, variant = TileVariant.LANDSCAPE,
                            progressPct = card.progressPct ?: 0f, watched = card.watched,
                            focusRequester = fr,
                            onSelect = { store.rememberReturn(continueRow.id, card.id, 0, idx); onItemSelect(card) },
                        )
                    }
                }
            }
            if (bands.isEmpty()) {
                item(key = "timeline-nomatch") {
                    Text(
                        str("tl.nomatch"), color = colors.textSecondary, fontSize = 16.sp, fontFamily = Sora,
                        modifier = Modifier.testTag("timeline-nomatch").padding(horizontal = raviloHPad, vertical = 24.dp),
                    )
                }
            }
            val firstBandIsFirstTile = continueRow == null
            shelf.forEachIndexed { bi, band ->
                val heading = bandHeading(band, oneVideo, nVideos)
                if (tv) {
                    item(key = band.id) {
                        Spacer(Modifier.height(rowGap))
                        val rowIndex = bi + (if (continueRow != null) 1 else 0)
                        StaticContentRow(
                            title = heading, items = band.cards, itemKey = { it.id },
                            titleAccessory = band.person?.let { p -> { TimelineFace(p, 20.dp) } },
                            rowFocusRequester = if (firstBandIsFirstTile && bi == 0) firstTileFR else null,
                            restoreItemKey = pendingRestore?.takeIf { it.rowKey == band.id }?.itemKey, onRestored = { pendingRestore = null },
                        ) { idx, card, fr ->
                            TileFor(band, card, fr) {
                                store.rememberReturn(band.id, card.id, rowIndex, idx); onItemSelect(card)
                            }
                        }
                    }
                } else {
                    stickyHeader(key = "h:${band.id}") {
                        Box(Modifier.fillMaxWidth().background(colors.background).padding(horizontal = raviloHPad).padding(top = 14.dp, bottom = 8.dp)) {
                            BandHeading(band, heading)
                        }
                    }
                    val chunks = band.cards.chunked(cols)
                    items(chunks.size, key = { "r:${band.id}:$it" }) { ri ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = raviloHPad).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            chunks[ri].forEachIndexed { ci, card ->
                                Box(Modifier.weight(1f)) {
                                    TileFor(band, card, if (firstBandIsFirstTile && bi == 0 && ri == 0 && ci == 0) firstTileFR else null) { onItemSelect(card) }
                                }
                            }
                            repeat(cols - chunks[ri].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        val which = open
        if (which != null) {
            val choices = when (which) {
                TimelineControl.ORDER -> listOf(
                    Choice("NEWEST", str("browse.sort.newest"), selected = view.order == TimelineOrder.NEWEST),
                    Choice("OLDEST", str("browse.sort.oldest"), selected = view.order == TimelineOrder.OLDEST),
                )
                TimelineControl.GROUP -> groupChoices(timeline, view, lang, peopleOffered)
                TimelineControl.PEOPLE -> {
                    val counts = remember(timeline) { TimelinePeople.counts(timeline.items) }
                    timeline.people.map { p -> Choice(p.id, p.name, selected = p.id in picked, person = p, count = counts[p.id] ?: 0) }
                }
            }
            if (which == TimelineControl.PEOPLE && LocalPortrait.current && !tv) {
                // FR-14 (amendment 2026-12-28) — on a phone the People list is the handset's bottom sheet; a tap toggles, dismissing keeps the picks.
                dev.jellystructure.ravilo.ui.PlatformBackHandler(enabled = true) { open = null }
                HandsetSheet(visible = true, onDismiss = { open = null }) {
                    Column(Modifier.testTag("timeline-list").fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
                        Text(str("tl.people"), color = RaviloTheme.colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                        choices.forEach { c ->
                            val n = c.count ?: 0
                            PhoneSheetRow(
                                c.label, "timeline-person-${c.key}",
                                secondary = if (n == 1) oneVideo else nVideos.replace("{n}", "$n"),
                                marked = c.selected,
                                glyph = c.person?.let { p -> { TimelineFace(p, 32.dp) } },
                            ) { picked = if (c.key in picked) picked - c.key else picked + c.key }
                        }
                    }
                }
            } else TimelineChoiceList(
                modifier = Modifier.align(Alignment.TopStart).padding(start = raviloHPad, top = 130.dp),
                choices = choices,
                onPick = { key ->
                    when (which) {
                        TimelineControl.ORDER -> { setOrder(TimelineOrder.valueOf(key)); open = null }
                        TimelineControl.GROUP -> { setGroup(ViewerGroup.valueOf(key)); open = null }
                        TimelineControl.PEOPLE -> picked = if (key in picked) picked - key else picked + key
                    }
                },
                onClose = { open = null },
            )
        }
    }
}

private fun bandHeading(band: PageBand, oneVideo: String, nVideos: String): String {
    val n = band.cards.size
    return "${band.label.orEmpty()} · ${if (n == 1) oneVideo else nVideos.replace("{n}", "$n")}"
}

@Composable
private fun BandHeading(band: PageBand, heading: String) {
    val colors = RaviloTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        band.person?.let { TimelineFace(it, 24.dp); Spacer(Modifier.width(10.dp)) }
        Text(heading, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** FR-7 — each Group value but None shows, under its name, the label the newest dated video would get under it. Computed, so it adds no string. */
@Composable
private fun groupChoices(timeline: TimelineFeed, view: TimelineView, lang: String, peopleOffered: Boolean): List<Choice> {
    fun example(g: TimelineGroup): String? =
        TimelineBands.bands(timeline.items, TimelineOrder.NEWEST, g).firstOrNull { !it.undated }?.let { TimelineBands.label(it, g, lang) }
    val out = mutableListOf(
        Choice("YEAR", str("tl.group.year"), example(TimelineGroup.YEAR), view.group == ViewerGroup.YEAR),
        Choice("FIVE_YEARS", str("tl.group.5y"), example(TimelineGroup.FIVE_YEARS), view.group == ViewerGroup.FIVE_YEARS),
        Choice("DECADE", str("tl.group.decade"), example(TimelineGroup.DECADE), view.group == ViewerGroup.DECADE),
    )
    if (peopleOffered) out.add(Choice("PEOPLE", str("tl.people"), timeline.people.first().name, view.group == ViewerGroup.PEOPLE))
    out.add(Choice("NONE", str("tl.group.none"), null, view.group == ViewerGroup.NONE))
    return out
}

@Composable
private fun TimelineHeader(
    title: String, tv: Boolean, view: TimelineView, picked: Set<String>, people: List<Person>, peopleOffered: Boolean,
    orderFR: FocusRequester, groupFR: FocusRequester, peopleFR: FocusRequester, clearFR: FocusRequester, barFR: FocusRequester,
    downFR: FocusRequester?, onOpen: (TimelineControl) -> Unit, onClear: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val orderLabel = str(if (view.order == TimelineOrder.NEWEST) "browse.sort.newest" else "browse.sort.oldest")
    val groupLabel = when (view.group) {
        ViewerGroup.YEAR -> str("tl.group.year"); ViewerGroup.FIVE_YEARS -> str("tl.group.5y"); ViewerGroup.DECADE -> str("tl.group.decade")
        ViewerGroup.PEOPLE -> str("tl.people"); ViewerGroup.NONE -> str("tl.group.none")
    }
    val pickedPeople = people.filter { it.id in picked }
    val peopleLabel = TimelinePeople.summary(pickedPeople.map { it.name }) ?: str("tl.people")
    val up = { runCatching { barFR.requestFocus() }; Unit }
    val down = { runCatching { downFR?.requestFocus() }; Unit }
    Column(Modifier.fillMaxWidth().padding(horizontal = raviloHPad)) {
        Text(title, color = colors.text, fontSize = if (tv) 28.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderChip(orderLabel, TIMELINE_ORDER_TAG, orderFR, onUp = up, onDown = down) { onOpen(TimelineControl.ORDER) }
            HeaderChip(groupLabel, TIMELINE_GROUP_TAG, groupFR, onUp = up, onDown = down) { onOpen(TimelineControl.GROUP) }
            if (peopleOffered) {
                HeaderChip(peopleLabel, TIMELINE_PEOPLE_TAG, peopleFR, onUp = up, onDown = down, faces = pickedPeople.take(4)) { onOpen(TimelineControl.PEOPLE) }
                if (picked.isNotEmpty()) HeaderChip(str("tl.clear"), TIMELINE_CLEAR_TAG, clearFR, onUp = up, onDown = down, onSelect = onClear)
            }
        }
    }
}

@Composable
private fun HeaderChip(
    label: String, tag: String, fr: FocusRequester, onUp: () -> Unit, onDown: () -> Unit,
    faces: List<Person> = emptyList(), onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .testTag(tag)
            .background(colors.surfaceVariant, shape)
            .focusRing(focused, shape, colors.focusRing, 2.dp)
            .dpadFocusable(focusRequester = fr, onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onSelect, onUp = onUp, onDown = onDown)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        faces.forEach { TimelineFace(it, 20.dp); Spacer(Modifier.width(4.dp)) }
        Text(label, color = if (focused) colors.text else colors.textSecondary, fontSize = 14.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** FR-14, FR-15 — a person as a small circle: their photo, or their initial while there is none. */
@Composable
private fun TimelineFace(person: Person, size: Dp) {
    val colors = RaviloTheme.colors
    Box(Modifier.size(size).clip(CircleShape).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
        val url = person.imageUrl
        if (url != null) RemoteImage(url = url, contentDescription = null, modifier = Modifier.size(size))
        else Text(person.name.trim().take(1).uppercase(), color = colors.textSecondary, fontSize = (size.value * 0.5f).sp, fontFamily = Sora)
    }
}

/**
 * FR-7 / FR-14 — the list a header control opens, the same rows and ink as Browse's sort and facet lists
 * ([popoverRowInk]). It opens with focus on its first row; OK picks, Back closes.
 */
@Composable
private fun TimelineChoiceList(modifier: Modifier, choices: List<Choice>, onPick: (String) -> Unit, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    val firstFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFR.requestFocusAwaiting() }
    Box(modifier.widthIn(min = 260.dp, max = 380.dp).testTag("timeline-list").dpadFocusable(onBack = onClose)) {
        Column(Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp)) {
            LazyColumn(Modifier.height((choices.size.coerceAtMost(6) * 52).dp)) {
                items(choices.size, key = { choices[it].key }) { i ->
                    val c = choices[i]
                    var focused by rememberFocusVisual()
                    val ink = rememberPopoverRowInk(focused)
                    Row(
                        Modifier.fillMaxWidth().background(ink.fill, RoundedCornerShape(8.dp))
                            .dpadFocusable(
                                focusRequester = if (i == 0) firstFR else null,
                                onFocused = { focused = true }, onBlurred = { focused = false },
                                onSelect = { onPick(c.key) }, onLeft = onClose, onRight = onClose, onBack = onClose,
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(18.dp)) { if (c.selected) CheckGlyph(ink.mark, 14.dp) }
                        c.person?.let { TimelineFace(it, 28.dp); Spacer(Modifier.width(10.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(c.label, color = ink.label, fontSize = 14.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            c.sub?.let { Text(it, color = ink.quiet, fontSize = 12.sp, fontFamily = Sora, maxLines = 1) }
                        }
                        c.count?.let { Text("$it", color = ink.count, fontSize = 13.sp, fontFamily = Sora) }
                    }
                }
            }
        }
    }
}
