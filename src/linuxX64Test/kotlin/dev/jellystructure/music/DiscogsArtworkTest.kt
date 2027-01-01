package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.ArtworkFetch
import dev.jellystructure.media.KnownFailures
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArt
import dev.jellystructure.model.MusicArtCandidate
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-7916 (277 FR-277-1b..1d, Amendment 2026-12-07) — Discogs as the last source for an album cover or an artist
 * picture. A fake HTTP layer (the client's `transport`), a fake download and fake MusicBrainz/Commons/CAA answers: no
 * network. Every id below is made up.
 */
class DiscogsArtworkTest {
    private val dir = "/tmp/jellystructure-test-discogs-art-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var config: ConfigStore
    private lateinit var store: MusicStore
    private var clock = 1_000_000L
    private lateinit var known: KnownFailures

    private var token = "tok-1"
    /** Every Discogs API call: the URL, and the Authorization it carried. */
    private val api = mutableListOf<Pair<String, String>>()
    private val answers = HashMap<String, Pair<Int?, String?>>()
    private val downloads = mutableListOf<String>()
    private val commonsAsked = mutableListOf<String>()
    private val mbAsked = mutableListOf<String>()
    private var releaseLink: String? = null
    private var caaFront = false   // does the Archive have a front for any album

    private fun page(vararg images: Pair<String, String>) =
        200 to """{"images":[${images.joinToString(",") { """{"type":"${it.first}","uri":"${it.second}","uri150":"${it.second}-150"}""" }}]}"""

    private fun album(id: String, rg: String = "rg-$id", rel: String? = "rel-$id", urls: Map<String, String> = emptyMap(), coverState: String = MusicArt.NONE, coverSource: String? = null): MusicAlbum {
        val folder = "$dir/$id"
        SystemFileSystem.createDirectories(Path(folder))
        return MusicAlbum(id = id, libraryId = "l", title = id, path = folder, matchState = MusicMatch.MATCHED, releaseGroupMbid = rg, releaseMbid = rel,
            urls = urls, coverState = coverState, coverSource = coverSource)
    }

    private fun artist(id: String, mbid: String = "mb-$id", urls: Map<String, String> = emptyMap(), imageState: String = MusicArt.NONE, imageSource: String? = null): MusicArtist {
        val folder = "$dir/artist-$id"
        SystemFileSystem.createDirectories(Path(folder))
        return MusicArtist(id = id, libraryId = "l", name = id, path = folder, matchState = MusicMatch.MATCHED, mbid = mbid, bioFetchedAt = 1L,
            urls = urls, imageState = imageState, imageSource = imageSource)
    }

    private fun service(fanart: FanartTvClient = FanartTvClient { "" }): MusicMediaService {
        val mb = object : MusicBrainzClient(config) {
            override suspend fun releaseUrlRels(mbid: String): MbRelease? {
                mbAsked += mbid
                val l = releaseLink ?: return MbRelease(id = mbid)
                return MbRelease(id = mbid, relations = listOf(MbRelation(type = "discogs", url = MbUrl(l))))
            }
        }
        val discogs = DiscogsClient(FixedRateLimiter(1000.0, burst = 1000.0)) { token }
        discogs.transport = { url, auth -> api += url to auth; answers[url] ?: (404 to """{"message":"not found"}""") }
        val svc = MusicMediaService(store, ArtworkDownloader(TmdbClient(config), Screengrabber()), config, JellyfinClient(), fanart, null, known, discogs, mb)
        svc.fetchCover = { url, dest ->
            downloads += url
            when {
                "coverartarchive" in url && !caaFront -> ArtworkFetch.NOT_FOUND
                else -> { FileIo.writeText(Path(dest), "image:$url"); ArtworkFetch.OK }
            }
        }
        svc.caaImages = { _, _ -> if (caaFront) listOf(MusicArtCandidate("front", "u", source = "Cover Art Archive")) else emptyList() }
        svc.commonsPicture = { commonsAsked += it; null }
        return svc
    }

    private fun discogsCalls() = api.map { it.first.removePrefix("https://api.discogs.com/") }
    private fun cover(id: String) = FileIo.readText(Path("$dir/$id/cover.jpg"))

    @BeforeTest fun setUp() {
        platform.posix.system("rm -rf '$dir'")
        SystemFileSystem.createDirectories(Path(dir))
        db = createDatabase("$dir/test.db")
        config = ConfigStore("$dir/config.toml")
        known = KnownFailures(db) { clock }
        store = MusicStore(db)
    }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun seed(albums: List<MusicAlbum> = emptyList(), artists: List<MusicArtist> = emptyList()) =
        runBlocking { store.replaceLibrary(MusicLibraryRows("l", artists, albums, emptyList())) }

    // ── 1. the URL parser ──

    @Test fun `a Discogs url gives its type and number whatever the slug`() {
        assertEquals(DiscogsUrl.Ref(DiscogsUrl.Kind.RELEASE, 1234567), DiscogsUrl.parse("https://www.discogs.com/release/1234567"))
        assertEquals(DiscogsUrl.Ref(DiscogsUrl.Kind.RELEASE, 1234567), DiscogsUrl.parse("https://www.discogs.com/release/1234567-Some-Title"))
        assertEquals(DiscogsUrl.Ref(DiscogsUrl.Kind.MASTER, 765432), DiscogsUrl.parse("https://www.discogs.com/master/765432-Another-Title"))
        assertEquals(DiscogsUrl.Ref(DiscogsUrl.Kind.ARTIST, 12345), DiscogsUrl.parse("https://www.discogs.com/artist/12345-Some-Name"))
        assertEquals("master/765432", DiscogsUrl.parse("http://discogs.com/master/765432")?.input)
    }

    @Test fun `a url of any other shape gives nothing`() {
        listOf(
            null, "", "https://www.discogs.com/", "https://www.discogs.com/label/123-Label", "https://www.discogs.com/release/abc",
            "https://www.discogs.com/release/123abc", "https://www.discogs.com/release/", "https://example.com/release/123",
            "https://notdiscogs.com/release/123", "https://www.discogs.com/sell/release/123", "ftp://www.discogs.com/release/123",
        ).forEach { assertNull(DiscogsUrl.parse(it), "$it") }
    }

    // ── 2. the album chain ──

    @Test fun `the Archive has no front and the release links Discogs - the primary image is written and the source says discogs`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001-Made-Up"
        answers["https://api.discogs.com/releases/1000001"] = page("secondary" to "https://img.test/second.jpg", "primary" to "https://img.test/front.jpg")
        val svc = service()
        val summary = svc.fetchArtwork(scopeAll = false)
        assertEquals("image:https://img.test/front.jpg", cover("a1"))
        val a = store.album("a1")!!
        assertEquals("discogs", a.coverSource)
        assertEquals(MusicArt.FILE, a.coverState)
        assertEquals(1000001L, a.discogsReleaseId, "the release id is kept on the album")
        assertEquals(listOf("releases/1000001"), discogsCalls())
        assertEquals("Discogs token=tok-1", api.single().second)
        assertTrue("1 from Discogs" in summary.sentence(), summary.sentence())
        assertFalse("without a cover" in summary.sentence(), summary.sentence())
    }

    @Test fun `with no primary image the first one is used`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        answers["https://api.discogs.com/releases/1000001"] = page("secondary" to "https://img.test/one.jpg", "secondary" to "https://img.test/two.jpg")
        service().fetchArtwork(scopeAll = false)
        assertEquals("image:https://img.test/one.jpg", cover("a1"))
    }

    @Test fun `with no token Discogs is not called - and neither is MusicBrainz for its link`() = runBlocking {
        seed(listOf(album("a1")))
        token = ""
        releaseLink = "https://www.discogs.com/release/1000001"
        service().fetchArtwork(scopeAll = false)
        assertTrue(api.isEmpty())
        assertTrue(mbAsked.isEmpty())
        assertEquals(MusicArt.NONE, store.album("a1")!!.coverState)
    }

    @Test fun `when the Archive has a front Discogs is not called`() = runBlocking {
        seed(listOf(album("a1")))
        caaFront = true
        releaseLink = "https://www.discogs.com/release/1000001"
        service().fetchArtwork(scopeAll = false)
        assertTrue(api.isEmpty())
        assertTrue(mbAsked.isEmpty())
        assertEquals("caa", store.album("a1")!!.coverSource)
    }

    @Test fun `a cover another source wrote is never replaced by Discogs`() = runBlocking {
        seed(listOf(album("a1", coverState = MusicArt.FILE, coverSource = "jellyfin")))
        releaseLink = "https://www.discogs.com/release/1000001"
        service().fetchArtwork(scopeAll = true)
        assertTrue(api.isEmpty())
        assertEquals("jellyfin", store.album("a1")!!.coverSource)
    }

    // ── 3. the master fallback ──

    @Test fun `with no release link the release-group's master is used`() = runBlocking {
        seed(listOf(album("a1", urls = mapOf("discogs" to "https://www.discogs.com/master/765432-Made-Up"))))
        releaseLink = null
        answers["https://api.discogs.com/masters/765432"] = page("primary" to "https://img.test/master.jpg")
        service().fetchArtwork(scopeAll = false)
        assertEquals(listOf("masters/765432"), discogsCalls())
        assertEquals("image:https://img.test/master.jpg", cover("a1"))
        assertNull(store.album("a1")!!.discogsReleaseId)
    }

    @Test fun `a release-group's discogs link that is not a master is not used`() = runBlocking {
        seed(listOf(album("a1", urls = mapOf("discogs" to "https://www.discogs.com/artist/42-Someone"))))
        service().fetchArtwork(scopeAll = false)
        assertTrue(api.isEmpty())
    }

    @Test fun `the release id read once is not read again`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        answers["https://api.discogs.com/releases/1000001"] = page("primary" to "https://img.test/front.jpg")
        val svc = service()
        svc.fetchArtwork(scopeAll = true)
        svc.fetchArtwork(scopeAll = true)
        assertEquals(1, mbAsked.size)
    }

    // ── 4. the artist chain ──

    private fun emptyFanart() = object : FanartTvClient({ "key" }) {
        override suspend fun artist(artistMbid: String) = FanartTvClient.Artist(emptyList(), emptyList(), emptyList(), emptyMap())
    }

    @Test fun `a fanart key with no thumb tries Commons - then Discogs`() = runBlocking {
        seed(artists = listOf(artist("r1", urls = mapOf("image" to "https://commons.test/wiki/File:X.jpg", "discogs" to "https://www.discogs.com/artist/12345-Made-Up"))))
        answers["https://api.discogs.com/artists/12345"] = page("secondary" to "https://img.test/other.jpg", "primary" to "https://img.test/artist.jpg")
        val summary = service(emptyFanart()).fetchArtwork(scopeAll = false)
        assertEquals(listOf("https://commons.test/wiki/File:X.jpg"), commonsAsked, "Commons is tried with a fanart.tv key set")
        assertEquals(listOf("artists/12345"), discogsCalls())
        val r = store.artist("r1")!!
        assertEquals("discogs", r.imageSource)
        assertEquals(MusicArt.FILE, r.imageState)
        assertEquals("image:https://img.test/artist.jpg", FileIo.readText(Path("${r.path}/folder.jpg")))
        assertTrue("1 from Discogs" in summary.sentence(), summary.sentence())
    }

    @Test fun `a Discogs picture is the first thing written for an artist whose folder does not exist yet`() = runBlocking {
        val a = artist("r2", urls = mapOf("discogs" to "https://www.discogs.com/artist/777-Made-Up"))
        val folder = a.path!!
        platform.posix.system("rm -rf '$folder'")
        seed(artists = listOf(a))
        answers["https://api.discogs.com/artists/777"] = page("primary" to "https://img.test/artist.jpg")
        service(emptyFanart()).fetchArtwork(scopeAll = false)
        assertEquals("image:https://img.test/artist.jpg", FileIo.readText(Path("$folder/folder.jpg")))
        assertEquals(MusicArt.FILE, store.artist("r2")!!.imageState)
    }

    @Test fun `a thumb from fanart or Commons keeps Discogs out`() = runBlocking {
        seed(artists = listOf(artist("r1", urls = mapOf("image" to "https://commons.test/wiki/File:X.jpg", "discogs" to "https://www.discogs.com/artist/12345"))))
        val svc = service(emptyFanart())
        svc.commonsPicture = { MusicArtCandidate("thumb", "https://img.test/commons.jpg", source = "Wikimedia Commons", credit = "Someone") }
        svc.fetchArtwork(scopeAll = false)
        assertTrue(api.isEmpty())
        assertEquals("commons", store.artist("r1")!!.imageSource)
    }

    @Test fun `Various Artists and the other special-purpose MBIDs are never sent to Discogs`() = runBlocking {
        val va = "89ad4ac3-39f7-470e-963a-56509c546377"
        seed(artists = listOf(artist("va", mbid = va, urls = mapOf("discogs" to "https://www.discogs.com/artist/194"))))
        service().fetchArtwork(scopeAll = true)
        assertTrue(api.isEmpty())
        assertTrue(MusicBrainzSpecialArtists.isSpecial(va))
        assertTrue(MusicBrainzSpecialArtists.isSpecial("125EC42A-7229-4250-AFC5-E057484327FE"), "[unknown], whatever the case")
        assertFalse(MusicBrainzSpecialArtists.isSpecial("mb-someone"))
        assertFalse(MusicBrainzSpecialArtists.isSpecial(null))
        val svc = service()
        assertEquals(emptyList(), svc.artistArtwork("va").candidates)
    }

    @Test fun `an artist with no token or a locked picture does not call Discogs`() = runBlocking {
        seed(artists = listOf(artist("r1", urls = mapOf("discogs" to "https://www.discogs.com/artist/12345"))))
        token = ""
        service().fetchArtwork(scopeAll = true)
        assertTrue(api.isEmpty())
        token = "tok-1"
        val svc = service()
        svc.setLock("${store.artist("r1")!!.path}/folder.jpg", true)
        svc.fetchArtwork(scopeAll = true)
        assertTrue(api.isEmpty())
    }

    // ── 5. the takeover ──

    @Test fun `an unlocked Discogs cover gives way to the Archive in the missing scope - a locked one does not`() = runBlocking {
        seed(listOf(
            album("open", coverState = MusicArt.FILE, coverSource = "discogs"),
            album("locked", coverState = MusicArt.FILE, coverSource = "discogs"),
        ))
        FileIo.writeText(Path("$dir/open/cover.jpg"), "old-discogs")
        FileIo.writeText(Path("$dir/locked/cover.jpg"), "old-discogs")
        caaFront = true
        val svc = service()
        svc.setLock("$dir/locked/cover.jpg", true)
        svc.fetchArtwork(scopeAll = false)
        assertEquals("caa", store.album("open")!!.coverSource)
        assertTrue(cover("open").contains("coverartarchive"))
        assertEquals("discogs", store.album("locked")!!.coverSource)
        assertEquals("old-discogs", cover("locked"))
        assertTrue(api.isEmpty())
    }

    @Test fun `a Discogs cover the Archive still has no front for is left alone in the missing scope`() = runBlocking {
        seed(listOf(album("a1", coverState = MusicArt.FILE, coverSource = "discogs")))
        releaseLink = "https://www.discogs.com/release/1000001"
        service().fetchArtwork(scopeAll = false)
        assertTrue(api.isEmpty(), "it has a Discogs cover already")
        assertEquals("discogs", store.album("a1")!!.coverSource)
    }

    @Test fun `an unlocked Discogs artist picture gives way to a better source`() = runBlocking {
        seed(artists = listOf(artist("r1", imageState = MusicArt.FILE, imageSource = "discogs", urls = mapOf("image" to "https://commons.test/wiki/File:X.jpg", "discogs" to "https://www.discogs.com/artist/12345"))))
        val svc = service(emptyFanart())
        svc.commonsPicture = { MusicArtCandidate("thumb", "https://img.test/commons.jpg", source = "Wikimedia Commons", credit = "Someone") }
        svc.fetchArtwork(scopeAll = false)
        assertEquals("commons", store.artist("r1")!!.imageSource)
        assertTrue(api.isEmpty())
    }

    // ── 6. pacing and failures ──

    @Test fun `a 429 stops Discogs for the rest of the pass`() = runBlocking {
        seed(listOf(album("a1"), album("a2"), album("a3")))
        releaseLink = "https://www.discogs.com/release/1000001"
        answers["https://api.discogs.com/releases/1000001"] = 429 to null
        val svc = service()
        svc.fetchArtwork(scopeAll = false)
        assertEquals(1, api.size, "one call, then Discogs is over for the pass")
        assertTrue(svc.discogs.stopped)
        // The next pass starts clean, and nothing was remembered as a known failure.
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        assertEquals(2, api.size)
    }

    @Test fun `a 404 is recorded and skipped by the scheduled pass - and asked again by Fetch covers`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        // answers has no entry: Discogs says 404.
        val svc = service()
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        assertEquals(1, api.size, "the second scheduled pass leaves it alone")
        svc.fetchArtwork(scopeAll = true, albumIds = setOf("a1"))
        assertEquals(2, api.size, "Fetch covers asks again")
        clock += KnownFailures.RETRY_AFTER_SEC
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        assertEquals(3, api.size, "and so does the scheduled pass after a week")
    }

    @Test fun `a page with no image is a known failure too - and a later token still reaches an album the Archive skips`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        answers["https://api.discogs.com/releases/1000001"] = 200 to """{"images":[]}"""
        token = ""
        val svc = service()
        svc.fetchArtwork(scopeAll = false, scheduled = true)   // the Archive's 404 is recorded; no token
        assertTrue(api.isEmpty())
        token = "tok-1"
        svc.fetchArtwork(scopeAll = false, scheduled = true)   // the Archive is skipped, Discogs is not
        assertEquals(1, api.size)
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        assertEquals(1, api.size, "no image: remembered")
    }

    @Test fun `an album MusicBrainz links to no Discogs page asks MusicBrainz once a week - not every pass`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = null
        val svc = service()
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        assertEquals(1, mbAsked.size)
        assertTrue(api.isEmpty())
    }

    @Test fun `a failed image download is not a Discogs failure`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        answers["https://api.discogs.com/releases/1000001"] = page("primary" to "https://img.test/front.jpg")
        val svc = service()
        val ok = svc.fetchCover
        svc.fetchCover = { url, dest -> if ("img.test" in url) ArtworkFetch.FAILED else ok(url, dest) }
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        svc.fetchArtwork(scopeAll = false, scheduled = true)
        assertEquals(2, api.size)
        assertEquals(MusicArt.NONE, store.album("a1")!!.coverState)
    }

    // ── the Artwork tabs ──

    @Test fun `the album's candidates carry the Discogs images with source Discogs`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        answers["https://api.discogs.com/releases/1000001"] = page("primary" to "https://img.test/front.jpg", "secondary" to "https://img.test/back.jpg")
        val art = assertNotNull(service().albumArtwork("a1"))
        val dg = art.candidates.filter { it.source == "Discogs" }
        assertEquals(listOf("https://img.test/front.jpg", "https://img.test/back.jpg"), dg.map { it.url })
        assertEquals("front", dg.first().kind)
        assertTrue(art.discogsToken)
        assertTrue(art.discogsLinked)
        assertNull(store.album("a1")!!.discogsReleaseId, "reading the tab writes nothing")
    }

    @Test fun `the candidates say why Discogs has none`() = runBlocking {
        seed(listOf(album("a1")), listOf(artist("r1")))
        token = ""
        val noToken = assertNotNull(service().albumArtwork("a1"))
        assertFalse(noToken.discogsToken)
        token = "tok-1"
        releaseLink = null
        val noLink = assertNotNull(service().albumArtwork("a1"))
        assertTrue(noLink.discogsToken)
        assertFalse(noLink.discogsLinked)
        assertTrue(api.isEmpty())
        assertFalse(service().artistArtwork("r1").discogsLinked)
    }

    @Test fun `the artist's candidates carry the Discogs images as thumbs`() = runBlocking {
        seed(artists = listOf(artist("r1", urls = mapOf("discogs" to "https://www.discogs.com/artist/12345"))))
        answers["https://api.discogs.com/artists/12345"] = page("primary" to "https://img.test/artist.jpg")
        val art = service().artistArtwork("r1")
        val c = art.candidates.single()
        assertEquals("Discogs", c.source)
        assertEquals("thumb", c.kind)
        assertEquals("https://img.test/artist.jpg-150", c.thumb)
        assertTrue(art.discogsLinked)
    }

    // ── 7. the key check ──

    @Test fun `Use on a Discogs tile records the source as discogs - like the automatic pass`() = runBlocking {
        seed(listOf(album("u1")), listOf(artist("u2")))
        val svc = service()
        assertTrue(svc.useAlbumCover("u1", "https://img.test/pick.jpg", "Discogs"))
        assertEquals("discogs", store.album("u1")!!.coverSource)
        assertTrue(svc.useArtistImage("u2", "thumb", "https://img.test/who.jpg", "Discogs", null))
        assertEquals("discogs", store.artist("u2")!!.imageSource)
        assertTrue(svc.useAlbumCover("u1", "https://img.test/pick2.jpg", "fanart.tv"))
        assertEquals("fanart.tv", store.album("u1")!!.coverSource, "another source's name is kept as sent")
    }

    @Test fun `the key check reads 200 as ok - 401 as refused and anything else as no answer`() {
        val ok = ProviderKeyChecks.discogsVerdict(200)
        assertTrue(ok.ok && ok.answered)
        val refused = ProviderKeyChecks.discogsVerdict(401)
        assertTrue(!refused.ok && refused.answered)
        assertEquals("Discogs refused the key.", refused.message)
        listOf(500, 429, 403, 404, null).forEach { s ->
            val c = ProviderKeyChecks.discogsVerdict(s)
            assertTrue(!c.ok && !c.answered, "$s")
        }
    }

    @Test fun `a real Discogs call records its answer for the token it used`() = runBlocking {
        seed(listOf(album("a1")))
        releaseLink = "https://www.discogs.com/release/1000001"
        token = "tok-record"
        answers["https://api.discogs.com/releases/1000001"] = page("primary" to "https://img.test/front.jpg")
        service().fetchArtwork(scopeAll = false)
        assertTrue(ProviderKeyChecks.discogs.last("tok-record")?.ok == true)
        assertNull(ProviderKeyChecks.discogs.last("another-token"))
        answers["https://api.discogs.com/releases/1000001"] = 401 to null
        service().fetchArtwork(scopeAll = true)
        assertTrue(ProviderKeyChecks.discogs.last("tok-record")?.let { !it.ok && it.answered } == true)
    }
}
