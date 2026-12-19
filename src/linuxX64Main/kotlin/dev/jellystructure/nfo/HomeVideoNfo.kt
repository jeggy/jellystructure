package dev.jellystructure.nfo

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * DEB-9243 (FR-6) — the one NFO write a home video gets: its tags, and nothing else.
 *
 * The owner keeps a home video's tags in jellystructure and Jellyfin reads them from the NFO. The NFO's other content is the
 * owner's own official text (or empty fields) and is never ours to rewrite, so [withTags] replaces only the `<tag>` elements
 * that are direct children of the root and keeps every other byte: the root element, comments, unknown elements, empty
 * elements, whitespace and their order.
 */
object HomeVideoNfo {
    private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "m4v", "avi", "mov", "wmv", "webm", "ts", "m2ts", "mpg", "mpeg", "flv", "3gp", "ogv")

    /** The file a *new* NFO is created as: `<file name without extension>.nfo` beside the video. */
    fun ownNfoPath(videoPath: String): String = "${videoPath.substringBeforeLast('.')}.nfo"

    /**
     * The NFO Jellyfin reads for this video: `<name>.nfo` beside it when that exists; else `movie.nfo` when the video is the only
     * video file in its folder and `movie.nfo` exists; else a new `<name>.nfo`. A `movie.nfo` that several videos share is never
     * the answer, so it is never written.
     */
    fun resolvePath(videoPath: String): String {
        val own = ownNfoPath(videoPath)
        if (SystemFileSystem.exists(Path(own))) return own
        val dir = videoPath.substringBeforeLast('/')
        val movieNfo = "$dir/movie.nfo"
        if (SystemFileSystem.exists(Path(movieNfo)) && videoFilesIn(dir) <= 1) return movieNfo
        return own
    }

    private fun videoFilesIn(dir: String): Int = runCatching {
        SystemFileSystem.list(Path(dir)).count { it.name.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS }
    }.getOrDefault(Int.MAX_VALUE)   // an unreadable folder is treated as shared: nothing is written to `movie.nfo` on a guess

    /** A new NFO: the root element Jellyfin's `Video` reader accepts, the tags, nothing else. */
    fun newNfo(tags: List<String>): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
        appendLine("<movie>")
        for (t in tags) appendLine("  <tag>${t.esc()}</tag>")
        appendLine("</movie>")
    }

    /**
     * [xml] with its root-level `<tag>` elements replaced by [tags], in order; every other byte is as it was. Null when [xml] has no
     * root element with a closing tag to edit (the owner's file is then left exactly as it is, and the caller says so).
     */
    fun withTags(xml: String, tags: List<String>): String? {
        val scan = scan(xml) ?: return null
        val existing = scan.tagElements
        val indent = existing.firstOrNull()?.let { lineIndent(xml, it.first) } ?: scan.childIndent
        val insertion = tags.joinToString("") { "$indent<tag>${it.esc()}</tag>\n" }
        val out = StringBuilder()
        var pos = 0
        if (existing.isEmpty()) {
            if (tags.isEmpty()) return xml
            // The closing tag is on its own line: insert whole lines before it. Otherwise open a line for them.
            val lineStart = xml.lastIndexOf('\n', scan.closeStart - 1) + 1
            if (xml.substring(lineStart, scan.closeStart).isBlank()) {
                out.append(xml, 0, lineStart).append(insertion).append(xml, lineStart, xml.length)
            } else {
                out.append(xml, 0, scan.closeStart).append('\n').append(insertion).append(xml, scan.closeStart, xml.length)
            }
            return out.toString()
        }
        var inserted = false
        for (el in existing) {
            // An element on a line of its own goes with its whole line, so removing it leaves no blank line behind.
            val (from, to) = lineSpan(xml, el)
            out.append(xml, pos, from)
            if (!inserted) { out.append(insertion); inserted = true }
            pos = to
        }
        out.append(xml, pos, xml.length)
        return out.toString()
    }

    /** The tags an NFO holds as direct children of its root, in order. */
    fun tagsOf(xml: String): List<String> = scan(xml)?.tagElements?.map { unesc(xml.substring(it.first, it.last + 1).substringAfter('>').substringBeforeLast("</tag>")) }.orEmpty()

    // [from, toExclusive) of an element, widened to its whole line when only whitespace shares the line with it.
    private fun lineSpan(xml: String, el: IntRange): Pair<Int, Int> {
        val lineStart = xml.lastIndexOf('\n', el.first - 1) + 1
        val after = el.last + 1
        val lineEnd = xml.indexOf('\n', after).let { if (it < 0) xml.length else it }
        val alone = xml.substring(lineStart, el.first).isBlank() && xml.substring(after, lineEnd).isBlank()
        return if (alone) lineStart to minOf(lineEnd + 1, xml.length) else el.first to after
    }

    private fun lineIndent(xml: String, at: Int): String {
        val lineStart = xml.lastIndexOf('\n', at - 1) + 1
        val lead = xml.substring(lineStart, at)
        return if (lead.isBlank()) lead else ""
    }

    private class Scan(val tagElements: List<IntRange>, val closeStart: Int, val childIndent: String)

    /**
     * Walks [xml] once, skipping comments, CDATA, processing instructions and the doctype, and finds the root's direct-child `<tag>`
     * elements. Null when there is no well-formed root element to edit.
     */
    private fun scan(xml: String): Scan? {
        var i = 0
        var depth = 0
        var rootName: String? = null
        val tags = ArrayList<IntRange>()
        var closeStart = -1
        var firstChildIndent: String? = null
        while (i < xml.length) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) break
            when {
                xml.startsWith("<!--", lt) -> { i = xml.indexOf("-->", lt + 4).let { if (it < 0) return null else it + 3 } }
                xml.startsWith("<![CDATA[", lt) -> { i = xml.indexOf("]]>", lt + 9).let { if (it < 0) return null else it + 3 } }
                xml.startsWith("<?", lt) -> { i = xml.indexOf("?>", lt + 2).let { if (it < 0) return null else it + 2 } }
                xml.startsWith("<!", lt) -> { i = xml.indexOf('>', lt + 2).let { if (it < 0) return null else it + 1 } }
                xml.startsWith("</", lt) -> {
                    val gt = xml.indexOf('>', lt).takeIf { it >= 0 } ?: return null
                    depth--
                    if (depth == 0) { closeStart = lt; i = gt + 1; break }
                    if (depth < 0) return null
                    i = gt + 1
                }
                else -> {
                    val gt = tagEnd(xml, lt) ?: return null
                    val selfClosing = xml[gt - 1] == '/'
                    val name = xml.substring(lt + 1, gt).trimEnd('/').trim().substringBefore(' ').substringBefore('\n').substringBefore('\t').substringBefore('\r')
                    if (depth == 0) {
                        rootName = name
                        if (selfClosing) return null   // `<movie/>`: nothing to put a tag into without rewriting the owner's element
                    }
                    if (depth == 1) {
                        if (firstChildIndent == null) firstChildIndent = lineIndent(xml, lt)
                        if (name == "tag") {
                            if (selfClosing) tags += lt..gt
                            else {
                                val end = xml.indexOf("</tag>", gt).takeIf { it >= 0 } ?: return null
                                tags += lt..(end + "</tag>".length - 1)
                                i = end + "</tag>".length
                                continue
                            }
                        }
                    }
                    if (!selfClosing) depth++
                    i = gt + 1
                }
            }
        }
        if (rootName == null || closeStart < 0) return null
        return Scan(tags, closeStart, firstChildIndent?.takeIf { it.isNotEmpty() } ?: "  ")
    }

    // The index of the `>` that ends the start tag opening at [lt], skipping quoted attribute values.
    private fun tagEnd(xml: String, lt: Int): Int? {
        var quote: Char? = null
        var j = lt + 1
        while (j < xml.length) {
            val c = xml[j]
            if (quote != null) { if (c == quote) quote = null }
            else if (c == '"' || c == '\'') quote = c
            else if (c == '>') return j
            j++
        }
        return null
    }

    private fun String.esc(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private fun unesc(s: String): String = s.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}
