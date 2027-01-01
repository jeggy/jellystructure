package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinPlayItem
import dev.jellystructure.auth.JellyfinUserData
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaExtra
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11501 (a-title-shows-its-extras FR-3, FR-4, FR-6; Acceptance 2, 3, 4) — an extra plays exactly where its title may be seen; it is never a title on
 * any surface; and the detail carries it on the wire with the viewer's own progress. A stand-in Jellyfin and stand-in titles (the repository is public).
 */
class ExtrasAccessTest {
    private val run = getpid()
    private val LIB = "0123456789abcdef0123456789abcdef"
    private val OTHER_LIB = "fedcba9876543210fedcba9876543210"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val jellyfin = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/Users/{id}") { call.respondText("{}", ContentType.Application.Json) }
            // The batched user-data read of the detail: one call carries every extra's id.
            get("/Items") {
                call.respondText(
                    """{"Items":[
                        {"Id":"x-1","Type":"Video","UserData":{"PlaybackPositionTicks":3000000000,"PlayedPercentage":40.0,"Played":false}},
                        {"Id":"x-2","Type":"Video","UserData":{"PlaybackPositionTicks":0,"PlayedPercentage":0.0,"Played":true}}]}""",
                    ContentType.Application.Json,
                )
            }
        }
    }.also { it.start(wait = false) }

    private lateinit var base: String
    private lateinit var store: MediaStore
    private lateinit var playback: PlaybackService
    private lateinit var detail: DetailService

    private fun device(allowedLibraries: Set<String>? = null, allowedTags: Set<String> = emptySet(), blockedTags: Set<String> = emptySet()) = DeviceData(
        deviceId = "dev-extras-$run", deviceToken = "tok", jellyfinUserId = "user1", jellyfinUsername = "viewer", jellyfinUserToken = "jtok", isAdmin = false,
        allowedLibraries = allowedLibraries, allowedTags = allowedTags, blockedTags = blockedTags,
    )

    private val film = MediaItem(
        id = "film-1", title = "Film One", year = 2020, kind = MediaKind.MOVIE, path = "/tmp/film-1/film.mkv", tmdbId = null, originalLanguage = "en",
        posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(), jellyfinId = "jf-film-1", libraryId = LIB, tags = listOf("fam"),
        extras = listOf(
            MediaExtra("x-1", "Making of", "behind_the_scenes", 600_000L, "/tmp/film-1/behind the scenes/making.mkv", hasImage = true),
            MediaExtra("x-2", "Teaser", "trailer", 90_000L, "/tmp/film-1/teaser-trailer.mkv"),
        ),
    )

    private val series = MediaItem(
        id = "show-1", title = "Show One", year = 2010, kind = MediaKind.TV_SHOW, path = "/tmp/show-1", tmdbId = null, originalLanguage = "en",
        posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(), jellyfinId = "jf-show-1", libraryId = LIB,
        episodes = listOf(Episode(filename = "S01E01.mkv", path = "/tmp/show-1/S01E01.mkv", seasonNumber = 1, episodeNumber = 1, tracks = emptyList(), issueCount = 0, jellyfinId = "jf-ep-1", runtime = 20)),
        extras = listOf(
            MediaExtra("x-s", "Series wide", "featurette", 1000L, "/tmp/show-1/featurettes/wide.mkv"),
            MediaExtra("x-s1", "Season one extra", "clip", 2000L, "/tmp/show-1/Season 1/extras/e.mkv", season = 1),
        ),
    )

    @BeforeTest
    fun setUp() {
        base = "http://127.0.0.1:${runBlocking { jellyfin.engine.resolvedConnectors().first().port }}"
        val configStore = ConfigStore("/tmp/jellystructure-test-extras-access-$run.toml")
        runBlocking { configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-token"))) }
        val db = createDatabase("/tmp/jellystructure-test-extras-access-$run.db")
        store = MediaStore(db, JsTagStore("/tmp/jellystructure-test-extras-access-$run-tags.json"), configStore)
        runBlocking { store.addOrUpdate(film); store.addOrUpdate(series) }
        playback = PlaybackService(store, JellyfinClient(), configStore, PlaybackQoeStore(db), PlaybackStartSampleStore(db), RaviloDeviceService(db),
            writerScope = scope, playbackOutbox = SqlPlaybackOutbox(db, { _, _ -> null }))
        detail = DetailService(store, JellyfinClient(), configStore, ArtworkDownloader(TmdbClient(configStore), Screengrabber()), MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db))
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        jellyfin.stop(0, 0)
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("/tmp/jellystructure-test-extras-access-$run.db$s") }
    }

    /** The gate every route shares: [PlaybackService.embeddedSubtitle] opens with `requireVisible` and answers `Unavailable` for a visible id with no cache. */
    private fun passes(device: DeviceData, id: String): Boolean = runBlocking {
        try { playback.embeddedSubtitle(device, id, 0); true } catch (_: PlaybackForbiddenException) { false }
    }

    // ── FR-3 — Acceptance 2 ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `an extra passes where its title does and is refused where its title is`() {
        assertTrue(passes(device(), "jf-film-1"))
        assertTrue(passes(device(), "x-1"), "an unrestricted device sees the extra")
        assertTrue(passes(device(), "x-s1"), "a series' season extra too")
        assertTrue(passes(device(allowedLibraries = setOf(LIB)), "x-1"), "its library is granted")
        assertFalse(passes(device(allowedLibraries = setOf(OTHER_LIB)), "jf-film-1"))
        assertFalse(passes(device(allowedLibraries = setOf(OTHER_LIB)), "x-1"), "its library is not granted")
    }

    @Test
    fun `an extra is refused when its title carries a blocked tag or lacks the tag the device needs`() {
        assertFalse(passes(device(blockedTags = setOf("fam")), "jf-film-1"))
        assertFalse(passes(device(blockedTags = setOf("fam")), "x-1"), "blocked tag")
        assertFalse(passes(device(allowedTags = setOf("adults")), "x-2"), "lacks an allowed tag")
        assertTrue(passes(device(allowedTags = setOf("fam")), "x-2"), "holds an allowed tag")
    }

    @Test
    fun `an id that is neither a title an episode nor a known extra is still refused`() {
        assertFalse(passes(device(), "no-such-id"))
        assertFalse(passes(device(), ""))
        assertTrue(passes(device(), "jf-ep-1"), "an episode still passes as before")
        assertFailsWith<PlaybackForbiddenException> { runBlocking { playback.embeddedSubtitle(device(), "x-nope", 0) } }
    }

    @Test
    fun `our own encoder finds an extra's file`() = runBlocking<Unit> {
        val file = assertNotNull(playback.localFileOf("x-1"))
        assertEquals("/tmp/film-1/behind the scenes/making.mkv", file.first)
        assertEquals(600_000L, file.second)
        assertNull(playback.localFileOf("x-nope"))
        // The title's own file is not changed by it having extras.
        assertEquals("/tmp/film-1/film.mkv", playback.localFileOf("jf-film-1")!!.first)
    }

    // ── FR-4 — Acceptance 3 ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `an extra is never a title`() = runBlocking<Unit> {
        // The store holds the two titles and nothing for their extras.
        assertEquals(setOf("film-1", "show-1"), store.allItems().map { it.id }.toSet())
        for (id in listOf("x-1", "x-2", "x-s", "x-s1")) {
            assertNull(store.resolveByJellyfinId(id), "$id resolves as a title")
            assertNull(store.resolve(id), "$id resolves as an item")
            assertNull(store.resolvePlayTarget(id), "$id is a remote-play target of its own")
            assertNull(store.titleForJellyfinId(id), "$id has a title of its own")
        }
        // Continue: Jellyfin's resume list carries the extra's own progress; it is not our row, so no card.
        val resume = JellyfinPlayItem(id = "x-1", type = "Video", name = "Making of", userData = JellyfinUserData(playbackPositionTicks = 1_000_000L, playedPercentage = 30.0, lastPlayedDate = "2026-12-01T10:00:00.0000000Z"))
        val plan = planContinue(store.allItems(), listOf(resume), emptyList(), emptyList(), listOf(resume))
        assertEquals(emptyList(), plan.picks.map { it.mediaItem.id }, "watching an extra gives no card, and moves nothing for its film")
    }

    // ── FR-6 — Acceptance 4 ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a film's detail carries its extras with the viewer's own progress`() = runBlocking<Unit> {
        val extras = assertNotNull(detail.getMovieDetail(device(), "jf-film-1")).extras
        assertEquals(listOf("x-1", "x-2"), extras.map { it.id })
        val making = extras[0]
        assertEquals("Making of", making.title)
        assertEquals("behind_the_scenes", making.kind)
        assertEquals(600_000L, making.runtimeMs)
        assertEquals("/api/tv/image/x-1/primary", making.imageUrl)
        assertEquals(0.4f, making.progress)
        assertFalse(making.played)
        assertNull(making.season)
        val teaser = extras[1]
        assertNull(teaser.imageUrl, "Jellyfin has no picture for it")
        assertTrue(teaser.played)
        assertEquals(0f, teaser.progress)
    }

    // ── FR-10 (DEB-11899) — the card while the extra plays and until its stop has landed ─────────────────────────────

    @Test
    fun `an extra being played never reads watched on its card while Jellyfin's start mark stands`() = runBlocking<Unit> {
        // The stand-in says x-2 is Played: the mark Jellyfin sets when its play starts. The viewer had not watched it, with no place.
        ExtraHolds.hold("user1", "x-2", played = false, positionMs = 0L, durationMs = 90_000L)
        try {
            val playing = assertNotNull(detail.getMovieDetail(device(), "jf-film-1")).extras.single { it.id == "x-2" }
            assertFalse(playing.played, "played while it plays is Jellyfin's start mark, not the viewer's")
            assertEquals(0f, playing.progress)
            // The stop: a place at a quarter. The card says so at once, before the write has landed.
            ExtraHolds.hold("user1", "x-2", played = false, positionMs = 22_500L, durationMs = 90_000L)
            val stopped = assertNotNull(detail.getMovieDetail(device(), "jf-film-1")).extras.single { it.id == "x-2" }
            assertFalse(stopped.played)
            assertEquals(0.25f, stopped.progress)
            // Another extra, and another viewer, are untouched.
            assertEquals(0.4f, assertNotNull(detail.getMovieDetail(device(), "jf-film-1")).extras.single { it.id == "x-1" }.progress)
            ExtraHolds.hold("user1", "x-1", played = true, positionMs = 0L, durationMs = 600_000L)
            assertTrue(assertNotNull(detail.getMovieDetail(device(), "jf-film-1")).extras.single { it.id == "x-1" }.played, "a finished extra reads watched")
            // Once the write has landed the hold is released and Jellyfin's own word is the card's.
            ExtraHolds.release("user1", "x-2")
            assertTrue(assertNotNull(detail.getMovieDetail(device(), "jf-film-1")).extras.single { it.id == "x-2" }.played)
        } finally { ExtraHolds.clearForTest() }
    }

    @Test
    fun `a series' detail carries its own extras then its seasons'`() = runBlocking<Unit> {
        val extras = assertNotNull(detail.getSeriesDetail(device(), "jf-show-1")).extras
        assertEquals(listOf("x-s", "x-s1"), extras.map { it.id })
        assertEquals(listOf<Int?>(null, 1), extras.map { it.season })
        assertEquals("clip", extras[1].kind)
    }

    @Test
    fun `a title with no extras sends an empty list and a restricted device gets no detail`() = runBlocking<Unit> {
        store.addOrUpdate(film.copy(id = "film-2", jellyfinId = "jf-film-2", path = "/tmp/film-2/f.mkv", extras = null))
        assertEquals(emptyList(), detail.getMovieDetail(device(), "jf-film-2")!!.extras)
        assertNull(detail.getMovieDetail(device(blockedTags = setOf("fam")), "jf-film-1"), "the detail is refused, so its extras are never sent")
    }

    @Test
    fun `the wire reads without extras and with a kind it does not know`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val without = json.decodeFromString(dev.jellystructure.shared.tv.TvExtra.serializer(), """{"id":"a","title":"T"}""")
        assertEquals("extra", without.kind)
        val odd = json.decodeFromString(dev.jellystructure.shared.tv.TvExtra.serializer(), """{"id":"a","title":"T","kind":"a_kind_added_later","runtime_ms":5,"future":1}""")
        assertEquals("a_kind_added_later", odd.kind)
        assertEquals(5L, odd.runtimeMs)
    }
}
