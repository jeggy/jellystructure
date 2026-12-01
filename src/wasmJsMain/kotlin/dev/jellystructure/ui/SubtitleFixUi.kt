package dev.jellystructure.ui

import dev.jellystructure.api.FitGroupInfo
import dev.jellystructure.api.FitRunInfo

/**
 * DEB-6732 (FR-2) — an open Subtitles page asks the server again when a subtitle fix press moves (`/ws` `SubtitleFixChanged`). The event carries only the
 * group's id; the page draws what the server then answers, with no timer and nothing derived here. The Dashboard needs no hook of its own: the Shell reads
 * the held overview again on the same event, and the server has rebuilt it by then.
 */
object SubtitleFixLive {
    private var reload: (() -> Unit)? = null
    fun watch(onChange: () -> Unit) { reload = onChange }
    fun event() { reload?.invoke() }
}

/** DEB-6732 (FR-1) — what stands in the place of the button once a press went through: the count as the server has it, and where to follow the run. */
internal fun subtitleFixingHtml(run: FitRunInfo) =
    """Fixing now: ${run.done + run.notDone} of ${run.total}. <a href="#/activity">Follow it on Activity</a>"""

/** DEB-6732 (FR-6) — the last finished press, under the group's sentence; null until there is one. A press that changed nothing says so first. */
internal fun subtitleLastRunHtml(g: FitGroupInfo): String? {
    val r = g.lastRun ?: return null
    val ago = dev.jellystructure.formatRelativeAgo(r.finishedAt.toString())
    val total = r.done + r.notDone
    val result = if (r.done == 0 && total > 0)
        "Nothing was done: " + (r.topReason?.let { "${r.topReasonCount} of $total — ${it.esc()}" } ?: "$total of $total")
    else "${r.done} done, ${r.notDone} not done"
    return """Last pressed $ago: $result · <a href="#/activity?view=history&run=${r.runId.esc()}">Open log</a>"""
}
