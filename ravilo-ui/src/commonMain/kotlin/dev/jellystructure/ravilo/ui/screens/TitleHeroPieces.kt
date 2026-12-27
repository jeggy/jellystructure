package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.DescriptionText
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.CertBadge
import dev.jellystructure.ravilo.ui.components.DetailMetaFlow
import dev.jellystructure.ravilo.ui.components.ImdbChip
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.RatingBadge
import dev.jellystructure.shared.tv.TvImdbRating

/** FR-2 — a film's runtime as *1 h 52 min* or *48 min*; null when the wire has none. */
@Composable
internal fun runtimeLabel(minutes: Int): String? = when {
    minutes <= 0 -> null
    minutes >= 60 -> str("migrate.timeHourMin", mapOf("h" to (minutes / 60).toString(), "m" to (minutes % 60).toString()))
    else -> str("up.runtime_min", mapOf("n" to minutes.toString()))
}

/** FR-2 — the series' season count (seasons with index ≥ 1), with the shipped table's singular. */
@Composable
internal fun seasonCountLabel(seasons: Int): String? = when {
    seasons <= 0 -> null
    seasons == 1 -> str("detail.n_seasons_one")
    else -> str("detail.n_seasons", mapOf("n" to seasons.toString()))
}

/**
 * FR-2 — the one meta line. Each piece is its own box and the line wraps by pieces (R307 FR-1): year · age rating · IMDb · seasons or
 * runtime · the quality badge last. A piece with no value is left out with its separator; no genre is ever here.
 */
@Composable
internal fun TitleMeta(year: Int?, rating: RatingBadge?, imdb: TvImdbRating?, count: String?, quality: String?) {
    val colors = RaviloTheme.colors
    val pieces = buildList<@Composable () -> Unit> {
        year?.let { add { Text(it.toString(), color = colors.textSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) } }
        rating?.let { add { CertBadge(it) } }
        imdb?.let { add { ImdbChip(it, openable = true) } }   // R387
        count?.let { add { Text(it, color = colors.textSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) } }
        quality?.takeIf { it.isNotBlank() }?.let { q ->
            add {
                Text(
                    q, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, letterSpacing = 0.5.sp, maxLines = 1, softWrap = false,
                    modifier = Modifier.border(1.dp, colors.textSecondary.copy(alpha = 0.6f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
    if (pieces.isEmpty()) return
    DetailMetaFlow {
        pieces.forEachIndexed { i, piece ->
            if (i > 0) Text("·", color = colors.textSecondary, fontSize = 15.sp)
            piece()
        }
    }
}

/** FR-1 — the synopsis, at most two lines, cut with an ellipsis; not a focus stop. [onCut] says whether it was cut (FR-9 then shows it whole). */
@Composable
internal fun TitleSynopsis(text: String, onCut: (Boolean) -> Unit) {
    DescriptionText(
        text, color = RaviloTheme.colors.textSecondary, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        onTextLayout = { onCut(it.hasVisualOverflow) },
    )
}

internal val MetaSpacing = Arrangement.spacedBy(10.dp)
