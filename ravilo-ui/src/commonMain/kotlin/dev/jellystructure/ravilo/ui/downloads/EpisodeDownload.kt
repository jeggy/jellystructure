package dev.jellystructure.ravilo.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.music.rememberNotificationAsk
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * DEB-5501 (DEB-3995 FR-8, amended 2026-11-24) — one episode's download on the phone's series page. The control sits at the end of the line
 * under its card, the card's second line says where a download is when it is not at rest, and one sheet set (the film page's) serves every
 * card on the rail.
 */
object EpisodeDownloadTags {
    fun control(itemId: String) = "episode-download-$itemId"
}

/** The control is icon-only, so it has one width in every language. */
const val EPISODE_CONTROL_WIDTH_DP = 58
const val EPISODE_CONTROL_HEIGHT_DP = 44

private val RestFill = Color(0x12FFFFFF)
private val RestLine = Color(0x29FFFFFF)
private val PausedFill = Color(0x33FFFFFF)
private val RunningFill = Color(0x617B6EF0)
private val AmberFill = Color(0x1FF5B542)
private val AmberLine = Color(0x8CF5B542)

/**
 * What a screen reader says. On an untouched episode: `download.episode_a11y` (*Download S01E05*). In every other phase the code, then the
 * word the film page's control shows for it: *Queued*, *n %*, *Downloaded* or *Retry*. [text] resolves a key and its placeholders.
 */
internal fun episodeControlDescription(code: String, phase: DownloadPhase, text: (String, Map<String, String>) -> String): String {
    if (phase.controlState() == ControlState.DOWNLOAD) return text("download.episode_a11y", mapOf("code" to code))
    val word = when (phase.controlState()) {
        ControlState.QUEUED -> text("download.queued", emptyMap())
        ControlState.PERCENT -> "${phase.percent()} %"
        ControlState.DOWNLOADED -> text("download.downloaded", emptyMap())
        else -> text("download.retry", emptyMap())
    }
    return "$code, $word"
}

/**
 * The control: 58 × 44 dp, radius 12, a 1 px border (none when downloaded), a 17 dp glyph. Six looks: none (arrow into a line), any wait
 * (the clock, one picture for every wait), running (the number over a fill of the control's own width), paused (the number, its fill
 * drained), downloaded (the mark at control size) and failed (the warning triangle).
 */
@Composable
fun EpisodeDownloadControl(phase: DownloadPhase, code: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = RaviloTheme.colors
    val state = phase.controlState()
    val shape = RoundedCornerShape(12.dp)
    // `str` is composable, so the four strings a description can need are read here, not inside the lambda.
    val said = mapOf(
        "download.episode_a11y" to str("download.episode_a11y", mapOf("code" to code)), "download.queued" to str("download.queued"),
        "download.downloaded" to str("download.downloaded"), "download.retry" to str("download.retry"),
    )
    val description = episodeControlDescription(code, phase) { key, _ -> said.getValue(key) }
    val (fill, line) = when {
        state == ControlState.DOWNLOADED -> MarkFill to Color.Transparent
        state == ControlState.RETRY -> AmberFill to AmberLine
        else -> RestFill to RestLine
    }
    Box(
        modifier = modifier
            .width(EPISODE_CONTROL_WIDTH_DP.dp).height(EPISODE_CONTROL_HEIGHT_DP.dp)
            .clip(shape).background(fill)
            .then(if (state == ControlState.DOWNLOADED) Modifier else Modifier.border(1.dp, line, shape))
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            ControlState.PERCENT -> {
                // The fill is the control's own width, left to right; a pause drains its colour and keeps the number.
                val paused = phase is DownloadPhase.Paused
                Box(Modifier.fillMaxHeight().fillMaxWidth(phase.percent() / 100f).background(if (paused) PausedFill else RunningFill).align(Alignment.CenterStart))
                Text(
                    "${phase.percent()} %", color = colors.text, maxLines = 1, softWrap = false,
                    style = TextStyle(fontFamily = Sora, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.13).sp),
                )
            }
            ControlState.DOWNLOADED -> DownloadedArrow(17.dp, MarkInk)
            ControlState.RETRY -> DownloadGlyph(state, Amber)
            ControlState.QUEUED -> DownloadGlyph(state, colors.textSecondary)
            ControlState.DOWNLOAD -> DownloadGlyph(state, colors.text)
        }
    }
}

/** The word a card reads on its second line, and whether it is a failure (amber). */
data class CardWord(val key: String, val failed: Boolean)

internal fun DownloadPhase?.cardWord(): CardWord? = this?.cardWordKey()?.let { CardWord(it, this is DownloadPhase.Failed) }

/**
 * The word [itemId]'s card reads, or null at rest. The flow is mapped and de-duplicated, so a progress tick recomposes the control and not
 * the card: a card changes only when its word does. Null [controller] (every device without downloads) is always null.
 */
@Composable
fun rememberCardWord(controller: DownloadsController?, itemId: String): CardWord? {
    if (controller == null) return null
    val state: State<CardWord?> = remember(controller, itemId) {
        controller.phases.map { it[itemId].cardWord() }.distinctUntilChanged()
    }.collectAsState(controller.phases.value[itemId].cardWord())
    return state.value
}

/** One card's downloadable thing: the target the quality sheet and the queue take, the code that names it and what Play does. */
class EpisodeDownloadRef(val target: DownloadTarget, val code: String, val play: () -> Unit) {
    /** The title the sheets and a delete confirm carry: the series and the code, never the episode's own title alone (*Nordvest · S01E03*). */
    val label: String get() = listOfNotNull(target.seriesTitle, code).joinToString(" · ")
}

/**
 * The series page's one set of sheets for every episode on the rail. A tap on a card's control makes that card the [active] one and goes
 * where the film page's control would go; the sheets are drawn once, at the page's root ([Overlays]).
 */
class EpisodeDownloadRail internal constructor(
    private val controller: DownloadsController,
    private val active: androidx.compose.runtime.MutableState<EpisodeDownloadRef?>,
    private val panel: TitleDownloadPanel,
) {
    /** The control of [ref]'s card, at the end of its line. */
    @Composable
    fun Control(ref: EpisodeDownloadRef, modifier: Modifier = Modifier) {
        val phases by controller.phases.collectAsState()
        EpisodeDownloadControl(
            phases[ref.target.itemId] ?: DownloadPhase.None, ref.code,
            onClick = { active.value = ref; panel.onControlClick() },
            modifier = modifier.testTag(EpisodeDownloadTags.control(ref.target.itemId)),
        )
    }

    @Composable
    fun Overlays() = panel.Overlays()
}

private val Idle = DownloadTarget(itemId = "", kind = "episode", title = "")

@Composable
fun rememberEpisodeDownloadRail(controller: DownloadsController): EpisodeDownloadRail {
    val scope = rememberCoroutineScope()
    val ask = rememberNotificationAsk()
    val active = remember { mutableStateOf<EpisodeDownloadRef?>(null) }
    // The panel reads the active card straight from the state, not from a value a recomposition has to deliver: a tap sets it and opens the sheet in one go.
    val panel = remember(controller) {
        TitleDownloadPanel(
            controller, scope, { active.value?.target ?: Idle }, { active.value?.play?.invoke() }, ask,
            label = { active.value?.label.orEmpty() }, reasonInSheet = true,
        )
    }
    return remember(controller, panel) { EpisodeDownloadRail(controller, active, panel) }
}
