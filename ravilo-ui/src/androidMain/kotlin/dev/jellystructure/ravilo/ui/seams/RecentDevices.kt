package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice

/**
 * DEB-10906 (DEB-8494 FR-22) — the Cast devices the TV's discovery saw lately. The discovery drops a speaker and finds it again all the time (110 times in a week,
 * a median of 1.9 s apart, also mid-film), and a pick made in that gap used to die with no line. A device seen within [windowMs] stays choosable from its last record
 * while the list is rebuilt; [names] outlives the window, for the line that says a speaker is not in the list. Guarded by itself: the discovery writes from its own
 * threads and the picker reads from the application thread.
 */
internal class RecentDevices(
    private val windowMs: Long = WINDOW_MS,
    private val nowMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    private class Seen(val device: CastDevice, val at: Long)

    private val seen = LinkedHashMap<String, Seen>()
    private val known = HashMap<String, String>()

    /** [current] is what the discovery holds now: each is seen at this moment, and a re-found device takes its new record. */
    @Synchronized fun observe(current: List<CastDevice>) {
        val now = nowMs()
        for (d in current) { seen[d.id] = Seen(d, now); known[d.id] = d.name }
        val cutoff = now - windowMs
        seen.values.removeAll { it.at < cutoff }
    }

    /** The last record of [id] when it was seen within the window; null when it was not, or never. */
    @Synchronized fun find(id: String): CastDevice? = seen[id]?.takeIf { nowMs() - it.at <= windowMs }?.device

    /** The devices seen within the window that are not in [current], with the time left for the first of them to expire (null when there are none). */
    @Synchronized fun gone(current: List<CastDevice>): Pair<List<CastDevice>, Long?> {
        val now = nowMs()
        val here = current.mapTo(HashSet()) { it.id }
        val left = seen.values.filter { it.device.id !in here && now - it.at <= windowMs }
        return left.map { it.device } to left.minOfOrNull { windowMs - (now - it.at) }
    }

    /** The name [id] had when it was last seen, however long ago in this process; null when it never was. */
    @Synchronized fun nameOf(id: String): String? = known[id]

    /** The discovery stopped (the app left the screen): nothing is remembered as choosable, and the names go with it. */
    @Synchronized fun clear() { seen.clear(); known.clear() }

    companion object { const val WINDOW_MS = 30_000L }
}
