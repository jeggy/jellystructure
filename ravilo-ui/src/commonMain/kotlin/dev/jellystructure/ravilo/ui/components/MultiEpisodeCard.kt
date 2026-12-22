package dev.jellystructure.ravilo.ui.components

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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.downloads.Amber
import dev.jellystructure.ravilo.ui.downloads.DownloadedMark
import dev.jellystructure.ravilo.ui.downloads.MarkSize
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode

/**
 * Phase R179 — a group of episodes sharing one physical file (`Episode.file`, e.g. a
 * `S01E01E02E03.mkv` release) renders as ONE combined card instead of [EpisodeCard] × N, so nothing
 * in the episode rail reads as missing. Visual/data layer only for this pass: the triptych, range
 * label, contained-episode list, and watched-state aggregate are all here; [onSelect] plays whichever
 * episode the caller resolved as the group's target (same shape as [EpisodeCard]'s onSelect) via the
 * existing per-episode playback path unchanged.
 *
 * Deferred (tracked as follow-up, not silently dropped — the real content driving this phase has no
 * chapter markers, so these don't block real usage yet): chapter-precise resume/seek within the file,
 * a dedicated "mark all N episodes watched" action (today's toggle marks the group's target episode
 * only, same as a normal card), and position-within-file → specific-episode resolution during playback.
 */
@Composable
fun MultiEpisodeCard(
    episodes: List<Episode>,
    focusRequester: FocusRequester? = null,
    isResumeGroup: Boolean = false,
    onSelect: (() -> Unit)? = null,
    playstateOverlay: Map<String, CardPlayState> = emptyMap(),
    /** R350 (FR-R350-10) — see [EpisodeCard]'s `seasonNumber`. */
    seasonNumber: Int? = null,
    /** DEB-2938 (FR-12) — see [EpisodeCard]'s `newRibbon`. */
    newRibbon: Boolean = false,
    /** DEB-5501 (DEB-3995 FR-8) — a file of two episodes is one download: the white chip, as on [EpisodeCard]. */
    downloaded: Boolean = false,
    /** DEB-5501 (DEB-3995 FR-8) — the phone's body min-height (106 dp) so the line under every card sits on one baseline; 0 elsewhere. */
    bodyMinHeight: Dp = 0.dp,
    /** DEB-5501 — the word a download that is not at rest reads on the second line, in its place; [wordFailed] draws it amber. */
    wordLine: String? = null,
    wordFailed: Boolean = false,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    var focused by rememberFocusVisual()
    val focusSpec = remember { RaviloMotion.softSpring<Float>() }
    val dpSpec    = remember { RaviloMotion.softSpring<Dp>() }
    val scale         by animateFloatAsState(if (focused) RaviloMotion.CARD_FOCUS_SCALE else 1f, focusSpec, label = "mepScale")
    val borderWidth   by animateDpAsState(if (focused) 3.dp else 0.dp, dpSpec, label = "mepBorder")
    val glowElevation by animateDpAsState(if (focused) 20.dp else 0.dp, dpSpec, label = "mepShadow")
    val cardShape = remember { RoundedCornerShape(12.dp) }

    val ordered = remember(episodes) { episodes.sortedBy { it.partIndex } }
    val first = ordered.first()
    val last = ordered.last()
    val totalRuntime = ordered.sumOf { it.runtime }

    val watchedFlags = ordered.map { ep -> playstateOverlay[ep.id]?.played ?: ep.playback?.watched ?: false }
    val allWatched = watchedFlags.isNotEmpty() && watchedFlags.all { it }
    val watchedCount = watchedFlags.count { it }
    val groupPct = if (ordered.isNotEmpty()) watchedCount.toFloat() / ordered.size else 0f
    val pct by animateFloatAsState(groupPct, label = "mepProgressBar")

    val upNextGradient = remember(colors.accent, colors.accentSecondary) { colors.accentGradient }
    val tabsPage = dev.jellystructure.ravilo.ui.screens.drawsTitleTabs()   // DEB-9839 (FR-7, round 2), as EpisodeCard
    val wordInk = if (tabsPage) colors.textSecondary else colors.textDim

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
            .alpha(if (allWatched && !tabsPage) 0.62f else 1f),
    ) {
        // Triptych still — full-width 16:9, up to 3 panels from the group's own episode stills.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(colors.surface),
        ) {
            val panels = ordered.take(3)
            EpisodeTriptych(
                stillUrls = panels.map { it.stillUrl },
                contentDescriptions = panels.map { it.title },
                modifier = Modifier.matchParentSize().alpha(if (allWatched && tabsPage) 0.62f else 1f),
            )

            // Duration badge (top-end) — combined runtime.
            if (totalRuntime > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text("${totalRuntime}m", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = sora)
                }
            }

            if (isResumeGroup) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .background(if (tabsPage) SolidColor(colors.accent) else upNextGradient, RoundedCornerShape(topEnd = 8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(str("player.up_next"), color = if (tabsPage) colors.onAccent else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = sora, letterSpacing = 0.5.sp)
                }
            }

            if (newRibbon) NewEpisodeRibbon(Modifier.align(Alignment.BottomStart))

            // FR-8 — as on EpisodeCard: bottom-start, lifted clear of a ribbon.
            if (downloaded) DownloadedMark(
                MarkSize.EPISODE,
                Modifier.align(Alignment.BottomStart).padding(start = MarkSize.EPISODE.inset, bottom = MarkSize.EPISODE.inset + if (isResumeGroup || newRibbon) 24.dp else 0.dp),
            )

            if (allWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.badgeWatched)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    CheckGlyph(Color.White, 12.dp)   // R315
                }
            } else if (groupPct > 0f) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(colors.progressBg)) {
                    Box(modifier = Modifier.fillMaxWidth(pct).height(4.dp).background(colors.progressFill))
                }
            }
        }

        // Text area — range label, "N episodes · 1 file · Xm" line, then a compact per-episode list.
        Column(modifier = Modifier.heightIn(min = bodyMinHeight).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = str("up.episodes_range", mapOf("a" to "${first.episodeNumber}", "b" to "${last.episodeNumber}")),
                color = if (focused) colors.text else colors.textSecondary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = sora,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                // DEB-5501 (FR-8) — a download that is not at rest says where it is in this line's place.
                text = wordLine ?: str("up.episodes_one_file", mapOf("n" to "${ordered.size}", "mins" to "$totalRuntime")),
                color = if (wordLine == null) wordInk else if (wordFailed) Amber else colors.textSecondary,
                fontSize = 13.sp,
                fontFamily = sora,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            ordered.take(3).forEach { ep ->
                Text(
                    text = "${cardEpisodeCode(seasonNumber, ep.episodeNumber)} · ${ep.title}",
                    color = wordInk,
                    fontSize = 12.sp,
                    fontFamily = sora,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 309 (FR-309-10) — R222's "slow to start" line is gone (see EpisodeCard).
        }
    }
    }
}
