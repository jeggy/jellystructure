package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8577 FR-3..FR-5 — the choose-songs rows, the filter and the per-page memory. */
class PlayFilterTest {
    private fun t(id: String, vararg v: String) = MusicTrackItem(id = id, title = "Song $id", versions = v.toList())
    private val plain = t("p")
    private val live = t("l", "live")
    private val session = t("s", "session")
    private val liveAc = t("la", "live", "acoustic")
    private val remix = t("r", "remix")
    private val zzz = t("z", "zzz")
    private val all = listOf(plain, live, session, liveAc, remix, zzz)

    @Test
    fun rows_are_none_first_then_292_order() {
        assertEquals(
            listOf(
                PlayFilterRow("none", 2), PlayFilterRow("live", 3), PlayFilterRow("remix", 1),
                PlayFilterRow("acoustic", 1), PlayFilterRow("session", 1),
            ),
            playFilterRows(all),
        )
        assertEquals(listOf("live"), playFilterRows(listOf(live)).map { it.key })
    }

    @Test
    fun unticking_live_leaves_out_live_session_and_mixed() {
        assertEquals(listOf(plain, remix, zzz), playFilter(all, setOf("live")))
    }

    @Test
    fun everything_but_live_unticked_plays_only_live() {
        val unticked = playFilterRows(all).map { it.key }.toSet() - "live"
        assertEquals(listOf(live), playFilter(all, unticked))
    }

    @Test
    fun unticking_none_leaves_out_plain_and_unknown() {
        assertEquals(listOf(live, session, liveAc, remix), playFilter(all, setOf("none")))
    }

    @Test
    fun unticking_session_leaves_out_only_session() {
        assertEquals(listOf(plain, live, liveAc, remix, zzz), playFilter(all, setOf("session")))
    }

    @Test
    fun memory_is_per_page_and_garbage_reads_as_nothing() {
        val m = HashMap<String, String>()
        val mem = PlayFilterMemory({ m[it] }, { k, v -> if (v == null) m.remove(k) else m[k] = v })
        assertEquals(emptySet(), mem.read("artist:1"))
        mem.write("artist:1", setOf("live", "remix"))
        assertEquals(setOf("live", "remix"), mem.read("artist:1"))
        assertEquals(emptySet(), mem.read("album:1"))
        mem.write("artist:1", emptySet())
        assertEquals(emptySet(), mem.read("artist:1"))
        m["play_filter"] = "not json"
        assertEquals(emptySet(), mem.read("artist:1"))
    }
}
