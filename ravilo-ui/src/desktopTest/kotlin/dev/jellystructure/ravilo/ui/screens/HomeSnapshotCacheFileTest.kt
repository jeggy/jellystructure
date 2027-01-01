package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.desktop.DesktopPaths
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Row
import dev.jellystructure.shared.tv.Skin
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** DEB-11831 (FR-4) — the desktop save writes a trimmed snapshot a cold start opens on, and leaves no older file standing. */
class HomeSnapshotCacheFileTest {
    private fun snap(rows: List<Row>, lang: String = "en") = HomeSnapshot(
        feed = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = rows),
        uiLanguage = lang, skin = Skin.AURORA, tileScale = 1f, gridColumns = 6, portraitGridColumns = 2,
        savedAtEpochMs = System.currentTimeMillis(),
    )

    private fun card(i: Int) = MediaCard(id = "c$i", title = "Invented " + "x".repeat(2000), year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    private fun row(id: String, n: Int) = Row(id = id, title = id, items = (0 until n).map(::card))
    private fun file(user: String) = File(DesktopPaths.dataDir, "home_snapshot_$user.json")

    private fun awaitFile(f: File, ok: (File) -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end) {
            if (ok(f)) return
            Thread.sleep(50)
        }
    }

    @Test
    fun anOverCapFeedLeavesATrimmedFileUnderTheCapNotTheOlderOne() {
        val user = "deb11831a"
        val f = file(user)
        try {
            HomeSnapshotCache.save(user, snap(listOf(row("old", 1))))
            awaitFile(f) { it.isFile }
            HomeSnapshotCache.save(user, snap((0 until 4).map { row("r$it", 400) }))
            awaitFile(f) { it.isFile && it.length() > 100_000 }
            assertTrue(f.length() in 1..SNAPSHOT_MAX_BYTES_FOR_TEST, "size ${f.length()}")
            val back = assertNotNull(homeSnapshotJson.decodeFromString(HomeSnapshot.serializer(), f.readText()))
            assertTrue(back.feed.rows.size > 1 && back.feed.rows.all { it.items.size <= 20 }, back.feed.rows.map { it.id }.toString())
        } finally { f.delete() }
    }

    @Test
    fun aSnapshotThatCannotFitDeletesTheOlderFile() {
        val user = "deb11831b"
        val f = file(user)
        try {
            HomeSnapshotCache.save(user, snap(listOf(row("old", 1))))
            awaitFile(f) { it.isFile }
            assertTrue(f.isFile)
            HomeSnapshotCache.save(user, snap(listOf(row("r", 1)), lang = "x".repeat(2 * 1024 * 1024 + 1)))
            awaitFile(f) { !it.exists() }
            assertTrue(!f.exists())
        } finally { f.delete() }
    }

    private companion object { const val SNAPSHOT_MAX_BYTES_FOR_TEST = 2L * 1024 * 1024 }
}
