package dev.jellystructure.server

import dev.jellystructure.log.Logger
import dev.jellystructure.io.FileIo
import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.path
import io.ktor.server.response.cacheControl
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2) — one file of the screen build. `sha256` is lower-case hex. */
@Serializable
data class ScreenBuildFile(val path: String, val size: Long, val sha256: String)

/**
 * The manifest `GET /screen/manifest.json` answers. The image build writes the file list and `loader_min` into `<dir>/manifest.json`
 * (`:ravilo-screen:syncScreenServerBuild`); `version` is the running server's own, added here, because the image's version is
 * only known at runtime (publish.yml's BUILD_VERSION is declared after every compile layer so a release build stays a cache hit).
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ScreenBuildManifest(
    val version: String,
    @SerialName("loader_min") val loaderMin: Int,
    val files: List<ScreenBuildFile>,
)

@Serializable
private data class ScreenBuildManifestOnDisk(@SerialName("loader_min") val loaderMin: Int, val files: List<ScreenBuildFile>)

/** The `/screen/{...}` header every answer carries; a captive portal's 200 never has it. Its value is [SCREEN_BUILD_HEADER_VALUE]. */
internal const val SCREEN_BUILD_HEADER_VALUE = "build"

/** What a `/screen/<version>/<path>` URL may name: exactly the manifest's files, and nothing else under the directory. */
class ScreenBuild private constructor(val manifest: ScreenBuildManifest, private val dir: String) {
    private val json = Json { encodeDefaults = true }
    val manifestBytes: ByteArray = json.encodeToString(ScreenBuildManifest.serializer(), manifest).encodeToByteArray()
    private val listed = manifest.files.map { it.path }.toSet()

    fun file(path: String): ByteArray? = if (path in listed) FileIo.readBytes(Path("$dir/$path")) else null

    companion object {
        /** Null when [dir] holds no readable manifest or a listed file is missing or the wrong size: the route then answers 404, as an older server does. */
        fun load(dir: String, version: String): ScreenBuild? {
            val manifestPath = Path("$dir/manifest.json")
            if (!SystemFileSystem.exists(manifestPath)) return null
            val onDisk = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString(ScreenBuildManifestOnDisk.serializer(), FileIo.readText(manifestPath)) }
                .getOrElse { Logger.warnNow("screen build: manifest.json unreadable (${it.message?.take(120)}); /screen answers 404", "screen", inActivity = false); return null }
            if (onDisk.files.isEmpty()) return null
            for (file in onDisk.files) {
                val safe = file.path.isNotEmpty() && !file.path.startsWith("/") && ".." !in file.path && '\\' !in file.path
                val target = Path("$dir/${file.path}")
                val ok = safe && SystemFileSystem.exists(target) && SystemFileSystem.metadataOrNull(target)?.size == file.size
                if (!ok) {
                    Logger.warnNow("screen build: '${file.path}' is missing or not ${file.size} bytes; /screen answers 404", "screen", inActivity = false)
                    return null
                }
            }
            return ScreenBuild(ScreenBuildManifest(version, onDisk.loaderMin, onDisk.files), dir)
        }
    }
}

/**
 * DEB-9214 (FR-2) — the server's own Samsung screen build, served like the receiver under `/cast/`: public, no device token, `X-Ravilo-Screen: build`
 * on every answer (404s too).
 *  - `GET /screen/manifest.json` — the manifest, never cached.
 *  - `GET /screen/<version>/<path>` — a file the manifest lists, under the manifest's own version only, with a year's `max-age`
 *    (the URL names the version, so the bytes under it never change).
 * Without a build ([build] null) every `/screen/{...}` answers 404, which is all an older server's missing route says to the loader.
 * CORS is `screenBuildPolicy` (CorsPolicy.kt): `null` and `file://` are admitted, `GET` only, no credentials.
 */
internal fun Route.screenBuildRoutes(build: ScreenBuild?) {
    get("/screen/{...}") {
        call.response.headers.append(SCREEN_BUILD_HEADER, SCREEN_BUILD_HEADER_VALUE)
        val rel = call.request.path().removePrefix("/screen/")
        if (build == null) { call.respond(HttpStatusCode.NotFound); return@get }
        if (rel == "manifest.json") {
            call.response.cacheControl(CacheControl.NoCache(null))
            call.respondBytes(build.manifestBytes, ContentType.Application.Json)
            return@get
        }
        val version = rel.substringBefore('/')
        val path = rel.substringAfter('/', "")
        val bytes = if (version == build.manifest.version) build.file(path) else null
        if (bytes == null) { call.respond(HttpStatusCode.NotFound); return@get }
        call.response.headers.append(io.ktor.http.HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
        call.respondBytes(bytes, contentTypeFor(path))
    }
}
