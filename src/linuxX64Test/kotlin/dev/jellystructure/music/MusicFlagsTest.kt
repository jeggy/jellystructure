package dev.jellystructure.music

import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicCredit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Phase 283 — the two flags on the shapes a real library showed, and on the look-alikes that must stay quiet. */
class MusicFlagsTest {
    private val root = "/music"
    private val roots = setOf(root)

    private fun album(id: String, folder: String, title: String, artist: String, rg: String? = null) = MusicAlbum(
        id = id, title = title, path = "$root/$folder", albumArtists = listOf(MusicCredit("ar-" + MusicFlags.key(artist), artist)),
        releaseGroupMbid = rg,
    )

    // Shape 1: a band's single folders whose files all name one B-sides compilation, matched to it.
    private val singles = listOf(
        album("s1", "The Owls/First Light (Single)", "Odds & Ends: B-Sides (1998-2007)", "The Owls", rg = "rg-odds"),
        album("s2", "The Owls/Night Swim (EP)", "Odds & Ends: B-Sides (1998-2007)", "THE OWLS", rg = "rg-odds"),
        album("s3", "The Owls/Harbour (Single)", "Odds & Ends: B-Sides (1998-2007)", "The Owls", rg = "rg-odds"),
    )
    // Shape 2: the folder names the single, the tag names an EP MusicBrainz doesn't know by that name.
    private val renamed = album("r", "The Owls/Lantern - Paper Boats (Single)", "Lantern EP", "The Owls")
    // Shape 3: a band's song in a various-artists compilation folder, tagged as the band's own album.
    private val stray = album("v", "Various Artists/Summer Hits (2002)", "Misc Songs", "The Owls")

    // Look-alikes that agree.
    private val quiet = listOf(
        album("q1", "The Owls/Grey Coast (2004)", "Grey Coast", "The Owls", rg = "rg-grey"),
        album("q2", "The Owls/Grey Coast (2004)/CD2", "Grey Coast", "The Owls", rg = "rg-grey2"),
        album("q3", "Various Artists/Road Songs (2002)", "Road Songs", "Various Artists", rg = "rg-road"),
        album("q4", "Tavi/Tavi - Blue Hour [FLAC]", "Blue Hour", "Tavi"),
        album("q5", "Other Band/Greatest Hits (2003)", "Greatest Hits", "Other Band"),
        album("q6", "Third Band/Greatest Hits (1999)", "Greatest Hits", "Third Band"),
        album("q7", "Loose Album", "Loose Album", "Someone"),
    )

    private val all = singles + renamed + stray + quiet

    @Test fun several_folders_one_album_flags_every_folder_and_names_the_others() {
        val flags = MusicFlags.of(all, roots)
        for (s in singles) {
            val f = flags[s.id].orEmpty().first { it.kind == MusicFlags.SHARED }
            assertEquals("3 folders say they are this album", f.sentence)
            assertEquals(singles.map { it.id }.filter { it != s.id }.toSet(), f.others.map { it.id }.toSet())
        }
        assertTrue(flags.getValue("s1").any { it.kind == MusicFlags.FOLDER }, "a single folder named after a single, tagged as the compilation")
        assertEquals("First Light", flags.getValue("s1").first { it.kind == MusicFlags.FOLDER }.search)
    }

    @Test fun a_folder_named_after_what_the_tags_are_not_is_flagged_with_its_own_name_to_search() {
        val f = MusicFlags.of(all, roots).getValue("r").single()
        assertEquals(MusicFlags.FOLDER, f.kind)
        assertEquals("Lantern - Paper Boats", f.search)
    }

    @Test fun a_song_in_another_artists_folder_is_flagged() {
        val f = MusicFlags.of(all, roots).getValue("v").single()
        assertEquals(MusicFlags.FOLDER, f.kind)
        assertEquals("Various Artists", f.folderArtist)
        assertEquals("The Owls", f.filesArtist)
    }

    @Test fun folders_that_agree_are_quiet() {
        val flags = MusicFlags.of(all, roots)
        for (q in quiet) assertNull(flags[q.id], "${q.path} should not be flagged")
        assertEquals(5, flags.size, "three singles, the renamed single, the stray song — and nothing else")
    }

    @Test fun cleaning_a_folder_name_removes_what_only_folders_carry() {
        assertEquals("First Light", MusicFlags.cleanFolder("First Light (Single)", "The Owls"))
        assertEquals("Blue Hour", MusicFlags.cleanFolder("Tavi - Blue Hour [FLAC]", "Tavi"))
        assertEquals("Grey Coast", MusicFlags.cleanFolder("2004 - Grey Coast", "The Owls"))
        assertEquals(MusicFlags.Folders("Grey Coast (2004)", "The Owls"), MusicFlags.folders("$root/The Owls/Grey Coast (2004)/CD2", roots))
        assertEquals(MusicFlags.Folders("Loose Album", null), MusicFlags.folders("$root/Loose Album", roots))
    }

    @Test fun this_is_right_holds_until_what_it_was_said_for_changes() {
        val fp = MusicFlags.fingerprint(MusicFlags.FOLDER, renamed, emptyList(), roots)
        val dismissed = renamed.copy(flagsDismissed = mapOf(MusicFlags.FOLDER to fp))
        assertNull(MusicFlags.of(all - renamed + dismissed, roots)["r"])
        val renamedAgain = dismissed.copy(path = "$root/The Owls/Lantern (Single)", title = "Paper Boats")
        assertEquals(MusicFlags.FOLDER, MusicFlags.of(all - renamed + renamedAgain, roots).getValue("r").single().kind)

        val s1 = singles[0]
        val sharedFp = MusicFlags.fingerprint(MusicFlags.SHARED, s1, singles.drop(1), roots)
        val quietS1 = s1.copy(flagsDismissed = mapOf(MusicFlags.SHARED to sharedFp))
        assertTrue(MusicFlags.of(all - s1 + quietS1, roots)["s1"].orEmpty().none { it.kind == MusicFlags.SHARED })
        val fourth = album("s4", "The Owls/Tide (Single)", "Odds & Ends: B-Sides (1998-2007)", "The Owls", rg = "rg-odds")
        assertTrue(MusicFlags.of(all - s1 + quietS1 + fourth, roots).getValue("s1").any { it.kind == MusicFlags.SHARED }, "a new folder brings it back")
    }

    // DEB-11509 (`one-person-is-one-artist` FR-11): a band's credit printed as its members' names is the band, so its own folder agrees.
    @Test fun the_albums_of_a_band_in_its_own_folder_raise_no_folder_disagrees() {
        val members = MusicCredit("memb", "Ava North & Bo Vale")
        val raw = MusicAlbum(
            id = "b1", libraryId = "l", title = "First Light", path = "$root/Harbour Lights/First Light (2004)", albumArtists = listOf(members),
            mbArtists = listOf(dev.jellystructure.model.MusicMbCredit("m-band", members.name, artistName = "Harbour Lights")),
        )
        val band = dev.jellystructure.model.MusicArtist(id = "band", libraryId = "l", name = "Harbour Lights", path = "$root/Harbour Lights")
        assertEquals(MusicFlags.FOLDER, MusicFlags.of(listOf(raw), roots).getValue("b1").single().kind, "read as stored, the folder and the credit disagree")
        val read = MusicStore.Snapshot(mapOf("band" to band), mapOf("b1" to raw), emptyMap()).identity.snapshot
        assertNull(MusicFlags.of(read.albums.values, roots)["b1"])
    }

    // DEB-11714 (FR-283-3, FR-283-8): a compilation MusicBrainz credits to Various Artists, with its files under one artist's own
    // folder. The tiles and the artist page read credits through MusicBrainz and flag it, so every other reader must too: the
    // Album page, the dashboard count and the triage list read the same snapshot, or a *check* chip has no card.
    @Test fun a_compilation_credited_to_various_artists_in_one_artists_folder_is_flagged_the_same_through_every_reader() {
        val one = MusicCredit("ar-one", "A One")
        val comp = MusicAlbum(
            id = "c", libraryId = "l", title = "Road Songs", path = "$root/A One/Road Songs (2002)", albumArtists = listOf(one), secondaryTypes = listOf("Compilation"),
            mbArtists = listOf(dev.jellystructure.model.MusicMbCredit("m-va", "Various Artists", artistName = "Various Artists")),
        )
        val raw = MusicStore.Snapshot(mapOf("ar-one" to dev.jellystructure.model.MusicArtist(id = "ar-one", libraryId = "l", name = "A One", path = "$root/A One")), mapOf("c" to comp), emptyMap())
        val read = raw.identity.snapshot
        assertNull(MusicFlags.of(raw.albums.values, roots)["c"], "read as stored, the folder and the credit agree")
        assertEquals(MusicFlags.FOLDER, MusicFlags.of(read.albums.values, roots).getValue("c").single().kind, "read through MusicBrainz, the folder names none of the credited artists")
        assertTrue(MusicTriage.Music(raw, roots, flagSnap = read).album("music_folder_disagrees", comp), "the dashboard counts what the tile shows")
        assertEquals(1, MusicBrowse.browse(read, MusicBrowse.ALBUMS, emptyMap(), null, emptyMap(), roots = roots, triage = "music_folder_disagrees").rowsTotal, "and the Library's list agrees")
    }

    // DEB-11786 (FR-276-B3): an album left with an old match's credit names that artist and raises the folder flag; after the
    // scan dropped the credit the view reads the files' artist and the flag is gone.
    @Test fun an_album_scanned_clear_of_an_old_credit_names_the_files_artist_and_raises_no_folder_flag() {
        val files = MusicCredit("ar-band", "Harbour Lights")
        val stuck = MusicAlbum(
            id = "s", libraryId = "l", title = "First Light", path = "$root/Harbour Lights/First Light (2004)", albumArtists = listOf(files),
            matchState = dev.jellystructure.model.MusicMatch.UNMATCHED, matchLocked = true, secondaryTypes = listOf("Compilation"),
            mbArtists = listOf(dev.jellystructure.model.MusicMbCredit("m-other", "Other Band", artistName = "Other Band")),
        )
        val band = dev.jellystructure.model.MusicArtist(id = "ar-band", libraryId = "l", name = "Harbour Lights", path = "$root/Harbour Lights")
        fun read(a: MusicAlbum) = MusicStore.Snapshot(mapOf("ar-band" to band), mapOf("s" to a), emptyMap()).identity.snapshot
        assertEquals("mb-m-other", read(stuck).albums.getValue("s").albumArtists.single().artistId, "before the scan the old match's artist is credited")
        assertEquals(MusicFlags.FOLDER, MusicFlags.of(read(stuck).albums.values, roots).getValue("s").single().kind)
        val healed = stuck.copy(secondaryTypes = emptyList(), mbArtists = emptyList())
        assertEquals("ar-band", read(healed).albums.getValue("s").albumArtists.single().artistId)
        assertNull(MusicFlags.of(read(healed).albums.values, roots)["s"])
    }

    private fun many(folder: String, title: String, artists: List<String>, types: List<String> = emptyList()) = MusicAlbum(
        id = "m", title = title, path = "$root/$folder", secondaryTypes = types,
        albumArtists = artists.map { MusicCredit("ar-" + MusicFlags.key(it), it) },
    )

    private fun flagsOf(a: MusicAlbum) = MusicFlags.of(listOf(a), roots)["m"].orEmpty().filter { it.kind == MusicFlags.FOLDER }

    @Test fun a_multi_artist_or_compilation_album_in_a_various_artists_folder_raises_no_flag() {
        assertTrue(flagsOf(many("Various Artists/Road Songs", "Road Songs", listOf("A One", "B Two", "C Three", "D Four"))).isEmpty())
        assertTrue(flagsOf(many("Various Artists/Road Songs", "Road Songs", listOf("A One"), listOf("Compilation"))).isEmpty())
        assertTrue(flagsOf(many("VA/Road Songs", "Road Songs", listOf("A One"), listOf("compilation"))).isEmpty())
    }

    @Test fun a_one_artist_album_or_a_title_mismatch_in_a_various_artists_folder_is_still_flagged() {
        assertEquals(1, flagsOf(many("Various Artists/Road Songs", "Road Songs", listOf("A One"))).size)
        assertEquals(1, flagsOf(many("VA/Road Songs", "Road Songs", listOf("A One"))).size)
        assertEquals(1, flagsOf(many("Various Artists/Road Songs", "Other Name", listOf("A One", "B Two"))).size)
    }

    @Test fun the_sentences_name_the_folder_and_what_disagrees() {
        val title = "The folder's name, Road Songs, and the album's title, Other Name, name different things."
        assertEquals(title, flagsOf(many("A One/Road Songs", "Other Name", listOf("A One"))).single().sentence)
        val artist = "The artist folder, Zed, names none of this album's artists: A One & B Two."
        assertEquals(artist, flagsOf(many("Zed/Road Songs", "Road Songs", listOf("A One", "B Two"))).single().sentence)
        assertEquals("$title $artist".replace("A One/", ""), flagsOf(many("Zed/Road Songs", "Other Name", listOf("A One", "B Two"))).single().sentence)
    }
}
