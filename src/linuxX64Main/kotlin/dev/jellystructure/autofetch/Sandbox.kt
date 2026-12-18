package dev.jellystructure.autofetch

import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.UnixSocketAddress
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.io.buffered
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * DEB-8874 (DEB-8850, FR-17.1, FR-17.2) — the investigation's own container, as the backend sees it: commands run in a workspace, files are written
 * into it, and it is cleared at the end. The sandbox itself (`docker/autofetch-sandbox/`) is the other half; this is the port the tools call.
 */
data class ExecResult(
    /** The command's exit code; null when it was stopped at its time limit. */
    val exit: Int?,
    /** The last [Sandbox.OUTPUT_BYTES] bytes of what it printed, stdout and stderr together. */
    val output: String,
    val timedOut: Boolean = false,
)

interface Sandbox {
    /** Runs [command] in [workspace] for at most [timeoutSec] seconds. Throws [SandboxUnavailable] when the sandbox cannot be reached. */
    suspend fun shell(workspace: String, command: String, timeoutSec: Int): ExecResult

    /**
     * DEB-8876 (FR-17.6) — as [shell], with the site's session ([cookiesTxt], a Netscape file) at [SESSION_PATH] for this command alone: the sandbox writes it
     * just before the command and removes it just after, under the same lock, so no command of the model's can run while it exists. An implementation that
     * cannot place a file runs the command **without** the session.
     */
    suspend fun shellWithSession(workspace: String, command: String, timeoutSec: Int, cookiesTxt: String): ExecResult = shell(workspace, command, timeoutSec)

    /** Writes [text] at [path] inside [workspace]. Null when it was written, else why it was not. */
    suspend fun writeFile(workspace: String, path: String, text: String): String?

    /** Removes [workspace] and everything in it. */
    suspend fun clean(workspace: String)

    /**
     * DEB-8875 (FR-17.4) — copies the file at [path] in [workspace] to [dest] on this host, up to [PULL_BYTES]: the one way a media file a script wrote
     * leaves the sandbox, which has no mount into the library. Null when it was copied, else why not. Throws [SandboxUnavailable] when it cannot be reached.
     */
    suspend fun pull(workspace: String, path: String, dest: String): String? = "this sandbox cannot hand a file back"

    companion object {
        /** FR-17.2 — a command's answer is the exit code and the last 30 kB of its output. */
        const val OUTPUT_BYTES = 30_000
        /** FR-17.1 — a command stops after 5 minutes unless it asks for up to 30. */
        const val DEFAULT_TIMEOUT_SEC = 300
        const val MAX_TIMEOUT_SEC = 1800
        /** FR-17.1 — a whole investigation stops after 45 minutes of wall-clock time. */
        const val INVESTIGATION_LIMIT_SEC = 45 * 60L
        /** FR-17.4 — a file the model writes is at most 200 kB (the recipe's whole script budget). */
        /** FR-17.6 — where a script run finds the site's session, when it has one. It exists for that run only. */
        const val SESSION_PATH = "/tmp/session/cookies.txt"
        const val MAX_FILE_BYTES = 200_000
        const val MAX_COMMAND_CHARS = 20_000
        /** FR-17.4 — the most one pulled media file may be: the workspace's own 2 GB cap. */
        const val PULL_BYTES = 2L * 1024 * 1024 * 1024

        fun timeout(asked: Int?): Int = (asked ?: DEFAULT_TIMEOUT_SEC).coerceIn(1, MAX_TIMEOUT_SEC)
    }
}

class SandboxUnavailable(message: String) : Exception(message)

object SandboxPaths {
    /** A workspace is named by its investigation, never by the model. */
    /** DEB-8875 (FR-17.1) — each fetcher has a workspace of its own, which holds its script and what the script installed. */
    fun fetcherWorkspace(fetcherId: String): String = "fetcher-" + fetcherId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64)

    fun workspace(investigationId: String): String = "inv-" + investigationId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64)

    /** [path] as the workspace-relative path the sandbox will write, or the reason it is refused. */
    fun relative(path: String): Pair<String?, String?> {
        val p = path.trim().removePrefix("./")
        return when {
            p.isEmpty() -> null to "write_file needs a path"
            p.length > 200 -> null to "That path is longer than 200 characters"
            p.startsWith("/") || p.startsWith("~") -> null to "write_file writes inside the workspace only: give a relative path, such as script.py"
            p.any { it == '\u0000' || it == '\\' || it.code < 32 } -> null to "That path has a character a path may not have"
            p.split('/').any { it == ".." || it.isEmpty() } -> null to "A path may not hold .. or an empty part"
            else -> p to null
        }
    }
}

/** The production [Sandbox]: JSON over HTTP on `<sandbox_dir>/exec.sock`, which the sandbox's `sandboxd` serves. */
class UnixSandbox(private val socketPath: String) : Sandbox {
    private val json = Json { ignoreUnknownKeys = true }
    private val selector by lazy { SelectorManager(Dispatchers.Default) }

    override suspend fun shell(workspace: String, command: String, timeoutSec: Int): ExecResult = exec(workspace, command, timeoutSec, null)

    override suspend fun shellWithSession(workspace: String, command: String, timeoutSec: Int, cookiesTxt: String): ExecResult = exec(workspace, command, timeoutSec, cookiesTxt)

    private suspend fun exec(workspace: String, command: String, timeoutSec: Int, session: String?): ExecResult {
        val answer = post("/exec", buildJsonObject { put("workspace", workspace); put("command", command); put("timeout", timeoutSec); if (session != null) put("session", session) }, (timeoutSec + 30) * 1000L)
        return ExecResult(
            exit = answer["exit"]?.jsonPrimitive?.intOrNull,
            output = answer["output"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            timedOut = answer["timed_out"]?.jsonPrimitive?.booleanOrNull == true,
        )
    }

    override suspend fun writeFile(workspace: String, path: String, text: String): String? {
        val answer = post("/write", buildJsonObject { put("workspace", workspace); put("path", path); put("text", text) }, 30_000L)
        return answer["error"]?.jsonPrimitive?.contentOrNull
    }

    override suspend fun clean(workspace: String) {
        try { post("/clean", buildJsonObject { put("workspace", workspace) }, 60_000L) } catch (e: SandboxUnavailable) { /* nothing to clear if it is not there */ }
    }

    override suspend fun pull(workspace: String, path: String, dest: String): String? {
        val bytes = buildJsonObject { put("workspace", workspace); put("path", path) }.toString().encodeToByteArray()
        try {
            return withTimeout(PULL_TIMEOUT_MS) {
                val socket = aSocket(selector).tcp().connect(UnixSocketAddress(socketPath))
                try {
                    val out = socket.openWriteChannel(autoFlush = false)
                    val input = socket.openReadChannel()
                    Wire.writeHead(out, "POST /pull HTTP/1.1", listOf("Host" to "sandbox", "Content-Type" to "application/json", "Content-Length" to bytes.size.toString(), "Connection" to "close"))
                    out.writeFully(bytes, 0, bytes.size)
                    out.flush()
                    val head = Wire.readHead(input) ?: throw SandboxUnavailable("the sandbox closed the connection without an answer")
                    val status = head.first.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                    val length = head.header("Content-Length")?.toLongOrNull() ?: throw SandboxUnavailable("the sandbox answered without a length")
                    if (status != 200) {
                        val text = Wire.readBody(input, length.coerceIn(0, 100_000).toInt()).decodeToString()
                        return@withTimeout runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "the sandbox answered $status"
                    }
                    if (length > Sandbox.PULL_BYTES) return@withTimeout "the file is ${length / (1024 * 1024)} MB; ${Sandbox.PULL_BYTES / (1024 * 1024)} MB is the most that leaves the sandbox"
                    val sink = kotlinx.io.files.SystemFileSystem.sink(kotlinx.io.files.Path(dest)).buffered()
                    try {
                        val buf = ByteArray(64 * 1024)
                        var left = length
                        while (left > 0) {
                            val n = input.readAvailable(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n < 0) throw SandboxUnavailable("the sandbox closed the connection $left bytes short")
                            if (n > 0) { sink.write(buf, 0, n); left -= n }
                        }
                    } finally {
                        sink.close()
                    }
                    null
                } finally {
                    runCatching { socket.close() }
                }
            }
        } catch (e: SandboxUnavailable) {
            throw e
        } catch (e: CancellationException) {
            if (!currentCoroutineContext().isActive) throw e
            throw SandboxUnavailable(if (e is kotlinx.coroutines.TimeoutCancellationException) "the sandbox did not hand the file over in time" else "the call to the sandbox was cancelled")
        } catch (e: Throwable) {
            throw SandboxUnavailable("the sandbox could not be reached: ${e.message ?: e::class.simpleName}")
        }
    }

    private companion object {
        const val PULL_TIMEOUT_MS = 30 * 60 * 1000L
    }

    private suspend fun post(route: String, body: JsonObject, timeoutMs: Long): JsonObject {
        val bytes = body.toString().encodeToByteArray()
        try {
            return withTimeout(timeoutMs) {
                val socket = aSocket(selector).tcp().connect(UnixSocketAddress(socketPath))
                try {
                    val out = socket.openWriteChannel(autoFlush = false)
                    val input = socket.openReadChannel()
                    Wire.writeHead(out, "POST $route HTTP/1.1", listOf("Host" to "sandbox", "Content-Type" to "application/json", "Content-Length" to bytes.size.toString(), "Connection" to "close"))
                    out.writeFully(bytes, 0, bytes.size)
                    out.flush()
                    val head = Wire.readHead(input) ?: throw SandboxUnavailable("the sandbox closed the connection without an answer")
                    val status = head.first.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                    val length = head.header("Content-Length")?.toIntOrNull() ?: throw SandboxUnavailable("the sandbox answered without a length")
                    val text = Wire.readBody(input, length.coerceIn(0, 4_000_000)).decodeToString()
                    if (status != 200) throw SandboxUnavailable("the sandbox answered $status")
                    json.parseToJsonElement(text).jsonObject
                } finally {
                    runCatching { socket.close() }
                }
            }
        } catch (e: SandboxUnavailable) {
            throw e
        } catch (e: CancellationException) {
            // Only the caller's own cancellation ends the call (310); a timeout, or a cancellation handed across by the engine, is a sandbox that did not answer.
            if (!currentCoroutineContext().isActive) throw e
            throw SandboxUnavailable(if (e is kotlinx.coroutines.TimeoutCancellationException) "the sandbox did not answer in time" else "the call to the sandbox was cancelled")
        } catch (e: Throwable) {
            throw SandboxUnavailable("the sandbox could not be reached: ${e.message ?: e::class.simpleName}")
        }
    }
}
