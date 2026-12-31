package dev.jellystructure.media

/** DEB-11734 (FR-4) — what a failed ffmpeg remux says, in one line the admin can show. */
object FfmpegFailure {
    const val MAX_DETAIL = 300

    // `-progress` blocks are `key=value` lines (out_time_ms=…, progress=end); ffmpeg's own stats line starts frame=/size=.
    private val progressLine = Regex("^[A-Za-z_][A-Za-z0-9_]*=\\S*$")
    private val statsLine = Regex("^(frame|size)=\\s*\\S")

    /** The last line of [output] that is not blank and is not a `-progress` or stats line, at most [MAX_DETAIL]
     *  characters; null when there is none. Lines end in `\n` or `\r` (ffmpeg redraws its stats line with `\r`). */
    fun detailOf(output: String): String? =
        output.split('\n', '\r')
            .map { it.trim() }
            .lastOrNull { it.isNotEmpty() && !progressLine.matches(it) && !statsLine.containsMatchIn(it) }
            ?.take(MAX_DETAIL)
}
