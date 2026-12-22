package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceIdentityRegistry
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.Keyword
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Person
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.RowOrder
import dev.jellystructure.shared.tv.RowPool
import dev.jellystructure.shared.tv.RowRotation
import dev.jellystructure.shared.tv.RowSort
import dev.jellystructure.shared.tv.RowSplit
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-9690 (DEB-9684 FR-8; FR-14 tests 4 and 6) — a template split by theme, director or actor: which rows it serves,
 *  their ids, titles, order and seeds, the billing cut, the floor outside and inside a pool, and the 400s. */
class HomeFeedThemePersonSplitTest {
    private lateinit var dbPath: String
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var home: HomeFeedService
    private lateinit var device: dev.jellystructure.auth.DeviceData

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        ThemeIndex.aiSource = { emptyMap() }; ThemeIndex.reset()
        dbPath = "/tmp/jellystructure-test-themesplit-${getpid()}.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-themesplit-${getpid()}.toml")
        runBlocking { configStore.update(configStore.current.copy(general = configStore.current.general.copy(timezone = "UTC"))) }
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-themesplit-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv", deviceName = "TV", jellyfinUserId = "u1", jellyfinUsername = "u1",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
    }
    @AfterTest fun tearDown() { ThemeIndex.reset(); for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") } }

    private fun film(id: String, year: Int, themes: List<String> = emptyList(), cast: List<Person> = emptyList(), crew: List<Person> = emptyList(), added: Long = year.toLong()) = MediaItem(
        id = id, title = "Film $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L,
        jellyfinId = "jf-$id", createdAt = added, keywords = themes.mapIndexed { i, t -> Keyword(i + 1, t) }, cast = cast, crew = crew,
    )

    private fun themed(vararg themes: String) = ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(
        Condition(facet = "keyword", op = "is_any_of", values = themes.toList())))))

    /** `heist` on three films, `time travel` on three (one of them a heist film too), `space opera` on one; every film is `based on novel`. */
    private suspend fun themeLibrary() {
        mediaStore.addOrUpdate(film("h1", 2003, listOf("heist", "based on novel")))
        mediaStore.addOrUpdate(film("h2", 2001, listOf("Heist", "based on novel")))
        mediaStore.addOrUpdate(film("h3", 2002, listOf("heist", "time travel", "based on novel")))
        mediaStore.addOrUpdate(film("t1", 2011, listOf("time travel", "based on novel")))
        mediaStore.addOrUpdate(film("t2", 2010, listOf(" Time Travel ", "based on novel")))
        mediaStore.addOrUpdate(film("s1", 2020, listOf("space opera", "based on novel")))
        mediaStore.addOrUpdate(film("n1", 2021, listOf("based on novel")))
    }

    private fun director(id: Int, name: String) = Person(tmdbId = id, name = name, job = "Director", department = "Directing", type = "Director")
    private fun actor(id: Int, name: String, order: Int) = Person(tmdbId = id, name = name, order = order)
    private val one = director(501, "Dee One"); private val two = director(502, "Dee Two"); private val three = director(503, "Dee Three")
    private val byHand = Person(tmdbId = 504, name = "Dee Four", type = "Director")   // added in the admin: the type, no job

    /** Dee One directs three films, Dee Two and Dee Four two each, Dee Three one. Ay One is billed first and Ay Five fifth on
     *  two films; Ay Six is billed sixth on three. A producer, and a director with no TMDB id, are on several. */
    private suspend fun peopleLibrary() {
        val producer = Person(tmdbId = 505, name = "Pro Ducer", job = "Producer", department = "Production", type = "Production")
        val unknown = Person(tmdbId = 0, name = "No Id", job = "Director", department = "Directing", type = "Director")
        fun cast(vararg extra: Person) = listOf(actor(611, "Ay Two", 1), actor(612, "Ay Three", 2), actor(613, "Ay Four", 3)).shuffled(kotlin.random.Random(7)) + extra
        mediaStore.addOrUpdate(film("p1", 2001, crew = listOf(one, producer, unknown), cast = cast(actor(601, "Ay One", 0), actor(602, "Ay Five", 4), actor(606, "Ay Six", 5))))
        mediaStore.addOrUpdate(film("p2", 2002, crew = listOf(one, producer, unknown), cast = cast(actor(601, "Ay One", 0), actor(602, "Ay Five", 4), actor(606, "Ay Six", 5))))
        mediaStore.addOrUpdate(film("p3", 2003, crew = listOf(one, producer), cast = listOf(actor(606, "Ay Six", 5), actor(621, "Bee", 0), actor(622, "Cee", 1), actor(623, "Dee", 2), actor(624, "Eff", 3), actor(625, "Gee", 4))))
        mediaStore.addOrUpdate(film("p4", 2004, crew = listOf(two, producer), cast = listOf(actor(501, "Dee One", 0))))   // Dee One acts here
        mediaStore.addOrUpdate(film("p5", 2005, crew = listOf(two, producer)))
        mediaStore.addOrUpdate(film("p6", 2006, crew = listOf(three)))
        mediaStore.addOrUpdate(film("p7", 2007, crew = listOf(byHand)))
        mediaStore.addOrUpdate(film("p8", 2008, crew = listOf(byHand)))
    }

    private suspend fun feedRows(template: RowConfig, pool: RowPool? = null) =
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(template), rowPools = listOfNotNull(pool))).let {
            home.dropFeedCaches(device.jellyfinUserId)
            home.getHomeFeed(device).rows.filter { it.id.startsWith(template.id) }
        }

    @Test
    fun `a keyword split serves only the themes named in its condition with stable ids and name titles`() = runBlocking {   // FR-14 test 4
        themeLibrary()
        // `space opera` is named but has one title; `based on novel` is on every film but is not named. Pins are ignored (FR-8).
        val template = RowConfig(id = "th", kind = RowKind.CUSTOM, title = "{name} films", splitBy = "keyword", query = themed("Heist", "time travel", "space opera"),
            sort = RowSort("year", false), pinned = listOf("jf-h1", "jf-t1"))
        val rows = feedRows(template)
        assertEquals(listOf("th~keyword-heist", "th~keyword-time-travel"), rows.map { it.id }, "three titles each: ties by name")
        assertEquals(listOf("Heist films", "Time travel films"), rows.map { it.title })
        assertTrue(rows.all { it.kind == RowKind.CUSTOM }, "an installed app decodes RowKind strictly")
        assertEquals(listOf("jf-h2", "jf-h3", "jf-h1"), rows[0].items.map { it.id }, "the template's sort; the pin does not lead")
        assertEquals(listOf("jf-h3", "jf-t2", "jf-t1"), rows[1].items.map { it.id })
        assertTrue(rows.all { it.sortBy == "year" && it.sortDescending == false })
        assertEquals(listOf(3, 3), rows.map { it.seedTotalCount })
        val all = mediaStore.allItems()
        for ((row, expected) in rows.zip(listOf(setOf("h1", "h2", "h3"), setOf("h3", "t1", "t2")))) {
            val seed = assertNotNull(row.seedQuery)
            assertEquals(expected, all.filter { ConditionEvaluator.matches(it, seed, emptySet()) }.map { it.id }.toSet(), "See all opens exactly that row")
            val json = kotlinx.serialization.json.Json { encodeDefaults = false }
            assertEquals(seed, json.decodeFromString(ConditionGroup.serializer(), json.encodeToString(ConditionGroup.serializer(), seed)))
        }
        assertEquals(rows.map { it.id }, feedRows(template).map { it.id }, "the ids are the same on every build")
        assertEquals(listOf("Heist", "Time travel"), feedRows(template.copy(title = "Themes")).map { it.title }, "a title without {name} gives the name alone")
        assertEquals(listOf("th~keyword-time-travel"), feedRows(template.copy(query = themed("time travel"))).map { it.id }, "the template's own filter still applies")
    }

    @Test
    fun `a person split respects the billing cut and the floor`() = runBlocking {   // FR-14 test 4
        peopleLibrary()
        val directors = RowConfig(id = "dir", kind = RowKind.CUSTOM, title = "Directed by {name}", splitBy = "director", sort = RowSort("year", true))
        val rows = feedRows(directors)
        assertEquals(listOf("dir~director-501", "dir~director-504", "dir~director-502"), rows.map { it.id },
            "most titles first, ties by name; one film is under the floor of 2, and a producer or a person without an id gets no row")
        assertEquals(listOf("Directed by Dee One", "Directed by Dee Four", "Directed by Dee Two"), rows.map { it.title })
        assertEquals(listOf("jf-p3", "jf-p2", "jf-p1"), rows[0].items.map { it.id }, "the template's sort")
        assertTrue(rows.all { it.kind == RowKind.CUSTOM })
        // The seed is the template's ANDed with `cast_crew`, which also finds the film Dee One acts in: the See-all count is what the seed returns.
        val all = mediaStore.allItems()
        val seed = assertNotNull(rows[0].seedQuery)
        assertEquals(setOf("p1", "p2", "p3", "p4"), all.filter { ConditionEvaluator.matches(it, seed, emptySet()) }.map { it.id }.toSet())
        assertEquals(listOf(4, 2, 2), rows.map { it.seedTotalCount })

        val actors = feedRows(RowConfig(id = "act", kind = RowKind.CUSTOM, title = "Starring {name}", splitBy = "actor"))
        val served = actors.map { it.id }.toSet()
        assertTrue("act~actor-601" in served && "act~actor-602" in served, "billed first and fifth")
        assertTrue("act~actor-606" !in served, "billed sixth on three films: outside the first five")
        assertTrue("act~actor-621" !in served, "one film is under the floor")
        assertEquals("Starring Ay Five", actors.first { it.id == "act~actor-602" }.title)
        assertEquals(setOf("jf-p1", "jf-p2"), actors.first { it.id == "act~actor-602" }.items.map { it.id }.toSet())

        // In a pool the pool's floor decides, and every qualifying row is a candidate.
        assertEquals(listOf("dir~director-501"), feedRows(directors.copy(pool = "p"), RowPool("p", shows = 10, minTitles = 3)).map { it.id })
        assertEquals(setOf("dir~director-501", "dir~director-502", "dir~director-503", "dir~director-504"),
            feedRows(directors.copy(pool = "p"), RowPool("p", shows = 10, minTitles = 1)).map { it.id }.toSet(), "a floor of 1 lets the one-film director in")
    }

    @Test
    fun `outside a pool a split serves at most twelve rows and in a pool every one is a candidate`() {
        val films = (1..14).flatMap { d -> (1..(if (d == 9) 3 else 2)).map { k -> film("f$d-$k", 2000 + k, crew = listOf(director(700 + d, "Maker ${d.toString().padStart(2, '0')}"))) } }
        val outside = SplitRows.of("director", films, emptyList(), poolFloor = null)
        assertEquals(RowSplit.MAX_ROWS, outside.size)
        assertEquals(listOf("709", "701", "702"), outside.take(3).map { it.key }, "the most titles first, then by name")
        assertEquals("712", outside.last().key)
        assertEquals(14, SplitRows.of("director", films, emptyList(), poolFloor = 2).size, "uncapped in a pool")
        assertEquals(listOf("709"), SplitRows.of("director", films, emptyList(), poolFloor = 3).map { it.key })
        // Two themes that give one key give one row, not one id twice.
        val themedFilms = listOf(film("k1", 2001, listOf("post apocalyptic")), film("k2", 2002, listOf("post apocalyptic")), film("k3", 2003, listOf("post-apocalyptic")), film("k4", 2004, listOf("post-apocalyptic")))
        assertEquals(listOf("post-apocalyptic"), SplitRows.of("keyword", themedFilms, listOf("post apocalyptic", "post-apocalyptic"), poolFloor = null).map { it.key })
    }

    private fun at(date: String): Long = LocalDate.parse(date).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() + 12 * 3_600_000L
    /** The first day of rotation period [k] (counted from an arbitrary base) at 3 days a period; [offset] moves inside it. */
    private fun pday(k: Int, offset: Int = 0): String = LocalDate.fromEpochDays((LocalDate.parse("2026-12-01").toEpochDays() / 3 + 1) * 3 + k * 3 + offset).toString()

    @Test
    fun `a keyword split in a pool that shows one gives a different theme row each rotation period`() = runBlocking {   // the task's Done line
        themeLibrary()
        mediaStore.addOrUpdate(film("s2", 2019, listOf("space opera")))
        val template = RowConfig(id = "th", kind = RowKind.CUSTOM, title = "{name}", splitBy = "keyword", pool = "themes", sort = RowSort("rotating"),
            query = themed("heist", "time travel", "space opera"))
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(template), rowPools = listOf(RowPool("themes", name = "Themes", shows = 1, minTitles = 2))))
        fun served(date: String) = runBlocking {
            home.dayClockMs = { at(date) }; home.dropFeedCaches(device.jellyfinUserId)
            home.getHomeFeed(device).rows.filter { it.id.startsWith("th~") }
        }
        val periods = (0..2).map { served(pday(it)) }
        assertTrue(periods.all { it.size == 1 }, "the pool shows one row")
        assertEquals(setOf("th~keyword-heist", "th~keyword-time-travel", "th~keyword-space-opera"), periods.map { it.single().id }.toSet(), "three periods, three themes")
        assertNotEquals(periods[0].single().id, periods[1].single().id)
        assertEquals(periods[0].single().id, served(pday(0, offset = 2)).single().id, "the same row for the whole period")
        assertEquals(periods[0].single().id, served(pday(3)).single().id, "and round again")
        // The template's `rotating` sort is seeded on the served row's own id.
        val row = periods[1].single()
        val period = RowRotation.period(LocalDate.parse(pday(1)).toEpochDays(), 3)
        val seed = RowRotation.rotatingSeed("u1", row.id, period)
        assertEquals(row.items.map { it.id }.sortedBy { RowRotation.fnv(seed, it) }, row.items.map { it.id })
        assertEquals("rotating", row.sortBy)
    }

    @Test
    fun `a franchise template title with name is filled in and one without is served as before`() = runBlocking {
        fun saga(id: String, year: Int) = film(id, year).copy(collectionId = 11, collectionName = "Alpha Collection")
        mediaStore.addOrUpdate(saga("a1", 2001)); mediaStore.addOrUpdate(saga("a2", 2002))
        assertEquals(listOf("Alpha"), feedRows(RowConfig(id = "sag", kind = RowKind.CUSTOM, title = "Sagas", splitBy = "franchise")).map { it.title })
        assertEquals(listOf("The Alpha films"), feedRows(RowConfig(id = "sag", kind = RowKind.CUSTOM, title = "The {name} films", splitBy = "franchise")).map { it.title })
    }

    @Test
    fun `the validator accepts the four splits and a theme split without its themes gives its sentence`() {   // FR-14 test 6
        fun row(split: String?, query: ConditionGroup? = null, kind: RowKind = RowKind.CUSTOM) = RowConfig(id = "r", kind = kind, title = "{name}", splitBy = split, query = query)
        for (split in listOf("franchise", "director", "actor")) assertNull(RowOrder.problem(row(split)), split)
        assertNull(RowOrder.problem(row("keyword", themed("heist"))))
        assertEquals("A row split by theme needs a theme condition naming the themes.", RowOrder.problem(row("keyword")))
        assertEquals(RowSplit.KEYWORD_PROBLEM, RowOrder.problem(row("keyword", themed())), "a condition with no theme picked names none")
        val excluded = ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(facet = "keyword", op = "is_none_of", values = listOf("heist"))))))
        assertEquals(RowSplit.KEYWORD_PROBLEM, RowOrder.problem(row("keyword", excluded)), "themes that are left out are not themes to serve")
        assertEquals(RowSplit.KEYWORD_PROBLEM, configService.validate(RaviloConfig(rows = listOf(row("keyword")))), "the config route answers 400 with it")
        assertNull(configService.validate(RaviloConfig(rows = listOf(row("keyword", themed("heist"))))))
        assertNotNull(RowOrder.problem(row("genre")))
        for (split in RowOrder.SPLITS) for (kind in listOf(RowKind.CONTINUE, RowKind.NEWLY_ADDED))
            assertTrue(assertNotNull(RowOrder.problem(row(split, themed("heist"), kind))).contains("a system row cannot be split"), "$split on $kind")
        assertEquals(listOf("heist", "time travel"), RowSplit.themes(themed(" Heist", "time travel", "heist")))
        assertEquals("One row per theme · a new order every 3 days", RowOrder.summary(row("keyword").copy(sort = RowSort("rotating"), pinned = listOf("x"))), "hand-picks are ignored, so not described")
        assertEquals("One row per director · shows 10", RowOrder.summary(row("director").copy(limit = 10)))
        assertEquals("One row per actor · title A → Z", RowOrder.summary(row("actor").copy(sort = RowSort("title", false))))
    }
}
