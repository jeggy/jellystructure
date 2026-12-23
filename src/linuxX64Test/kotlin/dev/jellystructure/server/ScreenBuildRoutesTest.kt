package dev.jellystructure.server

import dev.jellystructure.auth.sha256Hex
import dev.jellystructure.io.FileIo
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2) — the server's own Samsung screen build at `/screen/{...}`: the manifest, the
 * versioned files, the header, the cache rules, and the amended CORS rule (`null` and `file://` admitted, GET only, no credentials).
 * Wired as Server.kt wires it: `installCorsPolicies` then `screenBuildRoutes`, in one routing block.
 */
class ScreenBuildRoutesTest {
    private val devOrigin = "localhost:8080"
    private val dir = "/tmp/jellystructure-test-screen-${getpid()}"
    private val version = "1.84-0-gabcdef012"
    private val js = "console.log('screen');\n"
    /** DEB-10369 — what the server serves for the bundle: its own version written in front, so the build reports it and not `dev`. */
    private val servedJs = "window.__RAVILO_VERSION__=\"$version\";\n$js"
    private val html = "<!doctype html><title>Ravilo</title>\n"

    @AfterTest fun tearDown() {
        runCatching { SystemFileSystem.list(Path(dir)).forEach { SystemFileSystem.delete(it) } }
        runCatching { SystemFileSystem.delete(Path(dir)) }
    }

    /** The five files and a manifest.json as `syncScreenServerBuild` writes them (no `version`; the server adds its own). */
    private fun writeBuild(loaderMin: Int = 1, mutate: (MutableMap<String, String>) -> Unit = {}): ScreenBuild? {
        SystemFileSystem.createDirectories(Path(dir))
        val files = mutableMapOf(
            "index.html" to html, "screen.css" to "body{}\n", "ravilo-screen.js" to js,
            "abort-polyfill.js" to "// abort\n", "regexp-u-shim.js" to "// u\n",
        )
        mutate(files)
        for ((name, text) in files) FileIo.writeText(Path("$dir/$name"), text)
        val listed = files.keys.filter { it in listOf("index.html", "screen.css", "ravilo-screen.js", "abort-polyfill.js", "regexp-u-shim.js") }
            .joinToString(",") { """{"path":"$it","size":${files.getValue(it).encodeToByteArray().size},"sha256":"${"0".repeat(64)}"}""" }
        FileIo.writeText(Path("$dir/manifest.json"), """{"loader_min":$loaderMin,"files":[$listed]}""")
        return ScreenBuild.load(dir, version)
    }

    private fun ApplicationTestBuilder.wired(build: ScreenBuild?) = application {
        routing {
            installCorsPolicies(listOf(devOrigin))
            screenBuildRoutes(build)
        }
    }

    private suspend fun ApplicationTestBuilder.get(path: String, origin: String? = null): HttpResponse =
        client.get(path) { origin?.let { header(HttpHeaders.Origin, it) } }

    @Test
    fun `the manifest answers the running version and loader_min and every file with its size`() = testApplication {
        wired(writeBuild(loaderMin = 3))
        val r = get("/screen/manifest.json")
        assertEquals(200, r.status.value)
        assertEquals("build", r.headers["X-Ravilo-Screen"])
        assertTrue("no-cache" in r.headers[HttpHeaders.CacheControl].orEmpty(), r.headers[HttpHeaders.CacheControl])
        val body = Json.parseToJsonElement(r.bodyAsText()).jsonObject
        assertEquals(version, body.getValue("version").jsonPrimitive.content)
        assertEquals(3, body.getValue("loader_min").jsonPrimitive.int)
        val files = body.getValue("files").jsonArray.map { it.jsonObject }
        assertEquals(listOf("index.html", "screen.css", "ravilo-screen.js", "abort-polyfill.js", "regexp-u-shim.js"), files.map { it.getValue("path").jsonPrimitive.content })
        val bundle = files.single { it.getValue("path").jsonPrimitive.content == "ravilo-screen.js" }
        assertEquals(servedJs.encodeToByteArray().size, bundle.getValue("size").jsonPrimitive.int)
        assertEquals(sha256Hex(servedJs), bundle.getValue("sha256").jsonPrimitive.content)
        val css = files.single { it.getValue("path").jsonPrimitive.content == "screen.css" }
        assertEquals("body{}\n".encodeToByteArray().size, css.getValue("size").jsonPrimitive.int)
    }

    @Test
    fun `a versioned file carries the header and a long max-age and its own bytes`() = testApplication {
        wired(writeBuild())
        val r = get("/screen/$version/ravilo-screen.js")
        assertEquals(200, r.status.value)
        assertEquals("build", r.headers["X-Ravilo-Screen"])
        assertEquals(servedJs, r.bodyAsText())
        val cache = r.headers[HttpHeaders.CacheControl].orEmpty()
        assertTrue("max-age=31536000" in cache, cache)
        assertTrue(r.headers[HttpHeaders.ContentType].orEmpty().startsWith("application/javascript") || r.headers[HttpHeaders.ContentType].orEmpty().startsWith("text/javascript"))
        assertEquals(html, get("/screen/$version/index.html").bodyAsText())
    }

    @Test
    fun `the served bundle begins with the server's version and no other file is touched`() = testApplication {
        wired(writeBuild())
        val body = get("/screen/$version/ravilo-screen.js").bodyAsText()
        assertTrue(body.startsWith("window.__RAVILO_VERSION__=\"$version\";\n"), body)
        assertTrue(body.endsWith(js), body)
        assertEquals(html, get("/screen/$version/index.html").bodyAsText())
        assertEquals("body{}\n", get("/screen/$version/screen.css").bodyAsText())
    }

    @Test
    fun `another version or an unlisted file or a traversal is a 404 and still carries the header`() = testApplication {
        wired(writeBuild { it["secret.txt"] = "not in the manifest" })
        for (path in listOf("/screen/1.0/ravilo-screen.js", "/screen/$version/secret.txt", "/screen/$version/", "/screen/$version", "/screen/", "/screen/$version/../manifest.json", "/screen/$version/fonts/sora.woff2")) {
            val r = get(path)
            assertEquals(404, r.status.value, path)
            assertEquals("build", r.headers["X-Ravilo-Screen"], path)
        }
    }

    @Test
    fun `without a build every screen path is a 404`() = testApplication {
        wired(null)
        for (path in listOf("/screen/manifest.json", "/screen/$version/ravilo-screen.js")) assertEquals(404, get(path).status.value, path)
    }

    @Test
    fun `a manifest naming a missing or short file loads nothing`() {
        writeBuild()
        FileIo.writeText(Path("$dir/screen.css"), "body{} /* edited after the manifest was written */\n")
        assertNull(ScreenBuild.load(dir, version))
        SystemFileSystem.delete(Path("$dir/screen.css"))
        assertNull(ScreenBuild.load(dir, version))
        assertNull(ScreenBuild.load("$dir-nonexistent", version))
    }

    @Test
    fun `a manifest that names a path outside its directory loads nothing`() {
        SystemFileSystem.createDirectories(Path(dir))
        FileIo.writeText(Path("$dir/manifest.json"), """{"loader_min":1,"files":[{"path":"../etc","size":1,"sha256":"00"}]}""")
        assertNull(ScreenBuild.load(dir, version))
    }

    @Test
    fun `a packaged widget's null and file origins are admitted on the manifest and the files and the header is exposed`() = testApplication {
        wired(writeBuild())
        for (origin in listOf("null", TIZEN_WIDGET_ORIGIN)) {
            for (path in listOf("/screen/manifest.json", "/screen/$version/ravilo-screen.js")) {
                val r = get(path, origin)
                assertEquals(200, r.status.value, "$origin $path")
                assertEquals(origin, r.headers[HttpHeaders.AccessControlAllowOrigin], "$origin $path")
                assertNull(r.headers[HttpHeaders.AccessControlAllowCredentials], "no credentials: $origin $path")
                assertTrue("X-Ravilo-Screen".lowercase() in r.headers[HttpHeaders.AccessControlExposeHeaders].orEmpty().lowercase(), "the loader reads the header: $origin $path")
                assertEquals("build", r.headers["X-Ravilo-Screen"], "$origin $path")
            }
        }
    }

    @Test
    fun `a foreign origin is refused and a preflight for a method that changes state is too`() = testApplication {
        wired(writeBuild())
        for (origin in listOf("https://evil.example.com", "file://evil")) {
            val r = get("/screen/manifest.json", origin)
            assertEquals(403, r.status.value, origin)
            assertNull(r.headers[HttpHeaders.AccessControlAllowOrigin], origin)
        }
        // Ktor lets the simple methods through whatever is configured; the route is GET-only, and a preflight for anything that changes state is refused.
        suspend fun preflight(method: String) = client.options("/screen/manifest.json") {
            header(HttpHeaders.Origin, "null"); header(HttpHeaders.AccessControlRequestMethod, method)
        }
        assertEquals(200, preflight("GET").status.value)
        for (method in listOf("PUT", "DELETE", "PATCH")) assertEquals(403, preflight(method).status.value, method)
        assertEquals(200, get("/screen/manifest.json").status.value)   // no Origin: not a cross-origin request
    }

    @Test
    fun `the refusal origin test agrees with the installed policy on the screen route`() = testApplication {
        wired(writeBuild())
        for (path in listOf("/screen/manifest.json", "/screen/$version/index.html")) {
            for (origin in listOf("null", TIZEN_WIDGET_ORIGIN, "file://evil", "https://evil.example.com", "http://$devOrigin")) {
                assertEquals(get(path, origin).headers[HttpHeaders.AccessControlAllowOrigin], admittedCorsOrigin(path, origin, listOf(devOrigin)), "$origin $path")
            }
        }
        assertNotNull(admittedCorsOrigin("/screen/manifest.json", "null", emptyList()))
    }
}
