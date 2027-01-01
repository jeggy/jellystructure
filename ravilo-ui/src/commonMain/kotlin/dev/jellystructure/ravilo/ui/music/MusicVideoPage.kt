package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.MusicGlyph
import dev.jellystructure.ravilo.ui.components.MusicIcon
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.screens.ExtrasTab
import dev.jellystructure.ravilo.ui.screens.PhoneExtrasList
import dev.jellystructure.ravilo.ui.screens.extraMinutes
import dev.jellystructure.ravilo.ui.screens.extraSections
import dev.jellystructure.ravilo.ui.screens.runtimeLabel
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.ravilo.ui.theme.isDesktopLayout
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.MusicVideoCard
import dev.jellystructure.shared.tv.TvExtra

/*
 * DEB-11677 (DEB-11501, a-title-shows-its-extras FR-8, owner decision c28a3b7d: A, a small page) — a concert that has extras opens this page from the artist's
 * *Videos* row: its picture, its name, Play from its resume point, and its extras (the phone's list rows, the computer's grid). Round:
 * design/incoming/2026-12-29-title-extras/ (`music-a-phone-02-small-page`, `music-a-desk-02-small-page`). The extras are MovieDetail.extras, read when
 * the page opens; nothing is derived here, and an extra never enters the music queue.
 */

/** The extra the viewer played from the page, held by the page's store so the page focuses its card when the player is left (FR-8). Read once. */
class MusicVideoPageReturn {
    var extraId: String? = null
    fun take(): String? = extraId.also { extraId = null }
}

@Composable
fun MusicVideoPageScreen(
    loader: MusicLoader<MovieDetail>,
    video: MusicVideoCard,
    artistName: String,
    back: MusicVideoPageReturn,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onPlayExtra: (MovieDetail, TvExtra) -> Unit,
) {
    val colors = RaviloTheme.colors
    val desk = isDesktopLayout
    val state by loader.state.collectAsState()
    LaunchedEffect(Unit) { loader.load() }
    // The page never waits on the read: the row's card already holds the picture, the name and the length. A failed read draws no extras and Play still plays.
    val detail = (state as? Load.Ready)?.value
    val extras = detail?.extras.orEmpty()
    val sections = remember(extras) { extraSections(extras, null) { "" } }
    val requesters = remember(extras.map { it.id }) { extras.associate { it.id to FocusRequester() } }
    LaunchedEffect(requesters) {
        val id = back.take() ?: return@LaunchedEffect
        kotlinx.coroutines.delay(60)   // the list is laid out before its card can take focus
        requesters[id]?.let { runCatching { it.requestFocus() } }
    }
    val meta = listOfNotNull(artistName.takeIf { it.isNotBlank() }, video.year?.toString(), extraMinutes(video.durationMs)?.let { runtimeLabel(it) }).joinToString(" · ")
    val kicker = listOfNotNull(str("music.music_video"), video.year?.toString()).joinToString(" · ")
    Box(Modifier.fillMaxSize().background(colors.background).testTag("music-video-page")) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (desk) {
                // The computer: the picture, the kind and year above the name, the artist and length, Play; the extras' grid under it.
                Row(Modifier.padding(horizontal = raviloHPad).padding(top = 64.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
                    VideoPicture(video, Modifier.width(380.dp))
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(kicker, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                        Spacer(Modifier.height(6.dp))
                        Text(video.title, color = colors.text, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, maxLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Text(meta, color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora, maxLines = 1)
                        Spacer(Modifier.height(16.dp))
                        PlayButton(Modifier.width(150.dp), onPlay)
                    }
                }
            } else {
                VideoPicture(video, Modifier.fillMaxWidth(), round = false)
                Column(Modifier.padding(horizontal = raviloHPad)) {
                    Text(video.title, color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, maxLines = 3)
                    Spacer(Modifier.height(6.dp))
                    Text(meta, color = colors.textSecondary, fontSize = 14.5.sp, fontFamily = Sora, maxLines = 1)
                    Spacer(Modifier.height(16.dp))
                    PlayButton(Modifier.fillMaxWidth(), onPlay)
                }
            }
            if (sections.isNotEmpty()) {
                Text(
                    str("xt.tab"), color = colors.text, fontSize = if (desk) 20.sp else 19.sp, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk,
                    modifier = Modifier.padding(horizontal = raviloHPad).padding(top = 26.dp, bottom = 10.dp).testTag("music-video-extras-heading"),
                )
                val play: (TvExtra) -> Unit = { e -> back.extraId = e.id; detail?.let { onPlayExtra(it, e) } }
                if (desk) ExtrasTab(sections, requesters, onUp = {}, window = null, onFocused = {}, onSelect = play)
                else PhoneExtrasList(sections, requesters, onFocused = {}, onSelect = play)
            }
            Spacer(Modifier.height(32.dp))
        }
        DetailBack(onBack, title = artistName)
    }
}

/** The concert's own picture, 16:9 (the row's card has it; the page fetches nothing more). */
@Composable
private fun VideoPicture(video: MusicVideoCard, modifier: Modifier, round: Boolean = true) {
    val colors = RaviloTheme.colors
    Box(modifier.aspectRatio(16f / 9f).clip(if (round) RoundedCornerShape(14.dp) else RoundedCornerShape(0.dp)).background(colors.surfaceVariant)) {
        video.imageUrl?.let { RemoteImage(it, video.title, Modifier.fillMaxSize(), requestedWidth = 960) }
        // The phone's picture runs to the page's edges and fades into the ground below it, as the artist's and the album's headers do.
        if (!round) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, colors.background))))
    }
}

@Composable
private fun PlayButton(modifier: Modifier, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(colors.accentGradient, RoundedCornerShape(14.dp)).tap(onClick).testTag("music-video-play"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicGlyph(MusicIcon.PLAY, colors.onAccent, 17.dp)
            Spacer(Modifier.width(8.dp))
            Text(str("music.play"), color = colors.onAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1)
        }
    }
}
