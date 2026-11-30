package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.Dest
import dev.jellystructure.ravilo.ui.music.BookLastStore
import dev.jellystructure.ravilo.ui.music.MusicDeviceStore
import dev.jellystructure.ravilo.ui.music.MusicEngine
import dev.jellystructure.ravilo.ui.music.MusicPlayerState
import dev.jellystructure.ravilo.ui.music.MusicQueueStore
import dev.jellystructure.ravilo.ui.remote.episodeKickerOf
import dev.jellystructure.shared.tv.LiveTvChannel
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.episodeCode
import kotlinx.serialization.Serializable

/**
 * DEB-3718 / FR-R386-13 — what played on this Mac when *Restart to update* was pressed, and the pick-up after the
 * relaunch. The record holds a kind and whether it was playing, never a title.
 */

/** Open on purpose: `kind` is a string, and a kind this build does not know is skipped. */
object ResumeKind {
    const val MUSIC = "music"
    const val BOOK = "book"
    const val FILM = "film"
    const val LIVE = "live"
    val KNOWN = setOf(MUSIC, BOOK, FILM, LIVE)
}

/**
 * Ids and numbers only, never a title. Everything past [savedAtMs] is nullable and defaulted so a record written by an
 * earlier build still decodes: a `film` carries the item and where it stood, a `live` the channel.
 */
@Serializable
data class ResumeRecord(
    val kind: String,
    val playing: Boolean,
    val savedAtMs: Long,
    val itemId: String? = null,
    /** An episode's series, null for a film (the player keys remembered choices on it, as the R292 record does). */
    val seriesId: String? = null,
    val positionMs: Long? = null,
    val audioIndex: Int? = null,
    val subIndex: Int? = null,
    val burnedSubIndex: Int? = null,
    val sessionAudioIndex: Int? = null,
    val channelId: String? = null,
)

/** What this Mac's film player holds at the press of *Restart*: the place and the viewer's own track choices. */
data class FilmPlace(
    val itemId: String,
    val seriesId: String?,
    val positionMs: Long,
    val playing: Boolean,
    val audioIndex: Int,
    val subIndex: Int,
    val burnedSubIndex: Int?,
    val sessionAudioIndex: Int?,
)

/** What [resumeAfterUpdate] hands the app to open, read just now (titles are fetched, never saved). */
sealed interface ResumeTarget {
    data class Film(
        val record: ResumeRecord, val title: String, val kicker: String?, val seriesName: String?,
        val logoUrl: String?, val logoInk: String?, val posterUrl: String?, val originalLanguage: String?,
        val isFilm: Boolean,
    ) : ResumeTarget
    data class Live(val channelId: String) : ResumeTarget
}

/** Where the one record lives: this device's music store, under its own key. */
interface ResumeStore {
    fun read(): String?
    fun write(json: String?)
}

object DeviceResumeStore : ResumeStore {
    private const val KEY = "update_resume"
    override fun read(): String? = runCatching { MusicDeviceStore.get(KEY) }.getOrNull()
    override fun write(json: String?) { runCatching { MusicDeviceStore.put(KEY, json) } }
}

/** What reading the record at start came to. */
sealed interface ResumeRead {
    data object None : ResumeRead
    data class Use(val record: ResumeRecord) : ResumeRead
    data class Skipped(val kind: String, val reason: String) : ResumeRead
}

object UpdateResume {
    /** FR-R386-13 — a record older than this was not followed by a relaunch from the install. */
    const val MAX_AGE_MS = 15 * 60_000L

    var store: ResumeStore = DeviceResumeStore

    /** Installed by the app: what plays on this Mac right now, as a record to write, or null. */
    var capture: () -> ResumeRecord? = { null }

    /** Installed by the film player while it is composed: its place right now, or null while nothing is known yet. */
    var filmPlace: () -> FilmPlace? = { null }

    internal fun resetForTest() { capture = { null }; filmPlace = { null }; store = DeviceResumeStore }

    fun savedLine(r: ResumeRecord) = "update: resume saved ${r.kind} ${if (r.playing) "playing" else "paused"}"
    fun startLine(kind: String, outcome: String) = "update: resume $kind → $outcome"

    /**
     * Before Sparkle is asked to install: the engine saves its queue and place at once ([flush]), then the record is
     * written. Returns the log line, or null when nothing plays here and so no record is written.
     */
    suspend fun beforeHandover(flush: suspend () -> Unit): String? {
        val record = capture() ?: return null
        runCatching { flush() }
        store.write(RaviloWireJson.encodeToString(ResumeRecord.serializer(), record))
        return savedLine(record)
    }

    /** Reads the record and deletes it in the same step, so it is used once. Older than [MAX_AGE_MS] is skipped. */
    fun take(nowMs: Long): ResumeRead {
        val json = store.read() ?: return ResumeRead.None
        store.write(null)
        val r = runCatching { RaviloWireJson.decodeFromString(ResumeRecord.serializer(), json) }.getOrNull()
            ?: return ResumeRead.Skipped("unknown", "unreadable")
        if (r.kind !in ResumeKind.KNOWN) return ResumeRead.Skipped(r.kind, "unknown kind")
        if (nowMs - r.savedAtMs !in 0..MAX_AGE_MS) return ResumeRead.Skipped(r.kind, "too old")
        return ResumeRead.Use(r)
    }
}

/**
 * FR-R386-13 / amendment 1 — the one decision of what plays *on this Mac*: a film or live channel in this Mac's own
 * player, or the music engine playing while it is not handed to a device. A cast and the remote for a device do not count.
 */
internal fun playsOnThisMac(top: Dest?, music: MusicPlayerState, musicLinked: Boolean): Boolean =
    top is Dest.Player || top is Dest.LiveTv || (music.playing && !musicLinked)

/**
 * The record for what is loaded here, or null. A film or episode in this Mac's player (its [film] place, which must be
 * the one on top) and a live channel (which resumes live, so its id only); music and books, playing or paused, from the
 * local engine, but not a station, which is not a queue. While the music is linked its state is the receiver's.
 */
internal fun resumeRecordFor(top: Dest?, music: MusicPlayerState, musicLinked: Boolean, nowMs: Long, film: FilmPlace? = null): ResumeRecord? {
    if (top is Dest.LiveTv) return ResumeRecord(ResumeKind.LIVE, true, nowMs, channelId = top.channelId)
    if (top is Dest.Player) {
        val f = film?.takeIf { it.itemId == top.itemId && !top.fromDownload } ?: return null
        return ResumeRecord(
            ResumeKind.FILM, f.playing, nowMs, itemId = f.itemId, seriesId = f.seriesId, positionMs = f.positionMs,
            audioIndex = f.audioIndex, subIndex = f.subIndex, burnedSubIndex = f.burnedSubIndex, sessionAudioIndex = f.sessionAudioIndex,
        )
    }
    if (!music.active || musicLinked || music.radio != null) return null
    return ResumeRecord(if (music.book != null) ResumeKind.BOOK else ResumeKind.MUSIC, music.playing, nowMs)
}

/** FR-R386-13 — why a recorded channel cannot be tuned now, or null when it can: gone from the list, or off air. */
internal fun liveChannelProblem(channels: List<LiveTvChannel>, id: String): String? {
    val c = channels.firstOrNull { it.channelId == id } ?: return "gone"
    return if (c.unavailable) "off air" else null
}

/**
 * On start, after sign-in: puts back what [UpdateResume.take] says played. Music loads its saved queue at its place
 * (FR-R322-3) and plays if it was playing; a book opens where the server has it. A film or an episode and a live channel
 * are checked against the server just now and handed to [open], the app's own door onto its player, which answers null
 * once it started or the reason it did not. Returns the `ravilo.log` line, or null when there was no record. Never
 * throws, and never says anything on screen.
 */
internal suspend fun resumeAfterUpdate(api: TvApiClient, userId: String, nowMs: Long, open: (ResumeTarget) -> String?): String? {
    val read = UpdateResume.take(nowMs)
    val r = when (read) {
        ResumeRead.None -> return null
        is ResumeRead.Skipped -> return UpdateResume.startLine(read.kind, "skipped (${read.reason})")
        is ResumeRead.Use -> read.record
    }
    val skipped = { why: String -> UpdateResume.startLine(r.kind, "skipped ($why)") }
    return runCatching {
        // A film or channel takes the music's place on its own (the app stops it when the player opens).
        val video = r.kind == ResumeKind.FILM || r.kind == ResumeKind.LIVE
        if (!video && MusicEngine.state.value.active) return@runCatching skipped("already playing")
        when (r.kind) {
            ResumeKind.FILM -> {
                val id = r.itemId ?: return@runCatching skipped("no item")
                val sid = r.seriesId
                val target = if (sid == null || sid == id) {
                    val m = api.getMovie(id)
                    ResumeTarget.Film(r, m.card.title, null, null, m.logoUrl, m.logoInk, m.card.posterUrl, m.originalLanguage, isFilm = true)
                } else {
                    val series = api.getSeries(sid)
                    val (season, ep) = series.seasons.firstNotNullOfOrNull { s -> s.episodes.firstOrNull { it.id == id }?.let { s to it } }
                        ?: return@runCatching skipped("gone")
                    ResumeTarget.Film(
                        r, ep.title, episodeKickerOf(series.card.title, episodeCode(season.index, ep.episodeNumber)), series.card.title,
                        series.logoUrl, series.logoInk, series.card.posterUrl, series.originalLanguage, isFilm = false,
                    )
                }
                open(target)?.let { return@runCatching skipped(it) }
            }
            ResumeKind.LIVE -> {
                val id = r.channelId ?: return@runCatching skipped("no channel")
                liveChannelProblem(api.getLiveTvChannels(), id)?.let { return@runCatching skipped(it) }
                open(ResumeTarget.Live(id))?.let { return@runCatching skipped(it) }
            }
            ResumeKind.BOOK -> {
                MusicEngine.attach(api)
                val id = BookLastStore.load()?.takeIf { it.first == userId }?.second ?: return@runCatching skipped("no book")
                val book = api.getAudiobook(id)
                MusicEngine.playBook(book, book.position?.part ?: 0, book.position?.positionMs ?: 0L, play = r.playing)
            }
            else -> {
                MusicEngine.attach(api)
                val snap = MusicQueueStore.load()?.takeIf { it.userId == userId && it.tracks.isNotEmpty() } ?: return@runCatching skipped("no queue")
                MusicEngine.loadPaused(snap.tracks, snap.index, snap.positionMs, snap.context)
                if (r.playing) MusicEngine.play()
            }
        }
        UpdateResume.startLine(r.kind, "started")
    }.getOrElse { skipped("failed") }
}
