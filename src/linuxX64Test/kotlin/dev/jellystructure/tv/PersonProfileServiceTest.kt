package dev.jellystructure.tv

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.concurrent.AtomicInt
import kotlin.concurrent.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-8694 (DEB-8652 FR-3, FR-2.3, FR-2.4) — the person profile over a fake TMDB: the English fallback and `biography_language`, a partial
 * date becoming null, the Wikipedia line removed and nothing else touched, a second read inside seven days not calling TMDB, a TMDB
 * failure served from the kept answer however old, and nothing kept meaning no answer.
 */
class PersonProfileServiceTest {
    private val dir = "/tmp/jellystructure-test-person-profile-${getpid()}"
    private val calls = AtomicReference(listOf<String>())
    private val failing = AtomicInt(0)
    private val now = AtomicReference(1_000_000_000_000L)

    private fun record(entry: String) {
        while (true) {
            val before = calls.value
            if (calls.compareAndSet(before, before + entry)) return
        }
    }

    private fun person(id: String, bio: String, birthday: String = "1981-03-14", deathday: String? = null) =
        """{"id":$id,"name":"Person $id","profile_path":"/pic$id.jpg","biography":${quote(bio)},"birthday":${quote(birthday)},
            "deathday":${deathday?.let { quote(it) } ?: "null"},"place_of_birth":"Somewhere","known_for_department":"Acting"}"""

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    private val wiki = "Description above from the Wikipedia article Person 1, licensed under CC-BY-SA, full list of contributors on Wikipedia."

    private val tmdb = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        routing {
            get("/person/{id}") {
                val id = call.parameters["id"]!!
                val lang = call.request.queryParameters["language"]
                record("$id $lang")
                if (failing.value == 1 || (failing.value == 2 && lang == "en")) return@get call.respond(HttpStatusCode.InternalServerError)
                val body = when (id to lang) {
                    "1" to "en" -> person("1", "First paragraph.\n\nSecond paragraph, with a \"quote\".\n\n$wiki")
                    "1" to "da" -> person("1", "Første afsnit.\n\n$wiki")
                    "2" to "da" -> person("2", "", birthday = "1981")
                    "2" to "en" -> person("2", "English only.", birthday = "1981")
                    "3" to "da" -> person("3", "", birthday = "", deathday = "2019-01")
                    "3" to "en" -> person("3", "")
                    "4" to "en" -> person("4", "Mentions Wikipedia and CC-BY-SA in passing.\nSecond line.")
                    else -> return@get call.respond(HttpStatusCode.NotFound)
                }
                call.respondText(body, ContentType.Application.Json)
            }
        }
    }.also { it.start(wait = false) }

    private lateinit var service: PersonProfileService

    @BeforeTest
    fun setUp() {
        platform.posix.system("rm -rf '$dir'; mkdir -p '$dir'")
        val configStore = ConfigStore("$dir/config.toml")
        runBlocking { configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(tmdbV3Key = "key"))) }
        val port = runBlocking { tmdb.engine.resolvedConnectors().first().port }
        val db = createDatabase("$dir/test.db")
        service = PersonProfileService(TmdbClient(configStore, "http://127.0.0.1:$port"), PersonProfileStore(db), clock = { now.value })
    }

    @AfterTest
    fun tearDown() {
        tmdb.stop(0, 0)
        platform.posix.system("rm -rf '$dir'")
    }

    @Test
    fun `a biography in the viewer's language is served as it is with the image and the whole dates`() = runBlocking {
        val p = service.profile(1, "da")!!
        assertEquals("Første afsnit.", p.biography)
        assertEquals("da", p.biographyLanguage)
        assertEquals("https://image.tmdb.org/t/p/h632/pic1.jpg", p.imageUrl)
        assertEquals("1981-03-14", p.birthday)
        assertEquals("Somewhere", p.placeOfBirth)
        assertEquals("Acting", p.knownForDepartment)
        assertEquals(listOf("1 da"), calls.value)
    }

    @Test
    fun `an empty biography outside English asks once more in English and says so and a partial date is null`() = runBlocking {
        val p = service.profile(2, "da")!!
        assertEquals("English only.", p.biography)
        assertEquals("en", p.biographyLanguage)
        assertNull(p.birthday)
        assertEquals(listOf("2 da", "2 en"), calls.value)
    }

    @Test
    fun `no biography in either language is null with no language and a year-month death is null`() = runBlocking {
        val p = service.profile(3, "da")!!
        assertNull(p.biography)
        assertNull(p.biographyLanguage)
        assertNull(p.birthday)
        assertNull(p.deathday)
    }

    @Test
    fun `English is asked once and an empty English biography is not asked again`() = runBlocking {
        service.profile(3, "en")
        assertEquals(listOf("3 en"), calls.value)
    }

    @Test
    fun `the Wikipedia line is removed from the end and nothing else is edited`() = runBlocking {
        assertEquals("First paragraph.\n\nSecond paragraph, with a \"quote\".", service.profile(1, "en")!!.biography)
        assertEquals("Mentions Wikipedia and CC-BY-SA in passing.\nSecond line.", service.profile(4, "en")!!.biography)
        assertEquals("a", PersonProfileService.cleanBiography("a\n$wiki"))
        assertEquals("Mid.\n\nKeep this.", PersonProfileService.cleanBiography("Mid.\n\nKeep this."))
        assertNull(PersonProfileService.cleanBiography(wiki))
        assertNull(PersonProfileService.cleanBiography("  "))
    }

    @Test
    fun `a second read inside seven days does not call TMDB a read after them does`() = runBlocking {
        val first = service.profile(1, "da")
        now.value += PersonProfileService.KEEP_MS - 1
        assertEquals(first, service.profile(1, "da"))
        assertEquals(listOf("1 da"), calls.value)
        service.profile(1, "en")   // another language is its own answer
        assertEquals(listOf("1 da", "1 en"), calls.value)
        now.value += 2
        service.profile(1, "da")
        assertEquals(listOf("1 da", "1 en", "1 da"), calls.value)
    }

    @Test
    fun `when TMDB fails the kept answer is served however old and with none kept there is no answer`() = runBlocking {
        val first = service.profile(1, "da")!!
        failing.value = 1
        now.value += PersonProfileService.KEEP_MS * 100
        assertEquals(first, service.profile(1, "da"))
        assertNull(service.profile(1, "en"))
        assertNull(service.profile(99, "da"))
    }

    @Test
    fun `an English retry that fails serves the answer without a biography but keeps nothing so the next read asks again`() = runBlocking {
        failing.value = 2
        val first = service.profile(2, "da")!!
        assertNull(first.biography)
        assertEquals("Person 2", first.name)
        assertEquals(listOf("2 da", "2 en"), calls.value)
        failing.value = 0
        val second = service.profile(2, "da")!!
        assertEquals("English only.", second.biography)
        assertEquals(4, calls.value.size)
    }
}
