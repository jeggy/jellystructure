package dev.jellystructure.shared.tv

private val entity = Regex("&(?:#(\\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|(amp|lt|gt|quot|apos|nbsp));")

/** `:8001/api/v2/` HTML-escapes a TV's name (`[TV] Jogvan&apos;s TV`). One pass, so `&amp;lt;` reads `&lt;` and not `<`; an unknown or out-of-range entity stays as written. */
fun decodeHtmlEntities(text: String): String = if ('&' !in text) text else entity.replace(text) { m ->
    val (dec, hex, named) = m.destructured
    when {
        named.isNotEmpty() -> mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0").getValue(named)
        else -> (if (dec.isNotEmpty()) dec.toInt() else hex.toInt(16)).takeIf { it in 1..0x10FFFF && it !in 0xD800..0xDFFF }
            ?.let { buildString { appendCodePointCompat(it) } } ?: m.value
    }
}

private fun StringBuilder.appendCodePointCompat(cp: Int) {
    if (cp < 0x10000) append(cp.toChar()) else { val v = cp - 0x10000; append((0xD800 + (v shr 10)).toChar()); append((0xDC00 + (v and 0x3FF)).toChar()) }
}
