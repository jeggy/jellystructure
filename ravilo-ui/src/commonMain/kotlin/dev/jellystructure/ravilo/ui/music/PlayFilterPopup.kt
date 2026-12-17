package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.jellystructure.ravilo.ui.components.AppCommand
import dev.jellystructure.ravilo.ui.components.AppCommands
import dev.jellystructure.ravilo.ui.components.MusicGlyph
import dev.jellystructure.ravilo.ui.components.MusicIcon
import dev.jellystructure.ravilo.ui.components.handCursor
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.screens.HandsetSheet
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.ravilo.ui.theme.isDesktopLayout
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicSelection
import dev.jellystructure.shared.tv.MusicTrackItem

/*
 * DEB-8577 (FR-3, FR-6, FR-7) — the *choose songs* popup. On the phone it is [HandsetSheet]'s bottom sheet, with only the type list
 * scrolling, so the count line and the button stay in sight. On the desktop it is a 320 dp popover under the control it was opened
 * from. The body is the same in both and has no state of its own: the caller holds the ticks and what the button does.
 */

/** The desktop popover's width (design round DEB-8580, `.dx-pam`). */
private val POPOVER_WIDTH = 320.dp

/** What the popup draws: [rows] is null while the row's request runs (FR-3, *Loading*). */
internal class PlayFilterView(
    val heading: String,
    val subtitle: String,
    val rows: List<PlayFilterRow>?,
    val unticked: Set<String>,
    /** The songs the ticks leave of the [total] the row plays. */
    val playing: Int,
    val total: Int,
    val verb: String,
)

/** FR-3 — the count line: `38 of 52 songs`, or *Nothing left to play* when the ticks leave no song. */
@Composable
internal fun playFilterCountLine(playing: Int, total: Int): String =
    if (playing == 0) str("music.filter.empty") else str("music.filter.count", mapOf("n" to playing.toString(), "m" to total.toString()))

/** The popup, as a sheet on the phone and as a popover anchored under its parent on the desktop. */
@Composable
internal fun PlayFilterPopup(visible: Boolean, view: PlayFilterView, onToggle: (String) -> Unit, onPlay: () -> Unit, onDismiss: () -> Unit) {
    if (!isDesktopLayout) {
        HandsetSheet(visible = visible, onDismiss = onDismiss) { PlayFilterBody(view, onToggle, onPlay, desk = false, firstFocus = null) }
        return
    }
    if (!visible) return
    val colors = RaviloTheme.colors
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val position = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
                IntOffset(
                    anchorBounds.left.coerceAtMost(windowSize.width - popupContentSize.width).coerceAtLeast(0),
                    (anchorBounds.bottom + gap).coerceAtMost(windowSize.height - popupContentSize.height).coerceAtLeast(0),
                )
        }
    }
    val firstFocus = remember { FocusRequester() }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(12.dp)
        Column(
            Modifier.width(POPOVER_WIDTH).heightIn(max = 560.dp).shadow(24.dp, shape).clip(shape)
                .background(colors.surface).border(1.dp, colors.fg.copy(alpha = 0.10f), shape)
                // FR-7 — Escape closes; Space plays or pauses whatever plays (R337 FR-R337-10) and never toggles a row.
                .onPreviewKeyEvent { e ->
                    when {
                        e.key == Key.Escape && e.type == KeyEventType.KeyDown -> { onDismiss(); true }
                        e.key == Key.Escape -> true
                        e.key == Key.Spacebar -> { if (e.type == KeyEventType.KeyDown) AppCommands.send(AppCommand.PLAY_PAUSE); true }
                        else -> false
                    }
                }
                .testTag("filter-popup"),
        ) { PlayFilterBody(view, onToggle, onPlay, desk = true, firstFocus = firstFocus) }
    }
}

@Composable
internal fun PlayFilterBody(view: PlayFilterView, onToggle: (String) -> Unit, onPlay: () -> Unit, desk: Boolean, firstFocus: FocusRequester?) {
    val colors = RaviloTheme.colors
    val line = colors.fg.copy(alpha = 0.10f)
    val pad = if (desk) 14.dp else 20.dp
    val rows = view.rows
    // The first row has the focus when the popover opens, so Tab and Return work at once; with no row yet, the button has nothing to take.
    LaunchedEffect(rows != null) { if (rows != null && firstFocus != null) runCatching { firstFocus.requestFocus() } }

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = pad).padding(top = if (desk) 12.dp else 4.dp, bottom = if (desk) 8.dp else 12.dp)) {
            Text(view.heading, color = colors.text, fontSize = if (desk) 14.sp else 16.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("filter-heading"))
            Text(view.subtitle, color = colors.textSecondary, fontSize = if (desk) 12.sp else 13.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        if (rows == null) {
            Box(Modifier.fillMaxWidth().height(if (desk) 96.dp else 140.dp).testTag("filter-loading"), contentAlignment = Alignment.Center) { Pulse(colors.accentSecondary) }
        } else {
            // Only the list scrolls (design round § 2.3): the heading, the count line and the button stay where they are.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                rows.forEachIndexed { i, row ->
                    FilterRow(row, ticked = row.key !in view.unticked, desk = desk, focus = if (i == 0) firstFocus else null, onToggle = { onToggle(row.key) })
                    // One hairline between rows, and the one under *No version* is the group break.
                    if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(line))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            Text(playFilterCountLine(view.playing, view.total), color = colors.textSecondary, fontSize = if (desk) 12.5.sp else 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
                modifier = Modifier.padding(horizontal = pad, vertical = if (desk) 10.dp else 14.dp).testTag("filter-count"))
        }
        Box(Modifier.padding(start = if (desk) 10.dp else 20.dp, end = if (desk) 10.dp else 20.dp, top = if (rows == null) 12.dp else 0.dp, bottom = if (desk) 10.dp else 18.dp)) {
            FilterButton(view.verb, enabled = rows != null && view.playing > 0, desk = desk, onClick = onPlay)
        }
    }
}

/** One type row (FR-3.2, FR-3.3): the chip as the song rows draw it, how many songs have it, and the checkbox at the trailing end. A tap anywhere toggles. */
@Composable
private fun FilterRow(row: PlayFilterRow, ticked: Boolean, desk: Boolean, focus: FocusRequester?, onToggle: () -> Unit) {
    val colors = RaviloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // The desktop's keyboard-focus colour is the shell's `accent-2` outline, inset so a popover's clip never cuts it (design round § 9.3).
    val ring = colors.accentSecondary
    Row(
        Modifier.fillMaxWidth().height(if (desk) 36.dp else 56.dp)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .handCursor()
            .toggleable(value = ticked, interactionSource = source, indication = null, role = Role.Checkbox, onValueChange = { onToggle() })
            .drawBehind {
                if (focused) {
                    val w = 2.dp.toPx()
                    drawRect(ring, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
            }
            .padding(horizontal = if (desk) 14.dp else 20.dp)
            .testTag("filter-row-" + row.key),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.key == PLAY_FILTER_NONE) {
            // *No version* is words, not a chip: it is not a version (D8).
            Text(str("ver.none"), color = colors.text, fontSize = if (desk) 13.5.sp else 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
        } else {
            VersionChips(listOf(row.key), fold = Int.MAX_VALUE, large = !desk)
        }
        Spacer(Modifier.width(10.dp))
        Text(songsCount(row.count), color = colors.textDim, fontSize = if (desk) 12.5.sp else 13.5.sp, fontFamily = Sora, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Checkbox(ticked)
    }
}

/** The round's checkbox: 22 dp, 6 dp corners, filled with the accent when ticked and outlined in `textDim` when not. The chip is never dimmed. */
@Composable
private fun Checkbox(ticked: Boolean) {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(22.dp).clip(shape)
            .then(if (ticked) Modifier.background(colors.accent) else Modifier.border(1.5.dp, colors.textDim, shape)),
        contentAlignment = Alignment.Center,
    ) { if (ticked) MusicGlyph(MusicIcon.CHECK, colors.onAccent, 14.dp) }
}

/** The popup's one button: *Play* or *Shuffle*, the accent gradient, dead while it has nothing to play. */
@Composable
private fun FilterButton(label: String, enabled: Boolean, desk: Boolean, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (desk) 10.dp else 24.dp)
    val ring = colors.accentSecondary
    Box(
        Modifier.fillMaxWidth().height(if (desk) 34.dp else 48.dp).clip(shape)
            .background(if (enabled) colors.accentGradient else androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.fg.copy(alpha = 0.10f), colors.fg.copy(alpha = 0.10f))), shape)
            .handCursor()
            .clickable(enabled = enabled, interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .drawBehind {
                if (focused) {
                    val w = 2.dp.toPx()
                    drawRoundRect(ring, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
            }
            .semantics { if (!enabled) disabled() }
            .testTag("filter-button"),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) colors.onAccent else colors.textDim, fontSize = if (desk) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
    }
}

/** FR-1 — the ⋯ at a menu row's trailing end: a 48 × 52 dp target behind the 1 px hairline the *Play all | ▾* split already draws (design pick C2). Its name is read with the row's [label]. */
@Composable
internal fun FilterDots(label: String, desk: Boolean, tag: String, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val ring = colors.accentSecondary
    val name = str("music.filter.open") + ", " + label
    Row(Modifier.height(if (desk) 42.dp else 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(1.dp).height(if (desk) 22.dp else 28.dp).background(colors.fg.copy(alpha = 0.14f)))
        Box(
            Modifier.width(if (desk) 40.dp else 48.dp).height(if (desk) 42.dp else 52.dp)
                .handCursor()
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
                .drawBehind {
                    if (focused) {
                        val w = 2.dp.toPx()
                        drawRoundRect(ring, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                    }
                }
                .semantics { contentDescription = name }
                .testTag(tag),
            contentAlignment = Alignment.Center,
        ) { MusicGlyph(MusicIcon.MORE, colors.textDim, if (desk) 16.dp else 20.dp) }
    }
}

/** One opening of the artist page's popup: a new instance each time, so a reopened popup starts again from the remembered ticks and asks again. */
internal class ArtistPick(val order: ArtistPlayOrder)

/** The label a row carries in the ▾ menu and over the popup (FR-1, FR-3.1). */
internal fun artistOrderLabelKey(order: ArtistPlayOrder): String = when (order) {
    ArtistPlayOrder.NEWEST -> "browse.sort.newest"
    ArtistPlayOrder.OLDEST -> "browse.sort.oldest"
    ArtistPlayOrder.MOST_PLAYED -> "music.sort_played"
    ArtistPlayOrder.SHUFFLE -> "music.shuffle"
}

/**
 * DEB-8599 (FR-2, FR-3, FR-5, FR-6) — the artist page's popup for one ▾ row. The row's songs are what a plain tap on it plays:
 * the selection route's answer for *Newest* and *Oldest* (the popup opens at once and shows the wait; a failure is the row's own
 * toast and closes it), `topTracks` for the others. The ticks start from this artist's remembered choice; they are written back
 * only when the button is pressed, and dismissing stores nothing.
 */
@Composable
internal fun ArtistFilterPopup(
    pick: ArtistPick?, playAll: PlayAll, artistId: String, artistName: String, context: MusicContext, topTracks: List<MusicTrackItem>,
    memory: PlayFilterMemory, onClose: () -> Unit,
) {
    // The last opening is kept while the sheet slides out, so it does not flash its loading state on the way down.
    val held = remember { mutableStateOf<ArtistPick?>(null) }
    SideEffect { if (pick != null) held.value = pick }
    val p = pick ?: held.value ?: return
    val page = "artist:$artistId"
    val lang = dev.jellystructure.ravilo.ui.i18n.LocalLang.current
    val failText = str("music.fail_t")
    var set by remember(p) { mutableStateOf<MusicSelection?>(null) }
    var unticked by remember(p) { mutableStateOf(memory.read(page)) }
    LaunchedEffect(p) {
        val answer = playAll.artistSet(p.order, artistId, topTracks)
        if (answer == null) { MusicToasts.show(failText); onClose() } else set = answer
    }
    val songs = set?.tracks
    val rows = remember(set) { songs?.let { playFilterRows(it) } }
    val kept = remember(set, unticked) { songs?.let { playFilter(it, unticked) } }
    val view = PlayFilterView(
        heading = str(artistOrderLabelKey(p.order)), subtitle = artistName, rows = rows, unticked = unticked,
        playing = kept?.size ?: 0, total = songs?.size ?: 0,
        verb = str(if (p.order == ArtistPlayOrder.SHUFFLE) "music.shuffle" else "music.play"),
    )
    PlayFilterPopup(
        visible = pick != null, view = view,
        onToggle = { key -> unticked = if (key in unticked) unticked - key else unticked + key },
        onPlay = {
            val a = set
            if (a != null && kept != null && kept.isNotEmpty()) {
                memory.write(page, unticked)
                onClose()
                playAll.playArtistSet(p.order, kept, context)
                if (a.capped) MusicToasts.show(dev.jellystructure.ravilo.ui.i18n.t("music.selection_capped", lang, mapOf("shown" to groupedCount(kept.size, lang), "total" to groupedCount(a.total, lang))))
            }
        },
        onDismiss = onClose,
    )
}

/** One opening of the album page's popup: a new instance each time, as [ArtistPick] is. */
internal class AlbumPick(val row: AlbumPlayRow)

/** The label a row carries in the album's ▾ menu and over the popup (FR-1, FR-3.1). */
internal fun albumRowLabelKey(row: AlbumPlayRow): String = when (row) {
    AlbumPlayRow.PLAY -> "ed.play_album"
    AlbumPlayRow.SHUFFLE -> "music.shuffle"
    AlbumPlayRow.PLAY_OFFICIAL -> "ed.play_no_extras"
    AlbumPlayRow.SHUFFLE_OFFICIAL -> "ed.shuffle_no_extras"
}

/**
 * DEB-8600 (DEB-8577 FR-2, FR-3, FR-5, FR-6) — the album page's popup for one ▾ row. The row's songs are what a plain tap on it plays,
 * [albumPlayFor]'s queue, so the popup has no request and no wait. The ticks start from this album's remembered choice (`album:<id>`);
 * the button writes them back and plays the filtered queue as [playRow] does, and dismissing stores nothing.
 */
@Composable
internal fun AlbumFilterPopup(
    pick: AlbumPick?, detail: MusicAlbumDetail, context: MusicContext, memory: PlayFilterMemory,
    onPlayQueue: PlayQueueFn, onClose: () -> Unit,
) {
    // The last opening is kept while the sheet slides out, so its rows do not vanish on the way down.
    val held = remember { mutableStateOf<AlbumPick?>(null) }
    SideEffect { if (pick != null) held.value = pick }
    val p = pick ?: held.value ?: return
    val page = "album:${detail.album.id}"
    val (songs, shuffle) = remember(p, detail) { albumPlayFor(detail, p.row) }
    var unticked by remember(p) { mutableStateOf(memory.read(page)) }
    val rows = remember(songs) { playFilterRows(songs) }
    val kept = remember(songs, unticked) { playFilter(songs, unticked) }
    val view = PlayFilterView(
        heading = str(albumRowLabelKey(p.row)), subtitle = detail.album.title, rows = rows, unticked = unticked,
        playing = kept.size, total = songs.size, verb = str(if (shuffle) "music.shuffle" else "music.play"),
    )
    PlayFilterPopup(
        visible = pick != null, view = view,
        onToggle = { key -> unticked = if (key in unticked) unticked - key else unticked + key },
        onPlay = {
            if (kept.isNotEmpty()) {
                memory.write(page, unticked)
                onClose()
                onPlayQueue(kept, if (shuffle) kept.indices.random() else 0, context, shuffle)
            }
        },
        onDismiss = onClose,
    )
}
