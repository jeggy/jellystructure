package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.DeviceIdentityRegistry
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.io.FileIo
import dev.jellystructure.media.JsTag
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.server.routes.liveTvRoutes
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11491 (FR-1 to FR-8, FR-10) — a live channel carries jellystructure tags, they reach Jellyfin by `MusicTagSync`'s rule, and an
 * account's cached channel list is dropped when a send changed a channel. A fake Jellyfin keeps each channel's `Tags` the way Jellyfin's
 * item update does and lists, for the viewer's account, only the channels that carry `livetag` (an allowed-tag list of `[livetag]`).
 */
class LiveTvTagsTest {
    private val run = getpid().toString()
    private val dir = "/tmp/jellystructure-test-livetags-$run"
    private val cfgPath = "$dir.toml"
    private val storePath = "$dir-store.json"
    private val tagsPath = "$dir-tags.json"

    @AfterTest fun tearDown() {
        for (f in listOf(cfgPath, storePath, "$storePath.tmp", tagsPath, "$tagsPath.tmp")) runCatching { platform.posix.remove(f) }
        DeviceIdentityRegistry.clear()
    }

    private val viewer = DeviceData(
        deviceId = "dev-tags-$run", deviceToken = "dt-tags-$run", jellyfinUserId = "viewer", jellyfinUsername = "viewer",
        jellyfinUserToken = "tok-tags", isAdmin = false, kind = "phone", allowedTags = setOf("livetag"),
    )

    private class Fake {
        /** Each channel's `Tags` in Jellyfin. A channel that is not a key is not Jellyfin's (a read answers 404). */
        val tags = linkedMapOf("tv1" to mutableListOf<String>(), "tv2" to mutableListOf(), "r1" to mutableListOf())
        val posts = ArrayList<String>()
        /** Every `GET /LiveTv/Channels?userId=` the viewer's account made. */
        var viewerListings = 0
        var failWrites = false
        val reads = ArrayList<String>()
    }

    private fun harness(defined: List<JsTag> = listOf(JsTag("livetag"), JsTag("other")), body: suspend (Fake, LiveTvService, JsTagStore) -> Unit) = runBlocking {
        DeviceIdentityRegistry.clear()
        val fake = Fake()
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Users") { call.respondText("""[{"Id":"adm","Name":"admin","Policy":{"IsAdministrator":true}}]""", ContentType.Application.Json) }
                get("/LiveTv/Channels") {
                    val user = call.request.queryParameters["userId"]
                    val ids = if (user == null) fake.tags.keys.toList() else fake.tags.filterValues { "livetag" in it }.keys.toList().also { fake.viewerListings++ }
                    call.respondText("""{"Items":[${ids.joinToString(",") { """{"Id":"$it","Name":"Name of $it"}""" }}]}""", ContentType.Application.Json)
                }
                get("/LiveTv/Programs") { call.respondText("""{"Items":[]}""", ContentType.Application.Json) }
                get("/Items/{id}") {
                    if (call.request.queryParameters["userId"] == null) return@get call.respond(HttpStatusCode.BadRequest)
                    val id = call.parameters["id"]!!
                    fake.reads += id
                    val t = fake.tags[id] ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondText("""{"Id":"$id","Name":"Name of $id","Type":"TvChannel","LockData":false,"Tags":${JsonArray(t.map { JsonPrimitive(it) })}}""", ContentType.Application.Json)
                }
                post("/Items/{id}") {
                    val id = call.parameters["id"]!!
                    val parsed = Json.parseToJsonElement(call.receiveText()).jsonObject
                    if (fake.failWrites) return@post call.respond(HttpStatusCode.InternalServerError)
                    assertEquals(false, parsed["LockData"]!!.jsonPrimitive.content.toBoolean(), "nothing is locked")
                    val now = parsed["Tags"]!!.jsonArray.map { it.jsonPrimitive.content }
                    fake.posts += "$id ${now.joinToString("|")}"
                    fake.tags[id] = now.toMutableList()
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore(cfgPath)
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-key")))
        val defs = JsTagStore(tagsPath).also { s -> defined.forEach { s.create(it) } }
        val service = LiveTvService(dir, LiveTvStore(storePath), JellyfinClient(), configStore, tagDefs = defs)
        try {
            service.sync()
            service.bulkShowNew()
            body(fake, service, defs)
        } finally {
            server.stop(100, 500)
        }
    }

    private fun tagsOf(service: LiveTvService, id: String) = service.lineup().single { it.channelId == id }.jsTags

    // ── FR-1 — the record ──

    @Test fun `the store round-trips js_tags and an older file without the field reads as empty`() {
        val s = LiveTvStore(storePath)
        s.upsertOverride("c1") { it.copy(jsTags = listOf("a", "b")) }
        s.upsertOverride("c2") { it }
        val back = LiveTvStore(storePath).also { it.load() }
        assertEquals(listOf("a", "b"), back.override("c1")!!.jsTags)
        assertTrue(FileIo.readText(Path(storePath)).let { "\"js_tags\":[\"a\",\"b\"]" in it })
        // The bytes written before the field existed.
        FileIo.writeText(Path(storePath), """{"settings":{},"overrides":[{"channel_id":"c1","shown":true,"number":3}]}""")
        val old = LiveTvStore(storePath).also { it.load() }
        assertEquals(emptyList(), old.override("c1")!!.jsTags)
        assertFalse("js_tags" in Json.encodeToString(LiveTvChannelOverride.serializer(), old.override("c1")!!), "the default is not written")
    }

    @Test fun `a channel starts untagged and a sync keeps its tags and gives a recreated channel none`() = harness { fake, service, _ ->
        assertEquals(emptyList(), tagsOf(service, "tv1"))
        service.addTag("tv1", "livetag")
        service.sync()
        assertEquals(listOf("livetag"), tagsOf(service, "tv1"))
        // Jellyfin lists the channel under a new id: the old row is unavailable and keeps its record, the new one is untagged and hidden.
        fake.tags.remove("tv1"); fake.tags["tv1b"] = mutableListOf()
        service.sync()
        val rows = service.lineup().associateBy { it.channelId }
        assertTrue(rows.getValue("tv1").unavailable); assertEquals(listOf("livetag"), rows.getValue("tv1").jsTags)
        assertEquals(emptyList(), rows.getValue("tv1b").jsTags)
        assertFalse(rows.getValue("tv1b").shown); assertTrue(rows.getValue("tv1b").isNew)
    }

    // ── FR-3 — the admin routes ──

    private fun admin(service: LiveTvService, block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }   // the server's own: defaults are not written
            intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE)) }
            routing { route("/api") { liveTvRoutes(service) } }
        }
        client.block()
    }

    @Test fun `the admin routes refuse an out-of-scope tag 409 an undefined tag 400 and an unknown channel 404 and a removal is never refused`() =
        harness(listOf(JsTag("livetag"), JsTag("films", scopes = listOf("MOVIE")))) { fake, service, defs ->
            admin(service) {
                suspend fun add(id: String, tag: String) = post("/api/tv/admin/livetv/channels/$id/tags") { contentType(ContentType.Application.Json); setBody("""{"tag":"$tag"}""") }
                val refused = add("tv1", "films")
                assertEquals(HttpStatusCode.Conflict, refused.status)
                assertTrue("films is not used for Live TV" in refused.bodyAsText())
                assertEquals(HttpStatusCode.BadRequest, add("tv1", "nope").status)
                assertEquals(HttpStatusCode.NotFound, add("ghost", "livetag").status)
                assertEquals(emptyList(), tagsOf(service, "tv1")); assertEquals(emptyList(), fake.posts)

                val ok = add("tv1", "livetag")
                assertEquals(HttpStatusCode.OK, ok.status)
                val body = Json.parseToJsonElement(ok.bodyAsText()).jsonObject
                assertEquals("tv1", body["channel_id"]!!.jsonPrimitive.content)
                assertEquals(listOf("livetag"), body["js_tags"]!!.jsonArray.map { it.jsonPrimitive.content })
                assertEquals(listOf("tv1 livetag"), fake.posts)

                // The scope is narrowed after the fact: the tag stays on the channel, and its removal is allowed.
                defs.update("livetag", null, null, listOf("MOVIE"))
                assertEquals(HttpStatusCode.Conflict, add("tv2", "livetag").status)
                val gone = delete("/api/tv/admin/livetv/channels/tv1/tags/livetag")
                assertEquals(HttpStatusCode.OK, gone.status)
                assertEquals(emptyList(), Json.parseToJsonElement(gone.bodyAsText()).jsonObject["js_tags"]?.jsonArray.orEmpty())
                assertEquals(emptyList(), fake.tags["tv1"]!!.toList())
                assertEquals(HttpStatusCode.NotFound, delete("/api/tv/admin/livetv/channels/ghost/tags/livetag").status)
            }
        }

    @Test fun `a tag on a hidden channel is kept and sent`() = harness { fake, service, _ ->
        service.updateChannel("tv2", shown = false)
        service.addTag("tv2", "livetag")
        assertEquals(listOf("tv2 livetag"), fake.posts)
        assertFalse(service.lineup().single { it.channelId == "tv2" }.shown)
    }

    // ── FR-5 — the sync rule ──

    @Test fun `Kids and a hand-set tag survive an add and a remove and nothing else is changed`() = harness { fake, service, _ ->
        fake.tags["tv1"] = mutableListOf("Kids", "by-hand")
        service.addTag("tv1", "livetag")
        assertEquals(listOf("Kids", "by-hand", "livetag"), fake.tags["tv1"]!!.toList())
        service.removeTag("tv1", "livetag")
        assertEquals(listOf("Kids", "by-hand"), fake.tags["tv1"]!!.toList())
    }

    @Test fun `a record that matches Jellyfin posts nothing`() = harness { fake, service, _ ->
        fake.tags["tv1"] = mutableListOf("livetag")
        service.addTag("tv1", "livetag")
        assertEquals(emptyList(), fake.posts)
        assertEquals(listOf("tv1"), fake.reads, "one read, no write")
    }

    @Test fun `an unavailable channel is never sent to and keeps its tags in the record`() = harness { fake, service, _ ->
        service.addTag("tv2", "livetag"); fake.posts.clear(); fake.reads.clear()
        fake.tags.remove("tv2"); service.sync()
        assertTrue(service.lineup().single { it.channelId == "tv2" }.unavailable)
        service.removeTag("tv2", "livetag")
        service.addTag("tv2", "other")
        assertEquals(emptyList(), fake.posts); assertEquals(emptyList(), fake.reads)
        assertEquals(listOf("other"), tagsOf(service, "tv2"))
        // Jellyfin lists the same id again: the pass sends what the record holds.
        fake.tags["tv2"] = mutableListOf()
        service.sync()
        assertFalse(service.lineup().single { it.channelId == "tv2" }.unavailable)
        service.tagSync.pass()
        assertEquals(listOf("tv2 other"), fake.posts)
    }

    @Test fun `deleting a definition takes the tag off every channel in the record and in Jellyfin`() = harness { fake, service, defs ->
        service.addTag("tv1", "livetag"); service.addTag("r1", "livetag"); service.addTag("r1", "other")
        fake.tags["tv1"]!!.add("Kids"); fake.posts.clear()
        defs.delete("livetag")   // the route deletes the definition first, then strips
        assertEquals(2, service.stripTag("livetag"))
        assertEquals(emptyList(), tagsOf(service, "tv1")); assertEquals(listOf("other"), tagsOf(service, "r1"))
        assertEquals(listOf("Kids"), fake.tags["tv1"]!!.toList())
        assertEquals(listOf("other"), fake.tags["r1"]!!.toList())
    }

    @Test fun `removing outside the scope counts channels and removes the tag from them`() = harness { fake, service, _ ->
        service.addTag("tv1", "livetag"); service.addTag("tv2", "livetag")
        assertEquals(0, service.outsideScope("livetag", emptyList()), "All covers Live TV")
        assertEquals(0, service.outsideScope("livetag", listOf("livetv")))
        assertEquals(2, service.outsideScope("livetag", listOf("MOVIE")))
        assertEquals(0, service.removeOutside("livetag", listOf("livetv", "MOVIE")))
        assertEquals(2, service.removeOutside("livetag", listOf("MOVIE")))
        assertEquals(0, service.tagCount("livetag"))
        assertEquals(emptyList(), fake.tags["tv1"]!!.toList()); assertEquals(emptyList(), fake.tags["tv2"]!!.toList())
    }

    @Test fun `a failed send keeps the tag in the record and the next pass sends it`() = harness { fake, service, _ ->
        fake.failWrites = true
        service.addTag("tv1", "livetag")
        assertEquals(listOf("livetag"), tagsOf(service, "tv1"))
        assertEquals(emptyList(), fake.tags["tv1"]!!.toList())
        fake.failWrites = false
        assertEquals(1, service.tagSync.pass())
        assertEquals(listOf("livetag"), fake.tags["tv1"]!!.toList())
    }

    // ── FR-6 — checked, and repaired ──

    @Test fun `the pass puts back a tag Jellyfin dropped and takes off one the record does not have and is hourly`() = harness { fake, service, _ ->
        var now = 10_000_000L
        service.addTag("tv1", "livetag")
        val sync = LiveTvTagSync(LiveTvStore(storePath).also { it.load() }, JellyfinClient(), ConfigStore(cfgPath).also { it.load() }, { listOf("livetag", "other") }, {}, clock = { now })
        fake.tags["tv1"] = mutableListOf("Kids")           // Jellyfin lost it
        fake.tags["r1"] = mutableListOf("other", "by-hand") // a js tag on a channel whose record has none
        fake.posts.clear()
        assertEquals(2, sync.pass())
        assertEquals(listOf("Kids", "livetag"), fake.tags["tv1"]!!.toList())
        assertEquals(listOf("by-hand"), fake.tags["r1"]!!.toList())
        fake.posts.clear(); fake.reads.clear()
        now += 59 * 60_000L
        assertEquals(0, sync.pass()); assertEquals(emptyList(), fake.reads, "not before an hour has passed")
        now += 2 * 60_000L
        assertEquals(0, sync.pass()); assertEquals(emptyList(), fake.posts, "nothing differs")
        assertTrue(fake.reads.isNotEmpty())
    }

    // ── FR-7 — a viewer sees the change at once ──

    @Test fun `an updated send drops the viewer's cached channel list`() = harness { fake, service, _ ->
        assertEquals(emptySet(), service.visibleChannelIds(viewer))
        assertEquals(1, fake.viewerListings)
        service.visibleChannelIds(viewer)
        assertEquals(1, fake.viewerListings, "the second ask is the cache")
        service.addTag("tv1", "livetag")
        assertEquals(setOf("tv1"), service.visibleChannelIds(viewer))
        assertEquals(2, fake.viewerListings, "the next ask went to Jellyfin")
        service.removeTag("tv1", "livetag")
        assertEquals(emptySet(), service.visibleChannelIds(viewer))
        assertEquals(3, fake.viewerListings)
    }

    @Test fun `a send that changed nothing leaves the cache`() = harness { fake, service, _ ->
        fake.tags["tv1"] = mutableListOf("livetag")
        service.visibleChannelIds(viewer)
        service.addTag("tv1", "livetag")   // Jellyfin already had it
        service.visibleChannelIds(viewer)
        assertEquals(1, fake.viewerListings)
    }

    // ── FR-10 — /api/tv is unchanged ──

    @Test fun `the viewer's channel list carries no js_tags and the admin's does`() = harness { _, service, _ ->
        service.addTag("tv1", "livetag")
        val listed = service.homeChannels(viewer)
        assertEquals(listOf("tv1"), listed.map { it.channelId })
        assertEquals(emptyList(), listed.single().jsTags)
        assertFalse("js_tags" in Json.encodeToString(dev.jellystructure.shared.tv.LiveTvChannel.serializer(), listed.single()))
        assertEquals(listOf("livetag"), tagsOf(service, "tv1"))
    }
}
