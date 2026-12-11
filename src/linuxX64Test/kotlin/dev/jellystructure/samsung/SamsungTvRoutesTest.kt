package dev.jellystructure.samsung

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.SessionService
import dev.jellystructure.auth.installAuthPlugin
import dev.jellystructure.db.createDatabase
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.shared.tv.SamsungTvAdminList
import dev.jellystructure.shared.tv.SamsungTvAdminRequest
import dev.jellystructure.shared.tv.SamsungTvRequestCreate
import dev.jellystructure.server.routes.samsungTvRoutes
import dev.jellystructure.shared.tv.SamsungTvRequest
import dev.jellystructure.shared.tv.SamsungTvRequestList
import dev.jellystructure.tv.RaviloDeviceService
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** DEB-4842 (FR-2/3/4) — real auth fence, routes, guarded persistence and public WGT proof. */
class SamsungTvRoutesTest {
    @Test fun certificateExpiryDatesHaveSixtyDayBoundary() {
        val author = kotlin.time.Instant.parse("2027-09-18T00:00:00Z").epochSeconds
        assertEquals(60, samsungCertificateStatus(author - 60L * 86_400).authorDaysLeft)
        assertEquals(61, samsungCertificateStatus(author - 61L * 86_400).authorDaysLeft)
        assertEquals(0, samsungCertificateStatus(author).authorDaysLeft)
    }
    @Test fun distributorCertificateExpiresOnTheReissuedDate() {
        val distributor = kotlin.time.Instant.parse("2027-11-29T00:00:00Z").epochSeconds
        val status = samsungCertificateStatus(distributor - 60L * 86_400)
        assertEquals("2027-09-18", status.authorExpiresOn)
        assertEquals("2027-11-29", status.distributorExpiresOn)
        assertEquals(60, status.distributorDaysLeft)
        assertEquals(0, samsungCertificateStatus(distributor).distributorDaysLeft)
    }
    @Test fun certificateDatesPassedInReplaceTheFallbacks() {
        val date = kotlin.time.Instant.parse("2028-01-10T00:00:00Z").epochSeconds
        val status = samsungCertificateStatus(date - 5L * 86_400, "2028-01-10", "2028-01-10")
        assertEquals("2028-01-10", status.distributorExpiresOn)
        assertEquals(5, status.distributorDaysLeft)
        assertEquals(0, samsungCertificateStatus(date, "2028-01-10", "2028-01-10").authorDaysLeft)
    }
    private val json = Json { ignoreUnknownKeys = true }
    @Test fun viewerOwnershipDecisionAndReadinessUseTheSignedPackage() = testApplication {
        val path = "/tmp/jellystructure-test-samsung-${getpid()}.db"
        val db = createDatabase(path)
        val requests = SamsungTvRequests(db) { 1_800_000_000L }
        val fixture = FileIo.readBytes(Path("src/linuxX64Test/resources/samsung/ravilo-tizen-v1.70.wgt"))
        val wgtUrl = "https://github.com/jeggy/jellystructure/releases/download/v1.70/ravilo-tizen-1.70.wgt"
        var now = 1_800_000_000L
        var metadataCalls = 0
        val release = SamsungTvRelease(requests, { now }) { url, etag ->
            if (url.endsWith("/releases/latest")) {
                metadataCalls++
                if (etag == "fixture-etag") SamsungReleaseResponse(304, byteArrayOf())
                else SamsungReleaseResponse(200, """{"tag_name":"v1.70","assets":[{"name":"ravilo-tizen-1.70.wgt","browser_download_url":"$wgtUrl"}]}""".encodeToByteArray(), "fixture-etag")
            } else { assertEquals(wgtUrl, url); SamsungReleaseResponse(200, fixture) }
        }
        val sessions = SessionService(db)
        val adminToken = sessions.create("root", "Root", "test")
        application {
            install(ContentNegotiation) { json(json) }
            installAuthPlugin(sessions, validateDeviceToken = { token, _, _ ->
                val user = when (token) { "anna" -> "AB-CD-1234"; "bo" -> "bbbb2222"; else -> null }
                user?.let { DeviceData(token, token, it, token, "jf", false) }
            })
            routing { route("/api") { samsungTvRoutes(requests, release, RaviloDeviceService(db)) } }
        }
        try {
            fun body(duid: String) = """{"duid":"$duid","model":"UE55AB1234","tizen_version":"6.0","name":"Living room"}"""
            val created = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody(body("EXCKEBBVWCGFC")) }
            assertEquals(HttpStatusCode.Created, created.status, created.bodyAsText())
            val first = json.decodeFromString(SamsungTvRequest.serializer(), created.bodyAsText())
            assertEquals("abcd1234", requests.get(first.id)?.accountId)
            assertEquals(HttpStatusCode.OK, client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody(body("EXCKEBBVWCGFC")) }.status)
            val other = client.get("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer bo") }
            assertTrue(json.decodeFromString(SamsungTvRequestList.serializer(), other.bodyAsText()).requests.isEmpty())
            assertEquals(HttpStatusCode.NotFound, client.delete("/api/tv/samsung-requests/${first.id}") { header(HttpHeaders.Authorization, "Bearer bo") }.status)
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/samsung-tv/requests") { header(HttpHeaders.Authorization, "Bearer anna") }.status)
            assertEquals(HttpStatusCode.Unauthorized, client.post("/api/samsung-tv/requests/${first.id}/decision") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody("""{"decision":"APPROVE"}""") }.status)
            val decision = client.post("/api/samsung-tv/requests/${first.id}/decision") { header(HttpHeaders.Cookie, "js_session=$adminToken"); contentType(ContentType.Application.Json); setBody("""{"decision":"APPROVE"}""") }
            assertEquals(HttpStatusCode.OK, decision.status, decision.bodyAsText())
            assertEquals("APPROVED", requests.get(first.id)?.state)
            assertEquals(HttpStatusCode.Conflict, client.post("/api/samsung-tv/requests/${first.id}/decision") { header(HttpHeaders.Cookie, "js_session=$adminToken"); contentType(ContentType.Application.Json); setBody("""{"decision":"REJECT"}""") }.status)
            assertEquals("v1.70", release.refresh().tag)
            assertEquals(1, metadataCalls)
            assertEquals("READY", requests.get(first.id)?.state)
            assertEquals("v1.70", requests.get(first.id)?.readyFromRelease)
            val secondCreated = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody(body("XTCJYJZXZBZVK")) }
            val second = json.decodeFromString(SamsungTvRequest.serializer(), secondCreated.bodyAsText())
            assertEquals(HttpStatusCode.OK, client.post("/api/samsung-tv/requests/${second.id}/decision") { header(HttpHeaders.Cookie, "js_session=$adminToken"); contentType(ContentType.Application.Json); setBody("""{"decision":"APPROVE"}""") }.status)
            assertEquals("READY", requests.get(second.id)?.state)   // DEB-5409 FR-7: covered by the verified release, so READY at approval
            assertEquals(HttpStatusCode.Conflict, client.delete("/api/tv/samsung-requests/${first.id}") { header(HttpHeaders.Authorization, "Bearer anna") }.status)
            now += 3_600L
            assertEquals("v1.70", release.refresh().tag)
            assertEquals(2, metadataCalls)
            assertEquals("READY", requests.get(second.id)?.state)
            requests.reconcile("v1.71", "https://github.com/jeggy/jellystructure/releases/download/v1.71/ravilo-tizen-1.71.wgt", emptySet())
            assertEquals("APPROVED", requests.get(first.id)?.state)
        } finally {
            closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    /** DEB-5909 (DEB-5905, FR-9, FR-10) — each of the four writes publishes one event with the REQUESTED count; a refused or unchanged write none. */
    @Test fun everyWriteThatChangesARowPublishesTheRequestedCountOnceAndNothingElse() = testApplication {
        val path = "/tmp/jellystructure-test-samsung-push-${getpid()}.db"
        val db = createDatabase(path)
        val requests = SamsungTvRequests(db) { 1_800_000_000L }
        val pushed = mutableListOf<JobEvent>()
        requests.pushAdmin = { pushed += it }
        val release = SamsungTvRelease(requests, { 1_800_000_000L })
        val sessions = SessionService(db)
        val adminToken = sessions.create("root", "Root", "test")
        application {
            install(ContentNegotiation) { json(json) }
            installAuthPlugin(sessions, validateDeviceToken = { token, _, _ ->
                val user = when (token) { "anna" -> "anna"; "bo" -> "bo"; else -> null }
                user?.let { DeviceData(token, token, it, token, "jf", false) }
            })
            routing { route("/api") { samsungTvRoutes(requests, release, RaviloDeviceService(db)) } }
        }
        fun counts() = pushed.map { assertIs<JobEvent.SamsungTvRequestsChanged>(it).requested }
        fun body(duid: String) = """{"duid":"$duid","model":"UE55AB1234","tizen_version":"6.0","name":"Living room"}"""
        suspend fun create(token: String, duid: String) = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer $token"); contentType(ContentType.Application.Json); setBody(body(duid)) }
        suspend fun withdraw(token: String, id: Long) = client.delete("/api/tv/samsung-requests/$id") { header(HttpHeaders.Authorization, "Bearer $token") }
        suspend fun decide(id: Long, text: String) = client.post("/api/samsung-tv/requests/$id/decision") { header(HttpHeaders.Cookie, "js_session=$adminToken"); contentType(ContentType.Application.Json); setBody(text) }
        try {
            // a create saves a row
            val a = json.decodeFromString(SamsungTvRequest.serializer(), create("anna", "AAAAAAAA1111").also { assertEquals(HttpStatusCode.Created, it.status) }.bodyAsText())
            assertEquals(listOf(1), counts())
            // an unchanged repeat create, and a refused one, publish nothing
            assertEquals(HttpStatusCode.OK, create("anna", "AAAAAAAA1111").status)
            assertEquals(HttpStatusCode.BadRequest, client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody(body("BAD!")) }.status)
            assertEquals(listOf(1), counts())
            val b = json.decodeFromString(SamsungTvRequest.serializer(), create("bo", "BBBBBBBB2222").bodyAsText())
            assertEquals(listOf(1, 2), counts())
            // the list carries the same count
            val list = json.decodeFromString(SamsungTvAdminList.serializer(), client.get("/api/samsung-tv/requests") { header(HttpHeaders.Cookie, "js_session=$adminToken") }.bodyAsText())
            assertEquals(2, list.requested)
            // a withdrawal that changes a row; a repeat, a stranger's and an unknown id publish nothing
            assertEquals(HttpStatusCode.OK, withdraw("bo", b.id).status)
            assertEquals(listOf(1, 2, 1), counts())
            assertEquals(HttpStatusCode.OK, withdraw("bo", b.id).status)
            assertEquals(HttpStatusCode.NotFound, withdraw("anna", b.id).status)
            assertEquals(HttpStatusCode.NotFound, withdraw("anna", 9_999).status)
            assertEquals(listOf(1, 2, 1), counts())
            // a reopen is a create that saved a row
            assertEquals(HttpStatusCode.Created, create("bo", "BBBBBBBB2222").status)
            assertEquals(listOf(1, 2, 1, 2), counts())
            // a decision; a refused one (400, 404, 409) publishes nothing
            assertEquals(HttpStatusCode.BadRequest, decide(a.id, """{"decision":"MAYBE"}""").status)
            assertEquals(HttpStatusCode.NotFound, decide(9_999, """{"decision":"APPROVE"}""").status)
            assertEquals(listOf(1, 2, 1, 2), counts())
            assertEquals(HttpStatusCode.OK, decide(a.id, """{"decision":"APPROVE"}""").status)
            assertEquals(listOf(1, 2, 1, 2, 1), counts())
            assertEquals(HttpStatusCode.Conflict, decide(a.id, """{"decision":"REJECT"}""").status)
            assertEquals(HttpStatusCode.Conflict, withdraw("anna", a.id).status)
            assertEquals(listOf(1, 2, 1, 2, 1), counts())
            // a reconcile that moves a row publishes once; the same one again moves none
            val url = "https://github.com/jeggy/jellystructure/releases/download/v1.70/ravilo-tizen-1.70.wgt"
            requests.reconcile("v1.70", url, setOf("AAAAAAAA1111"))
            assertEquals("READY", requests.get(a.id)?.state)
            assertEquals(listOf(1, 2, 1, 2, 1, 1), counts())
            requests.reconcile("v1.70", url, setOf("AAAAAAAA1111"))
            requests.reconcile("v1.70", url, setOf("NOT-A-ROW-OF-OURS"))   // moves a READY row back to APPROVED: a change
            assertEquals(listOf(1, 2, 1, 2, 1, 1, 1), counts())
            requests.reconcile("v1.71", url, emptySet())                   // nothing READY, nothing APPROVED-and-covered: no change
            assertEquals(listOf(1, 2, 1, 2, 1, 1, 1), counts())
        } finally {
            closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    @Test fun theRequestsChangedEventRoundTripsOnTheAdminSocketWithOnlyACount() {
        val text = Json { classDiscriminator = "type" }.encodeToString(JobEvent.serializer(), JobEvent.SamsungTvRequestsChanged(3))
        assertEquals("""{"type":"samsung_tv_requests","requested":3}""", text)
        assertEquals(3, assertIs<JobEvent.SamsungTvRequestsChanged>(Json { classDiscriminator = "type" }.decodeFromString(JobEvent.serializer(), text)).requested)
    }

    @Test fun invalidAndWithdrawnRequestsFollowTheRouteContract() = testApplication {
        val path = "/tmp/jellystructure-test-samsung-invalid-${getpid()}.db"
        val db = createDatabase(path)
        val requests = SamsungTvRequests(db) { 1_800_000_000L }
        val release = SamsungTvRelease(requests, { 1_800_000_000L })
        val sessions = SessionService(db)
        val adminToken = sessions.create("root", "Root", "test")
        application {
            install(ContentNegotiation) { json(json) }
            installAuthPlugin(sessions, validateDeviceToken = { token, _, _ -> if (token == "anna") DeviceData("a", token, "anna", "Anna", "jf", false) else null })
            routing { route("/api") { samsungTvRoutes(requests, release, RaviloDeviceService(db)) } }
        }
        try {
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/tv/samsung-requests").status)
            val invalid = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody("""{"duid":"BAD!","model":"TV","tizen_version":"6","name":"Test"}""") }
            assertEquals(HttpStatusCode.BadRequest, invalid.status)
            val created = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody("""{"duid":"ABCD12345678","model":"TV","tizen_version":"6","name":"Test"}""") }
            val row = json.decodeFromString(SamsungTvRequest.serializer(), created.bodyAsText())
            val deleted = client.delete("/api/tv/samsung-requests/${row.id}") { header(HttpHeaders.Authorization, "Bearer anna") }
            assertEquals(HttpStatusCode.OK, deleted.status)
            assertEquals("WITHDRAWN", json.decodeFromString(SamsungTvRequest.serializer(), deleted.bodyAsText()).state)
            assertEquals(HttpStatusCode.OK, client.delete("/api/tv/samsung-requests/${row.id}") { header(HttpHeaders.Authorization, "Bearer anna") }.status)
            val reopened = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody("""{"duid":"ABCD12345678","model":"TV","tizen_version":"6","name":"Test"}""") }
            assertEquals(HttpStatusCode.Created, reopened.status)
            val rejected = client.post("/api/samsung-tv/requests/${row.id}/decision") { header(HttpHeaders.Cookie, "js_session=$adminToken"); contentType(ContentType.Application.Json); setBody("""{"decision":"REJECT","note":"Not this TV"}""") }
            assertEquals(HttpStatusCode.OK, rejected.status)
            val rejectDelete = client.delete("/api/tv/samsung-requests/${row.id}") { header(HttpHeaders.Authorization, "Bearer anna") }
            assertEquals("REJECTED", json.decodeFromString(SamsungTvRequest.serializer(), rejectDelete.bodyAsText()).state)
            for (n in 0 until 10) {
                val duid = "ABCD1234" + n.toString().padStart(4, '0')
                val r = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody("""{"duid":"$duid","model":"TV","tizen_version":"6","name":"Test"}""") }
                assertEquals(HttpStatusCode.Created, r.status, r.bodyAsText())
            }
            val overCap = client.post("/api/tv/samsung-requests") { header(HttpHeaders.Authorization, "Bearer anna"); contentType(ContentType.Application.Json); setBody("""{"duid":"ABCD12349999","model":"TV","tizen_version":"6","name":"Test"}""") }
            assertEquals(HttpStatusCode.Conflict, overCap.status)
        } finally {
            closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    /**
     * DEB-8275 (DEB-8243, FR-13, FR-14) — the requester's name: a paired device's, else Jellyfin's, else the id; `requester_removed`
     * only when the users list was read and lacks the account; the list is read once, and not at all when every account has a device.
     */
    @Test fun aRequestersNameComesFromADeviceThenJellyfinThenTheIdAndRemovedNeedsASuccessfulRead() = testApplication {
        val path = "/tmp/jellystructure-test-samsung-names-${getpid()}.db"
        val db = createDatabase(path)
        val requests = SamsungTvRequests(db) { 1_800_000_000L }
        val release = SamsungTvRelease(requests, { 1_800_000_000L })
        val devices = RaviloDeviceService(db)
        val sessions = SessionService(db)
        val adminToken = sessions.create("root", "Root", "test")
        var reads = 0
        var users: Map<String, String>? = mapOf("bbbb2222" to "Bo Jellyfin", "aaaa1111" to "Anna Jellyfin")
        application {
            install(ContentNegotiation) { json(json) }
            installAuthPlugin(sessions, validateDeviceToken = { _, _, _ -> null })
            routing { route("/api") { samsungTvRoutes(requests, release, devices) { reads++; users } } }
        }
        fun input(duid: String) = SamsungTvRequestCreate(duid, "UE55AB1234", "6.0", "Living room")
        suspend fun list() = json.decodeFromString(SamsungTvAdminList.serializer(), client.get("/api/samsung-tv/requests") { header(HttpHeaders.Cookie, "js_session=$adminToken") }.bodyAsText()).requests.associateBy { it.accountId }
        try {
            devices.loginDevice("tv-anna", "Living room", "AAAA-1111", "Anna Device", "tok", false, false)
            val anna = (requests.create("aaaa1111", input("AAAAAAAA1111")) as SamsungTvRequests.CreateResult.Saved).row
            // every account has a device: Jellyfin is not read, whatever it would say
            var byAccount = list()
            assertEquals("Anna Device", byAccount.getValue("aaaa1111").requesterName)
            assertEquals(false, byAccount.getValue("aaaa1111").requesterRemoved)
            assertEquals(0, reads)

            val bo = (requests.create("bbbb2222", input("BBBBBBBB2222")) as SamsungTvRequests.CreateResult.Saved).row
            val cy = (requests.create("cccc3333", input("CCCCCCCC3333")) as SamsungTvRequests.CreateResult.Saved).row
            byAccount = list()
            assertEquals(1, reads)                                                  // one read for the whole list
            assertEquals("Anna Device", byAccount.getValue("aaaa1111").requesterName)   // a paired device's name wins over Jellyfin's
            assertEquals("Bo Jellyfin", byAccount.getValue("bbbb2222").requesterName)
            assertEquals(false, byAccount.getValue("bbbb2222").requesterRemoved)
            assertEquals("cccc3333", byAccount.getValue("cccc3333").requesterName)      // the users list lacks it
            assertEquals(true, byAccount.getValue("cccc3333").requesterRemoved)

            users = null                                                            // a failed read proves nothing
            byAccount = list()
            assertEquals("bbbb2222", byAccount.getValue("bbbb2222").requesterName)
            assertEquals(false, byAccount.getValue("bbbb2222").requesterRemoved)
            assertEquals("cccc3333", byAccount.getValue("cccc3333").requesterName)
            assertEquals(false, byAccount.getValue("cccc3333").requesterRemoved)

            // the decision response resolves the same way, one read for its one row
            users = mapOf("bbbb2222" to "Bo Jellyfin"); reads = 0
            suspend fun decide(id: Long) = json.decodeFromString(SamsungTvAdminRequest.serializer(), client.post("/api/samsung-tv/requests/$id/decision") { header(HttpHeaders.Cookie, "js_session=$adminToken"); contentType(ContentType.Application.Json); setBody("""{"decision":"REJECT"}""") }.bodyAsText())
            val rejectedBo = decide(bo.id)
            assertEquals("Bo Jellyfin" to false, rejectedBo.requesterName to rejectedBo.requesterRemoved)
            val rejectedCy = decide(cy.id)
            assertEquals("cccc3333" to true, rejectedCy.requesterName to rejectedCy.requesterRemoved)
            val rejectedAnna = decide(anna.id)
            assertEquals("Anna Device" to false, rejectedAnna.requesterName to rejectedAnna.requesterRemoved)
            assertEquals(2, reads)                                                  // bo and cy; anna has a device
        } finally {
            closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }
}
