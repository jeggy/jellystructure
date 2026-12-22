package dev.jellystructure.ravilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.formatDatePattern
import dev.jellystructure.ravilo.ui.seams.systemUses24HourClock
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SoraLight
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaKind
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Clock

private val Ink = Color(0xFFF3F4FB)
private val FloorInk = Color(0xFF0A0C13)

/**
 * DEB-10079 (the-tv-rests FR-8, FR-9, Amendment 2026-12-22) — the resting face, *B · Caption*: Home's backdrops one after
 * another, the title's caption bottom-left, the clock and date bottom-right, the band drifting for an OLED set. It is
 * drawn over everything while [TvIdle] is not Awake, takes no focus and no key (the activity consumes the first key), and
 * makes no request of its own: [feed] is Home's feed as the app already holds it, null when there is none.
 */
@Composable
fun RestingFace(feed: HomeFeed?) {
    var failed by remember { mutableStateOf(emptySet<String>()) }
    val pictures = remember(feed, failed) { restPictures(feed, failed) }
    val elapsed = remember { mutableLongStateOf(0L) }
    val cycle = remember { mutableLongStateOf(0L) }
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var last = withFrameNanosCompat()
        var total = 0L
        var inCycle = 0L
        while (true) {
            val now = withFrameNanosCompat()
            val dt = (now - last) / 1_000_000L
            last = now
            total += dt; inCycle += dt
            if (inCycle >= REST_CYCLE_MS) { inCycle -= REST_CYCLE_MS; step++ }
            elapsed.longValue = total
            cycle.longValue = inCycle
        }
    }
    val colors = RaviloTheme.colors
    val withArt = pictures.isNotEmpty()
    val current = if (withArt) pictures[step % pictures.size] else null
    val next = if (pictures.size > 1) pictures[(step + 1) % pictures.size] else null

    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (!withArt) Box(Modifier.fillMaxSize().drawBehind {
            val a = 2.0 * PI * elapsed.longValue / REST_DRIFT_LOOP_MS
            val w = size.width; val h = size.height
            drawRect(Brush.radialGradient(listOf(Color(0x337B6EF0), Color.Transparent), Offset(w * (0.30f + 0.06f * sin(a).toFloat()), h * (0.35f + 0.05f * sin(2 * a).toFloat())), w * 0.55f))
            drawRect(Brush.radialGradient(listOf(Color(0x243FB6F5), Color.Transparent), Offset(w * (0.75f - 0.06f * sin(a).toFloat()), h * (0.70f - 0.05f * sin(2 * a).toFloat())), w * 0.50f))
        })
        if (current != null) {
            RestBackdrop(current.backdropUrl, onFailed = { failed = failed + it },
                Modifier.fillMaxSize().graphicsLayer { val z = restPhase(cycle.longValue).zoom; scaleX = z; scaleY = z })
            if (next != null) RestBackdrop(next.backdropUrl, onFailed = { failed = failed + it },
                Modifier.fillMaxSize().graphicsLayer { alpha = restPhase(cycle.longValue).fade })
        }
        // FR-9 — the floor: the bottom 46 % of the screen, 86 % at the edge, 50 % at its 46 % height, clear at its top.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.46f).background(Brush.verticalGradient(
            0f to Color.Transparent, 0.54f to FloorInk.copy(alpha = 0.5f), 1f to FloorInk.copy(alpha = 0.86f))))

        // The band — the caption and the clock — drifts as one.
        Box(Modifier.fillMaxSize().graphicsLayer {
            val (dx, dy) = restDrift(elapsed.longValue)
            translationX = dx * density; translationY = dy * density
        }) {
            if (current != null) {
                Box(Modifier.align(Alignment.BottomStart).padding(start = 72.dp, bottom = 64.dp).widthIn(max = 560.dp)) {
                    RestCaption(current, Modifier.graphicsLayer { alpha = if (next != null) 1f - restPhase(cycle.longValue).fade else 1f })
                    if (next != null) RestCaption(next, Modifier.graphicsLayer { alpha = restPhase(cycle.longValue).fade })
                }
            }
            RestClock(
                centred = !withArt,
                modifier = Modifier.align(if (withArt) Alignment.BottomEnd else Alignment.BottomCenter)
                    .padding(start = 72.dp, end = 72.dp, bottom = 64.dp),
            )
        }
        RestHint(elapsed, Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp))
    }
}

/** Frame time in ns from the composition's own frame clock. */
private suspend fun withFrameNanosCompat(): Long = androidx.compose.runtime.withFrameNanos { it }

@Composable
private fun RestBackdrop(url: String, onFailed: (String) -> Unit, modifier: Modifier) {
    val base = LocalServerBaseUrl.current
    val resolved = if (url.startsWith("/") && base.isNotBlank()) "$base$url" else url
    val ctx = LocalPlatformContext.current
    val request = remember(resolved) { ImageRequest.Builder(ctx).data(resolved).build() }
    AsyncImage(
        model = request, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop,
        onState = { st -> if (st is AsyncImagePainter.State.Error) onFailed(url) },
    )
}

@Composable
private fun RestCaption(p: RestPicture, modifier: Modifier) {
    val kind = when (p.kind) {
        MediaKind.MOVIE -> str("browse.type.movie")
        MediaKind.MUSIC_VIDEO -> str("browse.type.musicvideo")
        MediaKind.SERIES -> str("browse.type.series")
    }
    Column(modifier) {
        TitleLogoOrText(
            logoUrl = p.logoUrl, title = p.title,
            logoModifier = Modifier.height(52.dp).widthIn(max = 560.dp),
            fontSize = 48.sp, lineHeight = 52.sp, maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = listOfNotNull(kind, p.year?.toString()).joinToString(" · "),
            color = Ink.copy(alpha = 0.66f), fontSize = 14.sp, lineHeight = 18.sp, fontFamily = Sora,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RestClock(centred: Boolean, modifier: Modifier) {
    val use24h = remember { systemUses24HourClock() }
    val pattern = str("rest.date")
    val lang = LocalLang.current
    var time by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    LaunchedEffect(use24h, pattern, lang) {
        while (true) {
            val now = Clock.System.now()
            val l = now.toLocalDateTime(TimeZone.currentSystemDefault())
            time = restTimeText(l.hour, l.minute, use24h)
            date = formatDatePattern(pattern, lang, now.toEpochMilliseconds())
            delay(1_000L)
        }
    }
    val align = if (centred) TextAlign.Center else TextAlign.End
    Column(modifier, horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.End) {
        Text(
            text = time, color = Ink.copy(alpha = 0.84f), fontSize = 32.sp, lineHeight = 38.sp,
            fontFamily = SoraLight, fontWeight = FontWeight.Light, textAlign = align, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        )
        if (date.isNotEmpty()) {
            // The 6 dp above the date line matches the caption's gap above its kind line, so the two blocks' lines sit level.
            Spacer(Modifier.height(6.dp))
            Text(text = date, color = Ink.copy(alpha = 0.62f), fontSize = 13.sp, lineHeight = 18.sp, fontFamily = Sora, textAlign = align, maxLines = 1)
        }
    }
}

@Composable
private fun RestHint(elapsed: androidx.compose.runtime.LongState, modifier: Modifier) {
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(REST_HINT_MS + REST_HINT_FADE_MS); gone = true }
    if (gone) return
    Row(
        modifier.graphicsLayer { alpha = restHintAlpha(elapsed.longValue) }
            .height(28.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF06080E).copy(alpha = 0.62f)).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(15.dp).border(1.dp, Ink.copy(alpha = 0.7f), CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(str("rest.hint"), color = Ink.copy(alpha = 0.86f), fontSize = 12.sp, fontFamily = Sora, maxLines = 1)
    }
}
