package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.components.DescriptionText
import dev.jellystructure.ravilo.ui.components.WaitIndicator
import dev.jellystructure.ravilo.ui.components.WaitSize
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.components.ArrowRow
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import dev.jellystructure.ravilo.ui.theme.accentGradient
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.ChevronGlyph
import dev.jellystructure.ravilo.ui.components.GlyphDirection
import dev.jellystructure.ravilo.ui.components.MusicGlyph
import dev.jellystructure.ravilo.ui.components.MusicIcon
import dev.jellystructure.ravilo.ui.i18n.str

import androidx.compose.foundation.layout.heightIn
import dev.jellystructure.ravilo.ui.screens.HandsetSheet
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.LocalRaviloSkin
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicArtistDetail
import dev.jellystructure.shared.tv.MusicList
import dev.jellystructure.shared.tv.MusicTrackItem
import dev.jellystructure.shared.tv.MusicVideoCard
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/** The floating Back on a detail page (the bar is hidden there, R278's rule). On the desktop the page has its toolbar (R337). */
@Composable
internal fun DetailBack(onBack: () -> Unit, title: String? = null) {
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) { dev.jellystructure.ravilo.ui.components.AppBar(title = title); return }
    Box(
        Modifier.padding(start = 10.dp, top = 10.dp).size(42.dp).clip(CircleShape).background(Color.Black.copy(0.45f)).tap(onBack),
        contentAlignment = Alignment.Center,
    ) { ChevronGlyph(GlyphDirection.LEFT, Color.White, 18.dp, description = str("music.close")) }
}

/** FR-R321-7 — the cover's colour tints the ground below (Aurora/Midnight); Noir keeps it flat. */
@Composable
private fun groundTint(): Brush {
    val colors = RaviloTheme.colors
    val noir = LocalRaviloSkin.current == Skin.NOIR
    return if (noir) Brush.verticalGradient(listOf(colors.background, colors.background))
    else Brush.verticalGradient(listOf(colors.accentDim.copy(alpha = 0.55f), colors.background))
}

// ── Album (FR-R321-7; R373 — the official album, its extras, its singles and B-sides) ──

/** R373 — how the album page starts playback; tests catch it here so no engine runs. */
typealias PlayQueueFn = (tracks: List<MusicTrackItem>, startIndex: Int, context: MusicContext, shuffle: Boolean) -> Unit

@Composable
fun MusicAlbumScreen(
    loader: MusicLoader<MusicAlbumDetail>,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onTrackMore: (MusicTrackItem) -> Unit,
    onPlayQueue: PlayQueueFn = { l, i, c, s -> MusicPlayback.playQueue(l, i, c, shuffle = s) },
    /** DEB-8600 — where the *choose songs* ticks are remembered (`album:<id>`); the device's store unless a test supplies its own. */
    filterMemory: PlayFilterMemory = PlayFilterMemory.Default,
) {
    val colors = RaviloTheme.colors
    val state by loader.state.collectAsState()
    var filterPick by remember { mutableStateOf<AlbumPick?>(null) }
    LaunchedEffect(Unit) { loader.load() }
    MenuBoundsBox(Modifier.fillMaxSize().background(colors.background)) {
        val d = (state as? Load.Ready)?.value
        // DEB-2349 (FR-5) — the album (or the failure) fades in once where the empty loading view was; the back button below does not.
        Box(Modifier.fillMaxSize().fadeInOnLoad(loading = state is Load.Loading)) {
            if (d != null) {
                val a = d.album
                val context = MusicContext("album", a.title, a.id)
                val albumArtistIds = a.artists.map { it.id }.toSet()
                val compilation = a.type == "compilation"
                // R373 (FR-R373-2, amended 2026-10-23) — one *Play album ▾* button. The main part always plays the official
                // album; the ▾ menu holds the shuffles and, on an album with editions, the extras. Nothing is remembered.
                val editions = hasEditions(d)
                var bsidesOpen by remember(a.id) { mutableStateOf(false) }
                fun playRow(row: AlbumPlayRow) {
                    val (q, shuffle) = albumPlayFor(d, row)
                    if (q.isNotEmpty()) onPlayQueue(q, if (shuffle) q.indices.random() else 0, context, shuffle)
                }
                fun playFrom(t: MusicTrackItem) { val (q, i) = queueForTap(d, t.id); onPlayQueue(q, i, context, false) }
                val playlistIds = albumPlaylistIds(d)
                val playlistSubtitle = listOfNotNull(a.title, a.artists.joinToString(" & ") { it.name }.ifBlank { null }).joinToString(" — ")
                val official = officialTracks(d)
                val extras = extraTracks(d)
                val lang = dev.jellystructure.ravilo.ui.i18n.LocalLang.current
                // R337 — on the desktop the album's header is the mockup's `.alh`: a 210 dp cover, the kind and year above a
                // 36 sp title, the artist as a link, the facts, then Play and Shuffle; the page has the desktop's toolbar.
                val deskWide = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
                val total = headerLengthMs(d)
                @Composable fun Facts(color: Color, size: androidx.compose.ui.unit.TextUnit, prefix: String?) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(listOfNotNull(prefix, songsCount(official.size), fmtTotal(total)).joinToString(" · "), color = color, fontSize = size, fontFamily = Sora)
                        // FR-R373-2 point 1 — *+ 1 extra* in the dimmer ink.
                        if (extras.isNotEmpty()) Text(" " + str(if (extras.size == 1) "ed.n_extra" else "ed.n_extras", mapOf("n" to extras.size.toString())), color = colors.textDim, fontSize = size, fontFamily = Sora)
                    }
                }
                @Composable fun SingleFrom() {
                    // FR-R373-2 point 2 — a single's own page: *Single from {album}*, tappable.
                    d.singleFrom?.let { s ->
                        Text(str("ed.single_from", mapOf("album" to s.title)), color = colors.accentSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
                            modifier = Modifier.padding(top = 6.dp).tap { onOpenAlbum(s.id) })
                    }
                }
                @Composable fun Buttons(desk: Boolean) {
                    AlbumActions(
                        rows = albumPlayRows(d), desk = desk, onPlay = ::playRow,
                        onAddToPlaylist = if (playlistIds.isEmpty()) null else ({ anchor ->
                            PlaylistFlow.addTo(PlaylistAddRequest(PlaylistSource.ALBUM, playlistIds, playlistSubtitle, anchor))
                        }),
                        onPick = { filterPick = it },
                        deskPopup = { AlbumFilterPopup(filterPick, d, context, filterMemory, onPlayQueue) { filterPick = null } },
                    )
                }
                LazyColumn(contentPadding = PaddingValues(top = if (deskWide) 52.dp else 0.dp, bottom = 24.dp)) {
                    if (!deskWide) item(key = "cover") {
                        Box(Modifier.fillMaxWidth().background(groundTint())) {
                            MusicCover(a.imageUrl, a.title, Modifier.fillMaxWidth().aspectRatio(1f), corner = 0.dp, requestedWidth = 900, wordmarkSize = 30)
                        }
                    }
                    if (deskWide) item(key = "head") {
                        Row(Modifier.padding(horizontal = raviloHPad).padding(top = 18.dp, bottom = 20.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                            MusicCover(a.imageUrl, a.title, Modifier.size(210.dp).shadow(24.dp, RoundedCornerShape(12.dp)), corner = 12.dp, requestedWidth = 600, wordmarkSize = 22)
                            Column(Modifier.weight(1f)) {
                                Text(listOfNotNull(musicTypeLabel(a.type) ?: str("music.type.album"), a.year?.toString()).joinToString(" · "), color = colors.textDim, fontSize = 12.sp, fontFamily = Sora)
                                Text(a.title, color = colors.text, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, letterSpacing = (-0.7).sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    a.artists.forEach { r ->
                                        Text(r.name, color = colors.accentSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, modifier = Modifier.tap { onOpenArtist(r.id) })
                                    }
                                }
                                SingleFrom()
                                Box(Modifier.padding(top = 6.dp, bottom = 16.dp)) { Facts(colors.textDim, 12.5.sp, null) }
                                Buttons(desk = true)
                            }
                        }
                    } else item(key = "head") {
                        Row(Modifier.padding(horizontal = raviloHPad).padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(a.title, color = colors.text, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk)
                            Spacer(Modifier.height(4.dp))
                            // FR-R321-7 — the artist is a link; several are several links.
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                a.artists.forEach { r ->
                                    Text(r.name, color = colors.accentSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, modifier = Modifier.tap { onOpenArtist(r.id) })
                                }
                            }
                            SingleFrom()
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Facts(colors.textSecondary, 13.sp, a.year?.toString())
                                musicTypeLabel(a.type)?.let { TypeBadge(it) }
                            }
                            Spacer(Modifier.height(14.dp))
                            Buttons(desk = false)
                            Spacer(Modifier.height(10.dp))
                        }
                        }
                    }
                    fun sub(t: MusicTrackItem): String = songCreditLine(t, albumArtistIds, compilation) { x ->
                        dev.jellystructure.ravilo.ui.i18n.t("music.feat", lang, mapOf("x" to x))
                    }
                    // DEB-7950 — a header above each disc run when the list spans more than one disc; striping restarts per run.
                    val unmatchedRuns = discRuns(d.tracks)
                    val officialRuns = discRuns(official)
                    if (!editions) {
                        val multi = unmatchedRuns.size > 1
                        unmatchedRuns.forEachIndexed { r, run ->
                            if (multi) item(key = "disc-${run.disc}-$r") { EditionDivider(str("music.disc", mapOf("n" to run.disc.toString()))) }
                            itemsIndexed(run.tracks, key = { _, t -> t.id }) { j, t ->
                                val i = run.firstIndex + j
                                Box(Modifier.padding(horizontal = raviloHPad)) {
                                    TrackRow(t, number = (t.position ?: (i + 1)).toString(), subtitle = sub(t), striped = (if (multi) j else i) % 2 == 0, onPlay = { onPlayQueue(d.tracks, i, context, false) }, onMore = { onTrackMore(t) })
                                }
                            }
                        }
                    } else {
                        // FR-R373-2 points 4–5 — the official songs numbered in the official order; a thin divider; the extras
                        // unnumbered, with no Bonus chip (the divider says it).
                        val multiDisc = officialRuns.size > 1
                        officialRuns.forEachIndexed { r, run ->
                            if (multiDisc) item(key = "disc-${run.disc}-$r") { EditionDivider(str("music.disc", mapOf("n" to run.disc.toString()))) }
                            itemsIndexed(run.tracks, key = { _, t -> t.id }) { j, t ->
                                val i = if (multiDisc) j else run.firstIndex + j
                                Box(Modifier.padding(horizontal = raviloHPad)) {
                                    TrackRow(t, number = (i + 1).toString(), subtitle = sub(t), striped = i % 2 == 0, showBonus = false, onPlay = { playFrom(t) }, onMore = { onTrackMore(t) })
                                }
                            }
                        }
                        if (extras.isNotEmpty()) {
                            item(key = "ed-div") { EditionDivider(editionLabel(d.editionTitle, d.editionCountry, lang)) }
                            itemsIndexed(extras, key = { _, t -> "x-" + t.id }) { i, t ->
                                Box(Modifier.padding(horizontal = raviloHPad)) {
                                    TrackRow(t, number = "", subtitle = sub(t), striped = (official.size + i) % 2 == 0, showBonus = false, onPlay = { playFrom(t) }, onMore = { onTrackMore(t) })
                                }
                            }
                        }
                        // FR-R373-2 point 6 — Singles & B-sides: the single cards, then one fold row.
                        if (d.singles.isNotEmpty()) item(key = "ed-singles") {
                            Column {
                                Box(Modifier.padding(horizontal = raviloHPad)) { MusicSectionHeader(str("ed.singles")) }
                                ArrowRow(contentPadding = PaddingValues(horizontal = raviloHPad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(d.singles, key = { it.id }) { s -> SingleCardView(s, 130.dp) { onOpenAlbum(s.id) } }
                                }
                            }
                        }
                        if (d.bsideTracks.isNotEmpty()) {
                            item(key = "ed-bfold") {
                                val n = d.bsideTracks.size
                                Row(Modifier.padding(horizontal = raviloHPad).fillMaxWidth().heightIn(min = 46.dp).tap { bsidesOpen = !bsidesOpen }, verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (n == 1) str("ed.one_bside") else str("ed.n_bsides", mapOf("n" to n.toString())), color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                                    Text(" · ", color = colors.textDim, fontSize = 14.sp, fontFamily = Sora)
                                    Text(str(if (bsidesOpen) "ed.hide" else "ed.show"), color = colors.accentSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                                }
                            }
                            if (bsidesOpen) itemsIndexed(d.bsideTracks, key = { _, t -> "b-" + t.id }) { i, t ->
                                Box(Modifier.padding(horizontal = raviloHPad)) {
                                    TrackRow(t, showCover = true, subtitle = dev.jellystructure.ravilo.ui.i18n.t("ed.from_single", lang, mapOf("single" to (t.album ?: ""))), striped = i % 2 == 0, onPlay = { playFrom(t) }, onMore = { onTrackMore(t) })
                                }
                            }
                        }
                    }
                    if (d.moreFromArtist.isNotEmpty()) item(key = "more") {
                        Column {
                            Box(Modifier.padding(horizontal = raviloHPad)) { MusicSectionHeader(str("music.more_from", mapOf("artist" to (a.artists.firstOrNull()?.name ?: "")))) }
                            ArrowRow(contentPadding = PaddingValues(horizontal = raviloHPad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(d.moreFromArtist, key = { it.id }) { m -> AlbumCardView(m, 130.dp, onOpen = { onOpenAlbum(m.id) }, showYear = true) }
                            }
                        }
                    }
                }
            } else if (state is Load.Failed) MusicLoadFailed(loader.lastFailure, loader::load)
            else MusicDetailLoading(dev.jellystructure.ravilo.ui.theme.isDesktopLayout)   // DEB-4091 FR-1, FR-3 — the skeleton while it loads, Retry when it failed; "no music" is for an answer of nothing
        }
        DetailBack(onBack, title = d?.album?.title)
        // DEB-8600 (FR-3) — on the phone the popup is a bottom sheet over the page; the desktop's popover hangs under the control instead.
        if (d != null && !dev.jellystructure.ravilo.ui.theme.isDesktopLayout) {
            AlbumFilterPopup(filterPick, d, MusicContext("album", d.album.title, d.album.id), filterMemory, onPlayQueue) { filterPick = null }
        }
    }
}

/** R373 (FR-R373-2 point 5) — the thin divider above an album's extras: *Extras · {edition}*. */
@Composable
private fun EditionDivider(label: String) {
    val colors = RaviloTheme.colors
    Row(Modifier.padding(horizontal = raviloHPad).padding(top = 18.dp, bottom = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, letterSpacing = 0.4.sp)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(colors.fg.copy(alpha = 0.14f)))
    }
}

/** R373 (FR-R373-2 point 6) — a single's card: cover, title, *{year} · Single*. */
@Composable
private fun SingleCardView(s: dev.jellystructure.shared.tv.MusicAlbumCard, width: androidx.compose.ui.unit.Dp, onOpen: () -> Unit) {
    val colors = RaviloTheme.colors
    Column(Modifier.width(width).tap(onOpen)) {
        MusicCover(s.imageUrl, s.title, Modifier.size(width))
        Spacer(Modifier.height(7.dp))
        Text(s.title, color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (s.year != null) str("ed.single_year", mapOf("year" to s.year.toString())) else (musicTypeLabel(s.type) ?: ""), color = colors.textSecondary, fontSize = 12.5.sp, fontFamily = Sora, maxLines = 1)
    }
}

/**
 * R373 (FR-R373-2 point 3, amended 2026-10-23) and DEB-2254 (FR-6) — the album's one row of actions: *Play album ▾*, a
 * split button with the ⋯ beside it.
 * - The main part plays the extended order (official → extras → B-sides) and never relabels (the button says *Play album* on a plain album too).
 * - The ▾ menu: *Play album* · *Shuffle*, and on an album with editions a separator, then *Play album – without extras* ·
 *   *Shuffle – without extras* (the official songs only; DEB-8904, 2026-12-17). The rows carry their icons only; nothing is ticked and nothing is remembered. Each row has a ⋯ at its
 *   trailing end that opens the *choose songs* popup for that row (DEB-8600). On the phone the menu stays above the bottom bar
 *   ([PlayMenu]).
 * - The ⋯ holds *Add to playlist…* ([onAddToPlaylist] gets the ⋯'s place in the window); it is absent without songs.
 * One gradient runs across both halves, and the ▾ half is 44 dp (30 on the desktop). Both menus are popups; the phone's ▾ menu is
 * placed inside the page, above the mini player and the bottom bar ([PlayMenu], DEB-8600).
 */
@Composable
private fun AlbumActions(
    rows: List<AlbumPlayRow>, desk: Boolean, onPlay: (AlbumPlayRow) -> Unit, onAddToPlaylist: ((IntRect?) -> Unit)?,
    /** DEB-8600 — the ⋯ on a row asks for its popup; on the desktop the popover hangs under the control, so [deskPopup] draws it here. */
    onPick: (AlbumPick) -> Unit = {}, deskPopup: @Composable () -> Unit = {},
) {
    val colors = RaviloTheme.colors
    val density = androidx.compose.ui.platform.LocalDensity.current
    var rowWidth by remember { mutableStateOf(0.dp) }
    var playOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    val height = if (desk) 38.dp else 48.dp
    val shape = RoundedCornerShape(if (desk) 10.dp else 14.dp)
    val ink = if (desk) colors.background else colors.onAccent
    Row(
        Modifier.then(if (desk) Modifier else Modifier.fillMaxWidth()).onSizeChanged { rowWidth = with(density) { it.width.toDp() } },
        horizontalArrangement = Arrangement.spacedBy(if (desk) 10.dp else 8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(if (desk) Modifier else Modifier.weight(1f)) {
            Row(
                Modifier.then(if (desk) Modifier else Modifier.fillMaxWidth()).height(height).clip(shape)
                    .background(if (desk) Brush.linearGradient(listOf(colors.text, colors.text)) else colors.accentGradient),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.then(if (desk) Modifier else Modifier.weight(1f)).fillMaxHeight().tap { onPlay(AlbumPlayRow.PLAY) }.padding(horizontal = if (desk) 18.dp else 10.dp).testTag("album-play"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    MusicGlyph(MusicIcon.PLAY, ink, if (desk) 15.dp else 17.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(str("ed.play_album"), color = ink, fontSize = if (desk) 13.5.sp else 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Color.Black.copy(alpha = if (desk) 0.14f else 0.22f)))
                Box(Modifier.width(if (desk) 30.dp else 44.dp).fillMaxHeight().tap { playOpen = true }.testTag("album-play-more"), contentAlignment = Alignment.Center) {
                    ChevronGlyph(GlyphDirection.DOWN, ink, 14.dp, description = str("ed.more_play"))
                }
            }
            PlayMenu(open = playOpen, onDismiss = { playOpen = false }, width = if (desk) 290.dp else rowWidth) {
                rows.forEachIndexed { i, row ->
                    // The extras group is set apart by a separator (the owner's "grouped by separators").
                    if (i == 2) Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp).height(1.dp).background(colors.fg.copy(alpha = 0.10f)))
                    val shuffle = row == AlbumPlayRow.SHUFFLE || row == AlbumPlayRow.SHUFFLE_OFFICIAL
                    val label = str(albumRowLabelKey(row))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(label, color = colors.text, fontSize = if (desk) 13.5.sp else 14.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora) },
                            leadingIcon = { MusicGlyph(if (shuffle) MusicIcon.SHUFFLE else MusicIcon.PLAY, colors.textSecondary, if (desk) 16.dp else 18.dp) },
                            onClick = { playOpen = false; onPlay(row) },
                            modifier = Modifier.weight(1f).heightIn(min = if (desk) 42.dp else 52.dp).testTag("album-row-" + row.name.lowercase()),
                        )
                        FilterDots(label, desk, "album-filter-" + row.name.lowercase()) { playOpen = false; onPick(AlbumPick(row)) }
                    }
                }
            }
            if (desk) deskPopup()
        }
        if (onAddToPlaylist != null) Box {
            Box(
                Modifier.size(width = if (desk) 38.dp else 48.dp, height = height).clip(shape).background(colors.fg.copy(alpha = 0.06f)).border(1.dp, colors.fg.copy(alpha = 0.12f), shape)
                    .moreTap { moreOpen = true }.testTag("album-more"),
                contentAlignment = Alignment.Center,
            ) { MusicGlyph(MusicIcon.MORE, colors.text, if (desk) 16.dp else 20.dp, description = str("music.more")) }
            androidx.compose.material3.DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }, containerColor = colors.surface) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(str("music.add_playlist"), color = colors.text, fontSize = if (desk) 13.5.sp else 14.5.sp, fontWeight = FontWeight.Medium, fontFamily = Sora) },
                    leadingIcon = { MusicGlyph(MusicIcon.PLAYLIST_ADD, colors.textSecondary, if (desk) 16.dp else 18.dp) },
                    onClick = { moreOpen = false; onAddToPlaylist(MoreAnchor.last) },
                    modifier = Modifier.heightIn(min = if (desk) 42.dp else 48.dp).testTag("album-add-to-playlist"),
                )
            }
        }
    }
}

@Composable
private fun TypeBadge(label: String) {
    val colors = RaviloTheme.colors
    Text(label.uppercase(), color = colors.text, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, letterSpacing = 0.6.sp,
        modifier = Modifier.background(colors.surfaceVariant, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
}

// ── Artist (FR-R321-8, FR-R321-11) ──

/**
 * DEB-3619 (FR-1, FR-2, FR-5, FR-7) — the artist page's *▶ Play all | ▾*: the album page's split button in its primary fill, at the
 * size and place of the pill it replaces. The main half plays newest first; the ▾ holds *Newest first*, *Oldest first*, *Most played*,
 * a separator and *Shuffle* (DEB-8599, FR-1, D4, D5), each with a ⋯ that opens the *choose songs* popup for that row. The main
 * half shows the busy ring while the route answers ([PlayAll]); *Most played* plays [topTracks] locally and is never busy. Both
 * halves are focusable, so Tab reaches *Play all*, then ▾; the menu opens with *Newest first* focused.
 */
@Composable
internal fun ArtistPlayAll(
    playAll: PlayAll, artistId: String, context: MusicContext, topTracks: List<MusicTrackItem>, modifier: Modifier,
    /** DEB-8599 — the ⋯ on a row asks for its popup; on the desktop the popover hangs under this control, so it is drawn here, on the phone the page draws the sheet. */
    pick: ArtistPick? = null, artistName: String = "", memory: PlayFilterMemory = PlayFilterMemory.Default, onPick: (ArtistPick?) -> Unit = {},
) {
    val colors = RaviloTheme.colors
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    val scope = rememberCoroutineScope()
    val lang = dev.jellystructure.ravilo.ui.i18n.LocalLang.current
    val busy by playAll.busy.collectAsState()
    var open by remember { mutableStateOf(false) }
    val firstRow = remember { androidx.compose.ui.focus.FocusRequester() }
    val failText = str("music.fail_t")
    val height = if (desk) 38.dp else 46.dp
    val shape = RoundedCornerShape(if (desk) 10.dp else 24.dp)
    val ink = if (desk) colors.background else colors.onAccent

    fun press(order: ArtistPlayOrder) {
        scope.launch {
            playAll.runArtist(
                order, artistId, context, topTracks,
                onFailure = { MusicToasts.show(failText) },
                onCapped = { shown, total ->
                    MusicToasts.show(dev.jellystructure.ravilo.ui.i18n.t("music.selection_capped", lang, mapOf("shown" to groupedCount(shown, lang), "total" to groupedCount(total, lang))))
                },
            )
        }
    }

    LaunchedEffect(open) { if (open) { kotlinx.coroutines.delay(60); runCatching { firstRow.requestFocus() } } }

    Box(modifier) {
        Row(
            Modifier.then(if (desk) Modifier else Modifier.fillMaxWidth()).height(height)
                .background(if (desk) Brush.linearGradient(listOf(colors.text, colors.text)) else colors.accentGradient, shape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Half(
                Modifier.then(if (desk) Modifier else Modifier.weight(1f)).height(height).padding(horizontal = if (desk) 18.dp else 10.dp).testTag("artist-play"),
                height, shape, onClick = { press(ArtistPlayOrder.NEWEST) },
            ) {
                Row(Modifier.then(if (desk) Modifier else Modifier.fillMaxWidth()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    if (busy != null) WaitIndicator()
                    else MusicGlyph(MusicIcon.PLAY, ink, if (desk) 15.dp else 17.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(str("music.play_all"), color = ink, fontSize = if (desk) 13.5.sp else 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color.Black.copy(alpha = if (desk) 0.14f else 0.22f)))
            Half(Modifier.width(if (desk) 30.dp else 44.dp).height(height).testTag("artist-play-more"), height, shape, onClick = { open = true }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ChevronGlyph(GlyphDirection.DOWN, ink, 14.dp, description = str("ed.more_play")) }
            }
        }
        PlayMenu(open = open, onDismiss = { open = false }, width = if (desk) 260.dp else 290.dp) {
            listOf(ArtistPlayOrder.NEWEST, ArtistPlayOrder.OLDEST, ArtistPlayOrder.MOST_PLAYED, ArtistPlayOrder.SHUFFLE).forEachIndexed { i, order ->
                val label = str(artistOrderLabelKey(order))
                if (order == ArtistPlayOrder.SHUFFLE) Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(colors.fg.copy(alpha = 0.12f)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label, color = colors.text, fontSize = if (desk) 13.5.sp else 14.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora) },
                        leadingIcon = { MusicGlyph(if (order == ArtistPlayOrder.SHUFFLE) MusicIcon.SHUFFLE else MusicIcon.PLAY, colors.textSecondary, if (desk) 16.dp else 18.dp) },
                        onClick = { open = false; press(order) },
                        modifier = Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(firstRow) else Modifier).heightIn(min = if (desk) 42.dp else 52.dp).testTag("artist-row-" + order.name.lowercase()),
                    )
                    FilterDots(label, desk, "artist-filter-" + order.name.lowercase()) { open = false; onPick(ArtistPick(order)) }
                }
            }
        }
        if (desk) ArtistFilterPopup(pick, playAll, artistId, artistName, context, topTracks, memory) { onPick(null) }
    }
}

@Composable
fun MusicArtistScreen(
    loader: MusicLoader<MusicArtistDetail>,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onPlayVideo: (MusicVideoCard) -> Unit,
    /** DEB-11677 (DEB-11501 FR-8) — a concert with extras opens its small page instead of playing; [onPlayVideo] stays for one with none. */
    onOpenVideo: (MusicVideoCard) -> Unit = onPlayVideo,
    onTrackMore: (MusicTrackItem) -> Unit,
    playAll: PlayAll,
    /** DEB-11971 (DEB-11501 FR-8) — kept by the app with the loader, so Back from a concert's small page or its player lands on the same scroll place. */
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val colors = RaviloTheme.colors
    val state by loader.state.collectAsState()
    var bioOpen by remember { mutableStateOf(false) }
    var allSongs by remember { mutableStateOf(false) }
    var filterPick by remember { mutableStateOf<ArtistPick?>(null) }
    LaunchedEffect(Unit) { loader.load() }
    MenuBoundsBox(Modifier.fillMaxSize().background(colors.background)) {
        val d = (state as? Load.Ready)?.value
        // DEB-2349 (FR-5) — the artist (or the failure) fades in once where the empty loading view was; the back button below does not.
        Box(Modifier.fillMaxSize().fadeInOnLoad(loading = state is Load.Loading)) {
            if (d != null) {
                val r = d.artist
                val context = MusicContext("artist", r.name, r.id)
                // R337 — on the desktop the artist's header is the album header's shape (`.alh`) with the artist's round picture:
                // the kind and the years above a 36 sp name, the biography, then Play all and Shuffle; the artist's backdrop,
                // when there is one, lies faint behind it. The page has the desktop's toolbar.
                val deskWide = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (deskWide) item(key = "head") {
                        Box(Modifier.fillMaxWidth()) {
                            if (d.backgroundUrl != null) {
                                RemoteImage(d.backgroundUrl!!, null, Modifier.matchParentSize().alpha(if (colors.isLight) 0.25f else 0.4f), requestedWidth = 1600)
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(colors.background.copy(alpha = 0.15f), colors.background))))
                            }
                            Row(Modifier.padding(horizontal = raviloHPad).padding(top = 70.dp, bottom = 20.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                                ArtistCircle(r.imageUrl, r.name, Modifier.size(180.dp).shadow(24.dp, CircleShape))
                                Column(Modifier.weight(1f)) {
                                    Text(listOfNotNull(d.type ?: str("music.type.artist"), d.span).joinToString(" · "), color = colors.textDim, fontSize = 12.sp, fontFamily = Sora)
                                    Text(r.name, color = colors.text, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, letterSpacing = (-0.7).sp,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 6.dp))
                                    d.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                                        DescriptionText(bio, color = colors.textSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, fontFamily = Sora, maxLines = if (bioOpen) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 640.dp).animateContentSize(tween(340)))
                                        Text(str(if (bioOpen) "music.less" else "music.more"), color = colors.accentSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, modifier = Modifier.tap { bioOpen = !bioOpen }.padding(vertical = 4.dp))
                                    }
                                    if (d.topTracks.isNotEmpty()) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        ArtistPlayAll(playAll, r.id, context, d.topTracks, Modifier, filterPick, r.name, onPick = { filterPick = it })
                                        PillButton(str("music.shuffle"), MusicIcon.SHUFFLE, primary = false) { MusicPlayback.playQueue(d.topTracks, d.topTracks.indices.randomOrNull() ?: 0, context, shuffle = true) }
                                    }
                                }
                            }
                        }
                    } else item(key = "head") {
                        Box(Modifier.fillMaxWidth().height(250.dp)) {
                            if (d.backgroundUrl != null) RemoteImage(d.backgroundUrl!!, null, Modifier.fillMaxSize(), requestedWidth = 1080)
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, colors.background))))
                            if (d.backgroundUrl == null) Box(Modifier.fillMaxSize().background(groundTint()))
                            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = raviloHPad), horizontalAlignment = Alignment.Start) {
                                ArtistCircle(r.imageUrl, r.name, Modifier.size(104.dp))
                                Spacer(Modifier.height(10.dp))
                                Text(r.name, color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val facts = listOfNotNull(d.type, d.span).joinToString(" · ")
                                if (facts.isNotEmpty()) Text(facts, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                            }
                        }
                    }
                    if (!deskWide) item(key = "bio") {
                        Column(Modifier.padding(horizontal = raviloHPad).padding(top = 12.dp)) {
                            // FR-R321-8 — two lines and *More*; the source is never named.
                            d.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                                // R326 (FR-R326-1) — three lines and *More*; tapped, the block grows in place (~340 ms) and reads *Less*. No sheet.
                                DescriptionText(bio, color = colors.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontFamily = Sora, maxLines = if (bioOpen) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.animateContentSize(tween(340)))
                                Text(str(if (bioOpen) "music.less" else "music.more"), color = colors.accentSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, modifier = Modifier.tap { bioOpen = !bioOpen }.padding(vertical = 6.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            if (d.topTracks.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ArtistPlayAll(playAll, r.id, context, d.topTracks, pillWidth(), filterPick, r.name, onPick = { filterPick = it })
                                PillButton(str("music.shuffle"), MusicIcon.SHUFFLE, primary = false, pillWidth()) { MusicPlayback.playQueue(d.topTracks, d.topTracks.indices.randomOrNull() ?: 0, context, shuffle = true) }
                            }
                        }
                    }
                    // DEB-5837 (FR-5) — an artist the server answered with no albums, singles or top tracks.
                    if (d.groups.isEmpty() && d.topTracks.isEmpty() && d.singlesUnder.isEmpty()) item(key = "empty") {
                        Box(Modifier.fillMaxWidth().height(200.dp)) { dev.jellystructure.ravilo.ui.components.EmptyState(str("music.empty_list")) }
                    }
                    d.groups.forEach { g ->
                        item(key = "g-" + g.type) {
                            Column {
                                Box(Modifier.padding(horizontal = raviloHPad)) { MusicSectionHeader(groupTitle(g.type), count = g.albums.size.toString()) }
                                ArrowRow(contentPadding = PaddingValues(horizontal = raviloHPad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(g.albums, key = { it.id }) { a -> AlbumCardView(a, 132.dp, onOpen = { onOpenAlbum(a.id) }, showYear = true) }
                                }
                            }
                        }
                    }
                    // R373 (FR-R373-7) — the singles that left *Singles & EPs* live under their albums; each album opens.
                    if (d.singlesUnder.isNotEmpty()) item(key = "singles-under") {
                        val n = d.singlesUnder.sumOf { it.count }
                        val template = str(if (n == 1) "ed.under_one" else "ed.under", mapOf("n" to n.toString()))
                        val before = template.substringBefore("{albums}")
                        val after = template.substringAfter("{albums}", "")
                        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = raviloHPad).padding(top = 6.dp, bottom = 4.dp)) {
                            Text(before, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                            d.singlesUnder.forEachIndexed { i, u ->
                                if (i > 0) Text(" · ", color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                                Text(u.album.title, color = colors.accentSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, modifier = Modifier.tap { onOpenAlbum(u.album.id) })
                            }
                            if (after.isNotEmpty()) Text(after, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                        }
                    }
                    if (d.topTracks.isNotEmpty()) {
                        val shown = if (allSongs) d.topTracks else d.topTracks.take(5)
                        item(key = "songs-h") {
                            Box(Modifier.padding(horizontal = raviloHPad)) {
                                MusicSectionHeader(str("music.top_songs"), onSeeAll = if (!allSongs && d.topTracks.size > 5) ({ allSongs = true }) else null)
                            }
                        }
                        itemsIndexed(shown, key = { _, t -> "t-" + t.id }) { i, t ->
                            Box(Modifier.padding(horizontal = raviloHPad)) {
                                TrackRow(t, showCover = true, subtitle = t.album, striped = i % 2 == 0, onPlay = { MusicPlayback.playQueue(d.topTracks, i, context) }, onMore = { onTrackMore(t) })
                            }
                        }
                    }
                    // FR-R321-11 — present only when the server sends videos.
                    if (d.videos.isNotEmpty()) item(key = "videos") {
                        Column {
                            Box(Modifier.padding(horizontal = raviloHPad)) { MusicSectionHeader(str("music.videos")) }
                            ArrowRow(contentPadding = PaddingValues(horizontal = raviloHPad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(d.videos, key = { it.id }) { v -> VideoTile(v) { if (v.extraCount > 0) onOpenVideo(v) else onPlayVideo(v) } }
                            }
                        }
                    }
                }
            } else if (state is Load.Failed) MusicLoadFailed(loader.lastFailure, loader::load)
            else MusicDetailLoading(dev.jellystructure.ravilo.ui.theme.isDesktopLayout, round = true)   // DEB-4091 FR-1, FR-3
        }
        DetailBack(onBack, title = d?.artist?.name)
        // DEB-8599 (FR-3) — on the phone the popup is a bottom sheet over the page; the desktop's popover hangs under the control instead.
        if (d != null && !dev.jellystructure.ravilo.ui.theme.isDesktopLayout) {
            ArtistFilterPopup(filterPick, playAll, d.artist.id, d.artist.name, MusicContext("artist", d.artist.name, d.artist.id), d.topTracks, PlayFilterMemory.Default) { filterPick = null }
        }
    }
}

@Composable
private fun groupTitle(type: String): String = when (type) {
    "single" -> str("music.singles"); "compilation" -> str("music.compilations"); "live" -> str("music.live")
    "soundtrack" -> str("music.soundtracks"); "appears_on" -> str("music.appears_on"); else -> str("music.albums")
}

@Composable
private fun VideoTile(v: MusicVideoCard, onPlay: () -> Unit) {
    val colors = RaviloTheme.colors
    Column(Modifier.width(220.dp).tap(onPlay)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(colors.surfaceVariant)) {
            if (v.imageUrl != null) RemoteImage(v.imageUrl!!, v.title, Modifier.fillMaxSize(), requestedWidth = 480)
            Box(Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(Color.Black.copy(0.5f)), contentAlignment = Alignment.Center) {
                MusicGlyph(MusicIcon.PLAY, Color.White, 18.dp)
            }
            v.durationMs?.let {
                Text(fmtLen(it), color = Color.White, fontSize = 11.sp, fontFamily = Sora,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(0.6f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(v.title, color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(str("music.music_video"), v.year?.toString()).joinToString(" · "), color = colors.textSecondary, fontSize = 12.sp, fontFamily = Sora)
        // DEB-11677 (DEB-11501 FR-8) — the line under the card says the page has more than the concert; the whole tile is the target, so a tap on it opens that page.
        if (v.extraCount > 0) Row(Modifier.padding(top = 2.dp).testTag("video-extras-" + v.id), verticalAlignment = Alignment.CenterVertically) {
            Text(str(if (v.extraCount == 1) "ed.n_extra" else "ed.n_extras", mapOf("n" to v.extraCount.toString())), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            ChevronGlyph(GlyphDirection.RIGHT, colors.text, 13.dp)
        }
    }
}
