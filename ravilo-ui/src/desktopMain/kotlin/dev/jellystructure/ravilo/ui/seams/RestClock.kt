package dev.jellystructure.ravilo.ui.seams

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

actual fun systemUses24HourClock(): Boolean = true

actual fun formatDatePattern(pattern: String, lang: String, epochMs: Long): String =
    runCatching { DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(lang)).format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())) }.getOrDefault("")
