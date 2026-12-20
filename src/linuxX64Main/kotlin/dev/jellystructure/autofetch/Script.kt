package dev.jellystructure.autofetch

import dev.jellystructure.log.Logger
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * DEB-8875 (DEB-8850, FR-17.4) — a `script` recipe part, run by the engine in the sandbox. What the engine needs of one: the listing part's items, and the media
 * part's one file (or manifest URL) for one item. Everything after it (the proof, the file checks, the language tag, placement, retention) is the engine's.
 */
sealed class ScriptListing {
    /** [skipped] is the lines that were not a JSON object. */
    data class Items(val items: List<ListedItem>, val skipped: Int = 0) : ScriptListing()
    /** [reason] is the server's own sentence; what the program printed went to the log. [stderr] is its last 4 kB, scrubbed, for the model's correction (DEB-9474, FR-17.13). */
    data class Failed(val reason: String, val stderr: String = "") : ScriptListing()
}

sealed class ScriptMedia {
    /** One file, now on this host at [path]. */
    data class File(val path: String) : ScriptMedia()
    data class Manifest(val url: String) : ScriptMedia()
    data class Failed(val reason: String, val drm: Boolean = false, val stderr: String? = null) : ScriptMedia()
}

/**
 * DEB-8876 (FR-17.6) — what a script run is given besides its recipe, carried in the coroutine context so every [ScriptHost] sees it: the site's session as a
 * `cookies.txt` ([cookiesTxt], null when the view is not the engine's signed-in one or none is stored), the values the scrub must know ([secrets]; the
 * proxy adds the header values the run produced), and the lane whose site the script's requests are paced on.
 */
class ScriptRunContext(val cookiesTxt: String?, val secrets: SessionSecrets, val lane: SiteLane?, val sessionNote: String = if (cookiesTxt != null) "session placed" else "no session placed") : AbstractCoroutineContextElement(Key) {
    override fun toString(): String = "ScriptRunContext(session=${cookiesTxt != null})"

    companion object Key : CoroutineContext.Key<ScriptRunContext> {
        /**
         * The context for [lane]'s view: its session for [hosts] (a signed-in view only). The secrets are the caller's own when it is already inside one
         * (an investigation's, which the proxy adds to), else new; the stored session's values are always among them.
         */
        suspend fun of(lane: SiteLane, hosts: Set<String>): ScriptRunContext {
            val secrets = currentCoroutineContext()[ScriptRunContext]?.secrets ?: SessionSecrets()
            secrets.addAll(lane.sessionValues())
            return ScriptRunContext(lane.cookiesFile(hosts), secrets, lane, lane.fileNote(hosts))
        }
    }
}

interface ScriptHost {
    /** Runs [command] as the recipe's listing part in [workspace]; [pageUrl] resolves a relative link. */
    suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String): ScriptListing

    /** Runs [command] with [item] and a staging path; a file it leaves is pulled to [dest] and checked for encryption markers. */
    suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia
}

/** The production [ScriptHost]: the files written into the workspace, the install steps run once for that content, then the part's command. */
class ScriptRunner(private val sandbox: Sandbox, private val proxy: SandboxProxy? = null, private val lanes: SiteLanes? = null) : ScriptHost {
    companion object {
        /** The most a listing may print: the engine reads it back in pieces, so the sandbox's 30 kB tail never cuts it. */
        const val MAX_LISTING_BYTES = 500_000
        /** DEB-9474 (FR-17.13) — how much of a failed script part's stderr the model reads. */
        const val STDERR_BYTES = 4_096
        private const val PIECE_BYTES = 20_000
        private const val BYTES = "BYTES="
        private const val LAST = "LAST="
        private const val MANIFEST = "MANIFEST "
        private const val STAGING = "staging/media"

        /** FR-17.4 — the listing's JSON line, as the part prints it. `date` is `published`, and `number` is `episode`, when the first is absent. */
        fun itemOf(line: JsonObject, pageUrl: String, order: Int): ListedItem {
            fun s(k: String): String? = (line[k] as? JsonPrimitive)?.takeIf { it.content.isNotBlank() && it.content != "null" }?.content?.trim()
            return ListedItem(
                title = s("title"), link = s("link")?.let { Urls.resolve(pageUrl, it) ?: it }, published = s("published") ?: s("date"),
                description = s("description"), id = s("id"), season = s("season"), episode = s("episode") ?: s("number"),
                duration = s("duration"), image = s("image")?.let { Urls.resolve(pageUrl, it) ?: it }, order = order,
            )
        }

        /** [item] as the media part is handed it. */
        fun itemJson(item: ListedItem): String = buildJsonObject {
            item.id?.let { put("id", it) }; item.title?.let { put("title", it) }; item.link?.let { put("link", it) }; item.published?.let { put("published", it) }
            item.description?.let { put("description", it) }; item.season?.let { put("season", it) }; item.episode?.let { put("episode", it) }
            item.duration?.let { put("duration", it) }; item.image?.let { put("image", it) }
        }.toString()

        /** The fingerprint the install marker is named by: the files and steps, so a changed script sets its tools up again. */
        fun fingerprint(script: ScriptSpec): String {
            var h = -0x340d631b7bdddcdbL
            fun mix(t: String) { for (b in t.encodeToByteArray()) { h = h xor (b.toLong() and 0xff); h *= 0x100000001b3L }; h = h xor 0x1f; h *= 0x100000001b3L }
            script.files.forEach { mix(it.path); mix(it.text) }
            script.install.forEach { mix(it) }
            return h.toULong().toString(16)
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun list(workspace: String, script: ScriptSpec, command: String, pageUrl: String): ScriptListing {
        prepare(workspace, script)?.let { return ScriptListing.Failed(it) }
        val ctx = currentCoroutineContext()[ScriptRunContext]
        val r = running(ctx) { exec(ctx, workspace, "{\n$command\n} > .list.jsonl 2> .list.err; ec=\$?; echo \"$BYTES\$(wc -c < .list.jsonl)\"; exit \$ec", Sandbox.DEFAULT_TIMEOUT_SEC, "listing") }
        if (r.timedOut || r.exit == null) return ScriptListing.Failed("The listing script stopped at its ${Sandbox.DEFAULT_TIMEOUT_SEC / 60}-minute limit.", logStderr(workspace, "listing", r.exit))
        if (r.exit != 0) return ScriptListing.Failed("The listing script exited with ${r.exit}.", logStderr(workspace, "listing", r.exit))
        val size = r.output.lineSequence().lastOrNull { it.startsWith(BYTES) }?.removePrefix(BYTES)?.trim()?.toIntOrNull()
            ?: return ScriptListing.Failed("The listing script's output could not be read.")
        if (size > MAX_LISTING_BYTES) return ScriptListing.Failed("The listing script printed ${size / 1000} kB; ${MAX_LISTING_BYTES / 1000} kB is the most the engine reads.")
        val bytes = ArrayList<Byte>(size)
        var off = 0
        while (off < size) {
            val piece = sandbox.shell(workspace, "tail -c +${off + 1} .list.jsonl | head -c $PIECE_BYTES | base64 -w0", 60)
            val chunk = runCatching { Base64.decode(piece.output.trim()) }.getOrNull()
            if (piece.exit != 0 || chunk == null || chunk.isEmpty()) return ScriptListing.Failed("The listing script's output could not be read.")
            for (b in chunk) bytes += b
            off += chunk.size
        }
        val items = ArrayList<ListedItem>()
        var skipped = 0
        for (line in bytes.toByteArray().decodeToString().lineSequence()) {
            if (line.isBlank()) continue
            val obj = runCatching { json.parseToJsonElement(line.trim()).jsonObject }.getOrNull()
            if (obj == null) { skipped++; continue }
            items += itemOf(obj, pageUrl, items.size)
        }
        return ScriptListing.Items(items, skipped)
    }

    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun media(workspace: String, script: ScriptSpec, command: String, item: ListedItem, dest: String): ScriptMedia {
        prepare(workspace, script)?.let { return ScriptMedia.Failed(it) }
        sandbox.writeFile(workspace, ".item.json", itemJson(item))?.let { return ScriptMedia.Failed("The item could not be handed to the script: $it") }
        val ctx = currentCoroutineContext()[ScriptRunContext]
        val r = running(ctx) {
            exec(
                ctx, workspace,
                "rm -rf staging .media.out .media.err; mkdir -p staging; { $command .item.json $STAGING ; } > .media.out 2> .media.err; ec=\$?; " +
                    "echo \"$LAST\$(grep -v '^[[:space:]]*\$' .media.out | tail -n 1 | head -c 2000 | base64 -w0)\"; exit \$ec",
                Sandbox.MAX_TIMEOUT_SEC, "media",
            )
        }
        if (r.timedOut || r.exit == null) return ScriptMedia.Failed("The media script stopped at its ${Sandbox.MAX_TIMEOUT_SEC / 60}-minute limit.", stderr = logStderr(workspace, "media", r.exit, ".media.err"))
        if (r.exit != 0) return ScriptMedia.Failed("The media script exited with ${r.exit}.", stderr = logStderr(workspace, "media", r.exit, ".media.err"))
        val last = r.output.lineSequence().lastOrNull { it.startsWith(LAST) }?.removePrefix(LAST)?.trim()
            ?.let { runCatching { Base64.decode(it).decodeToString().trim() }.getOrNull() }.orEmpty()
        if (last.startsWith(MANIFEST)) {
            val url = last.removePrefix(MANIFEST).trim()
            if (Urls.host(url) == null) return ScriptMedia.Failed("The media script printed a manifest that is not an http address.")
            return ScriptMedia.Manifest(url)
        }
        val why = sandbox.pull(workspace, STAGING, dest)
        runCatching { sandbox.shell(workspace, "rm -rf staging", 30) }
        if (why != null) {
            return if (why.startsWith("the script left no file")) ScriptMedia.Failed("The media script left no file and printed no manifest.", stderr = logStderr(workspace, "media", r.exit, ".media.err"))
            else ScriptMedia.Failed("The file could not leave the sandbox: $why")
        }
        // DRM is read from the produced file, whatever the script printed (FR-3.3, FR-17.4).
        if (EncryptionMarkers.isEncrypted(dest)) {
            runCatching { SystemFileSystem.delete(Path(dest), mustExist = false) }
            return ScriptMedia.Failed(RecipeRefusal.DRM, drm = true)
        }
        return ScriptMedia.File(dest)
    }

    /** The part's own command: with the site's session at [Sandbox.SESSION_PATH] for this command alone when [ctx] has one. */
    private suspend fun exec(ctx: ScriptRunContext?, workspace: String, command: String, timeoutSec: Int, part: String): ExecResult {
        val session = ctx?.cookiesTxt
        // DEB-9293 (FR-17.12) — whether the program is given the session is in the log, with the exit it came back with.
        val note = ctx?.sessionNote ?: "no session placed (this run has none)"
        val r = if (session != null) sandbox.shellWithSession(workspace, command, timeoutSec, session) else sandbox.shell(workspace, command, timeoutSec)
        SessionLog.line("the $part script in $workspace ran · $note · ${if (r.timedOut) "timed out" else "exit ${r.exit}"}")
        return r
    }

    /**
     * DEB-8876 (FR-17.3, FR-17.6) — the script's requests need the proxy open: a run, or a proof outside an investigation, borrows it while it is free
     * (an investigation that holds it has these requests counted on its own cap). With the session placed, the proxy reads the run's request headers for
     * values the scrub must know.
     */
    private suspend fun <T> running(ctx: ScriptRunContext?, block: suspend () -> T): T {
        val p = proxy
        val lane = ctx?.lane
        var lease: SandboxAccess? = null
        if (p != null && lanes != null && lane != null) {
            val a = SandboxAccess(lanes, lane.ignoreRobots, { true }, {}, onSecret = { ctx.secrets.add(it) })
            if (p.lend(a)) lease = a
        }
        val capture = p != null && ctx?.cookiesTxt != null
        if (capture) p!!.capture(true)
        try { return block() } finally {
            if (capture) p!!.capture(false)
            lease?.let { p!!.release(it) }
        }
    }

    /** [text] as the log may hold it: the program's output, scrubbed of the e-mail, token and session values it may carry (FR-17.6, FR-17.10). */
    private suspend fun scrubbed(text: String): String = SandboxScrub.scrub(text, currentCoroutineContext()[ScriptRunContext]?.secrets?.all().orEmpty())

    /** The files written, then the install steps once for this content: a marker file in the workspace says they ran. Null when ready, else why not. */
    private suspend fun prepare(workspace: String, script: ScriptSpec): String? {
        for (f in script.files) {
            val rel = SandboxPaths.relative(f.path).first ?: return "The script's file '${f.path.take(60)}' has a path the workspace refuses."
            sandbox.writeFile(workspace, rel, f.text)?.let { return "The script could not be written into the workspace: $it" }
        }
        if (script.install.isEmpty()) return null
        val marker = ".setup-${fingerprint(script)}"
        val r = sandbox.shell(workspace, "if [ ! -f $marker ]; then set -e\n${script.install.joinToString("\n")}\ntouch $marker\nfi", Sandbox.MAX_TIMEOUT_SEC)
        if (r.timedOut || r.exit == null) return "The script's install steps stopped at their ${Sandbox.MAX_TIMEOUT_SEC / 60}-minute limit."
        if (r.exit != 0) {
            Logger.info("auto-fetch: a script's install step in $workspace exited ${r.exit}: ${scrubbed(r.output).takeLast(1_500)}", "autofetch", inActivity = false)
            return "The script's install steps exited with ${r.exit}."
        }
        return null
    }

    /**
     * What a script part wrote to stderr goes to the autofetch log, scrubbed, and never to the screen (FR-17.7). DEB-9474 (FR-17.13) — the last [STDERR_BYTES] of it
     * is also what the model reads in its correction, scrubbed as FR-17.6 says; the log keeps the last 1500 of that.
     */
    private suspend fun logStderr(workspace: String, part: String, exit: Int?, file: String = ".list.err"): String {
        val tail = runCatching { sandbox.shell(workspace, "tail -c $STDERR_BYTES $file", 30).output }.getOrDefault("")
        val text = scrubbed(tail).trim()
        Logger.info("auto-fetch: the $part script in $workspace exited $exit: ${text.takeLast(1_500)}", "autofetch", inActivity = false)
        return text
    }
}

/**
 * DEB-8875 (FR-17.4, FR-3.3) — the produced file's encryption markers. An ISO base-media file (MP4, fragmented or not) carries them in its `moov` or
 * `moof` boxes (`pssh`, an `encv`/`enca` sample entry, a `tenc` box, a `cenc`/`cbcs` scheme) or as a top-level `pssh`. Anything else is read as not encrypted:
 * the engine's own checks (ffprobe, the language tag, a duration) refuse a file it cannot play.
 */
object EncryptionMarkers {
    private const val MAX_BOX_BYTES = 16 * 1024 * 1024
    private val MARKERS = listOf("pssh", "encv", "enca", "tenc", "cenc", "cbcs", "cbc1", "cens").map { it.encodeToByteArray() }

    fun isEncrypted(path: String): Boolean = runCatching { scan(path) }.getOrDefault(false)

    fun hasMarker(bytes: ByteArray): Boolean = MARKERS.any { m -> indexOf(bytes, m) >= 0 }

    private fun indexOf(h: ByteArray, n: ByteArray): Int {
        outer@ for (i in 0..h.size - n.size) {
            for (j in n.indices) if (h[i + j] != n[j]) continue@outer
            return i
        }
        return -1
    }

    private fun scan(path: String): Boolean {
        SystemFileSystem.source(Path(path)).buffered().use { src ->
            var boxes = 0
            while (boxes++ < 4_096 && !src.exhausted()) {
                val size32 = src.readInt().toLong() and 0xffffffffL
                val type = src.readByteArray(4).decodeToString()
                var header = 8L
                val size = when (size32) {
                    1L -> { header = 16; src.readLong() }
                    0L -> return false // the last box runs to the end of the file, and it is not one that holds markers
                    else -> size32
                }
                val body = size - header
                if (body < 0) return false
                when (type) {
                    "pssh" -> return true
                    "moov", "moof" -> {
                        if (body > MAX_BOX_BYTES) return false
                        if (hasMarker(src.readByteArray(body.toInt()))) return true
                    }
                    else -> src.skip(body)
                }
            }
        }
        return false
    }
}

object ScriptManifest {
    /** What a manifest URL a script printed is: `dash` when its path ends `.mpd`, else the recipe's `script_kind` (`hls` by default). */
    fun kind(url: String, recipe: Recipe): String = if (url.substringBefore('?').substringBefore('#').endsWith(".mpd", true)) "dash" else recipe.media.scriptKind
}
