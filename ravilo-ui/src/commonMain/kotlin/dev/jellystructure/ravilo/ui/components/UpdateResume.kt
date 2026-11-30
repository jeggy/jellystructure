package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.Dest
import dev.jellystructure.ravilo.ui.music.BookLastStore
import dev.jellystructure.ravilo.ui.music.MusicDeviceStore
import dev.jellystructure.ravilo.ui.music.MusicEngine
import dev.jellystructure.ravilo.ui.music.MusicPlayerState
import dev.jellystructure.ravilo.ui.music.MusicQueueStore
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.serialization.Serializable

/**
 * DEB-3718 / FR-R386-13 — what played on this Mac when *Restart to update* was pressed, and the pick-up after the
 * relaunch. The record holds a kind and whether it was playing, never a title.
 */

/** Open on purpose: the film and live-channel piece adds `film` and `live`; a kind this build does not know is skipped. */
object ResumeKind {
    const val MUSIC = "music"
    const val BOOK = "book"
}

@Serializable
data class ResumeRecord(val kind: String, val playing: Boolean, val savedAtMs: Long)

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

    internal fun resetForTest() { capture = { null }; store = DeviceResumeStore }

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
        if (r.kind != ResumeKind.MUSIC && r.kind != ResumeKind.BOOK) return ResumeRead.Skipped(r.kind, "unknown kind")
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
 * The record for what is loaded here, or null. Music and books, playing or paused, from the local engine; a film and a
 * live channel are the next piece's, and a station is not a queue. While the music is linked its state is the receiver's.
 */
internal fun resumeRecordFor(top: Dest?, music: MusicPlayerState, musicLinked: Boolean, nowMs: Long): ResumeRecord? {
    if (top is Dest.Player || top is Dest.LiveTv) return null
    if (!music.active || musicLinked || music.radio != null) return null
    return ResumeRecord(if (music.book != null) ResumeKind.BOOK else ResumeKind.MUSIC, music.playing, nowMs)
}

/**
 * On start, after sign-in: puts back what [UpdateResume.take] says played. Music loads its saved queue at its place
 * (FR-R322-3) and plays if it was playing; a book opens where the server has it. Returns the `ravilo.log` line, or null
 * when there was no record. Never throws, and never says anything on screen.
 */
internal suspend fun resumeAfterUpdate(api: TvApiClient, userId: String, nowMs: Long): String? {
    val read = UpdateResume.take(nowMs)
    val r = when (read) {
        ResumeRead.None -> return null
        is ResumeRead.Skipped -> return UpdateResume.startLine(read.kind, "skipped (${read.reason})")
        is ResumeRead.Use -> read.record
    }
    val skipped = { why: String -> UpdateResume.startLine(r.kind, "skipped ($why)") }
    return runCatching {
        if (MusicEngine.state.value.active) return@runCatching skipped("already playing")
        MusicEngine.attach(api)
        when (r.kind) {
            ResumeKind.BOOK -> {
                val id = BookLastStore.load()?.takeIf { it.first == userId }?.second ?: return@runCatching skipped("no book")
                val book = api.getAudiobook(id)
                MusicEngine.playBook(book, book.position?.part ?: 0, book.position?.positionMs ?: 0L, play = r.playing)
            }
            else -> {
                val snap = MusicQueueStore.load()?.takeIf { it.userId == userId && it.tracks.isNotEmpty() } ?: return@runCatching skipped("no queue")
                MusicEngine.loadPaused(snap.tracks, snap.index, snap.positionMs, snap.context)
                if (r.playing) MusicEngine.play()
            }
        }
        UpdateResume.startLine(r.kind, "started")
    }.getOrElse { skipped("failed") }
}
