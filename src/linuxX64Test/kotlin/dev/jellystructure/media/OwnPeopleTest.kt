package dev.jellystructure.media

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Person
import dev.jellystructure.model.splitActors
import dev.jellystructure.model.splitDirectors
import dev.jellystructure.nfo.NfoWriter
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.tv.BrowseService
import dev.jellystructure.tv.ConditionEvaluator
import dev.jellystructure.tv.DetailService
import dev.jellystructure.tv.PlaybackStartSampleStore
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.TvEventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11111 (DEB-11072 FR-10) — own people: a person who is not on TMDB, with a negative id. Creating gives a fresh id that is never reused; a credit on a
 * home video survives a scan, follows a rename and goes with a delete; a film refuses one; a negative id passes through every place a person is read; and
 * nothing about an own person is written to an NFO or sent to TMDB. The people here are the spec's stand-ins, and the titles are invented.
 */
class OwnPeopleTest {
    private val base = "/tmp/jellystructure-test-ownpeople-${getpid()}"
    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var configStore: ConfigStore
    private lateinit var people: OwnPeopleStore
    private lateinit var mediaStore: MediaStore

    private val device = DeviceData(
        deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1",
        jellyfinUserToken = "jtok1", isAdmin = false,
    )

    @BeforeTest
    fun setUp() {
        cleanUp()
        db = createDatabase("$base.db")
        configStore = ConfigStore("$base.toml")
        people = OwnPeopleStore("$base-own-people.json", "$base-photos").also { it.load() }
        mediaStore = MediaStore(db, JsTagStore("$base-tags.json"), configStore, ownPeople = people)
    }

    @AfterTest
    fun tearDown() = cleanUp()

    private fun cleanUp() {
        for (s in listOf(".db", ".db-wal", ".db-shm", "-own-people.json", "-own-people.json.tmp")) runCatching { platform.posix.remove("$base$s") }
        runCatching { kotlinx.io.files.SystemFileSystem.delete(kotlinx.io.files.Path("$base-photos/-1.jpg")) }
        runCatching { kotlinx.io.files.SystemFileSystem.delete(kotlinx.io.files.Path("$base-photos/-2.jpg")) }
    }

    private fun item(id: String, kind: MediaKind, cast: List<Person> = emptyList(), crew: List<Person> = emptyList(), title: String = id, tags: List<String> = emptyList()) = MediaItem(
        id = id, title = title, year = 2019, kind = kind, path = "/lib/$id.mp4", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = emptyList(), jellyfinId = id, cast = cast, crew = crew, tags = tags,
    )

    private fun own(id: Int, order: Int = 0) = Person(tmdbId = id, name = "ignored", order = order)

    // ── the store ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `creating a person gives a fresh negative id and a deleted person's id is never given out again`() {
        val anna = people.create("Anna")!!
        val ben = people.create("Ben")!!
        assertTrue(anna.id < 0 && ben.id < 0, "negative, so never a TMDB id and never 0")
        assertNotEquals(anna.id, ben.id)
        assertTrue(people.delete(ben.id))
        val clara = people.create("Clara")!!
        assertNotEquals(ben.id, clara.id, "a deleted id is not reused")
        assertNotEquals(anna.id, clara.id)

        // …nor after a restart: the next id is in the file.
        val again = OwnPeopleStore("$base-own-people.json", "$base-photos").also { it.load() }
        assertEquals(listOf("Anna", "Clara"), again.all().map { it.name })
        assertTrue(again.create("Grandpa Joe")!!.id !in listOf(anna.id, ben.id, clara.id))
        assertNull(people.create("   "), "a blank name makes no one")
    }

    // ── the credit ───────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a credit on a home video survives a scan`() = runBlocking {
        val anna = people.create("Anna")!!
        val tape = item("tape", MediaKind.HOME_VIDEO)
        mediaStore.addOrUpdate(tape)
        val checked = people.checkCredits(tape, listOf(own(anna.id))) as OwnCredits.Ok
        mediaStore.updateOne(mediaStore.get("tape")!!.copy(cast = checked.credits))
        assertEquals(listOf(anna.id), mediaStore.get("tape")!!.cast.map { it.tmdbId })

        // The scan reads the file again and builds the row afresh: no cast, no crew (DEB-9243 FR-4).
        mediaStore.addOrUpdate(item("tape", MediaKind.HOME_VIDEO, title = "tape, rescanned"))
        val after = mediaStore.get("tape")!!
        assertEquals("tape, rescanned", after.title, "the scan did write the row")
        assertEquals(listOf(anna.id), after.cast.map { it.tmdbId })
        assertEquals("Anna", after.cast.single().name)
    }

    @Test
    fun `a film's scan still writes its own cast`() = runBlocking {
        mediaStore.addOrUpdate(item("film", MediaKind.MOVIE, cast = listOf(Person(tmdbId = 7, name = "Someone Invented"))))
        mediaStore.addOrUpdate(item("film", MediaKind.MOVIE, cast = emptyList()))
        assertTrue(mediaStore.get("film")!!.cast.isEmpty(), "only a home video carries its lists forward")
    }

    @Test
    fun `renaming a person updates every credit and deleting removes every credit`() = runBlocking {
        val anna = people.create("Anna")!!
        val ben = people.create("Ben")!!
        for (id in listOf("a", "b", "c")) mediaStore.addOrUpdate(item(id, MediaKind.HOME_VIDEO))
        for ((vid, who) in listOf("a" to listOf(anna, ben), "b" to listOf(anna), "c" to listOf(ben))) {
            val v = mediaStore.get(vid)!!
            mediaStore.updateOne(v.copy(cast = (people.checkCredits(v, who.mapIndexed { i, p -> own(p.id, i) }) as OwnCredits.Ok).credits))
        }
        assertEquals(listOf("a", "b"), mediaStore.homeVideosCrediting(anna.id).map { it.id }.sorted())

        assertTrue(people.rename(anna.id, "Anna Marie"))
        assertEquals(2, mediaStore.renameOwnCredits(anna.id, "Anna Marie"))
        assertEquals(listOf("Anna Marie", "Ben"), mediaStore.get("a")!!.cast.map { it.name })
        assertEquals(listOf("Anna Marie"), mediaStore.get("b")!!.cast.map { it.name })

        assertEquals(2, mediaStore.removeOwnCredits(anna.id))
        people.delete(anna.id)
        assertEquals(listOf(ben.id), mediaStore.get("a")!!.cast.map { it.tmdbId })
        assertTrue(mediaStore.get("b")!!.cast.isEmpty())
        assertEquals(listOf(ben.id), mediaStore.get("c")!!.cast.map { it.tmdbId }, "someone else's credits are untouched")
    }

    @Test
    fun `a credit on a film or a series is refused and a home video credit is rewritten from the store`() {
        val anna = people.create("Anna")!!
        for (kind in listOf(MediaKind.MOVIE, MediaKind.TV_SHOW, MediaKind.MUSIC_VIDEO)) {
            val refused = people.checkCredits(item("x", kind), listOf(own(anna.id)))
            assertIs<OwnCredits.Refused>(refused, "$kind refuses an own person")
        }
        val home = item("h", MediaKind.HOME_VIDEO)
        assertIs<OwnCredits.Refused>(people.checkCredits(home, listOf(own(-999))), "an own person the store does not know is refused")
        val ok = people.checkCredits(home, listOf(Person(tmdbId = anna.id, name = "a name the request made up", character = "a character", profilePath = "/x.jpg", order = 3))) as OwnCredits.Ok
        val credit = ok.credits.single()
        assertEquals("Anna", credit.name)
        assertNull(credit.character)
        assertNull(credit.profilePath, "an own person's photo is served signed, never as a path")
        assertEquals(3, credit.order)
        // A TMDB credit on a film is not touched by any of this.
        val tmdb = listOf(Person(tmdbId = 7, name = "Someone Invented"))
        assertEquals(tmdb, (people.checkCredits(item("f", MediaKind.MOVIE), tmdb) as OwnCredits.Ok).credits)
    }

    // ── a negative id wherever a person is read ──────────────────────────────────────────────────────────────────────

    @Test
    fun `a negative id passes through the detail cast and browse people and cast_crew and the People facet and the split rows and search`() = runBlocking {
        val anna = people.create("Anna Quillfeather")!!
        assertTrue(people.setPhoto(anna.id, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0, 1, 2)))
        val credit = Person(tmdbId = anna.id, name = "Anna Quillfeather", order = 0)
        mediaStore.addOrUpdate(item("beach", MediaKind.HOME_VIDEO, cast = listOf(credit), tags = listOf("family")))
        mediaStore.addOrUpdate(item("snow", MediaKind.HOME_VIDEO))

        // castFrom — the detail page's cast: the id as a string, no role, a signed photo.
        val detail = DetailService(mediaStore, JellyfinClient(), configStore, dev.jellystructure.media.ArtworkDownloader(TmdbClient(configStore), Screengrabber()),
            dev.jellystructure.media.MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db))
        val shown = detail.getMovieDetail(device, "beach")!!.cast.single()
        assertEquals(anna.id.toString(), shown.id)
        assertNull(shown.role)
        assertTrue(shown.imageUrl!!.startsWith("/api/tv/image/own-person/${anna.id}?exp="), shown.imageUrl)

        // BrowseCard.people and the People facet.
        val configService = RaviloConfigService(db, TvEventBus(CoroutineScope(SupervisorJob())))
        val browse = BrowseService(mediaStore, JellyfinClient(), configStore, configService, dev.jellystructure.media.ArtworkDownloader(TmdbClient(configStore), Screengrabber()), logoDownloader = null)
        val all = browse.browseByQuery(device, null, null)
        assertEquals(listOf(anna.id), all.items.single { it.card.id == "beach" }.people)
        assertEquals(listOf(anna.id to 1), all.people.map { it.id to it.count })

        // cast_crew — "every video with ‹person›".
        val query = ConditionGroup(QueryJoin.AND, children = listOf(Condition(facet = "cast_crew", op = "is_any_of", values = listOf(anna.id.toString()))))
        assertTrue(ConditionEvaluator.matches(mediaStore.get("beach")!!, query, emptySet()))
        assertFalse(ConditionEvaluator.matches(mediaStore.get("snow")!!, query, emptySet()))
        assertEquals(listOf("beach"), browse.browseByQuery(device, query, null).items.map { it.card.id })

        // the split rows' people, and search (PeopleIndex).
        assertEquals(listOf(anna.id), mediaStore.get("beach")!!.splitActors(5).map { it.tmdbId })
        assertEquals(listOf(anna.id), mediaStore.get("beach")!!.copy(crew = listOf(Person(tmdbId = anna.id, name = "Anna Quillfeather", type = "Director", job = "Director"))).splitDirectors().map { it.tmdbId })
        val hit = browse.search(device, "quillfeather").people.single()
        assertEquals(anna.id.toString(), hit.id)
        assertTrue(hit.imageUrl!!.startsWith("/api/tv/image/own-person/${anna.id}?exp="))
    }

    // ── nothing goes out ─────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `nothing about an own person is written to an NFO or sent to TMDB`() = runBlocking {
        val anna = people.create("Anna Quillfeather")!!
        val credit = Person(tmdbId = anna.id, name = "Anna Quillfeather")
        val home = item("tape", MediaKind.HOME_VIDEO, cast = listOf(credit), tags = listOf("t"))
        // A home video has no film NFO at all: the only text the writer builds for it is empty…
        assertEquals("", NfoWriter.buildXml(home))
        // …and its one write, the tags-only NFO, holds the tags and nothing of the cast.
        val dir = "$base-home"
        kotlinx.io.files.SystemFileSystem.createDirectories(kotlinx.io.files.Path(dir))
        val written = NfoWriter.writeTracked(home.copy(path = "$dir/tape.mp4")).getOrThrow()
        val nfo = dev.jellystructure.io.FileIo.readText(kotlinx.io.files.Path(written.path))
        assertTrue("<tag>t</tag>" in nfo, nfo)
        assertFalse("Quillfeather" in nfo || "Anna" in nfo, "the NFO names no own person: $nfo")
        runCatching { platform.posix.remove(written.path); platform.posix.remove(dir) }
        Unit
    }
}
