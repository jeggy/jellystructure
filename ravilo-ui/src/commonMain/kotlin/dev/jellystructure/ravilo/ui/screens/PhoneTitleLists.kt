package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.ChevronGlyph
import dev.jellystructure.ravilo.ui.components.EpisodeTriptych
import dev.jellystructure.ravilo.ui.components.GlyphDirection
import dev.jellystructure.ravilo.ui.components.NewEpisodeRibbon
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.cardEpisodeCode
import dev.jellystructure.ravilo.ui.components.formatAirDate
import dev.jellystructure.ravilo.ui.downloads.DownloadedMark
import dev.jellystructure.ravilo.ui.downloads.MarkSize
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person

/*
 * DEB-10872 (DEB-10830 FR-24, FR-26) — what the phone's tabs hold now that nothing on the page scrolls sideways: the episodes as a vertical list,
 * More Like This as posters three across and Cast & Crew as a list. The page scrolls as one column, so none of these is lazy.
 */

/** The full stop between the two things a Coming row says (the TV card's own). */
private const val SPOKEN_SEPARATOR = ". "

/** FR-26 — an episode row's still: 136 × 77 dp. */
internal const val PHONE_EPISODE_STILL_W = 136f
internal const val PHONE_EPISODE_STILL_H = 77f

/** FR-24 — More Like This on the phone: posters 116 × 174 dp three across, 12 dp apart. */
internal const val PHONE_POSTER_W = 116f
internal const val PHONE_POSTER_GAP = 12f
internal const val PHONE_POSTER_COLUMNS = 3

/** FR-24 — Cast & Crew on the phone: one 64 dp row a person, a 48 dp face. */
internal const val PHONE_CAST_ROW_H = 64f
internal const val PHONE_CAST_FACE = 48f

/** FR-24 — a poster's width on a column [availableDp] wide: 116 dp, narrower only when three of them with their gaps would not fit (360 dp). Its height is 3 : 2. */
internal fun phonePosterWidth(availableDp: Float): Float =
    minOf(PHONE_POSTER_W, (availableDp - PHONE_POSTER_GAP * (PHONE_POSTER_COLUMNS - 1)) / PHONE_POSTER_COLUMNS)

/**
 * FR-26 — one row of the episodes list: [group]'s still at the left (136 × 77 dp, with the *UP NEXT* ribbon, the progress bar, the ✓ and the
 * downloaded mark as the card carried them), beside it *S02E03 · {title}* and *{runtime} · {air date}*, under both two lines of overview across the
 * list's full width, and under that FR-19's line ([toggle] at its start, [control] at its end). A tap on the still or the words plays ([onSelect]).
 * A file of several episodes is one row, as it was one card.
 */
@Composable
internal fun PhoneEpisodeRow(
    group: List<Episode>,
    seasonNumber: Int?,
    overlay: Map<String, CardPlayState>,
    isResume: Boolean,
    newRibbon: Boolean,
    downloaded: Boolean,
    airLabel: String?,
    toggle: @Composable () -> Unit,
    control: (@Composable () -> Unit)?,
    cardTag: String,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val first = group.first()
    val multi = group.size > 1
    val ordered = if (multi) group.sortedBy { it.partIndex } else group
    val watched = ordered.all { overlay[it.id]?.played ?: it.playback?.watched ?: false }
    val pct = if (multi) ordered.count { overlay[it.id]?.played == true }.toFloat() / ordered.size
        else overlay[first.id]?.playedPct ?: first.playback?.pct ?: 0f
    val lines = airLabel?.let { newestCardLines(first.title, it) }
    val runtime = ordered.sumOf { it.runtime }
    val main = when {
        multi -> str("up.episodes_range", mapOf("a" to "${ordered.first().episodeNumber}", "b" to "${ordered.last().episodeNumber}"))
        lines != null -> lines.main
        else -> "${cardEpisodeCode(seasonNumber, first.episodeNumber)} · ${first.title}"
    }
    val second = when {
        multi -> str("up.episodes_one_file", mapOf("n" to "${ordered.size}", "mins" to "$runtime"))
        lines != null -> lines.second
        else -> listOfNotNull(
            runtime.takeIf { it > 0 }?.let { t("up.runtime_min", lang, mapOf("n" to it.toString())) },
            first.airDate?.let { formatAirDate(it) },
        ).joinToString(" · ").ifEmpty { null }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = raviloHPad).padding(top = 12.dp)) {
        Column(Modifier.testTag(cardTag).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onSelect)) {
            Row {
                PhoneEpisodeStill(ordered, multi, watched, pct, isResume, newRibbon, downloaded)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(main, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    second?.let { Text(it, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)) }
                }
            }
            if (multi) Column(Modifier.padding(top = 8.dp)) {
                ordered.take(3).forEach { ep ->
                    Text("${cardEpisodeCode(seasonNumber, ep.episodeNumber)} · ${ep.title}", color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else first.overview?.let { overview ->
                Text(overview, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = Sora, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
        PhoneEpisodeLine(toggle, control)
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.fg.copy(alpha = 0.12f)))
    }
}

/** FR-26 — the still of an episode row: 136 × 77 dp, 8 dp corners, a watched one dimmed, with FR-18 item 5's card changes (a solid accent ribbon). */
@Composable
private fun PhoneEpisodeStill(ordered: List<Episode>, multi: Boolean, watched: Boolean, pct: Float, isResume: Boolean, newRibbon: Boolean, downloaded: Boolean) {
    val colors = RaviloTheme.colors
    Box(Modifier.size(PHONE_EPISODE_STILL_W.dp, PHONE_EPISODE_STILL_H.dp).clip(RoundedCornerShape(8.dp)).background(colors.surface)) {
        val dim = if (watched) 0.62f else 1f
        if (multi) EpisodeTriptych(
            stillUrls = ordered.take(3).map { it.stillUrl }, contentDescriptions = ordered.take(3).map { it.title }, modifier = Modifier.matchParentSize().alpha(dim),
        ) else ordered.first().stillUrl?.let { RemoteImage(url = it, contentDescription = ordered.first().title, modifier = Modifier.matchParentSize().alpha(dim)) }
        if (isResume) Box(Modifier.align(Alignment.BottomStart).background(SolidColor(colors.accent), RoundedCornerShape(topEnd = 8.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(str("player.up_next"), color = colors.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, letterSpacing = 0.5.sp)
        }
        if (newRibbon) NewEpisodeRibbon(Modifier.align(Alignment.BottomStart))
        // FR-8 — beside the watched circle, never over it; stands on the ribbon when a ribbon owns the corner.
        if (downloaded) DownloadedMark(
            MarkSize.EPISODE,
            Modifier.align(Alignment.BottomStart).padding(start = MarkSize.EPISODE.inset, bottom = MarkSize.EPISODE.inset + if (isResume || newRibbon) 24.dp else 0.dp),
        )
        if (watched) Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).background(colors.badgeWatched, CircleShape), contentAlignment = Alignment.Center) {
            CheckGlyph(Color.White, 12.dp)
        } else if (pct > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(colors.progressBg)) {
            Box(Modifier.fillMaxWidth(pct.coerceIn(0f, 1f)).height(4.dp).background(colors.progressFill))
        }
    }
}

/**
 * FR-26 — the next episode that has not aired: **Coming {date} · S03E01 · {title}** as text, with no still and no line under it, not a tap target, read
 * whole by a screen reader (FR-17).
 */
@Composable
internal fun PhoneComingRow(card: ComingCard) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val `when` = str("detail.coming_on", mapOf("date" to dateTextOrRaw(card.date, lang)))
    val name = card.code + (card.title?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.Bold)) { append(`when`) }
            append(" · ")
            append(name)
        },
        color = colors.text, fontSize = 15.sp, fontFamily = Sora, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag(TitleTabsTags.COMING).fillMaxWidth().padding(horizontal = raviloHPad, vertical = 16.dp)
            .semantics(mergeDescendants = true) { contentDescription = listOf(`when`, name).joinToString(separator = SPOKEN_SEPARATOR) },
    )
}

/** FR-24 — More Like This on the phone: posters three across (116 × 174 dp, the title at 13 sp under each), rows running downwards. */
@Composable
internal fun PhoneRelatedGrid(related: List<MediaCard>, onSelect: (MediaCard) -> Unit) {
    val gutter = raviloHPad
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(TitleTabsTags.GRID)) {
        val w = phonePosterWidth((maxWidth - gutter * 2).value)
        Column(Modifier.padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            related.chunked(PHONE_POSTER_COLUMNS).forEach { rowCards ->
                Row(horizontalArrangement = Arrangement.spacedBy(PHONE_POSTER_GAP.dp)) {
                    rowCards.forEach { card ->
                        Box(Modifier.testTag(TitleTabsTags.related(card.id))) {
                            Tile(
                                title = card.title, posterUrl = card.posterUrl, watched = card.watched, upcomingLabel = card.upcomingEpisode,
                                upcomingAirUtc = card.upcomingAirUtc, qualityBadge = card.qualityBadge, downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),
                                posterSize = DpSize(w.dp, (w * 1.5f).dp), titleSp = 13.sp, onSelect = { onSelect(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * FR-24 — Cast & Crew on the phone: a list, one 64 dp row a person: a 48 dp face, the name at 15 sp, the role at 13 sp in `textSecondary` and a
 * chevron at the row's end. A tap opens the person ([onSelect]); names and roles are whole, which three across at 116 dp could not do.
 */
@Composable
internal fun PhoneCastList(people: List<Person>, onSelect: ((Person) -> Unit)?) {
    Column(Modifier.fillMaxWidth().testTag(TitleTabsTags.GRID)) { people.forEach { PhoneCastRow(it, onSelect?.let { cb -> { cb(it) } }) } }
}

@Composable
private fun PhoneCastRow(person: Person, onSelect: (() -> Unit)?) {
    val colors = RaviloTheme.colors
    Row(
        Modifier.testTag(TitleTabsTags.cast(person.id)).fillMaxWidth().height(PHONE_CAST_ROW_H.dp)
            .let { if (onSelect != null) it.clickable(role = Role.Button, onClick = onSelect) else it }.padding(horizontal = raviloHPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(PHONE_CAST_FACE.dp).clip(CircleShape).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
            val photo = person.imageUrl
            if (photo != null) RemoteImage(url = photo, contentDescription = person.name, modifier = Modifier.matchParentSize())
            else Text(person.name.take(1), color = colors.textSecondary, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Sora)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(person.name, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
            person.role?.let { Text(it, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (onSelect != null) ChevronGlyph(GlyphDirection.RIGHT, colors.textSecondary, 18.dp)
    }
}
