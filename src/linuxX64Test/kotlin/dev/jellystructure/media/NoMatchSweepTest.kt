package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ApiKeys
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.db.createDatabase
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** DEB-9433 (FR-2) — the sweep neither asks for a series a library kept out of matching never indexes, nor drops a Video there. */
class NoMatchSweepTest {
    private val dir = Path(SystemTemporaryDirectory, "no-match-sweep-${kotlin.random.Random.nextLong().toString(16)}")
    init { SystemFileSystem.createDirectories(dir) }
    @AfterTest fun cleanUp() { platform.posix.system("rm -rf '$dir'") }

    private fun items(prefix: String) = """{"Items":[
        {"Id":"m1","Name":"M","Type":"Movie","Path":"$prefix/m1.mkv"},
        {"Id":"v1","Name":"V","Type":"Video","Path":"$prefix/v1.mkv"},
        {"Id":"s1","Name":"S","Type":"Series","Path":"$prefix/s1"},
        {"Id":"e1","Name":"E","Type":"Episode","Path":"$prefix/s1/e1.mkv","SeriesId":"s1"}
    ],"TotalRecordCount":4}"""

    private fun sweep(noMatch: Boolean, collectionType: String): List<String> = runBlocking {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing { get("/Items") { call.respondText(items("/media/n"), ContentType.Application.Json) } }
        }.also { it.start(wait = false) }
        try {
            val port = server.engine.resolvedConnectors().first().port
            val config = ConfigStore("$dir/config.toml")
            config.update(AppConfig(
                apiKeys = ApiKeys(jellyfinUrl = "http://127.0.0.1:$port", jellyfinToken = "t"),
                libraries = listOf(LibraryMapping("lib-nm", "Library N", collectionType, "/media/n", "/mnt/n", noMatch = noMatch)),
            ))
            val store = MediaStore(createDatabase("$dir/test.db"), JsTagStore("$dir/tags.json"), config)
            assertNotNull(sweepJellyfinLibrary(config, JellyfinClient(), store)).missingIds.sorted()
        } finally { server.stop(50, 200) }
    }

    @Test
    fun `a kept out library asks for its movies and videos and never for its series`() =
        assertEquals(listOf("m1", "v1"), sweep(noMatch = true, collectionType = "movies"))

    @Test
    fun `a library that is not kept out asks for the series as before and not for a Video`() =
        assertEquals(listOf("m1", "s1"), sweep(noMatch = false, collectionType = "movies"))
}

/** DEB-9433 (DEB-9243 FR-2) — a `Video` event reaches realtime ingest, which hands it to scanItem. */
class VideoWebhookTest {
    @Test
    fun `the webhook ingests a Video and still refuses what it never did`() {
        assertEquals(true, "Video" in dev.jellystructure.server.routes.INGESTED_ITEM_TYPES)
        assertEquals(false, "Season" in dev.jellystructure.server.routes.INGESTED_ITEM_TYPES)
    }
}
