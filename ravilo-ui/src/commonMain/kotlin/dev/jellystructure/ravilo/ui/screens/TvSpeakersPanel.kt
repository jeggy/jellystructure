package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.focusRing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.SoundPlace
import dev.jellystructure.ravilo.ui.seams.TvSpeakerSound
import dev.jellystructure.ravilo.ui.seams.volumeRows
import dev.jellystructure.ravilo.ui.sessions.PlayOnStore
import dev.jellystructure.ravilo.ui.sessions.SessionRemote
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.PlaybackTarget
import dev.jellystructure.shared.tv.SessionCommandRequest
import dev.jellystructure.shared.tv.SessionDetail
import dev.jellystructure.shared.tv.SessionView

/**
 * R372 (FR-R372-6, owner decision 3; canvas §B9·c) — the TV's *Speakers* panel: one of the viewer's music sessions plays
 * on a group of speakers, and the TV player's chrome gets a *Speakers* button at the end of its row. The panel lists the
 * master *Volume* and one row per room; ▲▼ move between rows, ◀▶ change the focused level by 5, OK mutes, Back closes.
 * Every change goes through the server (the master to the receiver, a room by R371's road). The TV remote's own volume
 * keys stay the TV's: the panel never consumes them.
 */
object TvSpeakers {
    /** The TV player shows the button (set by the app from the session list). */
    var available by mutableStateOf(false)
    /** The panel is open over the player. */
    var open by mutableStateOf(false)
    /** DEB-11096 (FR-20) — the player under the panel is the new one: its panels take FR-4's focus, the white face, with no ring. Set by the player while it is up. */
    var calm by mutableStateOf(false)
    /** The session the panel is for. */
    var sessionId by mutableStateOf<String?>(null)
    /** DEB-8494 (FR-1) — the speaker a film's sound plays on, or null on *This TV*; kept from the engine's flow so the player recomposes. */
    var filmPlace by mutableStateOf<SoundPlace?>(null)
    /** The button shows for a music group, or while the film's sound is on a speaker (layout B: its appearing is how the viewer sees where the sound is). */
    val shown: Boolean get() = available || speakersButtonShown(filmPlace)
}

/** The session the TV's Speakers panel is for: the viewer's own live music session on a group, steerable, not here. */
fun tvSpeakersSession(sessions: List<SessionView>): SessionView? = sessions.firstOrNull {
    it.mine && it.controllable && !it.here && it.kind == "music" && it.state in LIVE &&
        (it.target.kind == "cast_group" || it.rooms.size > 1)
}

private val LIVE = setOf("starting", "playing", "paused", "buffering")

/** One row of the panel. [castDeviceId] null = the master (or the add row when [add]); [candidate] = a speaker to add. */
data class TvSpeakerRow(
    val castDeviceId: String?,
    val name: String,
    val level: Int?,
    val muted: Boolean,
    val enabled: Boolean,
    /** `volume.no_report` / `group.no_reach` — why a row is disabled. */
    val reason: String? = null,
    val master: Boolean = false,
    val add: Boolean = false,
    val candidate: Boolean = false,
)

/**
 * The rows: the master (labelled *Volume* when there are rooms), each room (disabled with its reason when no road
 * reaches the rooms or the room does not report its level), then *Add a speaker…* and, when opened, the free speakers.
 */
fun tvSpeakersPanel(d: SessionDetail, addOpen: Boolean = false, targets: List<PlaybackTarget> = emptyList()): List<TvSpeakerRow> {
    val v = d.session
    val roomsReachable = "room_volume" in d.ops
    val rows = volumeRows(d.volume, d.muted, v.target.name, v.rooms, roomsReachable).map { r ->
        val master = r.castDeviceId == null
        TvSpeakerRow(
            castDeviceId = r.castDeviceId, name = r.name, level = r.level, muted = r.muted, enabled = r.enabled, master = master,
            reason = when {
                r.enabled -> null
                r.level == null -> "volume.no_report"
                else -> "group.no_reach"
            },
        )
    }
    val canAdd = "add_room" in d.ops
    val add = TvSpeakerRow(null, "", null, false, enabled = canAdd, reason = if (canAdd) null else "group.no_reach", add = true)
    val inGroup = v.rooms.map { it.castDeviceId }.toSet() + setOfNotNull(v.target.id, v.target.castDeviceId)
    val candidates = if (addOpen && canAdd) dev.jellystructure.ravilo.ui.seams.addableRooms(targets, inGroup, d.addable).map { t ->
        TvSpeakerRow(t.castDeviceId, t.name, null, false, enabled = t.busy == null, candidate = true)
    } else emptyList()
    return rows + add + candidates
}

enum class TvKey { UP, DOWN, LEFT, RIGHT, OK, BACK, OTHER }

sealed interface TvSpeakersAction {
    data class Focus(val index: Int) : TvSpeakersAction
    data class Send(val command: SessionCommandRequest) : TvSpeakersAction
    data object ToggleAdd : TvSpeakersAction
    data object Close : TvSpeakersAction
    /** Consumed, nothing to do (an edge, a disabled row). */
    data object Nothing : TvSpeakersAction
    /** Not the panel's key: the TV's own volume keys, and anything else, pass on. */
    data object NotConsumed : TvSpeakersAction
}

const val TV_SPEAKERS_STEP = 5

/** What a key does on the panel (pure, so the D-pad rules are tested without a TV). */
fun tvSpeakersKey(rows: List<TvSpeakerRow>, focus: Int, key: TvKey): TvSpeakersAction {
    val row = rows.getOrNull(focus)
    return when (key) {
        TvKey.UP -> if (focus > 0) TvSpeakersAction.Focus(focus - 1) else TvSpeakersAction.Nothing
        TvKey.DOWN -> if (focus < rows.lastIndex) TvSpeakersAction.Focus(focus + 1) else TvSpeakersAction.Nothing
        TvKey.LEFT, TvKey.RIGHT -> {
            val level = row?.level
            if (row == null || !row.enabled || row.add || row.candidate || level == null) TvSpeakersAction.Nothing
            else {
                val next = (level + if (key == TvKey.RIGHT) TV_SPEAKERS_STEP else -TV_SPEAKERS_STEP).coerceIn(0, 100)
                if (next == level) TvSpeakersAction.Nothing
                else TvSpeakersAction.Send(SessionCommandRequest(op = "set_volume", level = next, castDeviceId = row.castDeviceId))
            }
        }
        TvKey.OK -> when {
            row == null || !row.enabled -> TvSpeakersAction.Nothing
            row.add -> TvSpeakersAction.ToggleAdd
            row.candidate -> TvSpeakersAction.Send(SessionCommandRequest(op = "add_room", castDeviceId = row.castDeviceId))
            else -> TvSpeakersAction.Send(SessionCommandRequest(op = "set_mute", muted = !row.muted, castDeviceId = row.castDeviceId))
        }
        TvKey.BACK -> TvSpeakersAction.Close
        TvKey.OTHER -> TvSpeakersAction.NotConsumed
    }
}

private fun tvKeyOf(k: Key): TvKey = when (k) {
    Key.DirectionUp -> TvKey.UP
    Key.DirectionDown -> TvKey.DOWN
    Key.DirectionLeft -> TvKey.LEFT
    Key.DirectionRight -> TvKey.RIGHT
    Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> TvKey.OK
    Key.Back, Key.Escape -> TvKey.BACK
    else -> TvKey.OTHER
}

/** The panel itself, over the TV player (right side, as §B9·c draws it). */
@Composable
fun TvSpeakersPanelHost() {
    // DEB-8494 — a film's sound on a speaker has its own panel (the engine's volume, the Audio delay); the music group's is the server's.
    val film = TvSpeakers.filmPlace
    if (TvSpeakers.open && film != null) { FilmSoundPanel(film, calm = TvSpeakers.calm); return }
    val id = TvSpeakers.sessionId
    if (!TvSpeakers.open || id == null) return
    val colors = RaviloTheme.colors
    DisposableEffect(id) {
        SessionRemote.open(id)
        PlayOnStore.changed()
        onDispose { SessionRemote.close() }
    }
    val detail by SessionRemote.detail.collectAsState()
    val targets by PlayOnStore.targets.collectAsState()
    var addOpen by remember(id) { mutableStateOf(false) }
    var focus by remember(id) { mutableIntStateOf(0) }
    val d = detail?.takeIf { it.session.id == id }
    val rows = d?.let { tvSpeakersPanel(it, addOpen, targets.orEmpty()) }.orEmpty()
    val fr = remember { FocusRequester() }
    LaunchedEffect(id) { runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.55f)).testTag("tv-speakers"), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.width(560.dp).fillMaxHeight().background(colors.surface).padding(horizontal = 40.dp, vertical = 48.dp)
                .focusRequester(fr).focusable()
                .onKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onKeyEvent tvKeyOf(ev.key) != TvKey.OTHER
                    when (val a = tvSpeakersKey(rows, focus, tvKeyOf(ev.key))) {
                        is TvSpeakersAction.Focus -> { focus = a.index; true }
                        is TvSpeakersAction.Send -> { SessionRemote.command(id, a.command); true }
                        TvSpeakersAction.ToggleAdd -> { addOpen = !addOpen; if (addOpen) PlayOnStore.changed(); true }
                        TvSpeakersAction.Close -> { TvSpeakers.open = false; true }
                        TvSpeakersAction.Nothing -> true
                        TvSpeakersAction.NotConsumed -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(d?.session?.title ?: str("tv.speakers"), color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = Sora,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            d?.let { Text(it.session.rooms.joinToString(" + ") { r -> r.name }.ifEmpty { it.session.target.name }, color = colors.textSecondary, fontSize = 18.sp, fontFamily = Sora) }
            Box(Modifier.height(12.dp))
            rows.forEachIndexed { i, r -> TvSpeakerRowView(r, focused = i == focus, calm = TvSpeakers.calm, multi = rows.count { !it.add && !it.candidate } > 1) }
            Box(Modifier.weight(1f))
            Text(str("tv.speakers_keys"), color = colors.textDim, fontSize = 16.sp, fontFamily = Sora)
        }
    }
}

/**
 * DEB-11096 (FR-20; DEB-11088 FR-4) — the colours a Speakers row's words take. In the new player the focused row is the theme's `focusRing` face (DEB-11753, FR-24) and its words turn to the face's dark
 * ink ([CalmFaceInk]); everywhere else the theme's own are kept.
 */
internal fun calmRowColors(colors: RaviloColors, focused: Boolean, calm: Boolean): RaviloColors =
    if (focused && calm) colors.copy(text = CalmFaceInk, textSecondary = CalmFaceInk.copy(alpha = 0.7f), textDim = CalmFaceInk.copy(alpha = 0.6f)) else colors

@Composable
private fun TvSpeakerRowView(r: TvSpeakerRow, focused: Boolean, multi: Boolean, calm: Boolean = false) {
    val colors = calmRowColors(RaviloTheme.colors, focused, calm)
    val shape = RoundedCornerShape(12.dp)
    // R350 — focus is never colour alone: the focused row is lit and ringed.
    Column(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .background(if (focused && calm) colors.focusRing else if (focused) colors.fg.copy(alpha = 0.12f) else colors.fg.copy(alpha = 0f), shape)
            .then(if (calm) Modifier else Modifier.focusRing(focused, shape, colors.focusRing, 3.dp))   // DEB-11096 (FR-20; FR-4) — the new player's focus is the white face, with no ring
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("tv-speaker-${if (r.add) "add" else r.castDeviceId ?: "master"}"),
        verticalArrangement = Arrangement.Center,
    ) {
        val alpha = if (r.enabled) 1f else 0.5f
        Row(verticalAlignment = Alignment.CenterVertically) {
            val label = when {
                r.add -> str("group.add_speaker")
                r.master && multi -> str("cast.volume")
                else -> r.name
            }
            Text(label, color = colors.text.copy(alpha = alpha), fontSize = 20.sp, fontFamily = Sora,
                fontWeight = if (r.master) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f).padding(start = if (r.candidate) 24.dp else 0.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!r.add && !r.candidate) Text(
                when { r.level == null -> "—"; r.muted -> str("tv.speakers_muted"); else -> "${r.level}%" },
                color = colors.textSecondary.copy(alpha = alpha), fontSize = 18.sp, fontFamily = Sora,
            )
        }
        if (!r.add && !r.candidate && r.level != null) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).background(colors.fg.copy(alpha = 0.18f), RoundedCornerShape(3.dp))) {
                Box(Modifier.fillMaxWidth(r.level / 100f).height(6.dp).background(if (r.muted) colors.textDim else colors.accentSecondary, RoundedCornerShape(3.dp)))
            }
        }
        r.reason?.let { Text(str(it, mapOf("place" to r.name)), color = colors.textDim, fontSize = 15.sp, fontFamily = Sora, modifier = Modifier.padding(top = 4.dp)) }
    }
}


/**
 * DEB-8494 (FR-1, FR-8, FR-9; frame `tv-sound-b-04-on-stue-delay`) — the Speakers panel while the film's sound is on [place]: *Volume*, *Audio delay* and
 * *Add a speaker…*, with no *This TV* row (putting the sound back is Audio & Subs'). The keys are [filmSoundKey]'s. Volume goes through the engine (the road
 * the remote's volume keys use, FR-8); the delay is kept per speaker on this TV and read by the picture's clock at once.
 */
@Composable
internal fun FilmSoundPanel(place: SoundPlace, calm: Boolean = false) {
    val colors = RaviloTheme.colors
    val volume by TvSpeakerSound.volume.collectAsState()
    val delay by TvSpeakerSound.delayMs.collectAsState()
    val speakers by TvSpeakerSound.speakers.collectAsState()
    // FR-10 — the TV's own session carries the rooms (as the gateway reported them) and, in its detail, whether an app can reach the speakers (`add_room` offered).
    val sessions by dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.collectAsState()
    val session = filmSoundSession(sessions.sessions)
    val sessionId = session?.id
    DisposableEffect(sessionId) {
        if (sessionId != null) SessionRemote.open(sessionId)
        onDispose { if (sessionId != null) SessionRemote.close() }
    }
    val detail by SessionRemote.detail.collectAsState()
    val d = detail?.takeIf { it.session.id == sessionId }
    val gateway = d?.let { "add_room" in it.ops } == true
    val rooms = session?.rooms.orEmpty()
    var addOpen by remember(place.castDeviceId) { mutableStateOf(false) }
    val candidates = filmAddCandidates(speakers, place, rooms, d?.addable)
    val rows = filmSoundRows(volume, delay, gateway, rooms, addOpen, candidates)
    var focus by remember(place.castDeviceId) { mutableIntStateOf(0) }
    // R371 (FR-R371-3) — a room that left on its own is named for 5 s.
    val left = session?.takeIf { it.leftAt != null }?.leftRoom
    var leftShown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(left, session?.leftAt) {
        if (left == null) { leftShown = null; return@LaunchedEffect }
        leftShown = left
        kotlinx.coroutines.delay(dev.jellystructure.ravilo.ui.seams.ROOM_LEFT_SHOWN_MS)
        leftShown = null
    }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    // The list can shrink under the focus (a candidate was added, a room left): keep it on a row.
    LaunchedEffect(rows.size) { if (focus > rows.lastIndex) focus = rows.lastIndex.coerceAtLeast(0) }
    Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.55f)).testTag("tv-film-sound"), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.width(560.dp).fillMaxHeight().background(colors.surface).padding(horizontal = 40.dp, vertical = 48.dp)
                .focusRequester(fr).focusable()
                .onKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onKeyEvent tvKeyOf(ev.key) != TvKey.OTHER
                    when (val a = filmSoundKey(rows, focus, tvKeyOf(ev.key), delay)) {
                        is FilmSoundAction.Focus -> { focus = a.index; true }
                        is FilmSoundAction.Volume -> { TvSpeakerSound.controls?.volumeKey(a.key); true }
                        is FilmSoundAction.SetDelay -> { TvSpeakerSound.chooser?.setDelay(a.ms); true }
                        is FilmSoundAction.Send -> {
                            // A room op: the receiver is about to move onto (or off) a group, and the engine follows it rather than give the speaker up (FR-10).
                            if (a.command.op == "add_room" || a.command.op == "remove_room") TvSpeakerSound.chooser?.roomOpSent()
                            sessionId?.let { SessionRemote.command(it, a.command) }
                            true
                        }
                        FilmSoundAction.ToggleAdd -> { addOpen = !addOpen; if (addOpen) PlayOnStore.changed(); true }
                        FilmSoundAction.Close -> { TvSpeakers.open = false; true }
                        FilmSoundAction.Nothing -> true
                        FilmSoundAction.NotConsumed -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(str("tv.speakers"), color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = Sora)
                Text(str("sound.on_speaker", mapOf("speaker" to filmSoundPlaceLine(place, rooms))), color = colors.accentSecondary, fontSize = 18.sp, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            leftShown?.let { Text(str("group.left", mapOf("room" to it)), color = colors.textSecondary, fontSize = 16.sp, fontFamily = Sora, modifier = Modifier.testTag("tv-film-sound-left")) }
            Box(Modifier.height(12.dp))
            rows.forEachIndexed { i, r -> FilmSoundRowView(r, focused = i == focus, calm = calm) }
            Box(Modifier.weight(1f))
            Text(str(filmSoundHintKey(rows.getOrNull(focus))), color = colors.textDim, fontSize = 16.sp, fontFamily = Sora)
        }
    }
}

@Composable
private fun FilmSoundRowView(r: FilmSoundRow, focused: Boolean, calm: Boolean = false) {
    val colors = calmRowColors(RaviloTheme.colors, focused, calm)
    val shape = RoundedCornerShape(12.dp)
    val enabled = (r as? FilmSoundRow.AddSpeaker)?.enabled ?: (r as? FilmSoundRow.Candidate)?.enabled ?: true
    val alpha = if (enabled) 1f else 0.5f
    Column(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .background(if (focused && calm) colors.focusRing else if (focused) colors.fg.copy(alpha = 0.12f) else colors.fg.copy(alpha = 0f), shape)
            .then(if (calm) Modifier else Modifier.focusRing(focused, shape, colors.focusRing, 3.dp))   // DEB-11096 (FR-20; FR-4) — the new player's focus is the white face, with no ring
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag(when (r) {
                is FilmSoundRow.Volume -> "tv-film-sound-volume"; is FilmSoundRow.Delay -> "tv-film-sound-delay"; is FilmSoundRow.AddSpeaker -> "tv-film-sound-add"
                is FilmSoundRow.Room -> "tv-film-sound-room-${r.castDeviceId}"; is FilmSoundRow.Candidate -> "tv-film-sound-candidate-${r.castDeviceId}"
            }),
        verticalArrangement = Arrangement.Center,
    ) {
        when (r) {
            is FilmSoundRow.Volume -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(str("cast.volume"), color = colors.text, fontSize = 20.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(when { r.percent == null -> "—"; r.muted -> str("tv.speakers_muted"); else -> "${r.percent} %" }, color = colors.textSecondary, fontSize = 18.sp, fontFamily = Sora)
                }
                if (r.percent != null) Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).background(colors.fg.copy(alpha = 0.18f), RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(r.percent / 100f).height(6.dp).background(if (r.muted) colors.textDim else colors.accentSecondary, RoundedCornerShape(3.dp)))
                }
            }
            is FilmSoundRow.Room -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name, color = colors.text, fontSize = 20.sp, fontFamily = Sora, modifier = Modifier.weight(1f).padding(start = 24.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when { r.percent == null -> "—"; r.muted -> str("tv.speakers_muted"); else -> "${r.percent} %" }, color = colors.textSecondary, fontSize = 18.sp, fontFamily = Sora)
                }
                if (r.percent != null) Box(Modifier.fillMaxWidth().padding(top = 8.dp, start = 24.dp).height(6.dp).background(colors.fg.copy(alpha = 0.18f), RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(r.percent / 100f).height(6.dp).background(if (r.muted) colors.textDim else colors.accentSecondary, RoundedCornerShape(3.dp)))
                }
            }
            is FilmSoundRow.Candidate -> {
                Text(r.name, color = colors.text.copy(alpha = if (r.enabled) 1f else 0.5f), fontSize = 20.sp, fontFamily = Sora, modifier = Modifier.padding(start = 24.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                r.busyApp?.let { Text(str("cast.busy_with", mapOf("app" to it)), color = colors.textDim, fontSize = 15.sp, fontFamily = Sora, modifier = Modifier.padding(start = 24.dp, top = 4.dp)) }
            }
            is FilmSoundRow.Delay -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(str("sound.delay"), color = colors.text, fontSize = 20.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("‹", color = colors.textSecondary, fontSize = 22.sp, fontFamily = Sora)
                Text(soundDelayLabel(r.ms), color = colors.text, fontSize = 20.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp))
                Text("›", color = colors.textSecondary, fontSize = 22.sp, fontFamily = Sora)
            }
            is FilmSoundRow.AddSpeaker -> {
                Text(str("group.add_speaker"), color = colors.text.copy(alpha = alpha), fontSize = 20.sp, fontFamily = Sora)
                r.reason?.let { Text(str(it), color = colors.textDim, fontSize = 15.sp, fontFamily = Sora, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}
