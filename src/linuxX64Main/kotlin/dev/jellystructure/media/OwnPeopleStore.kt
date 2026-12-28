package dev.jellystructure.media

import dev.jellystructure.auth.constantTimeEquals
import dev.jellystructure.auth.generateSecureToken
import dev.jellystructure.auth.hmacSha256Hex
import dev.jellystructure.io.FileIo
import dev.jellystructure.model.OwnPerson
import dev.jellystructure.model.Person
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.AtomicReference

/** The file on disk. [next] is the id the next person gets: it only ever goes down, so a deleted person's id is never given out again.
 *  [secret] signs the photo URLs (FR-12); it is never put in a response. */
@Serializable
private data class OwnPeopleFile(val next: Int = -1, val secret: String = "", val people: List<OwnPerson> = emptyList())

/**
 * DEB-11111 (DEB-11072 FR-10 to FR-12) — the owner's own people, in `$dataDir/own-people.json` beside `js-tags.json`, and their photos in
 * `$dataDir/artwork/own-people/<id>.jpg`. There is no database table and so no migration. A [filePath] of null keeps everything in memory.
 *
 * Nothing here is ever sent to Jellyfin, an NFO, TMDB or an AI: the only readers are the admin, a home video's own credits and the
 * viewer-facing routes that check who may see a crediting title first (FR-12).
 */
class OwnPeopleStore(
    private val filePath: String? = null,
    private val photoDir: String? = null,
    private val clock: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = AtomicReference(OwnPeopleFile())
    private val photos = HashMap<Int, ByteArray>()   // the in-memory store's photos (no [photoDir])

    fun load() {
        val path = Path(filePath ?: return)
        if (SystemFileSystem.exists(path)) runCatching { state.value = json.decodeFromString<OwnPeopleFile>(FileIo.readText(path)) }
        if (state.value.secret.isBlank()) update { it.copy(secret = generateSecureToken()) }
    }

    fun all(): List<OwnPerson> = state.value.people
    fun get(id: Int): OwnPerson? = state.value.people.firstOrNull { it.id == id }

    /** A new person with the next negative id; null when [name] is blank. */
    fun create(name: String): OwnPerson? {
        val clean = name.trim().takeIf { it.isNotEmpty() } ?: return null
        var made: OwnPerson? = null
        update { s -> OwnPerson(s.next, clean).also { made = it }.let { s.copy(next = s.next - 1, people = s.people + it) } }
        return made
    }

    /** True when [id] exists and [name] is not blank. */
    fun rename(id: Int, name: String): Boolean {
        val clean = name.trim().takeIf { it.isNotEmpty() } ?: return false
        if (get(id) == null) return false
        update { s -> s.copy(people = s.people.map { if (it.id == id) it.copy(name = clean) else it }) }
        return true
    }

    fun delete(id: Int): Boolean {
        if (get(id) == null) return false
        update { s -> s.copy(people = s.people.filterNot { it.id == id }) }
        removeFile(id)
        return true
    }

    /** Stores [jpeg] as the person's photo (the admin has already cropped it to a 512 px square). */
    fun setPhoto(id: Int, jpeg: ByteArray): Boolean {
        if (get(id) == null) return false
        writeFile(id, jpeg)
        update { s -> s.copy(people = s.people.map { if (it.id == id) it.copy(photo = true) else it }) }
        return true
    }

    fun removePhoto(id: Int): Boolean {
        if (get(id) == null) return false
        removeFile(id)
        update { s -> s.copy(people = s.people.map { if (it.id == id) it.copy(photo = false) else it }) }
        return true
    }

    fun photoBytes(id: Int): ByteArray? {
        if (get(id)?.photo != true) return null
        val dir = photoDir ?: return photos[id]
        val path = Path("$dir/$id.jpg")
        return if (SystemFileSystem.exists(path)) FileIo.readBytes(path) else null
    }

    /** The credit a home video holds for [id]: the person's current name, no photo path (the photo is served signed, FR-12). */
    fun credit(id: Int, order: Int): Person? = get(id)?.let { Person(tmdbId = it.id, name = it.name, profilePath = null, order = order, type = "Actor") }

    // ── FR-12 — the signed photo URL ─────────────────────────────────────────────────────────────────────────────────

    /** `/api/tv/image/own-person/<id>?exp=…&sig=…`, valid [VALID_SECONDS] from now; null when [id] has no photo. The caller has already
     *  checked that the viewer can see a title crediting the person. */
    fun signedPhotoUrl(id: Int): String? {
        if (get(id)?.photo != true) return null
        val exp = clock() / 1000 + VALID_SECONDS
        return "/api/tv/image/own-person/$id?exp=$exp&sig=${sign(id, exp)}"
    }

    /** True for a signature this server made for [id], not yet expired. */
    fun verify(id: Int, exp: Long?, sig: String?): Boolean {
        if (exp == null || sig.isNullOrEmpty() || exp <= clock() / 1000) return false
        return constantTimeEquals(sig, sign(id, exp))
    }

    private fun sign(id: Int, exp: Long) = hmacSha256Hex(state.value.secret, "own-person:$id:$exp")

    // ── plumbing ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun update(f: (OwnPeopleFile) -> OwnPeopleFile) {
        while (true) {
            val cur = state.value
            val next = f(cur)
            if (state.compareAndSet(cur, next)) { persist(next); return }
        }
    }

    private fun persist(s: OwnPeopleFile) {
        val target = Path(filePath ?: return)
        val tmp = Path("$filePath.tmp")
        FileIo.writeText(tmp, json.encodeToString(OwnPeopleFile.serializer(), s))
        SystemFileSystem.atomicMove(tmp, target)
    }

    private fun writeFile(id: Int, bytes: ByteArray) {
        val dir = photoDir ?: run { photos[id] = bytes; return }
        SystemFileSystem.createDirectories(Path(dir))
        FileIo.writeBytes(Path("$dir/$id.jpg"), bytes)
    }

    private fun removeFile(id: Int) {
        photos.remove(id)
        val dir = photoDir ?: return
        val path = Path("$dir/$id.jpg")
        if (SystemFileSystem.exists(path)) SystemFileSystem.delete(path)
    }

    companion object {
        const val VALID_SECONDS = 7L * 24 * 60 * 60
    }
}
