package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.DeskIcon
import dev.jellystructure.ravilo.ui.components.flagFor
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import org.jetbrains.compose.resources.painterResource

/**
 * DEB-10069 (DEB-9778 FR-5; frames tv-07 … tv-13) — the calm player's Audio & Subs: the lists side by side. Stateless, like [TrackPicker]: the keys are
 * [PlayerScreenState]'s (`calmPanelKey`, `pickerSelect`, `pickerBack`), this only draws what they decided. Where the shipped picker rings the focused
 * row, here the one list that is lit has its heading in full ink over a line and its focused row is the white face; the others are at 70 % ink with
 * their chosen row a quiet lifted fill. The rows are the shipped picker's, read from the same groups.
 *
 * [lit] / [row] are the focus; [level] 1 opens [row]'s versions in place, in the lit list ([versionRow]). [picked] is the row just chosen, ticked
 * through the 240 ms hold. [selectedAudio] / [selectedSub] / [selectedPicture] are the flat indices that are on now (Off is -1).
 */
@Composable
internal fun CalmTrackPanel(
    colors: RaviloColors,
    lit: Int,
    row: Int,
    level: Int,
    versionRow: Int,
    audioGroups: List<PickerLanguage>,
    subGroups: List<PickerLanguage>,
    pictureGroups: List<PickerLanguage>,
    selectedAudio: Int,
    selectedSub: Int,
    selectedPicture: Int,
    picked: CalmPicked?,
    tail: List<AudioTailRow>,
    soundRow: SoundPickerUi?,
    nightRow: NightSoundUi?,
    onTapRow: (list: Int, row: Int) -> Unit,
    onTapVersion: (Int) -> Unit,
    onTapBack: () -> Unit,
    onTapSound: (Int) -> Unit,
    onTapNight: () -> Unit,
    surface: CalmSurface = CalmSurface.TV,
    subtitleSize: Char = 'M',
    onSubtitleSize: ((Char) -> Unit)? = null,
    focusByPointer: Boolean = true,
) {
    val three = pictureGroups.isNotEmpty()
    val showSize = onSubtitleSize != null && calmShowsSubtitleSize(surface)   // DEB-11096 (FR-20)
    val pm = calmPanelMetrics(surface, focusByPointer)
    CompositionLocalProvider(LocalCalmPanelMetrics provides pm) {
    Box(
        Modifier
            .padding(end = pm.gutter, bottom = pm.bottom, top = pm.top)
            .then(if (surface == CalmSurface.PHONE) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
            .width(if (three) pm.widthThree else pm.width)
            .then(if (surface == CalmSurface.PHONE) Modifier.fillMaxHeight() else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(CalmPanelPlate)
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
            .padding(11.dp)
            .testTag(CALM_TRACKS_TAG),
    ) {
        // *Sound plays on* opens today's speaker list, which fills the panel as it does in the shipped picker.
        if (soundRow?.level == true) { Column { SoundChoiceLevel(soundRow, colors, onTap = onTapSound) }; return@Box }
        Row(Modifier.height(IntrinsicSize.Min)) {
            CalmColumn(
                CALM_LIST_AUDIO, lit, Modifier.weight(1f),
                heading = { CalmHeading(str("player.tab_audio"), lit == CALM_LIST_AUDIO) },
            ) { alpha ->
                CalmRows(
                    list = CALM_LIST_AUDIO, groups = audioGroups, tailRows = tail.size, lit = lit, row = row, level = level, versionRow = versionRow,
                    selectedFlat = selectedAudio, picked = picked, alpha = alpha, onTapRow = onTapRow, onTapVersion = onTapVersion,
                    tailContent = { i -> CalmTailRowView(tail[i], first = i == 0, nightRow, soundRow, rowFocused = lit == CALM_LIST_AUDIO && level == 0 && row == audioGroups.size + i, onTapNight, onTapSound = { onTapSound(-1) }) },
                )
            }
            Spacer(Modifier.width(14.dp))
            CalmColumn(
                CALM_LIST_SUBTITLES, lit, Modifier.weight(1f),
                heading = { CalmHeading(str("player.tab_subtitles"), lit == CALM_LIST_SUBTITLES) },
            ) { alpha ->
                CalmRows(
                    list = CALM_LIST_SUBTITLES, groups = subGroups, tailRows = if (showSize) 1 else 0, lit = lit, row = row, level = level, versionRow = versionRow,
                    selectedFlat = selectedSub, picked = picked, alpha = alpha, onTapRow = onTapRow, onTapVersion = onTapVersion,
                    tailContent = { CalmSubtitleSizeFoot(colors, subtitleSize, onSubtitleSize!!) },
                )
            }
            if (three) {
                Spacer(Modifier.width(14.dp))
                CalmColumn(
                    CALM_LIST_PICTURE, lit, Modifier.weight(0.62f),
                    heading = { CalmHeading(str("player.tab_picture"), lit == CALM_LIST_PICTURE) },
                ) { alpha ->
                    CalmRows(
                        list = CALM_LIST_PICTURE, groups = pictureGroups, tailRows = 0, lit = lit, row = row, level = 0, versionRow = 0,
                        selectedFlat = selectedPicture, picked = picked, alpha = alpha, onTapRow = onTapRow, onTapVersion = onTapVersion,
                    )
                }
            }
        }
    }
    }
}

/**
 * The panel stands bottom right on the TV, inside the gutter and above the row (tv-07): two lists cover about 14 % of the screen, three 18 %.
 * DEB-10072 — on the desktop it stands above the bar (desktop-04), and on the phone it is a sheet down the right edge (phone-04, 560 × 392 dp), with
 * the phone's floors (rows 48 dp, text 13 sp) and the desktop's (rows 50 px). Every size in this file reads the one [CalmPanelMetrics].
 */
internal class CalmPanelMetrics(
    val gutter: Dp, val bottom: Dp, val top: Dp, val width: Dp, val widthThree: Dp,
    val row: Dp, val versionRow: Dp, val tailRow: Dp, val text: TextUnit, val small: TextUnit,
    /** DEB-10380 — a touch or a mouse (the phone, the desktop) draws no white face (FR-4, R298): the focused row is a lifted grey fill and keeps its ink. */
    val pointer: Boolean = false,
    /**
     * DEB-12111 (FR-24) — on a pointer surface, whether the focused row got there by the mouse. Only then is it the lifted grey; a key's focus on the desktop is the theme's face.
     * The phone has no key focus to show (its touch), so it reads true whatever the state says.
     */
    val focusByPointer: Boolean = true,
)

internal fun calmPanelMetrics(surface: CalmSurface, focusByPointer: Boolean = true): CalmPanelMetrics = when (surface) {
    CalmSurface.TV -> CalmPanelMetrics(48.dp, 122.dp, 0.dp, 430.dp, 559.dp, 34.dp, 49.dp, 41.dp, 12.sp, 10.sp)
    CalmSurface.PHONE -> CalmPanelMetrics(10.dp, 10.dp, 10.dp, 560.dp, 620.dp, 48.dp, 56.dp, 48.dp, 14.sp, 13.sp, pointer = true)
    CalmSurface.DESKTOP -> CalmPanelMetrics(40.dp, 153.dp, 0.dp, 600.dp, 780.dp, 50.dp, 58.dp, 50.dp, 14.sp, 13.sp, pointer = true, focusByPointer = focusByPointer)
}

internal val LocalCalmPanelMetrics = compositionLocalOf { calmPanelMetrics(CalmSurface.TV) }

@Composable private fun calmText(): TextUnit = LocalCalmPanelMetrics.current.text
@Composable private fun calmSmall(): TextUnit = LocalCalmPanelMetrics.current.small
private val CalmPanelPlate = Color(0xF50E111B)
internal const val CALM_TRACKS_TAG = "player-calm-tracks"
internal fun calmListTag(list: Int, row: Int) = "player-calm-list-$list-row-$row"

/** One list: [list] is lit when the focus is in it; every other list is at 70 % ink, its chosen row a quiet lifted fill. The change is one 150 ms fade. */
@Composable
private fun CalmColumn(list: Int, lit: Int, modifier: Modifier, heading: @Composable () -> Unit, content: @Composable ColumnScope.(alpha: Float) -> Unit) {
    val reduced = LocalReducedMotion.current
    val alpha by animateFloatAsState(if (list == lit) 1f else 0.7f, calmSpec(reduced, RaviloMotion.CALM_LIST_MS), label = "calmList")
    Column(modifier.fillMaxHeight()) {
        heading()
        content(alpha)
    }
}

/** A list's heading: a word, and when the focus is in the list a short line under it that follows the focus (FR-5 rule 2). */
@Composable
private fun CalmHeading(text: String, lit: Boolean) {
    val reduced = LocalReducedMotion.current
    val ink by animateFloatAsState(if (lit) 1f else 0.7f, calmSpec(reduced, RaviloMotion.CALM_LIST_MS), label = "calmHeadInk")
    val line by animateFloatAsState(if (lit) 1f else 0f, calmSpec(reduced, RaviloMotion.CALM_LIST_MS), label = "calmHeadLine")
    val accent = dev.jellystructure.ravilo.ui.theme.RaviloTheme.colors.accent
    Column(Modifier.padding(start = 4.dp, bottom = 3.dp)) {
        Text(text, color = Color.White.copy(alpha = ink), fontSize = calmText(), fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, maxLines = 1)
        Spacer(Modifier.height(5.dp))
        Box(Modifier.size(width = 23.dp, height = 2.dp).graphicsLayer { alpha = line; scaleX = 0.4f + 0.6f * line; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }.clip(RoundedCornerShape(1.dp)).background(accent))
    }
    Spacer(Modifier.height(4.dp))
}

/**
 * The rows of one list (or, at [level] 1 in the lit list, the versions of [row] in place under a header that says which language and how many). A list
 * past [CALM_LIST_WINDOW_ROWS] rows draws a window of them with a thumb; the window follows the focused row, or the chosen row of a list that is not lit.
 * [tailRows] are the Audio list's foot rows (Night sound, *Sound plays on*), pinned under the list.
 */
@Composable
private fun ColumnScope.CalmRows(
    list: Int, groups: List<PickerLanguage>, tailRows: Int, lit: Int, row: Int, level: Int, versionRow: Int, selectedFlat: Int, picked: CalmPicked?, alpha: Float,
    onTapRow: (Int, Int) -> Unit, onTapVersion: (Int) -> Unit, tailContent: @Composable (Int) -> Unit = {},
) {
    val isLit = lit == list
    val lang = LocalLang.current
    val inVersions = isLit && level == 1 && groups.getOrNull(row)?.versions?.size?.let { it > 1 } == true
    val shown = if (picked?.list == list) picked.row else groups.indexOfFirst { g -> g.versions.any { it.flatIndex == selectedFlat } }
    val focusRow = if (isLit) row.coerceAtMost((groups.size - 1).coerceAtLeast(0)) else shown.coerceAtLeast(0)
    var start by remember(list, inVersions) { mutableIntStateOf(0) }
    val total = if (inVersions) groups[row].versions.size else groups.size
    start = calmWindowStart(total, if (inVersions) versionRow else focusRow, start)
    val thumb = calmThumb(total, start)

    if (inVersions) {
        CalmVersionsHeader(groups[row], lang)
        val group = groups[row]
        Column(Modifier.alpha(alpha).thumbBehind(thumb)) {
            for (i in start until (start + CALM_LIST_WINDOW_ROWS).coerceAtMost(group.versions.size)) {
                val v = group.versions[i]
                val on = if (picked?.list == list) picked.version == i else v.flatIndex == selectedFlat
                CalmVersionRow(group, v, selected = on, focused = i == versionRow, lang = lang, onTap = { onTapVersion(i) })
                Spacer(Modifier.height(3.dp))
            }
        }
        return
    }
    Box(Modifier.alpha(alpha).thumbBehind(thumb)) {
        Column {
            for (i in start until (start + CALM_LIST_WINDOW_ROWS).coerceAtMost(groups.size)) {
                val g = groups[i]
                val on = i == shown
                CalmTrackRow(
                    group = g, selected = on, focused = isLit && i == row, lang = lang, selectedFlat = selectedFlat, isSubtitle = list == CALM_LIST_SUBTITLES,
                    picture = list == CALM_LIST_PICTURE, onTap = { onTapRow(list, i) }, modifier = Modifier.testTag(calmListTag(list, i)),
                )
                Spacer(Modifier.height(3.dp))
            }
        }
    }
    if (tailRows > 0) {
        Spacer(Modifier.weight(1f))
        Column(Modifier.alpha(alpha)) { for (i in 0 until tailRows) tailContent(i) }
    }
}

/** FR-5 — the thumb, 4 dp wide at the list's right edge, 44 % white: where in a long list the window is. */
private fun Modifier.thumbBehind(thumb: Pair<Float, Float>?): Modifier =
    if (thumb == null) this else this.drawBehind {
        val w = 4.dp.toPx()
        drawRoundRect(Color.White.copy(alpha = 0.44f), Offset(size.width - w, thumb.first * size.height), Size(w, thumb.second * size.height), CornerRadius(w / 2))
    }.padding(end = 6.dp)

private fun Modifier.alpha(a: Float): Modifier = if (a >= 1f) this else this.graphicsLayer { alpha = a }

// ─── Rows ─────────────────────────────────────────────────────────────────────

/**
 * A row's face: the theme's `focusRing` with a dark label when the focus is on it (FR-24), a quiet lift when it is the one that is on, nothing at rest. One 150 ms fade.
 * DEB-10380 — on a pointer surface the focused row (the sheet opens with it on the chosen row) is the lifted grey and its label keeps its ink.
 */
@Composable
private fun CalmRowFace(
    focused: Boolean, selected: Boolean, modifier: Modifier, onTap: () -> Unit, minHeight: androidx.compose.ui.unit.Dp = LocalCalmPanelMetrics.current.row,
    content: @Composable RowScope.(ink: Color) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val metrics = LocalCalmPanelMetrics.current
    val lift = metrics.pointer && metrics.focusByPointer   // DEB-12111 (FR-24) — the mouse's focus is the lift; a key's, on the desktop, is the face
    val onFace = focused && !lift
    // FR-24 — the focused row is the theme's `focusRing`; a full-width row grows nothing (the shared face's rule for a row that fills a column).
    val rest by animateColorAsState(
        when { focused && lift -> CalmLifted; selected -> Color.White.copy(alpha = 0.07f); else -> Color.Transparent },
        calmSpec(reduced, RaviloMotion.CALM_FOCUS_MS), label = "calmRowFace",
    )
    val face = rememberFocusFace(onFace, RoundedCornerShape(8.dp), rest, RaviloTheme.colors.focusRing, grow = 1f)
    val ink = rememberCalmInk(onFace)
    Row(
        modifier.fillMaxWidth().heightIn(min = minHeight).then(face.modifier).clip(RoundedCornerShape(8.dp)).clickable(onClick = onTap).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content(ink) }
}

/** FR-8 — the old tick fades and the new one grows from 60 %; it is a tick and a tint, never colour alone. */
@Composable
private fun CalmTick(selected: Boolean, ink: Color) {
    val reduced = LocalReducedMotion.current
    val t by animateFloatAsState(if (selected) 1f else 0f, calmSpec(reduced, RaviloMotion.CALM_TICK_MS), label = "calmTick")
    val rest = ink.copy(alpha = 0.34f)
    Box(
        Modifier.size(13.dp).clip(CircleShape).border(1.dp, rest, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (t > 0f) Box(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = t; val k = RaviloMotion.CALM_TICK_FROM_SCALE + (1f - RaviloMotion.CALM_TICK_FROM_SCALE) * t; scaleX = k; scaleY = k
            }.background(ink, CircleShape),
            contentAlignment = Alignment.Center,
        ) { CheckGlyph(if (ink.luminance() > 0.5f) CalmFaceInk else Color.White, 7.dp) }
    }
}

@Composable
private fun CalmChip(text: String, ink: Color) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(ink.copy(alpha = 0.08f)).border(1.dp, ink.copy(alpha = 0.22f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(text, color = ink, fontSize = calmSmall(), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A row of Audio or Subtitles (or, for [picture], a version of the film): the tick, the flag, the name and the badges of the version that is playing.
 * A language with several versions says how many and points ›; OK opens them in place (R195 §A, R197).
 */
@Composable
private fun CalmTrackRow(
    group: PickerLanguage, selected: Boolean, focused: Boolean, lang: String, selectedFlat: Int, isSubtitle: Boolean, picture: Boolean,
    onTap: () -> Unit, modifier: Modifier = Modifier,
) {
    CalmRowFace(focused, selected, modifier, onTap) { ink ->
        CalmTick(selected, ink)
        Spacer(Modifier.width(7.dp))
        if (picture) {
            Text(group.sampleTitle.orEmpty(), color = ink, fontSize = calmText(), fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            return@CalmRowFace
        }
        PickerGlyphBox(group.language, group.isOff, group.isUnnamed, isSubtitle, boxSize = DpSize(22.dp, 16.dp))
        Spacer(Modifier.width(7.dp))
        val (name, code) = when {
            group.isOff -> str("off") to null
            group.isUnnamed -> str("player.unnamed") to null
            else -> pickerRowName(group, lang)
        }
        val single = group.versions.size <= 1
        // R238 — a row with several versions captions itself with the badges of the one that is playing; with one, of that one.
        val badges = if (group.isOff) emptyList() else languageRowBadges(group, selectedFlat)
        CalmLabelRow(
            Modifier.weight(1f),
            name = { Text(name, color = ink, fontSize = calmText(), fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            code = code?.let { c -> { Text(c, color = ink.copy(alpha = 0.8f), fontSize = calmSmall(), maxLines = 1) } },
            chips = badges.map { b -> { CalmChip(b, ink) } },
            tail = if (single) null else ({
                Text(t("player.versions_count", lang, mapOf("n" to group.versions.size.toString())), color = ink.copy(alpha = 0.8f), fontSize = calmSmall(), maxLines = 1)
                Spacer(Modifier.width(2.dp))
                DeskIcon(DeskIcon.FORWARD, ink.copy(alpha = 0.8f), 10.dp)
            }),
            // DEB-10390 — when the chip of the version that is on would not fit beside the whole tail, the tail gives up its words: *2 ›*, then *›*.
            shortTails = if (single) emptyList() else listOf<@Composable RowScope.() -> Unit>(
                {
                    Text(group.versions.size.toString(), color = ink.copy(alpha = 0.8f), fontSize = calmSmall(), maxLines = 1)
                    Spacer(Modifier.width(2.dp))
                    DeskIcon(DeskIcon.FORWARD, ink.copy(alpha = 0.8f), 10.dp)
                },
                { DeskIcon(DeskIcon.FORWARD, ink.copy(alpha = 0.8f), 10.dp) },
            ),
        )
    }
}

private const val MIN_CUT_CHIP_DP = 40

/**
 * DEB-10337 (FR-5: the rows are today's) — a row's label the way the shipped picker lays it out: the name takes its width first, then the
 * *n versions ›* that follows a language with several versions, then the chips, each whole, for as long as one fits. A chip that does not fit is left
 * off, never allowed to push the name down to an ellipsis (the chips used to be measured first and the name took what was left). The tail sits at the right end.
 *
 * DEB-10390 (R238: a row with several versions captions itself with the badges of the one that is on) — the chip of the version that is on outranks the
 * *n versions* words. When the first chip does not fit beside the whole [tail], the row tries each of [shortTails] (widest first: *2 ›*, then *›*), and
 * only when the chip fits beside none of them is it left off and the whole tail kept.
 *
 * DEB-10444 — a chip too wide for the row even beside *›* (*Sound described* on the TV's Subtitles row) is still the version that is on: when [shortTails]
 * are given and the row has [MIN_CUT_CHIP_DP] or more left beside the narrowest of them, the first chip is shown cut with an ellipsis rather than left off, so
 * the row never reads like the standard version. Without [shortTails] a chip that does not fit is still left off whole.
 */
@Composable
internal fun CalmLabelRow(
    modifier: Modifier = Modifier,
    name: @Composable () -> Unit,
    code: (@Composable () -> Unit)? = null,
    chips: List<@Composable () -> Unit> = emptyList(),
    tail: (@Composable RowScope.() -> Unit)? = null,
    shortTails: List<@Composable RowScope.() -> Unit> = emptyList(),
) {
    Layout(
        content = {
            Box { name() }
            Box { code?.invoke() }
            Row(verticalAlignment = Alignment.CenterVertically) { tail?.invoke(this) }
            chips.forEach { chip -> Box { chip() } }
            shortTails.forEach { short -> Row(verticalAlignment = Alignment.CenterVertically) { short(this) } }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val loose = Constraints(maxWidth = maxW)
        val gapChip = 6.dp.roundToPx()
        val gapCode = 4.dp.roundToPx()
        val gapTail = 6.dp.roundToPx()
        val chipMeasurables = measurables.subList(3, 3 + chips.size)
        val shortMeasurables = measurables.subList(3 + chips.size, measurables.size)

        // A Measurable is measured once, so the candidates are sized by their intrinsic widths and only the choice is measured.
        fun w(m: androidx.compose.ui.layout.Measurable) = m.maxIntrinsicWidth(Int.MAX_VALUE)
        class Fit(val tailM: androidx.compose.ui.layout.Measurable?, val tailW: Int, val showCode: Boolean, val chipCount: Int)
        fun fit(tailM: androidx.compose.ui.layout.Measurable?): Fit {
            val tailW = tailM?.let { w(it) + gapTail } ?: 0
            var used = if (maxW == Int.MAX_VALUE) w(measurables[0]) else minOf(w(measurables[0]), (maxW - tailW).coerceAtLeast(0))
            val showCode = code != null && used + gapCode + w(measurables[1]) + tailW <= maxW
            if (showCode) used += gapCode + w(measurables[1])
            var n = 0
            for (m in chipMeasurables) {
                val cw = w(m)
                if (used + gapChip + cw + tailW > maxW) break
                used += gapChip + cw; n++
            }
            return Fit(tailM, tailW, showCode, n)
        }

        var best = fit(if (tail != null) measurables[2] else null)
        if (chips.isNotEmpty() && best.chipCount == 0) {
            shortMeasurables.firstNotNullOfOrNull { m -> fit(m).takeIf { it.chipCount > 0 } }?.let { best = it }
        }
        // DEB-10444 — nothing fit whole: cut the first chip to what is left beside the narrowest tail.
        var cutChipW = 0
        if (chips.isNotEmpty() && best.chipCount == 0 && shortMeasurables.isNotEmpty() && maxW != Int.MAX_VALUE) {
            val narrow = fit(shortMeasurables.last())
            val room = maxW - narrow.tailW - w(measurables[0]).coerceAtMost((maxW - narrow.tailW).coerceAtLeast(0)) - gapChip
            if (room >= MIN_CUT_CHIP_DP.dp.roundToPx()) { best = Fit(narrow.tailM, narrow.tailW, false, 0); cutChipW = room }
        }
        val tailP = best.tailM?.measure(loose)
        val tailW = best.tailW
        val nameP = measurables[0].measure(Constraints(maxWidth = if (maxW == Int.MAX_VALUE) maxW else (maxW - tailW).coerceAtLeast(0)))
        val codeP = if (best.showCode) measurables[1].measure(loose) else null
        val chipPs = if (cutChipW > 0) listOf(chipMeasurables.first().measure(Constraints(maxWidth = minOf(cutChipW, w(chipMeasurables.first()))))) else chipMeasurables.take(best.chipCount).map { it.measure(loose) }
        val used = nameP.width + (codeP?.let { gapCode + it.width } ?: 0) + chipPs.sumOf { gapChip + it.width }
        val width = if (maxW == Int.MAX_VALUE) used + tailW else maxW
        val height = maxOf(nameP.height, codeP?.height ?: 0, tailP?.height ?: 0, chipPs.maxOfOrNull { it.height } ?: 0)
        layout(width, height) {
            var x = 0
            nameP.placeRelative(x, (height - nameP.height) / 2); x += nameP.width
            codeP?.let { x += gapCode; it.placeRelative(x, (height - it.height) / 2); x += it.width }
            chipPs.forEach { x += gapChip; it.placeRelative(x, (height - it.height) / 2); x += it.width }
            tailP?.let { it.placeRelative(width - it.width, (height - it.height) / 2) }
        }
    }
}

/** The header of a language that is open in place (tv-10): back, its flag, its name and how many versions. It stands where the list's heading stood. */
@Composable
private fun CalmVersionsHeader(group: PickerLanguage, lang: String) {
    Row(Modifier.padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("‹", color = Color.White, fontSize = calmText(), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(5.dp))
        if (!group.isUnnamed) flagFor(group.language)?.let {
            Image(painterResource(it), null, Modifier.size(width = 16.dp, height = 11.dp).clip(RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(5.dp))
        }
        Text(if (group.isUnnamed) str("player.unnamed") else groupDisplayName(group, lang), color = Color.White, fontSize = calmText(), fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text(t("player.versions_count", lang, mapOf("n" to group.versions.size.toString())), color = Color.White.copy(alpha = 0.8f), fontSize = calmSmall(), maxLines = 1)
    }
}

/** One version under › — its name and badges, and under them the shipped sentence that says what it is (R195 §B, §C, §E). */
@Composable
private fun CalmVersionRow(group: PickerLanguage, version: PickerVersion, selected: Boolean, focused: Boolean, lang: String, onTap: () -> Unit) {
    val baseName = if (group.isUnnamed) t("player.version_n", lang, mapOf("n" to (version.ordinal + 1).toString())) else groupDisplayName(group, lang)
    val ambiguous = !group.isUnnamed && version.clusterSize > 1
    val (name, editionChip) = pickerVersionNameAndChip(group, version, baseName, lang)   // DEB-10754 (FR-7)
    val badges = listOfNotNull(editionChip) + version.badges + listOfNotNull(
        version.region?.name?.takeIf { version.kind == VariantKind.PLAIN || version.region.flag != null },
        if (selected) t("player.now_showing", lang).takeIf { group.isUnnamed || ambiguous } else null,
    )
    CalmRowFace(focused, selected, Modifier.padding(vertical = 0.dp), onTap, minHeight = LocalCalmPanelMetrics.current.versionRow) { ink ->
        CalmTick(selected, ink)
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
            // DEB-10390 — the chips wrap under the name rather than running off the panel's edge (*Vises nu* was cut to *Vise*).
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(name, color = ink, fontSize = calmText(), fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                badges.forEach { CalmChip(it, ink) }
            }
            Text(versionSentence(version, group.isUnnamed, lang), color = ink.copy(alpha = 0.8f), fontSize = calmSmall(), modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** DEB-11096 (FR-20; FR-R244-10, FR-R329-5) — the Subtitles list's foot row, S / M / L, under a rule as *Sound plays on* sits under Audio. On this device, for this play. */
@Composable
private fun CalmSubtitleSizeFoot(colors: RaviloColors, current: Char, onPick: (Char) -> Unit) {
    Spacer(Modifier.height(4.dp))
    Box(Modifier.padding(horizontal = 4.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
    Box(Modifier.padding(horizontal = 4.dp).testTag(CALM_SUB_SIZE_TAG)) { SubtitleSizeRow(colors, current, str("pl.sub_size_note"), onPick) }
}

internal const val CALM_SUB_SIZE_TAG = "player-calm-sub-size"

/** The Audio list's foot rows: Night sound (today's, DEB-10059), then *Sound plays on · This TV ›*, which ends the list (tv-12). A rule sets them apart from the tracks. */
@Composable
private fun CalmTailRowView(
    row: AudioTailRow, first: Boolean, nightRow: NightSoundUi?, soundRow: SoundPickerUi?, rowFocused: Boolean, onTapNight: () -> Unit, onTapSound: () -> Unit,
) {
    if (first) {
        Spacer(Modifier.height(4.dp))
        Box(Modifier.padding(horizontal = 4.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
        Spacer(Modifier.height(4.dp))
    }
    when (row) {
        AudioTailRow.NIGHT_SOUND -> nightRow?.let {
            CalmRowFace(rowFocused, false, Modifier.testTag("tv-night-sound"), onTapNight, minHeight = LocalCalmPanelMetrics.current.tailRow) { ink ->
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(str("sound.night"), color = ink.copy(alpha = 0.8f), fontSize = calmText(), fontFamily = Sora, maxLines = 1)
                    Text(str(it.hintKey), color = ink.copy(alpha = 0.8f), fontSize = calmSmall(), fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(str(nightSoundValueKey(it.on)), color = ink, fontSize = calmText(), fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
            }
        }
        AudioTailRow.SOUND_PLAYS_ON -> soundRow?.let {
            CalmRowFace(rowFocused, false, Modifier, onTapSound, minHeight = LocalCalmPanelMetrics.current.tailRow) { ink ->
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(str("sound.plays_on"), color = ink.copy(alpha = 0.8f), fontSize = calmText(), fontFamily = Sora, maxLines = 1)
                    Text(it.place, color = ink, fontSize = calmText(), fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DeskIcon(DeskIcon.FORWARD, ink.copy(alpha = 0.7f), 12.dp)
            }
        }
    }
}
