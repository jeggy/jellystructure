package dev.jellystructure.ravilo.ui.components

/** DEB-11070 (FR-2) — one link found in a description: [start] inclusive, [end] exclusive, [url] what to open. */
data class DescriptionLink(val start: Int, val end: Int, val url: String)

private const val MAX_LINK_LENGTH = 2048
private const val START_BEFORE = "([{<\"'"
private const val TRAILING_PUNCTUATION = ".,;:!?'"

private fun String.startsWithAt(index: Int, prefix: String): Boolean =
    regionMatches(index, prefix, 0, prefix.length, ignoreCase = true)

/** DEB-11070 (FR-2) — every web link in [text], in order. */
fun descriptionLinks(text: String): List<DescriptionLink> {
    val links = mutableListOf<DescriptionLink>()
    var i = 0
    while (i < text.length) {
        val prefixLength = when {
            text.startsWithAt(i, "https://") -> 8
            text.startsWithAt(i, "http://") -> 7
            text.startsWithAt(i, "www.") -> 4
            else -> 0
        }
        val boundary = i == 0 || text[i - 1].isWhitespace() || text[i - 1] in START_BEFORE
        if (prefixLength == 0 || !boundary) {
            i++
            continue
        }
        var runEnd = i
        while (runEnd < text.length) {
            val c = text[runEnd]
            if (c.isWhitespace() || c == '<' || c == '>' || c == '"') break
            runEnd++
        }
        var end = runEnd
        while (end > i) {
            val last = text[end - 1]
            if (last in TRAILING_PUNCTUATION) {
                end--
                continue
            }
            val opener = when (last) {
                ')' -> '('
                ']' -> '['
                '}' -> '{'
                else -> null
            }
            if (opener != null) {
                var closers = 0
                var openers = 0
                for (k in i until end) {
                    if (text[k] == last) closers++
                    if (text[k] == opener) openers++
                }
                if (closers > openers) {
                    end--
                    continue
                }
            }
            break
        }
        val hasBody = end > i + prefixLength && text[i + prefixLength] != '/'
        if (hasBody && end - i <= MAX_LINK_LENGTH) {
            val run = text.substring(i, end)
            val url = if (prefixLength == 4) "https://$run" else run
            links += DescriptionLink(i, end, url)
        }
        i = runEnd
    }
    return links
}

/** DEB-11070 (FR-9) — "https://www.youtube.com/watch?v=x" → "youtube.com". */
fun descriptionLinkHost(url: String): String {
    val schemeEnd = url.indexOf("://")
    val afterScheme = if (schemeEnd >= 0) url.substring(schemeEnd + 3) else url
    val hostEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
    val host = if (hostEnd >= 0) afterScheme.substring(0, hostEnd) else afterScheme
    return if (host.startsWith("www.", ignoreCase = true)) host.substring(4) else host
}
