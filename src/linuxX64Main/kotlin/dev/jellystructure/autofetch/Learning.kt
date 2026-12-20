package dev.jellystructure.autofetch

/**
 * DEB-9621 (DEB-8850, DEB-2474 FR-17.14) — what an investigation that did not end in a saved recipe leaves for the site's next one: its last script files, the
 * hosts and paths its reads and script requests reached with their status (FR-17.12's lines: no query, no value), and the reason it ended. One per site
 * (FR-2's registrable domain), the latest only.
 */
data class Learned(
    /** The scripts as the model wrote them, at most [MAX_SCRIPT_BYTES] in all. */
    val scripts: List<ScriptFile>,
    /** One line each, `host/path · status 200 · session`, at most [MAX_REACHED]. */
    val reached: List<String>,
    /** The server's sentence for the ending. Never a model's prose. */
    val reason: String,
    val savedAt: Long,
) {
    companion object {
        const val MAX_SCRIPT_BYTES = 200_000
        const val MAX_REACHED = 300
        /** The opening message carries each script's text up to this much in all; the rest is in the workspace. */
        const val MESSAGE_SCRIPT_CHARS = 20_000

        /** [written] (path to text, in the order they were written) cut to [MAX_SCRIPT_BYTES], keeping the latest written. */
        fun scriptsOf(written: Map<String, String>): List<ScriptFile> {
            var left = MAX_SCRIPT_BYTES
            val kept = ArrayList<ScriptFile>()
            for ((path, text) in written.entries.reversed()) {
                val size = text.encodeToByteArray().size
                if (size > left) continue
                left -= size
                kept += ScriptFile(path, text)
            }
            return kept.reversed()
        }
    }
}

/** Where [Learned] is kept between investigations. Production binds it to [AutofetchStore]. */
interface InvestigationMemory {
    fun learned(site: String): Learned?
    fun keep(site: String, learned: Learned)
    /** A saved recipe for the site, or *Forget session*. */
    fun forgetLearned(site: String)
}

/**
 * DEB-9621 (FR-17.14, *The step limit fits an agent*) — a `[ai.autofetch] max_turns` below [TO] that was saved before this build is raised to it, once, at the
 * build's first start with the sandbox on. [ONCE] is the mark that it was done (in the database, not in the file, so a value the admin saves afterwards is never
 * touched and a file rewritten by an older admin screen cannot make it happen again).
 */
object StepLimit {
    const val ONCE = "max-turns-40"
    const val TO = 40

    /** [current] is the saved value as the file holds it; [set] saves a new one and says whether it was written; [activity] writes the Activity line. */
    suspend fun raiseOnce(store: AutofetchStore, nowSec: Long, current: () -> Int, set: suspend (Int) -> Boolean, activity: suspend (String) -> Unit) {
        if (store.onceDone(ONCE)) return
        val was = current()
        if (was < TO) {
            if (!set(TO)) return   // not written: the next start tries again
            activity("Steps per investigation raised from $was to $TO for the AI's new tools.")
        }
        store.markOnce(ONCE, nowSec)
    }
}
