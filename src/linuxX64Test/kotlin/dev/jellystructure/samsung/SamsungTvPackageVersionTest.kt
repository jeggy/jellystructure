package dev.jellystructure.samsung

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.SessionService
import dev.jellystructure.auth.installAuthPlugin
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.server.routes.samsungTvRoutes
import dev.jellystructure.shared.tv.SamsungTvAdminList
import dev.jellystructure.shared.tv.SamsungTvRequest
import dev.jellystructure.shared.tv.SamsungTvRequestList
import dev.jellystructure.tv.RaviloDeviceService
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-9214 (samsung-tv-install-requests FR-16) — the release check reads `config.xml`'s version out of the verified `.wgt`, and a viewer or admin row
 * carries it as `package_version` only in READY. Held in memory only (no column, no migration).
 */
class SamsungTvPackageVersionTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val wgtUrl = "https://github.com/jeggy/jellystructure/releases/download/v1.70/ravilo-tizen-1.70.wgt"
    private val covered = "EXCKEBBVWCGFC"

    private fun scenario(
        fixtureName: String, verify: Boolean = true,
        block: suspend ApplicationTestBuilder.(requests: SamsungTvRequests, release: SamsungTvRelease, admin: String) -> Unit,
    ) = testApplication {
        val path = "/tmp/jellystructure-test-samsung-pkgver-${getpid()}.db"
        val db = createDatabase(path)
        val requests = SamsungTvRequests(db) { 1_800_000_000L }
        val fixture = FileIo.readBytes(Path("src/linuxX64Test/resources/samsung/$fixtureName"))
        var served = fixture
        val release = SamsungTvRelease(requests, { 1_800_000_000L }) { url, _ ->
            if (url.endsWith("/releases/latest")) SamsungReleaseResponse(200, """{"tag_name":"v1.70","assets":[{"name":"ravilo-tizen-1.70.wgt","browser_download_url":"$wgtUrl"}]}""".encodeToByteArray(), "e")
            else SamsungReleaseResponse(200, served)
        }
        if (verify) release.refresh()
        val sessions = SessionService(db)
        val adminToken = sessions.create("root", "Root", "test")
        application {
            install(ContentNegotiation) { json(json) }
            installAuthPlugin(sessions, validateDeviceToken = { token, _, _ ->
                DeviceData(token, token, "AB-CD-1234", token, "jf", false).takeIf { token == "anna" }
            })
            routing { route("/api") { samsungTvRoutes(requests, release, RaviloDeviceService(db)) } }
        }
        try {
            block(requests, release, adminToken)
        } finally {
            closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    private suspend fun ApplicationTestBuilder.create(duid: String) {
        client.post("/api/tv/samsung-requests") {
            header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json)
            setBody("""{"duid":"$duid","model":"UE55AB1234","tizen_version":"6.0","name":"Den"}""")
        }
    }

    private suspend fun ApplicationTestBuilder.decide(id: Long, token: String, decision: String) =
        client.post("/api/samsung-tv/requests/$id/decision") {
            header(HttpHeaders.Cookie, "js_session=$token"); contentType(ContentType.Application.Json)
            setBody("""{"decision":"$decision"}""")
        }

    private suspend fun ApplicationTestBuilder.viewerRows(): List<SamsungTvRequest> =
        json.decodeFromString(SamsungTvRequestList.serializer(), client.get("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna") }.bodyAsText()).requests

    @Test fun theV170PackageReadsItsVersion() {
        assertEquals("1.70.0", WgtCertificate.packageVersion(FileIo.readBytes(Path("src/linuxX64Test/resources/samsung/ravilo-tizen-v1.70.wgt"))))
    }

    @Test fun aPackageWithNoVersionReadsNull() {
        assertNull(WgtCertificate.packageVersion(FileIo.readBytes(Path("src/linuxX64Test/resources/samsung/ravilo-tizen-no-version.wgt"))))
    }

    @Test fun somethingThatIsNotAPackageReadsNull() {
        assertNull(WgtCertificate.packageVersion("<widget version=\"2.0.0\">".encodeToByteArray()))
    }

    @Test fun aReadyViewerRowCarriesThePackageVersion() = scenario("ravilo-tizen-v1.70.wgt") { requests, _, admin ->
        create(covered)
        val id = viewerRows().single().id
        assertEquals("REQUESTED", viewerRows().single().state)
        assertNull(viewerRows().single().packageVersion, "a Requested row carries no package_version")
        assertEquals(200, decide(id, admin, "APPROVE").status.value)
        val row = viewerRows().single()
        assertEquals("READY", row.state)
        assertEquals("1.70.0", row.packageVersion)
        assertEquals("1.70.0", requests.get(id)!!.packageVersion)
        assertEquals(true, client.get("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna") }.bodyAsText().contains("\"package_version\":\"1.70.0\""))
    }

    @Test fun theAdminRowCarriesItToo() = scenario("ravilo-tizen-v1.70.wgt") { _, _, admin ->
        create(covered)
        decide(viewerRows().single().id, admin, "APPROVE")
        val list = json.decodeFromString(SamsungTvAdminList.serializer(), client.get("/api/samsung-tv/requests") { header(HttpHeaders.Cookie, "js_session=$admin") }.bodyAsText())
        assertEquals("1.70.0", list.requests.single().packageVersion)
    }

    @Test fun anApprovedRowTheReleaseDoesNotCoverCarriesNone() = scenario("ravilo-tizen-v1.70.wgt") { _, _, admin ->
        create("ZZZZZZZZZZZZZ")
        decide(viewerRows().single().id, admin, "APPROVE")
        val row = viewerRows().single()
        assertEquals("APPROVED", row.state)
        assertNull(row.packageVersion)
    }

    @Test fun aRowWithNoVerifiedReleaseCarriesNone() = scenario("ravilo-tizen-v1.70.wgt", verify = false) { _, _, admin ->
        create(covered)
        decide(viewerRows().single().id, admin, "APPROVE")
        assertNull(viewerRows().single().packageVersion)
    }

    @Test fun aPackageWithNoVersionStillDecidesReadinessOnDeviceIds() = scenario("ravilo-tizen-no-version.wgt") { _, _, admin ->
        create(covered)
        decide(viewerRows().single().id, admin, "APPROVE")
        val row = viewerRows().single()
        assertEquals("READY", row.state)
        assertNull(row.packageVersion)
    }
}
