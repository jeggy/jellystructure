package dev.jellystructure.music

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicMbCredit
import dev.jellystructure.model.MusicTrack
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10996 (`one-person-is-one-artist`, FR-1..FR-6) — one artist per MusicBrainz artist id, read through the credit the
 * matcher stored. The names are invented; nothing here is a title from the household's library.
 */
class MusicArtistIdentityTest {
    private val base = "/tmp/jellystructure-test-artist-identity-${getpid()}"
    private lateinit var store: MusicStore
    private lateinit var svc: MusicTvService
    private val open = DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, kind = "phone")

    private fun row(id: String, name: String, path: String? = "/m/$id", mbid: String? = null) =
        MusicArtist(id = id, libraryId = "l", name = name, path = path, mbid = mbid, matchState = if (mbid != null) MusicMatch.MATCHED else MusicMatch.UNMATCHED)
    private fun jf(id: String, name: String) = MusicCredit(id, name)
    private fun mb(id: String, name: String, join: String = "") = MusicMbCredit(id, name, join)

    /** Ava and Bo are single-name rows (Bo has no folder); `ab` is the joined text the files carry for their duo and holds Ava's MusicBrainz id. */
    private val artists = listOf(
        row("ava", "Ava North"), row("bo", "Bo Vale", path = null), row("ab", "Ava North & Bo Vale", mbid = "m-ava"),
        row("brass", "Brass & Co"), row("cd", "Cy Moor & Di Fern"), row("xy", "Xan, Yves"),
    )
    private val albums = listOf(
        // a joined text with a matching single-name row for each person
        MusicAlbum(id = "duo", libraryId = "l", title = "Duo", albumArtists = listOf(jf("ab", "Ava North & Bo Vale")),
            mbArtists = listOf(mb("m-ava", "Ava North", " & "), mb("m-bo", "Bo Vale")), addedAt = 5),
        // no MusicBrainz credit: Jellyfin's stays
        MusicAlbum(id = "solo", libraryId = "l", title = "Solo", albumArtists = listOf(jf("ava", "Ava North")), addedAt = 4),
        // an act whose own name holds an ampersand is one MusicBrainz artist
        MusicAlbum(id = "horns", libraryId = "l", title = "Horns", albumArtists = listOf(jf("brass", "Brass & Co")), mbArtists = listOf(mb("m-brass", "Brass & Co")), addedAt = 3),
        // a joined text with no single-name row: both people are artists only MusicBrainz names
        MusicAlbum(id = "pair", libraryId = "l", title = "Pair", albumArtists = listOf(jf("cd", "Cy Moor & Di Fern")),
            mbArtists = listOf(mb("m-cy", "Cy Moor", " & "), mb("m-di", "Di Fern")), addedAt = 2),
        // a match-locked album reads the credit of the match it holds
        MusicAlbum(id = "held", libraryId = "l", title = "Held", albumArtists = listOf(jf("xy", "Xan, Yves")), matchLocked = true, mbArtists = listOf(mb("m-bo", "Bo Vale")), addedAt = 1),
    )
    private val tracks = listOf(
        MusicTrack(id = "t-duo1", albumId = "duo", libraryId = "l", title = "One", position = 1, artists = listOf(jf("ab", "Ava North & Bo Vale")), mbArtists = listOf(mb("m-ava", "Ava North", " & "), mb("m-bo", "Bo Vale"))),
        MusicTrack(id = "t-solo1", albumId = "solo", libraryId = "l", title = "Two", position = 1, artists = listOf(jf("ava", "Ava North"))),
        // a guest: Ava leads, a person only MusicBrainz names follows
        MusicTrack(id = "t-solo2", albumId = "solo", libraryId = "l", title = "Three", position = 2, artists = listOf(jf("ava", "Ava North")),
            mbArtists = listOf(mb("m-ava", "Ava North", " feat. "), mb("m-gus", "Gus Reed"))),
        MusicTrack(id = "t-horns1", albumId = "horns", libraryId = "l", title = "Four", position = 1, artists = listOf(jf("brass", "Brass & Co")), mbArtists = listOf(mb("m-brass", "Brass & Co"))),
        MusicTrack(id = "t-pair1", albumId = "pair", libraryId = "l", title = "Five", position = 1, artists = listOf(jf("cd", "Cy Moor & Di Fern")), mbArtists = listOf(mb("m-cy", "Cy Moor", " & "), mb("m-di", "Di Fern"))),
        MusicTrack(id = "t-held1", albumId = "held", libraryId = "l", title = "Six", position = 1, artists = listOf(jf("xy", "Xan, Yves"))),
        // a song MusicBrainz has not matched keeps its joined text, so that row stays an artist
        MusicTrack(id = "t-loose", albumId = null, libraryId = "l", title = "Seven", artists = listOf(jf("xy", "Xan, Yves"))),
    )

    @BeforeTest fun setUp() = runBlocking {
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$base.db$s") }
        store = MusicStore(createDatabase("$base.db"))
        store.replaceLibrary(MusicLibraryRows("l", artists, albums, tracks))
        svc = MusicTvService(store, { null }, JellyfinClient(), ConfigStore("$base.toml").also { it.load() })
    }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } }
    }

    private val identity get() = store.snapshot().identity
    private fun names(a: MusicAlbum?) = a?.albumArtists?.map { it.artistId }

    @Test
    fun a_joined_text_with_a_single_name_row_each_is_those_two_rows_and_the_joined_row_is_retired() {
        val snap = identity.snapshot
        assertEquals(listOf("ava", "bo"), names(snap.albums["duo"]))
        assertEquals(listOf("ava", "bo"), snap.tracks["t-duo1"]!!.artists.map { it.artistId })
        assertEquals("ava", identity.chosenId["m-ava"])
        assertTrue("ab" in identity.retired)
        assertFalse("ab" in snap.artists)
        // the stored row is not rewritten, and the person took the MusicBrainz id they lacked
        assertEquals(listOf("ab"), store.album("duo")!!.albumArtists.map { it.artistId })
        assertEquals("m-bo", snap.artists["bo"]!!.mbid)
        assertEquals("m-ava", snap.artists["ava"]!!.mbid)
    }

    @Test
    fun a_joined_text_with_no_single_name_row_makes_each_person_an_mb_artist_named_by_musicbrainz() {
        val snap = identity.snapshot
        assertEquals(listOf("mb-m-cy", "mb-m-di"), names(snap.albums["pair"]))
        val cy = snap.artists["mb-m-cy"]!!
        assertEquals("Cy Moor", cy.name); assertEquals("m-cy", cy.mbid); assertEquals(MusicMatch.MATCHED, cy.matchState); assertNull(cy.path)
        assertTrue("cd" in identity.retired)
        assertEquals(setOf("mb-m-cy", "mb-m-di", "mb-m-gus"), identity.synthetic)
    }

    @Test
    fun an_act_whose_own_name_holds_an_ampersand_is_one_artist() {
        assertEquals(listOf("brass"), names(identity.snapshot.albums["horns"]))
        assertTrue("brass" !in identity.retired)
        assertEquals("Brass & Co", identity.snapshot.artists["brass"]!!.name)
    }

    @Test
    fun a_song_and_an_album_with_no_musicbrainz_credit_keep_jellyfins() {
        val snap = identity.snapshot
        assertEquals(listOf("ava"), names(snap.albums["solo"]))
        assertEquals(listOf("xy"), snap.tracks["t-held1"]!!.artists.map { it.artistId })
        // an unmatched song's joined text keeps its row an artist
        assertTrue("xy" in snap.artists && "xy" !in identity.retired)
    }

    @Test
    fun a_match_locked_album_reads_the_credit_of_its_held_match() {
        assertEquals(listOf("bo"), names(identity.snapshot.albums["held"]))
    }

    @Test
    fun the_same_library_gives_the_same_ids_on_a_second_scan() = runBlocking {
        val first = identity.chosenId.toMap()
        store.replaceLibrary(MusicLibraryRows("l", artists.reversed(), albums.reversed(), tracks.reversed()))
        assertEquals(first, identity.chosenId.toMap())
        assertEquals(identity.retired.keys, setOf("ab", "cd"))
    }

    @Test
    fun a_row_carrying_another_musicbrainz_id_is_not_the_person_of_the_same_name() {
        val other = listOf(row("ava2", "Ava North", mbid = "m-someone-else"))
        val ident = MusicArtistIdentity(MusicStore.Snapshot(artists.associateBy { it.id } + other.associateBy { it.id }, albums.associateBy { it.id }, tracks.associateBy { it.id }))
        assertEquals("ava", ident.chosenId["m-ava"])
        val onlyOther = MusicArtistIdentity(MusicStore.Snapshot(mapOf("ava2" to other[0]), albums.associateBy { it.id }, tracks.associateBy { it.id }))
        assertEquals("mb-m-ava", onlyOther.chosenId["m-ava"])
    }

    @Test
    fun a_retired_id_opens_the_first_person_it_now_names_and_a_never_artist_id_is_404() = runBlocking {
        val viaOld = svc.artist(open, "ab", null)!!
        assertEquals("ava", viaOld.artist.id)
        assertEquals("ava", svc.artist(open, "ava", null)!!.artist.id)
        assertEquals("mb-m-cy", svc.artist(open, "cd", null)!!.artist.id)
        assertNull(svc.artist(open, "never-an-artist", null))
        // the duo album is the person's own, and the second singer's page holds it too
        val own = svc.artist(open, "ava", null)!!.groups.flatMap { g -> g.albums.map { it.id } }
        assertTrue("duo" in own)
        assertTrue("duo" in svc.artist(open, "bo", null)!!.groups.flatMap { g -> g.albums.map { it.id } })
        assertEquals(listOf("ava", "bo"), svc.album(open, "duo")!!.album.artists.map { it.id })
    }

    @Test
    fun the_artists_list_leaves_out_a_guest_and_search_finds_them() = runBlocking {
        val listed = svc.browse(open, "artists", "title", 0, null).artists.map { it.id }
        assertEquals(setOf("ava", "bo", "brass", "mb-m-cy", "mb-m-di", "xy"), listed.toSet())
        assertFalse("mb-m-gus" in listed || "ab" in listed || "cd" in listed)
        assertEquals(listOf("mb-m-gus"), svc.search(open, "gus").artists.map { it.id })
        assertEquals("Gus Reed", svc.artist(open, "mb-m-gus", null)!!.artist.name)
        // a song they guest on names both people
        assertEquals(listOf("ava", "mb-m-gus"), svc.track(open, "t-solo2")!!.artists.map { it.id })
        // the admin's Artists tab keeps the guest and drops the retired rows
        val admin = MusicBrowse.browse(identity.snapshot, MusicBrowse.ARTISTS, emptyMap(), null, emptyMap()).artists.map { it.id }
        assertTrue("mb-m-gus" in admin); assertFalse("ab" in admin || "cd" in admin)
    }

    @Test
    fun an_artist_tag_on_a_retired_row_lands_on_its_albums_and_songs() {
        val tag = MusicJsTagRow("cd", MusicJsTagRow.ARTIST, "private", 1L)
        val snap = MusicStore.Snapshot(artists.associateBy { it.id }, albums.associateBy { it.id }, tracks.associateBy { it.id }, jsTags = mapOf("cd" to listOf(tag)))
        val resolved = snap.identity.snapshot
        assertEquals(listOf("private"), resolved.jsTagsOf("pair"))
        assertEquals(listOf("private"), resolved.jsTagsOf("t-pair1"))
        assertEquals(setOf("private"), resolved.tagsOfTrack(resolved.tracks["t-pair1"]!!).toSet())
        assertTrue(resolved.tagsOfTrack(resolved.tracks["t-duo1"]!!).isEmpty())
    }

    // ── DEB-11030, FR-8: an `mb-` artist is stored ──

    private val stored get() = store.snapshot().artists.filterKeys { it.startsWith("mb-") }

    @Test
    fun a_sync_stores_a_row_for_each_mb_artist_and_a_second_sync_changes_nothing() = runBlocking {
        assertEquals(3, store.syncMusicBrainzArtists(100))
        assertEquals(setOf("mb-m-cy", "mb-m-di", "mb-m-gus"), stored.keys)
        val gus = stored.getValue("mb-m-gus")
        assertEquals("Gus Reed", gus.name); assertEquals("m-gus", gus.mbid); assertEquals(MusicMatch.MATCHED, gus.matchState)
        assertNull(gus.path); assertNull(gus.missingSince)
        // the view reads the stored row, so the id is the same and nothing is added
        assertEquals(setOf("mb-m-cy", "mb-m-di", "mb-m-gus"), identity.synthetic)
        assertEquals(0, store.syncMusicBrainzArtists(200))
        assertEquals(gus, stored.getValue("mb-m-gus"))
    }

    @Test
    fun a_stored_mb_row_survives_a_scan_unmarked_and_keeps_what_it_holds() = runBlocking {
        store.syncMusicBrainzArtists(100)
        store.putArtist(stored.getValue("mb-m-gus").copy(imageState = dev.jellystructure.model.MusicArt.FILE, biographies = mapOf("en" to "A made-up lead."), updatedAt = 150))
        // a scan that reports no artist at all must not mark the stored rows missing (FR-8.2)
        val lib = dev.jellystructure.config.LibraryMapping(jellyfinId = "l", name = "Music", collectionType = "music")
        val rows = MusicIngest.build(lib, dev.jellystructure.auth.JellyfinMusicLibrary(emptyList(), emptyList(), emptyList()),
            stored, emptyMap(), emptyMap(), now = 300, exists = { false })
        assertTrue(rows.artists.none { it.id.startsWith("mb-") })
        store.replaceLibrary(rows)
        assertEquals(0, store.syncMusicBrainzArtists(300))
        val gus = identity.snapshot.artists.getValue("mb-m-gus")
        assertEquals(dev.jellystructure.model.MusicArt.FILE, gus.imageState)
        assertEquals("A made-up lead.", gus.biographies["en"])
        assertEquals(150L, gus.updatedAt)
    }

    @Test
    fun a_jellyfin_row_of_the_same_name_still_wins_rung_1_over_a_stored_mb_row() = runBlocking {
        store.syncMusicBrainzArtists(100)
        assertTrue("mb-m-gus" in identity.synthetic)
        // Jellyfin now has a row of that name with no MusicBrainz id: it takes the id, the stored row is not an artist and is marked missing
        store.putArtist(row("gus", "Gus Reed"))
        assertEquals("gus", identity.chosenId["m-gus"])
        assertFalse("mb-m-gus" in identity.snapshot.artists)
        assertEquals(listOf("ava", "gus"), identity.snapshot.tracks["t-solo2"]!!.artists.map { it.artistId })
        assertEquals(1, store.syncMusicBrainzArtists(400))
        assertEquals(400L, stored.getValue("mb-m-gus").missingSince)
        // and made again, unmarked, when the Jellyfin row goes
        store.putArtist(row("gus", "Gus Reed").copy(missingSince = 450))
        assertEquals(1, store.syncMusicBrainzArtists(500))
        assertNull(stored.getValue("mb-m-gus").missingSince)
        assertTrue("mb-m-gus" in identity.snapshot.artists)
    }

    @Test
    fun the_health_count_and_the_missing_picture_count_leave_the_mb_rows_out() = runBlocking {
        val before = store.health()
        store.syncMusicBrainzArtists(100)
        assertEquals(before.artists, store.health().artists)
        assertEquals(before.artistImagesMissing, store.health().artistImagesMissing)
    }

    // ── DEB-11030, FR-10: an `mb-` artist's tag ──

    private fun tagged(vararg rows: MusicJsTagRow) =
        MusicStore.Snapshot(artists.associateBy { it.id }, albums.associateBy { it.id }, tracks.associateBy { it.id }, jsTags = rows.groupBy { it.subjectId })

    @Test
    fun a_tag_on_an_mb_artist_is_on_every_album_and_song_credited_to_them_and_on_none_other() {
        // Gus is a guest on one song of the solo album; Cy is on the pair album and its song.
        val gus = tagged(MusicJsTagRow("mb-m-gus", MusicJsTagRow.ARTIST, "private", 1L)).identity.snapshot
        assertEquals(listOf("private"), gus.jsTagsOf("t-solo2"))
        for (id in listOf("solo", "t-solo1", "t-duo1", "duo", "pair", "t-pair1", "horns", "t-horns1")) assertTrue(gus.jsTagsOf(id).isEmpty(), id)
        val cy = tagged(MusicJsTagRow("mb-m-cy", MusicJsTagRow.ARTIST, "private", 1L)).identity.snapshot
        assertEquals(listOf("private"), cy.jsTagsOf("pair"))
        assertEquals(listOf("private"), cy.jsTagsOf("t-pair1"))
        assertTrue(cy.jsTagsOf("t-solo2").isEmpty() && cy.jsTagsOf("duo").isEmpty())
        // the record is untouched: the derivation lives in the view only
        assertEquals(listOf("mb-m-cy"), tagged(MusicJsTagRow("mb-m-cy", MusicJsTagRow.ARTIST, "private", 1L)).jsTags.keys.toList())
    }

    @Test
    fun an_album_that_carries_the_tag_itself_keeps_one_row_and_an_untagged_mb_artist_changes_nothing() {
        val snap = tagged(MusicJsTagRow("mb-m-cy", MusicJsTagRow.ARTIST, "private", 1L), MusicJsTagRow("pair", MusicJsTagRow.ALBUM, "private", 5L)).identity.snapshot
        assertEquals(listOf("private"), snap.jsTagsOf("pair"))
        assertEquals(5L, snap.jsTags.getValue("pair").single().setAt, "its own row, not a second one")
        assertEquals(emptyMap(), tagged().identity.snapshot.jsTags)
    }

    @Test
    fun a_tag_on_an_mb_row_the_view_no_longer_makes_covers_nothing() {
        val snap = tagged(MusicJsTagRow("mb-m-nobody", MusicJsTagRow.ARTIST, "private", 1L)).identity.snapshot
        assertTrue(snap.jsTags.filterKeys { it != "mb-m-nobody" }.isEmpty())
    }

    @Test
    fun an_allowed_list_plays_exactly_the_credited_songs_and_a_blocked_list_hides_them() {
        val snap = tagged(MusicJsTagRow("mb-m-gus", MusicJsTagRow.ARTIST, "private", 1L)).identity.snapshot
        fun plays(id: String, allowed: Set<String>, blocked: Set<String>) = snap.tracks.getValue(id).let { musicVisible("l", null, allowed, blocked, snap.tagsOfTrack(it)) }
        assertTrue(plays("t-solo2", setOf("private"), emptySet()))
        assertFalse(plays("t-solo1", setOf("private"), emptySet()))
        assertFalse(plays("t-solo2", emptySet(), setOf("private")))
        assertTrue(plays("t-solo1", emptySet(), setOf("private")))
    }

    @Test
    fun the_admin_can_tag_a_stored_mb_artist_and_still_not_a_folderless_jellyfin_row() = runBlocking {
        store.syncMusicBrainzArtists(100)
        val defined = dev.jellystructure.media.JsTagStore("$base-tags.json").also { it.create(dev.jellystructure.media.JsTag("private")) }
        val service = MusicJsTagService(store, defined)
        assertEquals(1, service.add(MusicJsTagRow.ARTIST, listOf("mb-m-gus"), "private"))
        assertEquals(listOf("private"), store.snapshot().identity.snapshot.jsTagsOf("t-solo2"))
        assertEquals(1, service.remove(MusicJsTagRow.ARTIST, listOf("mb-m-gus"), listOf("private")))
        assertTrue(store.snapshot().identity.snapshot.jsTagsOf("t-solo2").isEmpty())
        assertEquals(409, runCatching { service.add(MusicJsTagRow.ARTIST, listOf("bo"), "private") }.exceptionOrNull().let { (it as MusicJsTagRefused).status })
        runCatching { platform.posix.remove("$base-tags.json") }
        Unit
    }

    // ── DEB-11509, FR-11: an artist is called by MusicBrainz's name for it ──

    /** A band whose release prints its members' names: [members] is that printed text, the band's own name is [bandName]. */
    private val members = "Ava North & Bo Vale"
    private val bandName = "Harbour Lights"
    private fun printed(id: String, own: String = bandName, printed: String = members) = MusicAlbum(
        id = id, libraryId = "l", title = "Album $id", albumArtists = listOf(jf("memb", members)),
        mbArtists = listOf(MusicMbCredit("m-band", printed, artistName = own)), addedAt = 1,
    )
    private fun view(artists: List<MusicArtist>, vararg albums: MusicAlbum) =
        MusicStore.Snapshot(artists.associateBy { it.id }, albums.associateBy { it.id }, emptyMap()).identity
    private val membersRow get() = row("memb", members, path = null)

    @Test
    fun a_band_printed_as_its_members_is_the_folder_row_of_its_own_name_and_no_mb_row_is_made() {
        val ident = view(listOf(row("band", bandName), membersRow), printed("a1"), printed("a2", printed = bandName))
        assertEquals("band", ident.chosenId["m-band"])
        assertTrue(ident.synthetic.isEmpty())
        assertEquals(listOf("band"), ident.snapshot.albums.getValue("a1").albumArtists.map { it.artistId })
        assertEquals(bandName, ident.snapshot.albums.getValue("a1").albumArtists.single().name)
        assertTrue("band" in ident.snapshot.artists && "band" !in ident.retired)
        assertEquals("band", ident.target("band"))
    }

    @Test
    fun a_row_carrying_the_id_wins_whatever_its_name_is() {
        val ident = view(listOf(row("band", "Гавань", mbid = "m-band"), row("twin", bandName), membersRow), printed("a1"))
        assertEquals("band", ident.chosenId["m-band"])
        assertEquals("Гавань", ident.snapshot.artists.getValue("band").name)
        assertTrue(ident.synthetic.isEmpty())
        assertEquals(listOf("band"), ident.snapshot.albums.getValue("a1").albumArtists.map { it.artistId })
    }

    @Test
    fun an_alias_or_a_printed_name_finds_the_folder_row_when_the_musicbrainz_name_is_in_another_script() {
        val byPrinted = view(listOf(row("band", "Harbour Lights"), membersRow), printed("a1", own = "Гавань", printed = "Harbour Lights"))
        assertEquals("band", byPrinted.chosenId["m-band"])
        val stored = row("mb-m-band", "Гавань", path = null, mbid = "m-band").copy(aliases = listOf("Hbr Lights"))
        val byAlias = view(listOf(row("band", "Hbr Lights"), membersRow, stored), printed("a1", own = "Гавань"))
        assertEquals("band", byAlias.chosenId["m-band"])
    }

    @Test
    fun an_id_credited_under_two_printed_names_is_one_artist_named_by_musicbrainz_whichever_album_comes_first() {
        for ((first, second) in listOf("a1" to "b1", "b1" to "a1")) {
            val ident = view(listOf(membersRow), printed(first), printed(second, printed = "H. Lights"))
            assertEquals(setOf("mb-m-band"), ident.synthetic)
            assertEquals(bandName, ident.snapshot.artists.getValue("mb-m-band").name)
            assertEquals(listOf("mb-m-band"), ident.snapshot.albums.getValue("a1").albumArtists.map { it.artistId })
            assertEquals(listOf("mb-m-band"), ident.snapshot.albums.getValue("b1").albumArtists.map { it.artistId })
        }
    }

    @Test
    fun a_stored_mb_row_with_a_printed_name_is_renamed_at_the_next_sync_and_keeps_what_it_holds() = runBlocking {
        store.replaceLibrary(MusicLibraryRows("l", listOf(membersRow), listOf(printed("a1")), emptyList()))
        store.putArtist(row("mb-m-band", members, path = null, mbid = "m-band").copy(
            imageState = dev.jellystructure.model.MusicArt.FILE, biographies = mapOf("en" to "A made-up lead."), createdAt = 90, updatedAt = 150,
        ))
        val defined = dev.jellystructure.media.JsTagStore("$base-tags.json").also { it.create(dev.jellystructure.media.JsTag("private")) }
        assertEquals(1, MusicJsTagService(store, defined).add(MusicJsTagRow.ARTIST, listOf("mb-m-band"), "private"))
        runCatching { platform.posix.remove("$base-tags.json") }
        assertEquals(bandName, identity.snapshot.artists.getValue("mb-m-band").name)
        assertTrue(store.syncMusicBrainzArtists(400) >= 1)   // the setUp library's own mb- artists are written too
        val row = stored.getValue("mb-m-band")
        assertEquals(bandName, row.name)
        assertEquals(dev.jellystructure.model.MusicArt.FILE, row.imageState)
        assertEquals("A made-up lead.", row.biographies["en"])
        assertEquals(150L, row.updatedAt)
        assertNull(row.missingSince)
        assertEquals(listOf("private"), store.snapshot().jsTags["mb-m-band"]!!.map { it.tag })
        assertEquals(0, store.syncMusicBrainzArtists(500))
    }

    @Test
    fun a_credit_stored_without_the_artists_own_name_behaves_as_before() {
        val old = MusicAlbum(id = "a1", libraryId = "l", title = "Old", albumArtists = listOf(jf("memb", members)), mbArtists = listOf(MusicMbCredit("m-band", members)), addedAt = 1)
        val ident = view(listOf(row("band", bandName)), old)
        assertEquals("mb-m-band", ident.chosenId["m-band"])
        assertEquals(members, ident.snapshot.artists.getValue("mb-m-band").name)
        // and a printed name that is the folder row's name still finds it
        assertEquals("band", view(listOf(row("band", bandName)), old.copy(mbArtists = listOf(MusicMbCredit("m-band", bandName)))).chosenId["m-band"])
    }

    @Test
    fun a_replaced_mb_id_opens_the_artist_that_now_holds_the_id() = runBlocking {
        store.replaceLibrary(MusicLibraryRows("l", listOf(membersRow), listOf(printed("a1")), emptyList()))
        store.syncMusicBrainzArtists(100)
        assertTrue("mb-m-band" in stored)
        // the folder row is scanned in: the stored mb- row is no longer the artist, but its id still opens it
        store.putArtist(row("band", bandName))
        assertEquals("band", svc.artist(open, "mb-m-band", null)!!.artist.id)
        assertEquals(1, store.syncMusicBrainzArtists(200))
        assertEquals("band", svc.artist(open, "mb-m-band", null)!!.artist.id)
        assertNull(svc.artist(open, "mb-m-never", null))
    }
}
