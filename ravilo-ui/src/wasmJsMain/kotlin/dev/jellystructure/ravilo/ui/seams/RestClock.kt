@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ravilo.ui.seams

actual fun systemUses24HourClock(): Boolean = true

/** The web never draws the resting face (a TV-only piece); the browser's own long date stands in for the pattern. */
actual fun formatDatePattern(pattern: String, lang: String, epochMs: Long): String = ""
