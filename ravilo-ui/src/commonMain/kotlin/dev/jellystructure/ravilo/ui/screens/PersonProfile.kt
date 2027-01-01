package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.DescriptionText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import dev.jellystructure.ravilo.ui.PlatformBackHandler
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.components.GlyphDirection
import dev.jellystructure.ravilo.ui.components.TriangleGlyph
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.keepsFocusInside
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.components.rememberFadeInOnLoad
import dev.jellystructure.ravilo.ui.components.skeleton
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.SECONDARY_REST_ALPHA
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.PersonProfile
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * DEB-8695 (DEB-8652, FR-1, FR-2, FR-4, FR-5's phone amendment) — P2 · Compact: the person page's profile on a handset. One row under
 * the app bar (the photo, then the name, the cluster and the facts), the biography clamped to three lines under it, *More* opening the
 * whole text in a bottom sheet. It scrolls away with the page ([ProfileCollapse]) and holds its space while the request runs
 * ([ProfileSpace]). The TV, the Mac, Linux and a wide Ravilo Web draw C · Header photo instead (DEB-8824, FR-5's TV amendment): the
 * photo and a *More* pill on DEB-7398's one line ([PersonHeaderPhoto], [PersonMoreButton]), and *More* opening [PersonProfilePanel].
 */

internal const val PERSON_PROFILE_TAG = "person-profile"
internal const val PERSON_PHOTO_TAG = "person-photo"
internal const val PERSON_PHOTO_INITIAL_TAG = "person-photo-initial"
internal const val PERSON_NAME_TAG = "person-name"
internal const val PERSON_CLUSTER_TAG = "person-cluster"
internal const val PERSON_FACTS_TAG = "person-facts"
internal const val PERSON_BIO_TAG = "person-bio"
internal const val PERSON_BIO_BLOCK_TAG = "person-bio-block"
internal const val PERSON_MORE_TAG = "person-more"
internal const val PERSON_SHEET_TAG = "person-sheet"
internal const val PERSON_PANEL_TAG = "person-panel"
internal const val PERSON_PANEL_PHOTO_TAG = "person-panel-photo"
internal const val PERSON_PANEL_NAME_TAG = "person-panel-name"
internal const val PERSON_PANEL_BIO_TAG = "person-panel-bio"
internal const val PERSON_PANEL_BIO_VIEW_TAG = "person-panel-bio-view"
internal const val PERSON_PANEL_STEP_LINES = 5

/**
 * FR-5 (DEB-8967) — the tallest height at most `maxHeight` that is a whole number of [linePx] lines. Until the text has been laid out once
 * ([linePx] is 0) it does nothing.
 */
private fun Modifier.wholeLines(linePx: Float): Modifier =
    if (linePx <= 0f) this else layout { measurable, constraints ->
        val lines = if (constraints.hasBoundedHeight) floor(constraints.maxHeight / linePx + 0.02f).toInt().coerceAtLeast(1) else 0
        val inner = if (lines > 0) constraints.copy(maxHeight = (lines * linePx).roundToInt().coerceAtMost(constraints.maxHeight)) else constraints
        val placeable = measurable.measure(inner)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
internal const val PERSON_PANEL_CLOSE_TAG = "person-panel-close"

/** FR-1 — the photo's box: 96 × 144 dp, 2:3. */
private val PHOTO_W = 96.dp
private val PHOTO_H = 144.dp
/** FR-5 — the biography block's held space: its 10 dp above, three 13 sp lines at 1.55, 9 dp, and the 30 dp *More*. */
private val BIO_RESERVE = 110.dp
/** A light theme keeps the photo's own plate dark (the house rule: a surface on artwork stays dark). */
private val PHOTO_PLATE_LIGHT = Color(0xFF0A0C13)
/** The initial's ink on that dark plate, since the theme's own `textSecondary` is dark in a light theme. */
private val PHOTO_INITIAL_LIGHT = Color(0xFFB9BDCB)

/**
 * FR-4's phone amendment: the profile holds the space for one facts line and three biography lines plus *More* while its request
 * runs. When the answer lands (or fails) it settles to its natural height if the viewer had not scrolled or touched the page, and
 * keeps the held space for the rest of the visit if they had. Both are latched: a touch after the page settled does not bring the
 * space back, and a touch before the answer keeps it however late the answer comes.
 */
internal class ProfileSpace(resolvedAtStart: Boolean) {
    var holding by mutableStateOf(!resolvedAtStart)
        private set
    private var touched = false

    fun touch() { touched = true }

    /** The answer landed, or failed. */
    fun resolved() { if (!touched) holding = false }
}

/**
 * FR-5 — "the profile scrolls away with the page": the grid's scroll first takes the header up, and a scroll back down brings the
 * header back only once the grid is at its own top. The facet bar and the grid are below it, so the bar rides up with the header
 * and then stays where it is, as it does on every other page.
 */
internal class ProfileCollapse {
    /** 0 = whole; negative = that many px scrolled off the top. */
    var offset by mutableFloatStateOf(0f)
    var full = 0
    private val remaining: Float get() = (full + offset).coerceAtLeast(0f)

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y >= 0f || remaining <= 0f) return Offset.Zero
            val take = maxOf(available.y, -remaining)
            offset = (offset + take).coerceIn(-full.toFloat(), 0f)
            return Offset(0f, take)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f || offset >= 0f) return Offset.Zero
            val give = minOf(available.y, -offset)
            offset = (offset + give).coerceAtMost(0f)
            return Offset(0f, give)
        }
    }

    fun reset() { offset = 0f }
}

/** The header's box, shortened by what has been scrolled off it. */
internal fun Modifier.collapsing(c: ProfileCollapse): Modifier = this
    .clipToBounds()
    .layout { m, cons ->
        val p = m.measure(cons.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        c.full = p.height
        val off = c.offset.coerceIn(-p.height.toFloat(), 0f)
        layout(p.width, (p.height + off).roundToInt().coerceAtLeast(0)) { p.place(0, off.roundToInt()) }
    }

/**
 * The profile row and the biography. [count] is null while the grid loads ([loadingCount] draws its place) and when it failed.
 * [carriedImageUrl] is the `w185` URL the face already drew; the profile's `h632` picture loads over it in the same box.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonCompactProfile(
    name: String,
    breadcrumb: String?,
    role: String?,
    count: Int?,
    loadingCount: Boolean,
    carriedImageUrl: String?,
    state: PersonProfileState,
    holding: Boolean,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val profile = (state as? PersonProfileState.Done)?.profile
    val facts = remember(profile, lang) { personFacts(profile, lang) }
    // FR-6 — what arrives fades in with the app's content fade-in; the carried-in row is never faded.
    val fade = rememberFadeInOnLoad(loading = state is PersonProfileState.Loading)
    Column(modifier.fillMaxWidth().testTag(PERSON_PROFILE_TAG)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PersonPhoto(name, carriedImageUrl, profile?.imageUrl)
            Column(Modifier.weight(1f)) {
                Text(
                    name, color = colors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk,
                    letterSpacing = (-0.3).sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(PERSON_NAME_TAG),
                )
                val countText = count?.let { n -> if (n == 1) str("browse.title_one") else str("browse.titles", mapOf("count" to n.toString())) }
                FlowRow(
                    Modifier.padding(top = 5.dp).testTag(PERSON_CLUSTER_TAG),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // Each `·` travels with the part that follows it, so a wrap never leaves a separator ending a line.
                    var leading = false
                    if (breadcrumb != null) { ClusterPart("◂ $breadcrumb", false, BROWSE_HEADER_CRUMB); leading = true }
                    if (role != null) { ClusterPart(role, leading, BROWSE_HEADER_ROLE); leading = true }
                    if (countText != null) ClusterPart(countText, leading, BROWSE_HEADER_COUNT)
                    else if (loadingCount) {
                        if (leading) Text("·", color = colors.textSecondary, fontSize = 12.sp, fontFamily = Sora)
                        Text(" ", fontSize = 12.sp, fontFamily = Sora, maxLines = 1,
                            modifier = Modifier.testTag(SEEDED_COUNT_SKELETON).size(width = 72.dp, height = 15.dp).skeleton(RoundedCornerShape(4.dp)))
                    }
                }
                if (facts.any) Column(Modifier.padding(top = 7.dp).fadeInOnLoad(fade).testTag(PERSON_FACTS_TAG)) {
                    for (line in listOfNotNull(facts.born, facts.died)) Text(
                        line, color = colors.textSecondary, fontSize = 12.sp, lineHeight = 17.4.sp, fontWeight = FontWeight.Medium, fontFamily = Sora,
                    )
                }
            }
        }
        PersonBioBlock(profile?.biography, holding, onMore, Modifier.fadeInOnLoad(fade))
    }
}

/** One part of the cluster, never broken inside; [dot] puts the `·` before it. */
@Composable
private fun ClusterPart(text: String, dot: Boolean, tag: String) {
    Text(
        (if (dot) "· " else "") + text, color = RaviloTheme.colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(tag),
    )
}

/** FR-5 — the biography under the row: 13 sp at 1.55, three lines, then *More* (only when the text is longer than three lines). */
@Composable
private fun PersonBioBlock(biography: String?, holding: Boolean, onMore: () -> Unit, modifier: Modifier) {
    val colors = RaviloTheme.colors
    if (biography == null && !holding) return
    Column(
        modifier.fillMaxWidth().testTag(PERSON_BIO_BLOCK_TAG).then(if (holding) Modifier.heightIn(min = BIO_RESERVE) else Modifier)
            .padding(start = 18.dp, end = 18.dp, top = 10.dp),
    ) {
        if (biography == null) return@Column
        var layout by remember(biography) { mutableStateOf<TextLayoutResult?>(null) }
        DescriptionText(
            biography, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 20.15.sp, fontFamily = Sora,
            maxLines = 3, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
            modifier = Modifier.testTag(PERSON_BIO_TAG),
        )
        if (layout?.hasVisualOverflow == true) {
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier.testTag(PERSON_MORE_TAG).height(30.dp).clip(RoundedCornerShape(15.dp))
                    .background(colors.fg.copy(alpha = 0.09f))
                    .semantics { role = Role.Button }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onMore)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(str("music.more"), color = colors.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1) }
        }
    }
}

/**
 * FR-1 — the photo, 96 × 144 dp on the phone. It starts as the `w185` picture the face already drew and the sharper [sharpUrl] loads over it in the same
 * box, so the box never changes size. A person with neither gets `CastCircle`'s single initial on `surfaceVariant`, scaled to the box.
 * The TV's header (35 × 52 dp) and its panel (110 × 165 dp) draw the same photo in their own box ([width], [height], [corner]).
 */
@Composable
internal fun PersonPhoto(
    name: String, carriedUrl: String?, sharpUrl: String?, modifier: Modifier = Modifier,
    width: Dp = PHOTO_W, height: Dp = PHOTO_H, corner: Dp = 14.dp, tag: String = PERSON_PHOTO_TAG,
) {
    val colors = RaviloTheme.colors
    val plate = if (colors.isLight) PHOTO_PLATE_LIGHT else colors.surfaceVariant
    Box(
        modifier.size(width, height).clip(RoundedCornerShape(corner)).background(plate).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        if (carriedUrl == null && sharpUrl == null) {
            Text(
                name.take(1), color = if (colors.isLight) PHOTO_INITIAL_LIGHT else colors.textSecondary,
                fontSize = (44f * width.value / PHOTO_W.value).sp, fontWeight = FontWeight.Bold, fontFamily = Sora,
                modifier = Modifier.testTag(PERSON_PHOTO_INITIAL_TAG),
            )
        }
        if (carriedUrl != null) RemoteImage(url = carriedUrl, contentDescription = name, modifier = Modifier.matchParentSize(), placeholderColor = Color.Transparent)
        // Transparent while it loads, so the picture under it stays until the sharper one has arrived.
        if (sharpUrl != null && sharpUrl != carriedUrl) RemoteImage(url = sharpUrl, contentDescription = null, modifier = Modifier.matchParentSize(), placeholderColor = Color.Transparent)
    }
}

/** FR-5 — *More*'s bottom sheet: the person's name over the whole biography, scrolling inside the sheet's 72 % of the screen. */
@Composable
internal fun PersonBioSheet(open: Boolean, name: String, biography: String?, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    HandsetSheet(visible = open, onDismiss = onClose) {
        Text(
            name, color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 18.dp).testTag(PERSON_SHEET_TAG)) {
            personParagraphs(biography).forEachIndexed { i, p ->
                if (i > 0) Spacer(Modifier.height(12.dp))
                DescriptionText(p, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 20.8.sp, fontFamily = Sora)
            }
        }
    }
}

/** The biography's paragraphs: TMDB separates them with a blank line, and nothing else in the text is edited (FR-2.4). */
internal fun personParagraphs(biography: String?): List<String> =
    (biography ?: "").split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }

/**
 * DEB-8824 (DEB-8652, FR-5's TV amendment) — *More* is drawn only when the panel has something the line does not: a biography or a
 * date. Until the answer lands, and for a person TMDB knows nothing about, there is no pill (FR-4, FR-6).
 */
internal fun personHasMore(profile: PersonProfile?, lang: String): Boolean =
    profile != null && (!profile.biography.isNullOrBlank() || personFacts(profile, lang).any)

/** C · Header photo's line: 136 canvas px, which is 68 dp at the TV's density 320. */
internal val PERSON_LINE_HEIGHT = 68.dp
/** The TV's `PageTitle` is 28 sp; a computer's is 30 sp, and the line's photo, pill and height scale with it (FR-5: "scaled to match"). */
internal fun personHeaderScale(desktop: Boolean): Float = if (desktop) 30f / 28f else 1f

/** The line's photo: 35 × 52 dp (70 × 104 px), corners of 4 dp, the carried-in `w185` picture only (the header never needs the larger one). */
@Composable
internal fun PersonHeaderPhoto(name: String, carriedUrl: String?, scale: Float, modifier: Modifier = Modifier) {
    PersonPhoto(name, carriedUrl, null, modifier, width = (35 * scale).dp, height = (52 * scale).dp, corner = (4 * scale).dp)
}

/**
 * The line's *More*: a 22 dp pill (44 px) in 10 sp Sora SemiBold (20 px) with 10 dp side padding and a small ▾. Focused it is the app's
 * inverted pill fill. It is the profile's only focus stop: Up goes to the app bar, Down into the page, and Left and Right stay on it.
 */
@Composable
internal fun PersonMoreButton(
    focusRequester: FocusRequester, scale: Float, onOpen: () -> Unit, onUp: () -> Unit, onDown: () -> Unit, modifier: Modifier = Modifier,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    // DEB-11330 (FR-2) — on the TV the person page's *More* is the secondary button: `text` at 14 % at rest, the white face in focus with the label `faceInk`, grown 1.05.
    val look = rememberRowLook(focused, CircleShape, colors, colors.text.copy(alpha = SECONDARY_REST_ALPHA),
        Modifier.clip(CircleShape).background(if (focused) colors.text else colors.fg.copy(alpha = 0.09f)), grow = GROW_CONTROL, faceColor = colors.text)
    val ink = if (look.tv) colors.text else if (focused) colors.background else colors.text
    Row(
        modifier.testTag(PERSON_MORE_TAG).height((22 * scale).dp).then(look.surface)
            .dpadFocusable(
                focusRequester = focusRequester, onFocused = { focused = true }, onBlurred = { focused = false },
                onSelect = onOpen, onUp = onUp, onDown = onDown, onLeft = { }, onRight = { },
            )
            .padding(horizontal = (10 * scale).dp)
            .then(look.ink()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(str("music.more"), color = ink, fontSize = (10 * scale).sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
        Spacer(Modifier.width((5 * scale).dp))
        TriangleGlyph(GlyphDirection.DOWN, ink, (8 * scale).dp)
    }
}

/**
 * *More*'s panel, centred over a scrim: 780 × (at most 460) dp, corners of 12 dp, 22 / 24 dp padding. The photo (110 × 165 dp, the larger
 * `image_url` once it has loaded) on the left; on the right the name (21 sp), the facts (10.5 sp), the whole biography (10.5 sp at 1.6,
 * 9 dp between paragraphs) and *Close*, a 26 dp pill focused on open. The text scrolls with the D-pad's Up and Down while *Close* holds
 * focus, and *Close* stays at the panel's foot. Back, Escape, *Close* or a click outside call [onClose]; focus stays inside until then.
 */
@Composable
internal fun PersonProfilePanel(name: String, profile: PersonProfile?, carriedUrl: String?, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val facts = remember(profile, lang) { personFacts(profile, lang) }
    val closeFR = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // The real height of one biography line in px (what the text layout measured), and of the viewport the biography scrolls in.
    var linePx by remember { mutableStateOf(0f) }
    var viewPx by remember { mutableStateOf(0) }
    /** A D-pad step is whole lines: [PERSON_PANEL_STEP_LINES] of them, or one fewer than the viewport shows when it is shorter. */
    fun scrollBy(direction: Int) {
        if (linePx <= 0f) return
        val shown = (viewPx / linePx + 0.02f).toInt()
        val step = PERSON_PANEL_STEP_LINES.coerceAtMost(shown - 1).coerceAtLeast(1)
        val line = (scroll.value / linePx).roundToInt() + direction * step
        scope.launch { scroll.animateScrollTo((line * linePx).roundToInt().coerceIn(0, scroll.maxValue)) }
    }
    LaunchedEffect(Unit) { closeFR.requestFocusAwaiting() }
    // The system Back off a TV (a phone-width window never gets here, but a Mac's or a browser's does).
    PlatformBackHandler(enabled = !isTvPlatform, onBack = onClose)
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.fillMaxSize().background(Color(0xFF05060A).copy(alpha = 0.72f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .keepsFocusInside(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(24.dp).widthIn(max = 780.dp).fillMaxWidth().heightIn(max = 460.dp)
                .clip(shape).background(colors.surface).border(0.5.dp, colors.fg.copy(alpha = 0.10f), shape)
                // A click inside the panel is the panel's, not the scrim's.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .padding(horizontal = 24.dp, vertical = 22.dp)
                .testTag(PERSON_PANEL_TAG),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            PersonPhoto(name, carriedUrl, profile?.imageUrl, width = 110.dp, height = 165.dp, corner = 6.dp, tag = PERSON_PANEL_PHOTO_TAG)
            Column(Modifier.weight(1f)) {
                Text(
                    name, color = colors.text, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk,
                    letterSpacing = (-0.4).sp, modifier = Modifier.testTag(PERSON_PANEL_NAME_TAG),
                )
                if (facts.any) Column(Modifier.padding(top = 6.dp)) {
                    for (line in listOfNotNull(facts.born, facts.died)) Text(
                        line, color = colors.textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, fontFamily = Sora,
                    )
                }
                // FR-5 (DEB-8967): only the biography scrolls, in a viewport that is a whole number of its own lines tall, so the last line at
                // rest is never cut through its glyphs; the paragraph gap is one more line, so every line stays on that grid.
                Column(
                    Modifier.weight(1f, fill = false).padding(top = 11.dp).wholeLines(linePx).onSizeChanged { viewPx = it.height }
                        .testTag(PERSON_PANEL_BIO_VIEW_TAG).verticalScroll(scroll),
                ) {
                    Column(Modifier.testTag(PERSON_PANEL_BIO_TAG)) {
                        personParagraphs(profile?.biography).forEachIndexed { i, p ->
                            if (i > 0) Spacer(Modifier.height(if (linePx > 0f) with(density) { linePx.toDp() } else 16.8.dp))
                            DescriptionText(
                                p, color = colors.textSecondary, fontSize = 10.5.sp, lineHeight = 16.8.sp, fontFamily = Sora,
                                onTextLayout = { if (i == 0 && it.lineCount > 0) linePx = it.getLineBottom(0) - it.getLineTop(0) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(11.dp))
                var focused by rememberFocusVisual()
                val closeLook = rememberRowLook(focused, CircleShape, colors, colors.text.copy(alpha = SECONDARY_REST_ALPHA),
                    Modifier.clip(CircleShape).background(if (focused) colors.text else colors.fg.copy(alpha = 0.09f)), grow = GROW_CONTROL, faceColor = colors.text)
                Row(
                    Modifier.testTag(PERSON_PANEL_CLOSE_TAG).height(26.dp).then(closeLook.surface)
                        .dpadFocusable(
                            focusRequester = closeFR, onFocused = { focused = true }, onBlurred = { focused = false },
                            onSelect = onClose, onBack = onClose, onLeft = { }, onRight = { },
                            onUp = { scrollBy(-1) },
                            onDown = { scrollBy(1) },
                        )
                        .padding(horizontal = 13.dp)
                        .then(closeLook.ink()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(str("action.close"), color = if (closeLook.tv) colors.text else if (focused) colors.background else colors.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
                }
            }
        }
    }
}
