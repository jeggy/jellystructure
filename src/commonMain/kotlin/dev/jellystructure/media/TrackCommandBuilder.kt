package dev.jellystructure.media

import dev.jellystructure.resolver.LanguageResolver

/**
 * Builds the exact shell-command strings for track edits.
 * Shared between the linuxX64 runners (which execute the commands via popen) and the wasmJs
 * frontend (which displays the same strings as a command preview). One implementation → the
 * UI always shows what will actually run.
 *
 * All returned strings use shell `\<newline>` line-continuations for readability; popen passes
 * them directly to /bin/sh which handles continuations correctly.
 */
object TrackCommandBuilder {

    private fun trackArg(streamIndex: Int) = "track:@${streamIndex + 1}"
    // Phase 311 — the remux output lives in `<dir>/.jellystructure/` (WorkFiles), never beside the video.
    private fun tmpPath(filePath: String) = WorkFiles.pathFor(filePath, WorkFiles.Kind.REMUX)
    private fun prepare(filePath: String) = WorkFiles.prepareCommand(filePath) + " && \\\n"
    private fun esc(path: String) = path.replace("'", "'\\''")

    /** DEB-11734 (FR-1) — `mp4`/`m4v`/`mov`, any case: the muxers that cannot write the chapter track as a data stream. */
    fun isMp4Family(filePath: String): Boolean = filePath.substringAfterLast('.').lowercase() in MP4_FAMILY
    private val MP4_FAMILY = setOf("mp4", "m4v", "mov")

    /** `-map 0` for a stream-copy remux; an MP4-family file also maps no data stream (the muxer rebuilds the chapter track from the chapter list). */
    private fun mapAll(filePath: String) = if (isMp4Family(filePath)) "-map 0 -map -0:d" else "-map 0"

    /** DEB-11734 (FR-4) — `2>&1` sends ffmpeg's stderr to the captured output, so a failed remux can say why. */
    private const val ERR = " 2>&1"

    // ── MKV (mkvpropedit, in-place, fast) ────────────────────────────────────────

    /** Set the language + language-ietf tags on one track. Returns null if [language] has no
     *  ISO-639-2 mapping (caller should treat this as a validation failure). */
    fun mkvLanguage(filePath: String, streamIndex: Int, language: String): String? {
        val iso3 = LanguageResolver.toIso6392(language) ?: return null
        val bcp47 = LanguageResolver.normalize(language)
        return "mkvpropedit '${esc(filePath)}' \\\n" +
            "  --edit ${trackArg(streamIndex)} \\\n" +
            "  --set language=$iso3 \\\n" +
            "  --set language-ietf=$bcp47"
    }

    /** Set flag-default on all tracks of the same type (1 for [defaultStreamIndex], 0 for rest). */
    fun mkvDefault(filePath: String, defaultStreamIndex: Int, sameTypeIndices: List<Int>): String {
        val parts = sameTypeIndices.joinToString(" \\\n  ") { idx ->
            "--edit ${trackArg(idx)} --set flag-default=${if (idx == defaultStreamIndex) 1 else 0}"
        }
        return "mkvpropedit '${esc(filePath)}' \\\n  $parts"
    }

    /** Set flag-forced on all subtitle tracks (1 for [forcedStreamIndex], 0 for rest).
     *  Pass forcedStreamIndex = -1 to clear forced on all tracks. */
    fun mkvForced(filePath: String, forcedStreamIndex: Int, sameTypeIndices: List<Int>): String {
        val parts = sameTypeIndices.joinToString(" \\\n  ") { idx ->
            "--edit ${trackArg(idx)} --set flag-forced=${if (idx == forcedStreamIndex) 1 else 0}"
        }
        return "mkvpropedit '${esc(filePath)}' \\\n  $parts"
    }

    // ── FFmpeg (remux, slow — non-MKV or reorder) ─────────────────────────────────

    /** Set language metadata on one stream. Returns null if [language] has no ISO-639-2 mapping. */
    fun ffmpegLanguage(filePath: String, specifier: String, language: String): String? {
        val iso3 = LanguageResolver.toIso6392(language) ?: return null
        val typed = typeRelative(specifier) ?: return null
        val cleanLang = iso3.replace("'", "").replace("\"", "").take(10)
        val escaped = esc(filePath)
        val escapedTmp = esc(tmpPath(filePath))
        return prepare(filePath) + "ffmpeg -y -i '$escaped' \\\n" +
            "  ${mapAll(filePath)} -c copy \\\n" +
            "  -metadata:s:$typed language=$cleanLang \\\n" +
            "  '$escapedTmp'$ERR && mv '$escapedTmp' '$escaped'"
    }

    /** DEB-11734 (FR-2) — `0:a:1` → `a:1`. `-metadata:s:N` counts OUTPUT streams, so a dropped data stream would shift an
     *  absolute index; the type-relative form cannot move. Null for anything that is not `<input>:<v|a|s|d>:<n>`. */
    private fun typeRelative(specifier: String): String? =
        Regex("^\\d+:([vasd]:\\d+)$").matchEntire(specifier)?.groupValues?.get(1)

    /** Set disposition:default on tracks of [typeChar] ("a" = audio, "s" = subtitle).
     *  [sameTypeIndices] must be in file order (ascending absolute stream index). */
    fun ffmpegDefault(
        filePath: String,
        defaultStreamIndex: Int,
        sameTypeIndices: List<Int>,
        typeChar: String,
    ): String {
        val escaped = esc(filePath)
        val escapedTmp = esc(tmpPath(filePath))
        val dispositions = sameTypeIndices.mapIndexed { relIdx, absIdx ->
            "-disposition:$typeChar:$relIdx ${if (absIdx == defaultStreamIndex) "default" else "0"}"
        }.joinToString(" \\\n  ")
        return prepare(filePath) + "ffmpeg -y -i '$escaped' \\\n" +
            "  ${mapAll(filePath)} -c copy \\\n" +
            "  $dispositions \\\n" +
            "  '$escapedTmp'$ERR && mv '$escapedTmp' '$escaped'"
    }

    /** Reorder tracks of one type. [orderedIndices] gives the desired physical order as absolute
     *  stream indices; video and the opposite type are kept unchanged. */
    fun ffmpegReorder(filePath: String, orderedIndices: List<Int>, isAudio: Boolean): String {
        val escaped = esc(filePath)
        val escapedTmp = esc(tmpPath(filePath))
        val specificMaps = orderedIndices.joinToString(" ") { "-map 0:$it" }
        // DEB-11734 (FR-1) — an MP4-family file leaves out `-map 0:d?`: its chapter track is a data stream the muxer cannot write.
        val data = if (isMp4Family(filePath)) "" else " -map 0:d?"
        val maps = if (isAudio)
            "-map 0:v $specificMaps -map 0:s?$data"
        else
            "-map 0:v -map 0:a $specificMaps$data"
        // Bug fix (live report, 2026-08-16) — ffmpeg's own Matroska muxer writes Cues (the seek index)
        // at the END of the file by default, unlike mkvmerge (what most original releases are muxed
        // with), which writes them near the front. Confirmed live: a title reordered through this path
        // took ~7.6s of silent buffering before ExoPlayer would start playback (it was reading almost
        // the entire file first) versus <800ms for an otherwise-identical never-reordered file — the
        // ENCODER tag was the tell (`Lavf...` vs `libmatroska`). -cues_to_front moves Cues back near
        // the front, matching mkvmerge's layout and restoring normal fast playback start. Matroska-only
        // flag — output keeps the input's extension (tmpPath), so only add it for an actual .mkv target.
        val cuesFix = if (filePath.substringAfterLast('.').lowercase() == "mkv") " -cues_to_front 1" else ""
        return prepare(filePath) + "ffmpeg -y -i '$escaped' \\\n" +
            "  $maps \\\n" +
            "  -c copy$cuesFix \\\n" +
            "  '$escapedTmp'$ERR && mv '$escapedTmp' '$escaped'"
    }

    /**
     * Phase 201 (FR-201-3) — restores `Tracks` to the front of the file after an in-place mkvpropedit
     * edit grew it past its slot and evicted it to EOF. Lossless: no re-encode, every stream/language
     * tag/disposition byte-identical. `-cues_to_front 1` is kept (FR-201-4) — it is what already puts
     * `Tracks` in the right place for a fresh remux (measured 0.59s for a 92MB file); this is simply
     * that same fix, applied as a repair instead of a preventive default.
     */
    fun ffmpegRepairTracksLayout(filePath: String): String {
        val escaped = esc(filePath)
        val escapedTmp = esc(tmpPath(filePath))
        return prepare(filePath) + "ffmpeg -y -i '$escaped' \\\n" +
            "  -map 0 -c copy -cues_to_front 1 \\\n" +
            "  '$escapedTmp'$ERR && mv '$escapedTmp' '$escaped'"
    }
}
