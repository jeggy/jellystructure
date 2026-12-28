package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.DescriptionText
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.jellystructure.ravilo.ui.components.AboutSection
import dev.jellystructure.ravilo.ui.components.ChevronGlyph
import dev.jellystructure.ravilo.ui.components.DetailHeroScrims
import dev.jellystructure.ravilo.ui.components.DotsGlyph
import dev.jellystructure.ravilo.ui.components.GlyphDirection
import dev.jellystructure.ravilo.ui.components.HeroPictureLayer
import dev.jellystructure.ravilo.ui.components.HeroTextBlock
import dev.jellystructure.ravilo.ui.components.PlayOutlineGlyph
import dev.jellystructure.ravilo.ui.components.PlusGlyph
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.heroTextBlock
import dev.jellystructure.ravilo.ui.downloads.Amber
import dev.jellystructure.ravilo.ui.downloads.ControlState
import dev.jellystructure.ravilo.ui.downloads.DownloadGlyph
import dev.jellystructure.ravilo.ui.downloads.DownloadPhase
import dev.jellystructure.ravilo.ui.downloads.DownloadedArrow
import dev.jellystructure.ravilo.ui.downloads.Good
import dev.jellystructure.ravilo.ui.downloads.controlState
import dev.jellystructure.ravilo.ui.downloads.percent
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.raviloHPad

/** The test tags the phone page is walked by (the primary keeps the page's own, `movie-play` and [SeriesDetailTags.PLAY]). */
internal object PhoneTitleTags {
    const val MY_LIST = "phone-my-list"
    const val DOWNLOAD = "phone-download"
    const val MORE = "phone-more"
    const val MORE_SHEET = "phone-more-sheet"
    const val MINUTES = "phone-minutes"
    const val STATUS = "phone-download-status"
    const val NOT_ALLOWED = "phone-download-not-allowed"
    const val PRIMARY_TEXT = "phone-primary-text"
    const val PRIMARY_VERB = "phone-primary-verb"
    const val PRIMARY_CODE = "phone-primary-code"
    const val SEASON_LINE = "phone-season-line"
    const val SEASON_COUNT = "phone-season-count"
    const val SEASON_SHEET = "phone-season-sheet"
    const val DOWNLOAD_SEASON = "phone-download-season"
    const val SHUFFLE = "phone-shuffle"
    const val TAB_ROW = "phone-tab-row"
    const val TAB_BODY = "phone-tab-body"
    const val EPISODE_LINE = "phone-episode-line"
    fun toggle(id: String) = "phone-toggle-$id"
    fun genre(g: String) = "phone-genre-$g"
}

private fun Modifier.fill12(shape: androidx.compose.ui.graphics.Shape, fg: Color) = this.clip(shape).background(fg.copy(alpha = 0.12f))

/**
 * FR-18 item 2 — one icon button on the primary line: 52 × 52 dp, 14 dp corners, a 24 dp glyph on a 12 % fill, no word. [name] is what it
 * speaks (FR-17); the 52 dp box is its own 48 dp hit area.
 */
@Composable
internal fun PhoneIconButton(name: String, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: @Composable () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        modifier.testTag(tag).size(PhoneLine.ICON.dp).fill12(RoundedCornerShape(14.dp), colors.fg)
            .semantics { contentDescription = name }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { glyph() }
}

/** FR-18 item 3 — My List: ＋, or the tick when the title is in the list. Speaks `pm.my_list`'s word or `detail.in_my_list`. */
@Composable
internal fun PhoneMyListButton(inList: Boolean, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    PhoneIconButton(if (inList) str("detail.in_my_list") else str("nav.my_list"), PhoneTitleTags.MY_LIST, onClick) {
        if (inList) CheckGlyph(colors.text, 24.dp) else PlusGlyph(colors.text, 24.dp)
    }
}

/** FR-18 item 3 — More, always last. */
@Composable
internal fun PhoneMoreButton(onClick: () -> Unit) {
    PhoneIconButton(str("action.more"), PhoneTitleTags.MORE, onClick) { DotsGlyph(RaviloTheme.colors.text, 24.dp) }
}

/**
 * FR-19 — the film's Download, glyph only, in today's five states: the arrow into a line; a clock; a 28 dp accent ring round an 8 dp stop
 * square; the arrow in green (the tick already means *In My List* on this line); an amber triangle. It speaks the state's word, or the
 * percent while it runs. A tap does what today's control does in that state ([onClick]).
 */
@Composable
internal fun PhoneDownloadButton(phase: DownloadPhase, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    val state = phase.controlState()
    val words = mapOf(
        PhoneDownloadWord.DOWNLOAD to str(PhoneDownloadWord.DOWNLOAD.key), PhoneDownloadWord.QUEUED to str(PhoneDownloadWord.QUEUED.key),
        PhoneDownloadWord.DOWNLOADED to str(PhoneDownloadWord.DOWNLOADED.key), PhoneDownloadWord.RETRY to str(PhoneDownloadWord.RETRY.key),
    )
    PhoneIconButton(phoneDownloadSpoken(phase) { words.getValue(it) }, PhoneTitleTags.DOWNLOAD, onClick) {
        when (state) {
            ControlState.DOWNLOAD -> DownloadGlyph(state, colors.text, 24.dp)
            ControlState.QUEUED -> DownloadGlyph(state, colors.textSecondary, 24.dp)
            ControlState.RETRY -> DownloadGlyph(state, Amber, 24.dp)
            ControlState.DOWNLOADED -> DownloadedArrow(24.dp, Good)
            ControlState.PERCENT -> {
                val pct = phase.percent() / 100f
                val track = colors.fg.copy(alpha = 0.22f)
                val accent = colors.accent
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(28.dp)) {
                        val w = 2.6.dp.toPx()
                        val inset = w / 2
                        val d = Size(size.width - w, size.height - w)
                        drawArc(track, 0f, 360f, false, Offset(inset, inset), d, style = Stroke(w))
                        drawArc(accent, -90f, 360f * pct, false, Offset(inset, inset), d, style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(1.5.dp)).background(colors.text))
                }
            }
        }
    }
}

/**
 * FR-18 item 2 — the primary button: 52 dp, 14 dp corners, accent fill and the accent's own ink, FR-4's label (minutes left out) with its
 * progress line inside. It takes the width the icon buttons leave. A label that does not fit goes on two lines when it has an episode code
 * (the code never cut) and is cut with an ellipsis when it has none.
 */
@Composable
internal fun PhonePrimaryButton(label: PhonePrimaryLabel, progress: Float?, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = RaviloTheme.colors
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val ink = colors.onAccent
    val sora = Sora
    val verbStyle = TextStyle(fontFamily = sora, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    val codeStyle = TextStyle(fontFamily = sora, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    BoxWithConstraints(
        modifier.testTag(tag).height(PhoneLine.PRIMARY_H.dp).clip(RoundedCornerShape(14.dp)).background(colors.accent)
            .semantics(mergeDescendants = true) { contentDescription = label.spoken }.clickable(role = Role.Button, onClick = onClick),
    ) {
        val fit = primaryFit(label, maxWidth.value) { text, sp ->
            with(density) { measurer.measure(text, TextStyle(fontFamily = sora, fontSize = sp.sp, fontWeight = FontWeight.SemiBold), softWrap = false).size.width.toDp().value }
        }
        when (fit) {
            PrimaryFit.TWO_LINES -> Column(Modifier.align(Alignment.CenterStart).padding(start = 16.dp, end = 12.dp), verticalArrangement = Arrangement.Center) {
                Text(label.verb.orEmpty(), color = ink, style = verbStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(PhoneTitleTags.PRIMARY_VERB))
                Text(label.code.orEmpty(), color = ink, style = codeStyle, maxLines = 1, softWrap = false, modifier = Modifier.testTag(PhoneTitleTags.PRIMARY_CODE))
            }
            else -> Text(
                label.text, color = ink, style = verbStyle, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = PhoneLine.PRIMARY_PAD.dp).testTag(PhoneTitleTags.PRIMARY_TEXT),
            )
        }
        if (progress != null) Box(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 7.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = 0.26f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(ink))
        }
    }
}

/** 13 sp in `textSecondary`: the minutes left, then today's status line (FR-18 item 2, FR-19). */
@Composable
internal fun PhoneSubline(text: String, tag: String, modifier: Modifier = Modifier, amber: Boolean = false) {
    Text(
        text, color = if (amber) Amber else RaviloTheme.colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = Sora,
        modifier = modifier.testTag(tag),
    )
}

/**
 * FR-18 item 4 — the tab row: words on an underline, 48 dp tall, one tap opens a tab, a 3 dp accent bar under the open tab. It scrolls
 * sideways when the tabs don't fit. Opaque, so nothing under it reads through once it sticks. FR-25, FR-26 — the bar is one bar that travels
 * between two words: [barPosition] is its place as a (fractional) tab index, read when it is drawn, so a finger on the content moves it in step.
 */
@Composable
internal fun PhoneTabRow(tabs: List<TitleTab>, open: TitleTab, onOpen: (TitleTab) -> Unit, modifier: Modifier = Modifier, barPosition: () -> Float = { tabs.indexOf(open).toFloat() }) {
    val colors = RaviloTheme.colors
    val line = colors.fg.copy(alpha = 0.12f)
    val accent = colors.accent
    val placed = remember { androidx.compose.runtime.mutableStateMapOf<Int, Pair<Float, Float>>() }   // each word's left and width, px, in the row's own coordinates
    Box(
        modifier.testTag(PhoneTitleTags.TAB_ROW).fillMaxWidth().height(PhoneLine.TAB_ROW.dp).background(colors.background)
            .drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) },
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState())
                .drawBehind {
                    val p = barPosition().coerceIn(0f, (tabs.size - 1).coerceAtLeast(0).toFloat())
                    val i = p.toInt()
                    val from = placed[i] ?: return@drawBehind
                    val to = placed[(i + 1).coerceAtMost(tabs.size - 1)] ?: from
                    val f = p - i
                    val left = from.first + (to.first - from.first) * f
                    val width = from.second + (to.second - from.second) * f
                    drawRoundRect(accent, Offset(left + 14.dp.toPx(), size.height - 3.dp.toPx()), Size(width - 28.dp.toPx(), 3.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                }
                .padding(horizontal = 6.dp),
        ) {
            tabs.forEachIndexed { index, tab ->
                val isOpen = tab == open
                val name = str(tab.labelKey)
                Box(
                    Modifier.testTag(TitleTabsTags.tab(tab)).height(PhoneLine.TAB_ROW.dp)
                        .onGloballyPositioned { placed[index] = it.positionInParent().x to it.size.width.toFloat() }
                        .semantics { selected = isOpen; contentDescription = name }.clickable(role = Role.Tab) { onOpen(tab) }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(name, color = if (isOpen) colors.text else colors.textSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** One 44 dp round button of the season line, with a 48 dp hit area, named for a screen reader. */
@Composable
internal fun PhoneRoundButton(name: String, tag: String, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        Modifier.testTag(tag).size(PhoneLine.HIT.dp).semantics { contentDescription = name }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(44.dp).clip(CircleShape).background(colors.fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { glyph() } }
}

/**
 * FR-19 — the season line: *Season 2 ▾ · {w} of {n} watched*, then *Download season* and *Shuffle* as round icon buttons at its right end.
 * **When the line does not fit, the count gives way**; the control and both buttons stay. With one season there is no control. A line with
 * nothing in it is not drawn.
 */
@Composable
internal fun PhoneSeasonLine(
    season: String?, count: String?, onOpenSeasons: () -> Unit,
    downloadName: String?, onDownload: () -> Unit,
    shuffleName: String?, onShuffle: () -> Unit,
) {
    if (season == null && count == null && downloadName == null && shuffleName == null) return
    val colors = RaviloTheme.colors
    val gutter = raviloHPad
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val sora = Sora
    BoxWithConstraints(Modifier.testTag(PhoneTitleTags.SEASON_LINE).fillMaxWidth().height(PhoneLine.HIT.dp)) {
        fun measure(text: String, size: Float, weight: FontWeight): Float =
            with(density) { measurer.measure(text, TextStyle(fontFamily = sora, fontSize = size.sp, fontWeight = weight), softWrap = false).size.width.toDp().value }
        val buttons = listOf(downloadName, shuffleName).count { it != null }
        // The two 44 dp circles are 8 dp apart: each sits in a 48 dp hit area, 4 dp between the areas.
        val trailing = if (buttons == 0) 0f else buttons * 48f + (buttons - 1) * 4f
        val pillDp = if (season != null) measure(season, 14f, FontWeight.SemiBold) + 14f * 2 + 6f + 16f else 0f
        val showCount = count != null && (season == null && buttons == 0 ||
            seasonLineShowsCount(maxWidth.value - 2 * gutter.value, pillDp, measure(count, 13f, FontWeight.Normal), trailing))
        Row(Modifier.fillMaxSize().padding(start = gutter, end = if (buttons > 0) gutter - 2.dp else gutter), verticalAlignment = Alignment.CenterVertically) {
            if (season != null) Box(Modifier.heightIn(min = PhoneLine.HIT.dp).clickable(role = Role.Button, onClick = onOpenSeasons).semantics { contentDescription = season }, contentAlignment = Alignment.CenterStart) {
                Row(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(colors.fg.copy(alpha = 0.12f)).padding(horizontal = 14.dp).testTag(TitleTabsTags.SEASON_CONTROL), verticalAlignment = Alignment.CenterVertically) {
                    Text(season, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
                    Spacer(Modifier.width(6.dp))
                    ChevronGlyph(GlyphDirection.DOWN, colors.text, 16.dp)
                }
            }
            if (showCount) Text(
                count.orEmpty(), color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, softWrap = false,
                modifier = Modifier.testTag(PhoneTitleTags.SEASON_COUNT).padding(start = if (season != null) 12.dp else 0.dp),
            )
            Spacer(Modifier.weight(1f))
            if (downloadName != null) PhoneRoundButton(downloadName, PhoneTitleTags.DOWNLOAD_SEASON, onDownload) { dev.jellystructure.ravilo.ui.components.TrayGlyph(colors.text, 22.dp) }
            if (shuffleName != null) {
                if (downloadName != null) Spacer(Modifier.width(4.dp))
                PhoneRoundButton(shuffleName, PhoneTitleTags.SHUFFLE, onShuffle) { dev.jellystructure.ravilo.ui.components.ShuffleGlyph(colors.text, 22.dp) }
            }
        }
    }
}

/** FR-18 item 5 — one row of a phone sheet (a season, a More item): 52 dp, its words, an optional second word and tick. */
@Composable
internal fun PhoneSheetRow(text: String, tag: String, secondary: String? = null, marked: Boolean = false, glyph: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    Row(
        Modifier.testTag(tag).fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp)).background(if (marked) colors.fg.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) { glyph(); Spacer(Modifier.width(12.dp)) }
        Text(text, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
        if (secondary != null) { Spacer(Modifier.weight(1f)); Text(secondary, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, softWrap = false) }
        if (marked) { if (secondary == null) Spacer(Modifier.weight(1f)); Spacer(Modifier.width(12.dp)); CheckGlyph(colors.accent, 18.dp) }
    }
}

/** FR-18 item 5 — today's phone season sheet: one row per season with its *{w} of {n} watched*, the shown one ticked; a tap chooses and closes. */
@Composable
internal fun PhoneSeasonSheet(visible: Boolean, rows: List<SeasonListRow>, shown: Int, onChoose: (Int) -> Unit, onDismiss: () -> Unit) {
    HandsetSheet(visible = visible, onDismiss = onDismiss) {
        Column(Modifier.testTag(PhoneTitleTags.SEASON_SHEET).fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
            rows.forEachIndexed { i, row -> PhoneSheetRow(row.name, TitleTabsTags.seasonRow(i), row.watched, marked = i == shown) { onChoose(i) } }
        }
    }
}

/** FR-18 item 3 — More's bottom sheet: Trailer first (with its glyph), then a film's Mark Watched, then the Continue Watching item. */
@Composable
internal fun PhoneMoreSheet(visible: Boolean, rows: List<PhoneMoreRow>, onDismiss: () -> Unit) {
    HandsetSheet(visible = visible, onDismiss = onDismiss) {
        Column(Modifier.testTag(PhoneTitleTags.MORE_SHEET).fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp)) {
            rows.forEach { row ->
                PhoneSheetRow(row.label, row.tag, glyph = if (row.kind == PhoneMoreKind.TRAILER) {{ PlayOutlineGlyph(RaviloTheme.colors.text, 20.dp) }} else null) { onDismiss(); row.onChoose() }
            }
        }
    }
}

internal data class PhoneMoreRow(val kind: PhoneMoreKind, val tag: String, val label: String, val onChoose: () -> Unit)

/** FR-18 item 5 — a genre chip: drawn 36 dp tall, its hit area extended to 48 dp and centred on what is drawn (FR-20). */
@Composable
internal fun PhoneGenreChip(text: String, lead: Boolean, onSelect: (() -> Unit)?) {
    val colors = RaviloTheme.colors
    Box(
        Modifier.testTag(PhoneTitleTags.genre(text)).heightIn(min = PhoneLine.HIT.dp).let { if (onSelect != null) it.clickable(role = Role.Button, onClick = onSelect) else it },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (lead) colors.accent.copy(alpha = 0.22f) else colors.fg.copy(alpha = 0.09f)).padding(horizontal = 15.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, color = colors.text, fontSize = 13.sp, fontWeight = if (lead) FontWeight.SemiBold else FontWeight.Medium, fontFamily = Sora, maxLines = 1) }
    }
}

/**
 * FR-18 item 5 — Details in one column: the cut synopsis, Genres (each chip opens its genre), the watched count, About, then Audio and Subtitles (FR-29: About on the tab's one gutter).
 * An SDH entry carries the *SDH* badge after its name (FR-21).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhoneDetailsTab(
    synopsis: String?, genres: List<String>, audio: List<String>, subtitles: List<dev.jellystructure.shared.tv.SubtitleVariant>, watchedLine: String?,
    about: dev.jellystructure.shared.tv.AboutFacts?, series: Boolean, onGenre: ((List<String>) -> Unit)?,
) {
    val colors = RaviloTheme.colors
    Column(Modifier.testTag(TitleTabsTags.DETAILS).fillMaxWidth().padding(horizontal = raviloHPad), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        synopsis?.let { DescriptionText(it, color = colors.text, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.testTag(TitleTabsTags.SYNOPSIS_FULL)) }
        if (genres.isNotEmpty()) DetailsGroup(str(if (genres.size == 1) "detail.genre" else "detail.genres")) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                genres.forEachIndexed { i, g -> PhoneGenreChip(g, lead = i == 0, onSelect = onGenre?.let { { it(listOf(g)) } }) }
            }
        }
        watchedLine?.let { Text(it, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora) }
        about?.let { AboutSection(it, series = series, twoColumns = false, inset = false, modifier = Modifier.testTag(TitleTabsTags.ABOUT)) }
        if (audio.isNotEmpty()) DetailsGroup(str("fd.audio")) { LanguageNames(audio) }
        if (subtitles.isNotEmpty()) DetailsGroup(str("fd.subs")) { LanguageEntries(subtitles) }
    }
}

/**
 * FR-19, FR-26 — the line under an episode row, across the list's full width and 48 dp tall: the Watched toggle at its start and the download control
 * (58 × 44 dp) at its end. With no downloads the line has the toggle alone, at its start.
 */
@Composable
internal fun PhoneEpisodeLine(toggle: @Composable () -> Unit, control: (@Composable () -> Unit)?) {
    Row(Modifier.testTag(PhoneTitleTags.EPISODE_LINE).fillMaxWidth().height(PhoneLine.HIT.dp), verticalAlignment = Alignment.CenterVertically) {
        toggle()
        Spacer(Modifier.weight(1f))
        control?.invoke()
    }
}

/** FR-19 / FR-20 — the Watched toggle: drawn 36 dp tall, its hit area 48 dp, centred on what is drawn. */
@Composable
internal fun PhoneWatchToggle(watched: Boolean, tag: String, onToggle: () -> Unit) {
    val colors = RaviloTheme.colors
    val name = if (watched) str("action.watched") else str("action.mark_watched")
    Box(Modifier.testTag(tag).heightIn(min = PhoneLine.HIT.dp).clickable(role = Role.Button, onClick = onToggle).semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(if (watched) colors.badgeWatched.copy(alpha = 0.16f) else colors.surfaceVariant).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (watched) CheckGlyph(colors.badgeWatched, 14.dp) else dev.jellystructure.ravilo.ui.components.RingGlyph(colors.textSecondary, 14.dp)
            Spacer(Modifier.width(6.dp))
            Text(name, color = colors.text, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * FR-18 — the page's frame: a full-bleed backdrop and the hero (about 330 dp, text at its foot), the primary line, then the tab row, which
 * **sticks under the top bar** once the page scrolls past it, and the open tab's content, at least one screen tall under the stuck row so a
 * short tab does not move the page. The hero does not fold (FR-11 is not on the phone). The top bar is opaque once the page has moved.
 */
@Composable
internal fun PhoneTitlePage(
    backdropUrl: String?,
    scroll: ScrollState,
    appBar: @Composable (scrolled: Boolean) -> Unit,
    heroText: @Composable ColumnScope.() -> Unit,
    primary: @Composable ColumnScope.() -> Unit,
    tabs: List<TitleTab>,
    open: TitleTab?,
    onOpen: (TitleTab) -> Unit,
    content: @Composable (TitleTab) -> Unit,
    overlays: @Composable BoxScope.() -> Unit,
) {
    val colors = RaviloTheme.colors
    val density = LocalDensity.current
    val textBlock = remember { HeroTextBlock() }
    var barPx by remember { mutableIntStateOf(with(density) { RaviloDimens.appBarHeight.roundToPx() }) }
    var rowTopPx by remember { mutableIntStateOf(Int.MAX_VALUE / 2) }
    val pager = remember { PhoneTabPagerState(open ?: TitleTab.DETAILS, tabs.indexOf(open)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
        val viewportDp = maxHeight.value
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(PhoneLine.HERO.dp)) {
                HeroPictureLayer {
                    if (backdropUrl != null) RemoteImage(url = backdropUrl, contentDescription = null, modifier = Modifier.matchParentSize(), alignment = RaviloDimens.heroBackdropAlignment)
                    else Box(Modifier.matchParentSize().background(colors.surfaceVariant))
                    DetailHeroScrims(textBlock)
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = raviloHPad).padding(bottom = 6.dp).heroTextBlock(textBlock)) { heroText() }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = raviloHPad)) { primary() }
            if (open != null) {
                PhoneTabRow(
                    tabs, open, onOpen,
                    barPosition = { pager.barPosition(tabs, open) },
                    modifier = Modifier.padding(top = 10.dp).zIndex(1f).onGloballyPositioned { rowTopPx = it.positionInParent().y.toInt() }
                        .graphicsLayer { translationY = stickyOffsetPx(scroll.value.toFloat(), rowTopPx.toFloat(), barPx.toFloat()) },
                )
                PhoneTabPager(
                    pager, open, tabs, onOpen,
                    Modifier.testTag(PhoneTitleTags.TAB_BODY).fillMaxWidth().heightIn(min = phoneTabBodyMinDp(viewportDp, with(density) { barPx.toDp().value }).dp).padding(top = 14.dp, bottom = 40.dp),
                    content,
                )
            } else Spacer(Modifier.height(40.dp))
        }
        Box(Modifier.align(Alignment.TopStart).fillMaxWidth().zIndex(2f).onSizeChanged { barPx = it.height }) { appBar(scroll.value > 0) }
        overlays()
    }
}
