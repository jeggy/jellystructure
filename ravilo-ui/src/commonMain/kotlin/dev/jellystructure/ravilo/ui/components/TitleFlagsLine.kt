package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.FLAG_STRIP_MAX
import dev.jellystructure.shared.tv.flagCountryFor
import dev.jellystructure.shared.tv.languageNameIn
import org.jetbrains.compose.resources.painterResource

/**
 * DEB-10870 (DEB-10830 FR-22) — the sizes of the title page's flags line. The TV, Ravilo Web and the desktop draw [Tv] (the design's stage
 * pixels at one dp to two); the phone's row takes [Phone].
 */
internal data class FlagsLineSizes(
    val flagWidth: Dp,
    val flagHeight: Dp,
    val flagRadius: Dp,
    val flagGap: Dp,
    val groupGap: Dp,
    val glyph: Dp,
    val glyphAfter: Dp,
    val plusSize: TextUnit,
    val plusGap: Dp,
    val lineHeight: Dp,
) {
    companion object {
        /** 40 × 30 px flags at radius 4, 10 px apart, 34 px between the groups; a 36 px glyph with 12 px after it; +N 26 px; a 36 px line. */
        val Tv = FlagsLineSizes(20.dp, 15.dp, 2.dp, 5.dp, 17.dp, 18.dp, 6.dp, 13.sp, 6.dp, 18.dp)

        /** 22 × 16 dp flags, 6 dp apart, 16 dp between the groups; an 18 dp glyph; +N at 13 sp. */
        val Phone = FlagsLineSizes(22.dp, 16.dp, 3.dp, 6.dp, 16.dp, 18.dp, 6.dp, 13.sp, 6.dp, 20.dp)
    }
}

/**
 * FR-22 — the languages whose flags a group draws, in the order it draws them: the first language of each distinct flag, passed over when it
 * has none, at most [max] of them. The same walk [dev.jellystructure.shared.tv.countFlagStrip] makes, so a screen reader names what the eye sees.
 */
internal fun shownFlagLanguages(languages: List<String>, max: Int = FLAG_STRIP_MAX): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    for (language in languages) {
        val country = flagCountryFor(language) ?: continue
        if (seen.add(country)) out += language
    }
    return out.take(max.coerceIn(0, FLAG_STRIP_MAX))
}

/** FR-22 — the spoken sentence for one group: *Audio: English, Danish and 9 more.* [more] is the group's honest +N. */
internal fun flagGroupSentence(label: String, names: List<String>, more: Int, moreWords: (Int) -> String): String {
    val body = buildString {
        append(names.joinToString(", "))
        if (more > 0) { if (isNotEmpty()) append(' '); append(moreWords(more)) }
    }
    return "$label: $body."
}

/**
 * FR-22 — the flags line of the title page's hero: the audio flags with no word before them, then a speech-box glyph and the subtitle flags,
 * each group with its +N. R239's counting is unchanged ([countFlagStrip], at most [FLAG_STRIP_MAX] a group, the honest +N). The line fits by
 * drawing fewer flags, never by clipping (2026-09-24): while it overflows, one flag moves from the larger group into its +N. A group with no
 * language is not drawn and the glyph goes with its group; with neither the line takes no space. It is not a focus stop and reads as one sentence.
 */
@Composable
internal fun TitleFlagsLine(
    audioLanguages: List<String>,
    subtitleLanguages: List<String>,
    modifier: Modifier = Modifier,
    sizes: FlagsLineSizes = FlagsLineSizes.Tv,
) {
    if (audioLanguages.isEmpty() && subtitleLanguages.isEmpty()) return
    val audioLabel = str("player.tab_audio")
    val subtitleLabel = str("player.tab_subtitles")
    val lang = LocalLang.current
    val sentence = buildList {
        for ((label, languages) in listOf(audioLabel to audioLanguages, subtitleLabel to subtitleLanguages)) {
            if (languages.isEmpty()) continue
            val counts = countFlagStrip(languages)
            if (!counts.hasAnyLanguage) continue
            val names = shownFlagLanguages(languages).map { languageNameIn(it) { key, vars -> t(key, lang, vars) } ?: it.uppercase() }
            add(flagGroupSentence(label, names, counts.extra) { n -> t("detail.languages_more_a11y", lang, mapOf("n" to n.toString())) })
        }
    }.joinToString(" ")
    SubcomposeLayout(modifier.clearAndSetSemantics { contentDescription = sentence }) { constraints ->
        var audioMax = FLAG_STRIP_MAX
        var subMax = FLAG_STRIP_MAX
        var attempt = 0
        var line: Placeable
        while (true) {
            val a = audioMax; val s = subMax
            line = subcompose(attempt) { FlagsLineContent(audioLanguages, subtitleLanguages, a, s, sizes) }
                .first().measure(Constraints(maxHeight = constraints.maxHeight))
            if (!constraints.hasBoundedWidth || line.width <= constraints.maxWidth || (audioMax == 0 && subMax == 0)) break
            if (subMax >= audioMax && subMax > 0) subMax-- else audioMax--
            attempt++
        }
        layout(line.width.coerceAtMost(constraints.maxWidth), line.height) { line.place(0, 0) }
    }
}

@Composable
private fun FlagsLineContent(audio: List<String>, subtitles: List<String>, audioMax: Int, subMax: Int, sizes: FlagsLineSizes) {
    val audioCounts = countFlagStrip(audio, audioMax)
    val subCounts = countFlagStrip(subtitles, subMax)
    val hasAudio = audioCounts.hasAnyLanguage
    val hasSubs = subCounts.hasAnyLanguage
    val ink = RaviloTheme.colors.text
    Row(Modifier.height(sizes.lineHeight), verticalAlignment = Alignment.CenterVertically) {
        if (hasAudio) FlagGroup(audioCounts, sizes)
        if (hasAudio && hasSubs) Spacer(Modifier.width(sizes.groupGap))
        if (hasSubs) {
            SpeechBoxGlyph(ink, sizes.glyph)
            Spacer(Modifier.width(sizes.glyphAfter))
            FlagGroup(subCounts, sizes)
        }
    }
}

@Composable
private fun FlagGroup(counts: FlagStripCounts, sizes: FlagsLineSizes) {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(sizes.flagRadius)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(sizes.flagGap)) {
        counts.shownFlags.forEach { res ->
            Image(
                painter = painterResource(res), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(sizes.flagWidth, sizes.flagHeight).clip(shape).border(0.5.dp, Color.Black.copy(alpha = 0.35f), shape),
            )
        }
        if (counts.extra > 0) {
            Text(
                "+${counts.extra}", color = colors.text, fontSize = sizes.plusSize, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false,
                modifier = if (counts.shownFlags.isEmpty()) Modifier else Modifier.padding(start = (sizes.plusGap - sizes.flagGap).coerceAtLeast(0.dp)),
            )
        }
    }
}

/** FR-22 — the speech box that stands for the subtitles: an outlined box with a tail and two lines of text. */
@Composable
internal fun SpeechBoxGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(tint, Offset(w * 0.08f, h * 0.14f), Size(w * 0.84f, h * 0.56f), CornerRadius(w * 0.12f), style = stroke)
        drawPath(
            Path().apply { moveTo(w * 0.28f, h * 0.70f); lineTo(w * 0.28f, h * 0.88f); lineTo(w * 0.50f, h * 0.70f) },
            tint, style = stroke,
        )
        drawLine(tint, Offset(w * 0.24f, h * 0.34f), Offset(w * 0.76f, h * 0.34f), w * 0.08f, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.24f, h * 0.50f), Offset(w * 0.58f, h * 0.50f), w * 0.08f, StrokeCap.Round)
    }
}
