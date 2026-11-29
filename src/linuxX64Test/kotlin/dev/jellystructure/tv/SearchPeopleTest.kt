package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Person
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * DEB-5842 (FR-1, FR-2, FR-8) — the viewer's search finds actors and directors: matched on the name with the title
 * search's rules, only through titles this viewer may see, ranked whole-name first, capped at 12, nothing under
 * three characters, `known_for` from the credit kind on most of the viewer's titles. Every name here is invented.
 */
class SearchPeopleTest {
    private lateinit var dbPath: String
    private lateinit var service: BrowseService
    private lateinit var mediaStore: MediaStore

    /** The store's insert clock, in whole seconds: a title added later is newer (`recencyKey` is `createdAt`). */
    private var clockSec = 1_000L

    private val libA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val libB = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"

    private fun device(allowed: Set<String>? = null, blocked: Set<String> = emptySet()) = DeviceData(
        deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1",
        jellyfinUserToken = "jtok1", isAdmin = false, allowedLibraries = allowed, blockedTags = blocked,
    )

    @BeforeTest
    fun setUp() {
        val suffix = getpid()
        dbPath = "/tmp/jellystructure-test-searchpeople-$suffix.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-searchpeople-$suffix.toml")
        val jsTagStore = JsTagStore("/tmp/jellystructure-test-searchpeople-$suffix-tags.json")
        mediaStore = MediaStore(db, jsTagStore, configStore, pinnedNowSec = { clockSec })
        val tvEventBus = TvEventBus(CoroutineScope(SupervisorJob()))
        val configService = RaviloConfigService(db, tvEventBus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        service = BrowseService(mediaStore, JellyfinClient(), configStore, configService, artwork, logoDownloader = null)
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    private fun actor(id: Int, name: String, face: String? = "/f$id.jpg") = Person(tmdbId = id, name = name, profilePath = face, type = "Actor")
    private fun director(id: Int, name: String) = Person(tmdbId = id, name = name, profilePath = "/f$id.jpg", type = "Director", job = "Director", department = "Directing")
    private fun writer(id: Int, name: String) = Person(tmdbId = id, name = name, type = "Writer", job = "Writer", department = "Writing")

    private fun item(
        id: String, lib: String = libA, cast: List<Person> = emptyList(), crew: List<Person> = emptyList(),
        tags: List<String> = emptyList(), year: Int = 2020,
    ) = MediaItem(
        id = id, title = "Title $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = emptyList(), jellyfinId = id, libraryId = lib, cast = cast, crew = crew, tags = tags,
    )

    private suspend fun people(q: String, d: DeviceData = device()) = service.search(d, q).people

    @Test
    fun `an actor is found by a surname and a first name prefix and the whole name`() = runBlocking {
        mediaStore.addOrUpdate(item("m1", cast = listOf(actor(1, "Ada Quillfeather"))))
        assertEquals(listOf("1"), people("quillfeather").map { it.id })
        assertEquals(listOf("1"), people("ada q").map { it.id })
        assertEquals(listOf("1"), people("Quillfeather, Ada").map { it.id }, "word order does not matter")
        val hit = people("Ada Quillfeather").single()
        assertEquals("Ada Quillfeather", hit.name)
        assertEquals("https://image.tmdb.org/t/p/w185/f1.jpg", hit.imageUrl)
        assertEquals("acting", hit.knownFor)
        assertEquals(1, hit.count)
    }

    @Test
    fun `a director is found and a writer and other crew are not`() = runBlocking {
        mediaStore.addOrUpdate(item("m1", crew = listOf(director(2, "Bram Oyelaran"), writer(3, "Cato Varnsley"),
            Person(tmdbId = 4, name = "Dune Marlowe", type = "Camera", job = "Cinematography", department = "Camera"))))
        assertEquals("directing", people("oyelaran").single().knownFor)
        assertTrue(people("varnsley").isEmpty())
        assertTrue(people("marlowe").isEmpty())
    }

    @Test
    fun `a query under three characters finds no people and a blank one neither`() = runBlocking {
        mediaStore.addOrUpdate(item("m1", cast = listOf(actor(1, "Ab Cd"))))
        assertTrue(people("ab").isEmpty())
        assertTrue(people(" a ").isEmpty())
        assertTrue(people("").isEmpty())
        assertEquals(1, people("ab c").size, "three characters after trimming is enough")
    }

    @Test
    fun `a person whose titles are all hidden from this viewer is never returned and the count never holds a hidden title`() = runBlocking {
        mediaStore.addOrUpdate(item("only-b", lib = libB, cast = listOf(actor(10, "Eero Hallowmere"))))
        mediaStore.addOrUpdate(item("in-a", lib = libA, cast = listOf(actor(11, "Fenna Hallowmere"))))
        mediaStore.addOrUpdate(item("both-1", lib = libA, cast = listOf(actor(12, "Gael Hallowmere"))))
        mediaStore.addOrUpdate(item("both-2", lib = libB, cast = listOf(actor(12, "Gael Hallowmere"))))

        val everyone = people("hallowmere").associate { it.id to it.count }
        assertEquals(mapOf("10" to 1, "11" to 1, "12" to 2), everyone)

        val onlyA = people("hallowmere", device(allowed = setOf(libA))).associate { it.id to it.count }
        assertEquals(mapOf("11" to 1, "12" to 1), onlyA, "10 has no title in A; 12 counts only the one in A")
    }

    @Test
    fun `the tag policy hides a person's blocked titles the same way`() = runBlocking {
        mediaStore.addOrUpdate(item("t1", cast = listOf(actor(20, "Hale Tamsin")), tags = listOf("Hidden")))
        mediaStore.addOrUpdate(item("t2", cast = listOf(actor(21, "Iva Tamsin"))))
        assertEquals(listOf("21"), people("tamsin", device(blocked = setOf("hidden"))).map { it.id })
    }

    @Test
    fun `a title gone from the source does not carry a person`() = runBlocking {
        mediaStore.addOrUpdate(item("gone", cast = listOf(actor(30, "Jory Vexilla"))).copy(missingFromSource = true))
        assertTrue(people("vexilla").isEmpty())
    }

    @Test
    fun `the whole name ranks first and then more of the viewer's titles and then A to Z`() = runBlocking {
        // "Wren" is the whole name of 40; the others only contain it as a word.
        mediaStore.addOrUpdate(item("r1", cast = listOf(actor(40, "Wren"), actor(41, "Wren Zeller"), actor(42, "Wren Abbott"), actor(43, "Wren Mercer"))))
        mediaStore.addOrUpdate(item("r2", cast = listOf(actor(41, "Wren Zeller"), actor(43, "Wren Mercer"))))
        assertEquals(listOf("40", "43", "41", "42"), people("wren").map { it.id },
            "the whole name; then the two with 2 titles, Mercer before Zeller A-Z; then the one with 1")
    }

    @Test
    fun `equal counts fall back to the name A to Z`() = runBlocking {
        mediaStore.addOrUpdate(item("s1", cast = listOf(actor(50, "Kit Zander"), actor(51, "Kit Amsel"), actor(52, "Kit Moreau"))))
        assertEquals(listOf("51", "52", "50"), people("kit").map { it.id })
    }

    @Test
    fun `at most twelve people are sent`() = runBlocking {
        mediaStore.addOrUpdate(item("c1", cast = (1..30).map { actor(100 + it, "Lark Person${it.toString().padStart(2, '0')}") }))
        val hits = people("lark")
        assertEquals(12, hits.size)
        assertEquals((1..12).map { "Lark Person${it.toString().padStart(2, '0')}" }, hits.map { it.name })
    }

    @Test
    fun `known_for is the credit kind on most of the viewer's titles and acting on a tie`() = runBlocking {
        // 60 acts in 1 and directs 2; 61 acts in 2 and directs 1; 62 acts in 1 and directs 1.
        mediaStore.addOrUpdate(item("k1", cast = listOf(actor(60, "Mara Tolliver"), actor(61, "Nils Tolliver"), actor(62, "Orla Tolliver")),
            crew = listOf(director(62, "Orla Tolliver"))))
        mediaStore.addOrUpdate(item("k2", cast = listOf(actor(61, "Nils Tolliver")), crew = listOf(director(60, "Mara Tolliver"))))
        mediaStore.addOrUpdate(item("k3", crew = listOf(director(60, "Mara Tolliver"), director(61, "Nils Tolliver"))))
        val byId = people("tolliver").associateBy { it.id }
        assertEquals("directing", byId.getValue("60").knownFor)
        assertEquals("acting", byId.getValue("61").knownFor)
        assertEquals("acting", byId.getValue("62").knownFor, "a tie is acting")
        assertEquals(3, byId.getValue("60").count, "a title counts once however the person is credited on it")
    }

    @Test
    fun `two people with the same name are two hits`() = runBlocking {
        mediaStore.addOrUpdate(item("d1", cast = listOf(actor(70, "Pia Ravenscroft"))))
        mediaStore.addOrUpdate(item("d2", cast = listOf(actor(71, "Pia Ravenscroft"))))
        assertEquals(setOf("70", "71"), people("pia ravenscroft").map { it.id }.toSet())
    }

    @Test
    fun `a person without a face has no image_url and a person without a TMDB id is not indexed`() = runBlocking {
        mediaStore.addOrUpdate(item("f1", cast = listOf(actor(80, "Quin Faceless", face = null), actor(0, "Quin Unknownid"))))
        assertNull(people("faceless").single().imageUrl)
        assertTrue(people("unknownid").isEmpty())
    }

    @Test
    fun `an edit to a title's cast is searchable at once`() = runBlocking {
        mediaStore.addOrUpdate(item("e1", cast = listOf(actor(90, "Rhea Oldcast"))))
        assertEquals(1, people("oldcast").size)
        mediaStore.updateOne(item("e1", cast = listOf(actor(91, "Rhea Newcast"))))
        assertTrue(people("oldcast").isEmpty())
        assertEquals(listOf("91"), people("newcast").map { it.id })
    }

    @Test
    fun `the old title match is unchanged by the people field`() = runBlocking {
        mediaStore.addOrUpdate(item("t9", cast = listOf(actor(95, "Sol Pendragon"))).copy(title = "Pendragon Road"))
        val r = service.search(device(), "pendragon")
        assertEquals(listOf("Pendragon Road"), r.items.map { it.title })
        assertEquals(listOf("95"), r.people.map { it.id })
    }

    // ── FR-3: a full name brings that person's titles into the grid ──────────────────────────────────────────────

    private suspend fun titles(q: String, d: DeviceData = device()) = service.search(d, q).items.map { it.title }

    @Test
    fun `a full name brings the titles they act in or directed after the title matches newest first`() = runBlocking {
        clockSec = 100; mediaStore.addOrUpdate(item("p-old", cast = listOf(actor(200, "Tess Corvane"))).copy(title = "Old One"))
        clockSec = 200; mediaStore.addOrUpdate(item("p-dir", crew = listOf(director(200, "Tess Corvane"))).copy(title = "Directed One"))
        clockSec = 300; mediaStore.addOrUpdate(item("p-new", cast = listOf(actor(200, "Tess Corvane"))).copy(title = "New One"))
        clockSec = 400; mediaStore.addOrUpdate(item("other", cast = listOf(actor(201, "Ulf Else"))).copy(title = "Unrelated"))
        // a title whose own name matches the query comes first, in today's order
        clockSec = 1; mediaStore.addOrUpdate(item("by-title").copy(title = "The Tess Corvane Story"))

        assertEquals(listOf("The Tess Corvane Story", "New One", "Directed One", "Old One"), titles("Tess Corvane"))
        assertEquals(listOf("The Tess Corvane Story", "New One", "Directed One", "Old One"), titles("corvane tess"),
            "two words that each equal one of the name's words")
    }

    @Test
    fun `a single word that is not the whole name adds no titles`() = runBlocking {
        mediaStore.addOrUpdate(item("w1", cast = listOf(actor(210, "Vale Hargreave"))).copy(title = "Some Film"))
        assertEquals(emptyList(), titles("hargreave"))
        assertEquals(listOf("210"), people("hargreave").map { it.id }, "the people row still has them")
    }

    @Test
    fun `a one-word name is the whole name`() = runBlocking {
        mediaStore.addOrUpdate(item("w2", cast = listOf(actor(211, "Cher Wrenfield"), actor(212, "Wrenfield"))).copy(title = "Solo Film"))
        // 212's whole name is the single word; 211 only contains it. Exactly one person matches like that.
        assertEquals(listOf("Solo Film"), titles("wrenfield"))
    }

    @Test
    fun `two people with the same name add nothing`() = runBlocking {
        mediaStore.addOrUpdate(item("x1", cast = listOf(actor(220, "Yara Dellmont"))).copy(title = "First Film"))
        mediaStore.addOrUpdate(item("x2", cast = listOf(actor(221, "Yara Dellmont"))).copy(title = "Second Film"))
        assertEquals(emptyList(), titles("Yara Dellmont"))
        assertEquals(2, people("Yara Dellmont").size)
    }

    @Test
    fun `a title is never listed twice`() = runBlocking {
        mediaStore.addOrUpdate(item("z1", cast = listOf(actor(230, "Zane Albrecht")), crew = listOf(director(230, "Zane Albrecht")))
            .copy(title = "Zane Albrecht Returns"))
        assertEquals(listOf("Zane Albrecht Returns"), titles("Zane Albrecht"))
    }

    @Test
    fun `the grid stays capped at 100 titles`() = runBlocking {
        for (i in 0 until 130) mediaStore.addOrUpdate(item("big$i", cast = listOf(actor(240, "Aldo Busybody"))).copy(title = "Film $i"))
        assertEquals(100, titles("Aldo Busybody").size)
    }

    @Test
    fun `the person's titles are only the ones this viewer may see`() = runBlocking {
        mediaStore.addOrUpdate(item("v1", lib = libA, cast = listOf(actor(250, "Bea Ferncastle"))).copy(title = "Visible"))
        mediaStore.addOrUpdate(item("v2", lib = libB, cast = listOf(actor(250, "Bea Ferncastle"))).copy(title = "Hidden"))
        assertEquals(listOf("Visible"), titles("Bea Ferncastle", device(allowed = setOf(libA))))
    }

    @Test
    fun `the people step takes no more than 20 ms at the median on 5000 titles with 40 credits each`() = runBlocking {
        // 5,000 titles x 40 credits, 60,000 distinct people (each billed on about 3 titles): the shape of a big library.
        val items = (0 until 5000).map { i ->
            item("syn$i", cast = (0 until 40).map { c -> val p = (i * 40 + c) % 60_000; actor(1000 + p, "Given$p Family${p % 977}") })
        }
        mediaStore.update(items)
        val d = device()
        assertTrue(service.search(d, "family12").people.isNotEmpty())  // builds the index: once per change, never a request

        // What a request adds over the title search: the visible-id set, the match over the index, the hits.
        val live = mediaStore.liveItems(d)  // the title search reads this anyway
        val micros = ArrayList<Long>()
        repeat(15) {
            val t0 = TimeSource.Monotonic.markNow()
            val hits = mediaStore.peopleIndex().match(SearchQuery("family12"), { live.mapTo(HashSet()) { it.id } }).map { it.toHit() }
            micros += t0.elapsedNow().inWholeMicroseconds
            assertTrue(hits.isNotEmpty())
        }
        val median = micros.sorted()[7]
        assertTrue(median <= 20_000, "the people step took ${median / 1000} ms at the median")
    }
}
