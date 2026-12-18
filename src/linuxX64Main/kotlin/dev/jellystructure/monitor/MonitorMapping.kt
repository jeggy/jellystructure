package dev.jellystructure.monitor

import dev.jellystructure.model.AdminSessionRow
import dev.jellystructure.model.MonitorEvent
import dev.jellystructure.model.MonitorImage
import dev.jellystructure.model.MonitorSessionChanged
import dev.jellystructure.model.MonitorSessionDetail
import dev.jellystructure.model.MonitorSessionEnded
import dev.jellystructure.model.MonitorSessionStarted
import dev.jellystructure.model.MonitorSummary
import dev.jellystructure.model.MonitorSummaryChanged
import io.ktor.http.decodeURLPart
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

// DEB-8533 (FR-9, FR-14) — the pure half of the monitor: an `AdminSessionRow` (Playing now's row) mapped to FR-9's session, and the
// diff of two states into the frames FR-14 sends. Nothing here reads a clock, a socket or the database.

/** FR-9 — `progress_pct` moves in steps of 5, so a position inside one step sends nothing. */
internal const val PROGRESS_STEP = 5

/** FR-9 — a title is one line; a long one is cut so a frame stays small. */
private const val TITLE_MAX = 200

/** `positionMs` / `durationMs` as 0–100, **rounded down** to a multiple of [PROGRESS_STEP]. An unknown duration reads 0. */
internal fun progressStep(positionMs: Long, durationMs: Long?): Int {
    if (durationMs == null || durationMs <= 0L) return 0
    val pct = (positionMs.coerceAtLeast(0L) * 100L / durationMs).coerceIn(0L, 100L).toInt()
    return pct / PROGRESS_STEP * PROGRESS_STEP
}

internal fun monitorKind(kind: String): String = when (kind) {
    "film" -> "movie"
    "episode" -> "episode"
    "music" -> "music"
    "audiobook" -> "audiobook"
    "live" -> "live_tv"
    else -> "other"
}

/**
 * FR-9 — `tv` · `phone` · `web` · `desktop` · `cast` · `speaker`. The row carries the target's kind (`app` / `cast` / …) and the
 * icon Playing now draws; [platform] is the app's own platform, which is what tells a browser from a desktop app.
 */
internal fun monitorDeviceKind(targetKind: String, targetIcon: String, platform: String?): String = when {
    targetIcon == "speaker" -> "speaker"
    targetKind == "cast" || targetIcon == "group" -> "cast"
    targetIcon == "phone" -> "phone"
    targetIcon == "computer" -> if (platform == "web") "web" else "desktop"
    else -> "tv"
}

/** FR-9 — `playing` · `paused` · `buffering` (a play that has not started yet is buffering). */
internal fun monitorState(state: String): String = when (state) {
    "paused" -> "paused"
    "buffering", "starting" -> "buffering"
    else -> "playing"
}

/**
 * FR-9 — one line: the film; `Series · S2E5` for an episode; `Artist · Track` for a song (the row's subtitle is *Artist · Album*);
 * the channel for Live TV.
 */
internal fun monitorTitle(kind: String, title: String?, subtitle: String?): String {
    val t = title?.trim().orEmpty()
    val sub = subtitle?.trim().orEmpty()
    val line = when (kind) {
        "live" -> t
        "music" -> listOf(sub.substringBefore(" · ").trim(), t).filter { it.isNotEmpty() }.joinToString(" · ")
        else -> listOf(t, sub).filter { it.isNotEmpty() }.joinToString(" · ")
    }
    return line.take(TITLE_MAX)
}

/**
 * DEB-9226 (FR-32) — a play's picture as the type and id the server is asked for it by, read from the URLs the session already
 * holds (the ones `RaviloImageUrl`, `MusicTvService.albumImage` and `AudiobooksTvService.coverUrl` build, so no second source of
 * truth for what a cover is). A film's and an episode's is the **poster** of the film or of the series, taken from the Cast card's
 * `posterUrl` — never the episode still, whose path carries the file's name. Null when the play has none, and for a URL of any
 * other shape.
 */
internal fun monitorImageOf(sessionKind: String, artwork: String?, posterUrl: String?): MonitorImage? {
    fun parts(url: String?): Pair<List<String>, String?>? {
        val u = url?.takeIf { it.startsWith("/api/tv/image/") } ?: return null
        val path = u.substringBefore('?')
        val v = u.substringAfter('?', "").split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")?.takeIf { it.isNotEmpty() }
        return path.removePrefix("/api/tv/image/").split('/').map { it.decodeURLPart() } to v
    }
    return when (sessionKind) {
        "film", "episode" -> parts(posterUrl)?.let { (seg, v) -> if (seg.size == 2 && seg[1] == "poster" && seg[0].isNotEmpty()) MonitorImage("poster", seg[0], v) else null }
        "music" -> parts(artwork)?.let { (seg, v) -> if (seg.size == 3 && seg[0] == "music" && seg[1] == "album" && seg[2].isNotEmpty()) MonitorImage("album", seg[2], v) else null }
        "audiobook" -> parts(artwork)?.let { (seg, v) -> if (seg.size == 2 && seg[0] == "audiobook" && seg[1].isNotEmpty()) MonitorImage("audiobook", seg[1], v) else null }
        else -> null
    }
}

/** FR-9 — [AdminSessionRow] → the session, every field of the table. [platform] is the target app's platform, null when unknown; [image] is FR-32's, already checked. */
internal fun AdminSessionRow.toMonitorDetail(platform: String?, image: MonitorImage? = null): MonitorSessionDetail {
    val live = kind == "live"
    return MonitorSessionDetail(
        id = id,
        user = ownerName,
        device = targetName,
        deviceKind = monitorDeviceKind(targetKind, targetIcon, platform),
        kind = monitorKind(kind),
        title = monitorTitle(kind, title, subtitle),
        state = monitorState(state),
        progressPct = if (live) null else progressStep(positionMs, durationMs),
        // "ours" is the row's word for a play a jellystructure encoder job serves (Playing now's *Served by*).
        transcoding = encoder == "ours",
        startedAt = kotlin.time.Instant.fromEpochMilliseconds(createdAt).toString(),
        positionMs = if (live) null else positionMs,
        durationMs = if (live) null else durationMs,
        image = image,
    )
}

/** What the monitor holds between two looks: the summary (its `rev` is the hub's, so it is 0 here) and the Ravilo plays, newest first. */
internal data class MonitorState(val summary: MonitorSummary, val sessions: List<MonitorSessionDetail>)

/**
 * FR-14 — the frames that take [old] to [new], each stamped with the next `rev` from [startRev]; the second is the last `rev`
 * used (== [startRev] when nothing changed). A session's change is only `progress_pct` (crossing a step), `state`, `title`,
 * `transcoding` or `image`; a move inside one step is no change at all. A `summary` frame goes out when any summary field changed.
 */
internal fun diffMonitor(old: MonitorState?, new: MonitorState, startRev: Long): Pair<List<MonitorEvent>, Long> {
    var rev = startRev
    val events = ArrayList<MonitorEvent>()
    val before = old?.sessions.orEmpty().associateBy { it.id }
    val after = new.sessions.associateBy { it.id }
    // Oldest first, so a client applying the frames in order sees the plays arrive in the order they began.
    for (s in new.sessions.asReversed()) {
        val was = before[s.id]
        if (was == null) {
            events += MonitorSessionStarted(++rev, s.toSession())
            continue
        }
        val changes = changesOf(was, s)
        if (changes.isNotEmpty()) events += MonitorSessionChanged(++rev, s.id, changes)
    }
    for (gone in old?.sessions.orEmpty()) if (gone.id !in after) events += MonitorSessionEnded(++rev, gone.id)
    if (old == null || old.summary.copy(rev = 0L) != new.summary.copy(rev = 0L)) {
        events += MonitorSummaryChanged(++rev, new.summary.copy(rev = rev))
    }
    return events to rev
}

private fun changesOf(was: MonitorSessionDetail, now: MonitorSessionDetail): JsonObject = buildJsonObject {
    if (was.progressPct != now.progressPct) put("progress_pct", JsonPrimitive(now.progressPct))
    if (was.state != now.state) put("state", JsonPrimitive(now.state))
    if (was.title != now.title) put("title", JsonPrimitive(now.title))
    if (was.transcoding != now.transcoding) put("transcoding", JsonPrimitive(now.transcoding))
    // DEB-9226 (FR-34) — moves with `title` (the next episode, the next track), so it is the same frame.
    if (was.image != now.image) put("image", now.image?.let { MONITOR_IMAGE_JSON.encodeToJsonElement(MonitorImage.serializer(), it) } ?: kotlinx.serialization.json.JsonNull)
}

private val MONITOR_IMAGE_JSON = kotlinx.serialization.json.Json { encodeDefaults = true; explicitNulls = true }
