package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.MusicTrackItem
import dev.jellystructure.shared.tv.MusicVersionDefaults
import dev.jellystructure.shared.tv.RaviloWireJson
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** DEB-8577 (FR-3) — one row of the *choose songs* popup: [key] is `none` or a version key, [count] the songs that have it. */
data class PlayFilterRow(val key: String, val count: Int)

const val PLAY_FILTER_NONE = "none"

/** The keys of a song this app knows, as the chips draw them. */
private fun knownKeys(song: MusicTrackItem): List<String> = foldVersions(song.versions, Int.MAX_VALUE).all

/** The keys a song answers to in the popup: *Live* also covers `session` (FR-4). */
private fun filterKeys(song: MusicTrackItem): Set<String> {
    val known = knownKeys(song)
    if (known.isEmpty()) return setOf(PLAY_FILTER_NONE)
    return if ("session" in known) known.toSet() + "live" else known.toSet()
}

/** FR-3 — *No version* first (when a song has no known type), then the types in 292's order; a type no song has is not listed. */
fun playFilterRows(songs: List<MusicTrackItem>): List<PlayFilterRow> {
    val keys = songs.map { filterKeys(it) }
    val rows = mutableListOf<PlayFilterRow>()
    val none = keys.count { PLAY_FILTER_NONE in it }
    if (none > 0) rows += PlayFilterRow(PLAY_FILTER_NONE, none)
    for (t in MusicVersionDefaults.TYPES) {
        val n = keys.count { t.key in it }
        if (n > 0) rows += PlayFilterRow(t.key, n)
    }
    return rows
}

/** FR-4 — a song with any unticked key is left out. Never re-orders, never adds. */
fun playFilter(songs: List<MusicTrackItem>, unticked: Set<String>): List<MusicTrackItem> =
    if (unticked.isEmpty()) songs else songs.filter { s -> filterKeys(s).none { it in unticked } }

/** FR-5 — the unticked keys per page (`artist:<id>` / `album:<id>`), one JSON map under one device-store key. */
class PlayFilterMemory(
    private val get: (String) -> String?,
    private val put: (String, String?) -> Unit,
) {
    private val serializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))

    private fun readAll(): Map<String, List<String>> = runCatching {
        get(KEY)?.let { RaviloWireJson.decodeFromString(serializer, it) }
    }.getOrNull() ?: emptyMap()

    fun read(page: String): Set<String> = readAll()[page]?.toSet() ?: emptySet()

    fun write(page: String, unticked: Set<String>) {
        val all = readAll() + (page to unticked.toList())
        runCatching { put(KEY, RaviloWireJson.encodeToString(serializer, all)) }
    }

    companion object {
        const val KEY = "play_filter"
        val Default = PlayFilterMemory({ runCatching { MusicDeviceStore.get(it) }.getOrNull() }, { k, v -> MusicDeviceStore.put(k, v) })
    }
}
