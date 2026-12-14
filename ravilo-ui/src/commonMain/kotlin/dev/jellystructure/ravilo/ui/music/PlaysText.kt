package dev.jellystructure.ravilo.ui.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicArtistCard
import dev.jellystructure.shared.tv.MusicTrackItem

/*
 * DEB-8544 (a-song-shows-how-often-you-played-it, FR-4 – FR-8) — the viewer's play counts as words. Everything here is pure
 * on (number, language) so the phone's meta line, the desktop's column and the cards' lines say one thing, and a test can
 * read it without a composition.
 */

/**
 * FR-7 — `214 plays`; `1` takes `music.plays_one`. The figure is [groupedCount] (R388): the app language's own grouping, `1,204` in
 * English and `1.204` in Danish and Faroese, never the platform locale's (the JVM and Chromium have no Faroese grouping).
 */
fun playsText(n: Int, lang: String): String =
    if (n == 1) t("music.plays_one", lang) else t("music.plays_n", lang, mapOf("n" to groupedCount(n, lang)))

/** A count worth drawing: 1 or more. 0 and `null` (an old server) draw nothing. */
fun hasPlays(count: Int?): Boolean = count != null && count >= 1

/**
 * FR-4 — the text *before* the count on a phone's meta line: what the line says today, unchanged. The count is drawn
 * beside it by [TrackRow] (never cut); with this text empty the count is the whole line (D4).
 */
fun trackMetaText(t: MusicTrackItem, subtitle: String?): String = subtitle ?: artistLine(t)

/** FR-4 — the whole meta line as one string (the test's and the semantics' reading of it). */
fun trackMetaLine(t: MusicTrackItem, subtitle: String?, lang: String): String {
    val text = trackMetaText(t, subtitle).takeIf { it.isNotBlank() }
    val plays = if (hasPlays(t.playCount)) playsText(t.playCount!!, lang) else null
    return listOfNotNull(text, plays).joinToString(" · ")
}

/**
 * FR-6 — an album card's second line. Under *Most played* a card with plays reads `Artists · 226 plays` (the year,
 * which Browse ▸ Albums shows in every other sort, gives way to the count); a card without reads as it does today.
 */
fun albumCardLine(a: MusicAlbumCard, showYear: Boolean, byPlays: Boolean, lang: String): String {
    val artists = a.artists.joinToString(" & ") { it.name }.ifBlank { null }
    val tail = if (byPlays && hasPlays(a.playCount)) playsText(a.playCount!!, lang) else if (showYear) a.year?.toString() else null
    return listOfNotNull(artists, tail).joinToString(" · ")
}

/** FR-6 — does the album card's line carry a count (and so lift to the meta-line colour on the desktop)? */
fun albumCardCarriesPlays(a: MusicAlbumCard, byPlays: Boolean): Boolean = byPlays && hasPlays(a.playCount)

/** FR-6 — an artist card's line: `226 plays` in place of the album count ([albums], today's line); with no plays, today's line. */
fun artistCardLine(r: MusicArtistCard, byPlays: Boolean, lang: String, albums: String): String =
    if (byPlays && hasPlays(r.playCount)) playsText(r.playCount!!, lang) else if (r.albumCount > 0) albums else ""

/** FR-8 — the sorts a chip's sheet offers. *Year* stays on Albums and Songs; Artists has none. */
fun browseSortsFor(chip: String): List<Pair<String, String>> =
    if (chip == "artists") BROWSE_SORTS.filter { it.first != "year" } else BROWSE_SORTS

/** FR-8 — a saved Artists sort of `year` reads as *Recently added*, which is what the server answered for it anyway. */
fun browseSortFor(chip: String, sort: String): String = if (chip == "artists" && sort == "year") "added" else sort

internal val BROWSE_SORTS = listOf("added" to "music.sort_added", "title" to "music.sort_az", "year" to "music.sort_year", "played" to "music.sort_played")

/**
 * FR-5 — the desktop's count column: the width of the current language's `music.plays_n` at `9,999`, measured in the row's
 * own type, so the figures line up down a list whichever language and font it is set in.
 */
@Composable
internal fun rememberPlaysColumnWidth(fontSize: Float, family: FontFamily): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val lang = LocalLang.current
    return remember(lang, fontSize, family, density) {
        val widest = playsText(9_999, lang)
        with(density) { measurer.measure(widest, TextStyle(fontSize = fontSize.sp, fontFamily = family)).size.width.toDp() } + 2.dp
    }
}
