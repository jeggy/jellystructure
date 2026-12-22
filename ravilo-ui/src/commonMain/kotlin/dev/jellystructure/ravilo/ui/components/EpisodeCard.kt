package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.screens.newestCardLines
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.downloads.Amber
import dev.jellystructure.ravilo.ui.downloads.DownloadedMark
import dev.jellystructure.ravilo.ui.downloads.MarkSize
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode

@Composable
fun EpisodeCard(
    episode: Episode,
    focusRequester: FocusRequester? = null,
    isResumeEpisode: Boolean = false,
    onSelect: (() -> Unit)? = null,
    /** R84: phase-2 overlay from /api/tv/playstate; null until hydrated. */
    playstateOverride: CardPlayState? = null,
    /** R350 (FR-R350-10) — the season's number, so the card names its episode `S01E05` like every viewer screen
     *  (R346 FR-R346-5). Null keeps the bare `E5`. */
    seasonNumber: Int? = null,
    /** DEB-2938 (FR-9) — a newest-first series' *when* (air date, then ` · ` and the air time), already formatted. The
     *  card leads with the episode's title and carries this as the second line (DEB-5432); a blank title makes it the
     *  main label. No episode-number overlay. Null keeps the code. */
    airLabel: String? = null,
    /** DEB-2938 (FR-12) — the *NEW* ribbon of a newest-first series' newest episode, in the *UP NEXT* ribbon's place. */
    newRibbon: Boolean = false,
    /** DEB-4071 (DEB-3995 FR-8) — true only for an episode fully on this phone: the white chip, 18 dp at 5 dp, bottom-start. */
    downloaded: Boolean = false,
    /** DEB-5501 (DEB-3995 FR-8) — the phone's body min-height (106 dp) so the line under every card sits on one baseline; 0 elsewhere. */
    bodyMinHeight: Dp = 0.dp,
    /** DEB-5501 — the word a download that is not at rest reads on the second line, in its place; [wordFailed] draws it amber. */
    wordLine: String? = null,
    wordFailed: Boolean = false,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    val spaceGrotesk = SpaceGrotesk
    var focused by rememberFocusVisual()
    val focusSpec = remember { RaviloMotion.softSpring<Float>() }
    val dpSpec    = remember { RaviloMotion.softSpring<Dp>() }
    val scale           by animateFloatAsState(if (focused) RaviloMotion.CARD_FOCUS_SCALE else 1f, focusSpec, label = "epScale")
    val borderWidth     by animateDpAsState(if (focused) 3.dp else 0.dp, dpSpec, label = "epBorder")
    val glowElevation   by animateDpAsState(if (focused) 20.dp else 0.dp, dpSpec, label = "epShadow")
    val cardShape = remember { RoundedCornerShape(12.dp) }
    val lines = airLabel?.let { newestCardLines(episode.title, it) }   // DEB-5432 (FR-9)

    // R84: prefer overlay (phase-2); fall back to embedded playback (always null from R83 catalog)
    val isWatched = playstateOverride?.played ?: episode.playback?.watched ?: false
    val rawPct = playstateOverride?.playedPct ?: episode.playback?.pct ?: 0f
    val pct by animateFloatAsState(rawPct, label = "epProgressBar")

    val upNextGradient = remember(colors.accent, colors.accentSecondary) { colors.accentGradient }
    // DEB-9839 (FR-7, round 2) — on the TV and the computer a watched card dims its still only, its words keep `textSecondary`
    // and the ribbon is a solid accent with the accent's own ink; the phone's card is as it was.
    val tabsPage = dev.jellystructure.ravilo.ui.screens.drawsTitleTabs()
    val wordInk = if (tabsPage) colors.textSecondary else colors.textDim

    // Focusable at a FIXED layout size; the focus scale + glow run draw-only on the inner layer so the
    // episode rail's focused-bounds tracking never chases the scale animation → no viewport jump (R42/R43,
    // previously only on Tile/ChannelCard — now applied to the detail rails).
    Box(
        modifier = Modifier
            .width(320.dp)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onSelect = onSelect,
            ),
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                shadowElevation = glowElevation.toPx()
                shape = cardShape
                clip = true
                ambientShadowColor = colors.focusGlow
                spotShadowColor = colors.focusGlow
            }
            .background(colors.card)
            .border(borderWidth, colors.focusRing, cardShape)
            .alpha(if (isWatched && !tabsPage) 0.62f else 1f),
    ) {
        // Still — full-width 16:9
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(colors.surface),
        ) {
            val stillUrl = episode.stillUrl
            if (stillUrl != null) {
                RemoteImage(
                    url = stillUrl,
                    contentDescription = episode.title,
                    modifier = Modifier.matchParentSize().alpha(if (isWatched && tabsPage) 0.62f else 1f),
                )
            }

            // Episode number overlay (top-start) — a dated card has the date for its name instead (DEB-2938).
            if (airLabel == null) Text(
                text = "${episode.episodeNumber}",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = spaceGrotesk,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
            )

            // Duration badge (top-end)
            if (episode.runtime > 0) {
                val lang = LocalLang.current
                val runtimeText = remember(episode.runtime, lang) { t("up.runtime_min", lang, mapOf("n" to episode.runtime.toString())) }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = runtimeText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = sora,
                    )
                }
            }

            // "Up Next" ribbon (bottom-start) if this is the resume episode
            if (isResumeEpisode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .background(if (tabsPage) SolidColor(colors.accent) else upNextGradient, RoundedCornerShape(topEnd = 8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = str("player.up_next"),
                        color = if (tabsPage) colors.onAccent else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = sora,
                        letterSpacing = 0.5.sp,
                    )
                }
            }

            if (newRibbon) NewEpisodeRibbon(Modifier.align(Alignment.BottomStart))

            // FR-8 — beside the watched circle, never over it; stands on the ribbon when a ribbon owns the corner.
            if (downloaded) DownloadedMark(
                MarkSize.EPISODE,
                Modifier.align(Alignment.BottomStart).padding(start = MarkSize.EPISODE.inset, bottom = MarkSize.EPISODE.inset + if (isResumeEpisode || newRibbon) 24.dp else 0.dp),
            )

            // Watched circle (bottom-end)
            if (isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .background(colors.badgeWatched, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    CheckGlyph(Color.White, 12.dp)   // R315
                }
            }

            // Progress bar (bottom, full-width overlay)
            if (pct > 0f && !isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(colors.progressBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pct)
                            .height(4.dp)
                            .background(colors.progressFill),
                    )
                }
            }
        }

        // Text area
        Column(modifier = Modifier.heightIn(min = bodyMinHeight).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = lines?.main ?: "${cardEpisodeCode(seasonNumber, episode.episodeNumber)} · ${episode.title}",
                color = if (focused) colors.text else colors.textSecondary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = sora,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // DEB-5501 (FR-8) — a download that is not at rest says where it is in the second line's place; the card takes no more height for it.
            if (wordLine != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = wordLine,
                    color = if (wordFailed) Amber else colors.textSecondary,
                    fontSize = 13.sp,
                    fontFamily = sora,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // DEB-5432 (FR-9) — a dated card: the title is the main label and the when is the second line.
            else if (lines != null) {
                lines.second?.let { second ->
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = second,
                        color = wordInk,
                        fontSize = 13.sp,
                        fontFamily = sora,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // R148: episode air date (scanned from TMDB) under the title — nothing when absent.
            else episode.airDate?.let { formatAirDate(it) }?.let { aired ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = aired,
                    color = wordInk,
                    fontSize = 13.sp,
                    fontFamily = sora,
                    maxLines = 1,
                )
            }
            episode.overview?.let { overview ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = overview,
                    color = wordInk,
                    fontSize = 13.sp,
                    fontFamily = sora,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 309 (FR-309-10) — no "slow to start" line any more (R222's): every play starts at once on a rung the
            // device carries. The server sends `playback_note` null; an older server's note is not drawn either.
        }
    }
    }
}

/** DEB-2938 (FR-12) — *NEW*, on the newest episode's card of a newest-first series that has an older one watched. */
@Composable
internal fun NewEpisodeRibbon(modifier: Modifier = Modifier) {
    val colors = RaviloTheme.colors
    val gradient = remember(colors.accent, colors.accentSecondary) { colors.accentGradient }
    val tabsPage = dev.jellystructure.ravilo.ui.screens.drawsTitleTabs()   // DEB-9839 (FR-7, round 2)
    Box(modifier = modifier.padding(start = 8.dp, bottom = 8.dp).background(if (tabsPage) SolidColor(colors.accent) else gradient, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(str("tile.badge_new"), color = if (tabsPage) colors.onAccent else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = Sora, letterSpacing = 0.5.sp)
    }
}

// R279 — was twelve English literals here. The month names are now the shared `month.*` keys, the
// same ones the Upcoming calendar draws, so a library and a calendar can never disagree about what
// September is called.
private val EP_AIR_MONTH_KEYS = arrayOf(
    "month.jan", "month.feb", "month.mar", "month.apr", "month.may", "month.jun",
    "month.jul", "month.aug", "month.sep", "month.oct", "month.nov", "month.dec",
)

/**
 * R148 — format an ISO `yyyy-MM-dd` air date as e.g. "Sep 22, 2003". Parses the y/m/d parts directly
 * (no Instant / timezone), so the calendar day is UTC-pinned by construction and never drifts. Returns
 * null for a blank/malformed string so the caller renders no date line.
 *
 * R279 — the **order** of the parts is `date.month_day_year`, not this function: "Sep 22, 2003" is
 * how English writes a date and not how Danish or Faroese do.
 */
@Composable
private fun formatAirDate(iso: String): String? {
    val p = iso.trim().split("-")
    if (p.size != 3) return null
    val y = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull() ?: return null
    val d = p[2].toIntOrNull() ?: return null
    if (m !in 1..12 || d !in 1..31) return null
    return str(
        "date.month_day_year",
        mapOf("month" to str(EP_AIR_MONTH_KEYS[m - 1]), "day" to d.toString(), "year" to y.toString()),
    )
}

/** R350 (FR-R350-10) — an episode card's code: `S01E05` (R346's one spelling) when the season is known, else `E5`. */
internal fun cardEpisodeCode(seasonNumber: Int?, episodeNumber: Int): String =
    if (seasonNumber != null) dev.jellystructure.shared.tv.episodeCode(seasonNumber, episodeNumber) else "E$episodeNumber"
