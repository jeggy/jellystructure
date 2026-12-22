package dev.jellystructure.ravilo.ui.seams

/** DEB-10079 (the-tv-rests FR-9) — the device's own 12-hour or 24-hour setting. Desktop and web are 24-hour. */
expect fun systemUses24HourClock(): Boolean

/** DEB-10079 (the-tv-rests FR-9) — [epochMs] written with a `java.time` [pattern] (`rest.date`: `EEEE d MMMM`) in [lang]. */
expect fun formatDatePattern(pattern: String, lang: String, epochMs: Long): String
