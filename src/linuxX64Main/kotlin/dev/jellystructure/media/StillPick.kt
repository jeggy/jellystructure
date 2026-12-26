package dev.jellystructure.media

import dev.jellystructure.filefix.FileFixShell
import kotlin.math.abs
import kotlin.random.Random

/**
 * The still-pick rule, once (auto-fetch FR-9.4; the artwork studio's FR-2.2, DEB-10841). Auto-fetch cuts three episode stills with it and
 * the studio cuts six snapshots with it, so the window, the black check and the spacing cannot drift apart.
 *
 * It owns the rule only; what a "cut" is — which file, which ffmpeg line, which gate — belongs to the caller.
 */
object StillPick {
    /** The luma average below which a frame counts as black (`signalstats` YAVG, 0–255). */
    const val BLACK_YAVG = 24.0

    /** One frame the rule kept: the moment it was cut at, and the slot (0-based) it went to. */
    data class Picked(val at: Int, val slot: Int)

    private val yavgPattern = Regex("""lavfi\.signalstats\.YAVG=([0-9.]+)""")

    /** The middle 80 % of the runtime, and outside the first and last minute where a title card and the credits sit (FR-9.4). */
    fun window(durationSec: Double): Pair<Double, Double> =
        if (durationSec > 150) maxOf(60.0, durationSec * 0.1) to minOf(durationSec - 60.0, durationSec * 0.9) else durationSec * 0.1 to durationSec * 0.9

    /** Whether ffmpeg's `signalstats` print in [ffmpegOutput] reports a (near) black frame. No print is not black: the frame is kept. */
    fun isBlack(ffmpegOutput: String): Boolean {
        val yavg = yavgPattern.find(ffmpegOutput)?.groupValues?.get(1)?.toDoubleOrNull() ?: return false
        return yavg < BLACK_YAVG
    }

    /** Runs [command] (which writes [out]) and keeps the frame unless it is black and [rejectBlack]; a rejected or failed frame is removed. */
    suspend fun cut(shell: FileFixShell, command: String, out: String, rejectBlack: Boolean = true): Boolean {
        val r = shell.run(command)
        if (r.ok && shell.exists(out) && !(rejectBlack && isBlack(r.output))) return true
        shell.remove(out)
        return false
    }

    /**
     * Up to [count] moments inside [window] of a [durationSec] video, no two within an eighth of the window of each other, each kept only when
     * [cut] (given the moment and the slot) says its frame is good. A candidate that fails is nudged along the window; fewer than asked is an answer.
     *
     * - **[random] null** — the fixed rule auto-fetch uses: slot `i` aims at `(i + 1) / (count + 1)` of the window.
     * - **[random] given** — *More snapshots* (studio FR-2.3): sorted uniform draws on the window less the spacing, so any spread that
     *   respects the gap is possible and each press shows something new. A moment within [exclude]'s floor (a sixty-fourth of the
     *   window, at least two seconds) of one already shown is never chosen again.
     */
    suspend fun pick(
        count: Int,
        durationSec: Double,
        exclude: Collection<Int> = emptyList(),
        random: Random? = null,
        cut: suspend (at: Int, slot: Int) -> Boolean,
    ): List<Picked> {
        val (lo, hi) = window(durationSec)
        val span = hi - lo
        if (span <= 0 || count <= 0) return emptyList()
        val gap = if (random == null) span / 8 else span / maxOf(8, count)
        val floor = maxOf(2.0, span / 64)
        val aims = if (random == null) List(count) { lo + span * (it + 1.0) / (count + 1) } else randomAims(count, lo, span, gap, floor, exclude, random)
        val picked = ArrayList<Picked>()
        for ((slot, base) in aims.withIndex()) {
            for (nudge in NUDGES) {
                val at = (base + span * nudge).coerceIn(lo, hi).toInt()
                if (picked.any { abs(it.at - at) < gap }) continue
                if (exclude.any { abs(it - at) < floor }) continue
                if (cut(at, slot)) { picked += Picked(at, slot); break }
            }
        }
        return picked
    }

    private val NUDGES = listOf(0.0, 0.05, -0.05, 0.1, -0.1, 0.15, -0.15)

    /** [count] aims `gap` apart: `y` sorted uniform on `[0, span - (count - 1) * gap]`, aim `i` = `lo + i * gap + y[i]`. The draw with the fewest excluded moments of a few wins. */
    private fun randomAims(count: Int, lo: Double, span: Double, gap: Double, floor: Double, exclude: Collection<Int>, random: Random): List<Double> {
        val slack = (span - (count - 1) * gap).coerceAtLeast(0.0)
        var best: List<Double> = emptyList()
        var bestHits = Int.MAX_VALUE
        repeat(20) {
            val ys = List(count) { random.nextDouble() * slack }.sorted()
            val aims = ys.mapIndexed { i, y -> lo + i * gap + y }
            val hits = aims.count { a -> exclude.any { abs(it - a) < floor } }
            if (hits < bestHits) { best = aims; bestHits = hits }
            if (hits == 0) return best
        }
        return best
    }
}
