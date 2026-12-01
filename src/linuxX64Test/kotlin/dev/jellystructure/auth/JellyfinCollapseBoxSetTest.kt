package dev.jellystructure.auth

import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-6661 (Phase 175 §5) — every recursive library read tells Jellyfin not to collapse a collection's members into its BoxSet. A Jellyfin that
 * groups films into collections answers a read without the flag with the BoxSet instead of the films, and the scan then reads the films as gone.
 * The fake answers an empty list and records each request; the test is about what is asked.
 */
class JellyfinCollapseBoxSetTest {
    private val seen = AtomicReference(listOf<String>())
    private val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/Items") {
                val uri = call.request.uri
                while (true) { val b = seen.value; if (seen.compareAndSet(b, b + uri)) break }
                call.respondText("""{"Items":[],"TotalRecordCount":0,"StartIndex":0}""", ContentType.Application.Json)
            }
        }
    }.also { it.start(wait = false) }
    private val base = "http://127.0.0.1:${runBlocking { server.engine.resolvedConnectors().first().port }}"
    private val client = JellyfinClient()

    @AfterTest fun tearDown() { server.stop(0, 0) }

    private fun only(): String = seen.value.also { assertEquals(1, it.size, "one request: $it") }.single()

    private fun assertFlag(name: String, read: suspend () -> Unit) = runBlocking {
        seen.value = emptyList()
        read()
        val uri = only()
        assertTrue("CollapseBoxSetItems=false" in uri, "$name sends CollapseBoxSetItems=false: $uri")
    }

    @Test fun `getItems`() = assertFlag("getItems") { client.getItems(base, "k") }
    @Test fun `getItemsByParent`() = assertFlag("getItemsByParent") { client.getItemsByParent(base, "k", "lib-1") }
    @Test fun `getAllLibraryItemIds`() = assertFlag("getAllLibraryItemIds") { client.getAllLibraryItemIds(base, "k") }
    @Test fun `findRecentItemByPath`() = assertFlag("findRecentItemByPath") { client.findRecentItemByPath(base, "k", "/x/y.mkv") }
    @Test fun `itemsOfLibrary`() = assertFlag("itemsOfLibrary") { client.itemsOfLibrary(base, "k", "lib-1") }
    @Test fun `itemIdsByTag`() = assertFlag("itemIdsByTag") { client.getItemIdsByTag(base, "k", "some-tag") }
    @Test fun `getRecentlyTouched`() = assertFlag("getRecentlyTouched") { client.getRecentlyTouched(base, "k", "user-1", 0L) }
}
