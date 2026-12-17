package dev.jellystructure.media

import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-8901 (FR-2, FR-3, FR-4, FR-5, FR-7) — which fields the history says the operator wrote by hand, read by the one helper
 * DEB-8897's run and every refresh share.
 */
class HandEditsHistoryTest {
    private fun film(title: String = "Mine", overview: String? = "My words") = MediaItem(
        id = "f", title = title, year = 2000, kind = MediaKind.MOVIE, path = "/m/f", tmdbId = 100, originalLanguage = "en", posterPath = null,
        overview = overview, issueCount = 0, scannedAt = 0L, tracks = emptyList(), genres = listOf("Drama"),
    )

    private fun entry(id: Int, action: String, detail: String = "", snap: String = "", revertable: Boolean = false) =
        HistoryEntry(id.toString(), "f", 0, action, detail, revertable, snap)

    private fun edit(id: Int, snap: String) = entry(id, "metadata_edit", "title=x", snap, true)
    private fun revert(id: Int, of: Int, action: String = "metadata_edit") = entry(id, "revert", "reverted entry $of ($action)")

    @Test
    fun `a new row marks exactly the fields it names even when the source changed another one after the edit`() {
        // The edit changed the title only. The overview in the item now differs from the snapshot because TMDB rewrote it afterwards.
        val h = listOf(edit(1, """{"title":"Orig","overview":"Old","year":2000,"genres":["Drama"],"changed":["title"]}"""))
        assertEquals(setOf(HandField.TITLE), HandEdits.keepFor(film(), h).fields)
        // A row that names nothing marks nothing.
        assertTrue(HandEdits.keepFor(film(), listOf(edit(1, """{"title":"Mine","changed":[]}"""))).isEmpty)
    }

    @Test
    fun `a row from before the key is read by comparison and an unreadable one marks every field`() {
        val old = listOf(edit(1, """{"title":"Orig","overview":"My words","year":2000,"genres":["Drama"]}"""))
        assertEquals(setOf(HandField.TITLE), HandEdits.keepFor(film(), old).fields)
        assertEquals(HandField.entries.toSet(), HandEdits.keepFor(film(), listOf(edit(1, "not json"))).fields)
    }

    @Test
    fun `changedKeys names the fields an edit altered and never the tags`() {
        val before = film()
        val after = before.copy(title = "New", overview = null, tags = listOf("mine"), genres = listOf("Drama", "Family"))
        assertEquals(listOf("title", "overview", "genres"), HandEdits.changedKeys(before, after))
    }

    @Test
    fun `a revert of row N unmarks N and the rows after it - the rows before still count and an edit after the revert counts`() {
        val h = listOf(
            edit(1, """{"title":"a","changed":["director"]}"""),
            edit(2, """{"title":"a","changed":["title"]}"""),
            edit(3, """{"title":"a","changed":["overview"]}"""),
            revert(4, of = 2),
            edit(5, """{"title":"a","changed":["studio"]}"""),
        )
        assertEquals(setOf(HandField.DIRECTOR, HandField.STUDIO), HandEdits.keepFor(film(), h).fields)
    }

    @Test
    fun `a new match starts over - a changed tmdb id and a cleared match unmark the earlier edits`() {
        val e = edit(1, """{"title":"a","changed":["title"]}""")
        val sameId = entry(2, "set_tmdb_id", "tmdbId=100", """{"tmdbId":100}""", true)
        assertEquals(setOf(HandField.TITLE), HandEdits.keepFor(film(), listOf(e, sameId)).fields, "the same id is no new match")
        val newId = entry(2, "set_tmdb_id", "tmdbId=200", """{"tmdbId":100}""", true)
        assertTrue(HandEdits.keepFor(film(), listOf(e, newId)).isEmpty)
        val cleared = entry(2, "tmdb_match_clear", "cleared TMDB match (was tmdbId=100)", "{}", true)
        assertTrue(HandEdits.keepFor(film(), listOf(e, cleared)).isEmpty)
        // An edit made after the new match counts, and reverting the re-match brings nothing back.
        val after = listOf(e, newId, revert(3, of = 2, action = "set_tmdb_id"), edit(4, """{"title":"a","changed":["overview"]}"""))
        assertEquals(setOf(HandField.OVERVIEW), HandEdits.keepFor(film(), after).fields)
    }

    @Test
    fun `an episode edit keeps only its changed field and its revert unmarks it and an old row keeps both`() {
        fun epEdit(id: Int, file: String, changed: String) = entry(id, "episode_meta_edit", "ep=$file",
            """{"filename":"$file","title":"T","overview":"O","changed":[$changed]}""", true)
        val fresh = film().copy(kind = MediaKind.TV_SHOW)
        val one = HandEdits.keepFor(fresh, listOf(epEdit(1, "e1.mkv", "\"overview\"")))
        assertEquals(mapOf("e1.mkv" to setOf(EpisodeField.OVERVIEW)), one.episodes)
        val reverted = HandEdits.keepFor(fresh, listOf(epEdit(1, "e1.mkv", "\"overview\""), epEdit(2, "e2.mkv", "\"title\""), revert(3, of = 1, action = "episode_meta_edit")))
        assertEquals(mapOf("e2.mkv" to setOf(EpisodeField.TITLE)), reverted.episodes, "the revert of e1's row leaves e2's alone")
        val old = HandEdits.keepFor(fresh, listOf(entry(1, "episode_meta_edit", "ep=e3.mkv")))
        assertEquals(mapOf("e3.mkv" to EpisodeField.entries.toSet()), old.episodes)
    }

    @Test
    fun `apply puts back only the fields an episode edit named`() {
        fun ep(n: Int, title: String, overview: String) = Episode(filename = "e$n.mkv", path = "/s/e$n.mkv", seasonNumber = 1, episodeNumber = n, tracks = emptyList(), issueCount = 0, title = title, overview = overview)
        val was = film().copy(kind = MediaKind.TV_SHOW, episodes = listOf(ep(1, "Mine", "My words"), ep(2, "Theirs", "Theirs")))
        val keep = KeepEdits(was, emptySet(), mapOf("e1.mkv" to setOf(EpisodeField.OVERVIEW)))
        val out = keep.apply(was.copy(episodes = listOf(ep(1, "Titel", "Tekst"), ep(2, "Ny", "Ny"))))
        assertEquals("Titel", out.episodes[0].title, "the title was not edited")
        assertEquals("My words", out.episodes[0].overview)
        assertEquals("Ny", out.episodes[1].overview)
        assertEquals(listOf("ep e1.mkv overview"), keep.keptOf(was.copy(episodes = listOf(ep(1, "Titel", "Tekst"), ep(2, "Ny", "Ny")))))
    }
}
