package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.currentRow
import dev.jellystructure.db.createDatabase
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8587 — a receiver's newest row with no public address must not hide its sessions from another account. */
class TargetAddressFallbackTest {
    private val dbPath = "/tmp/jellystructure-test-targetaddr-${getpid()}.db"

    @AfterTest fun tearDown() { dev.jellystructure.db.closeLastDatabaseForTests(); for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") } }

    private fun row(user: String, seen: Long, address: String?) =
        DeviceData(deviceId = "cast-1", deviceToken = "t-$user", jellyfinUserId = user, jellyfinUsername = user, jellyfinUserToken = "jf",
            isAdmin = false, isKids = false, displayName = "Speaker", lastSeen = seen, createdAt = seen, lastPublicAddress = address)

    @Test fun `the current row is the newest and takes the newest address any row holds`() {
        val rows = listOf(row("jeggy", 100, "10.10.10.1"), row("hansarni", 200, "10.10.10.2"), row("qa", 300, null))
        val current = rows.currentRow()!!
        assertEquals("qa", current.jellyfinUserId)
        assertEquals("10.10.10.2", current.lastPublicAddress)
        assertEquals("10.10.10.1", listOf(row("jeggy", 100, "10.10.10.1"), row("qa", 300, null)).currentRow()!!.lastPublicAddress)
        assertEquals("10.10.10.3", listOf(row("a", 100, null), row("b", 300, "10.10.10.3")).currentRow()!!.lastPublicAddress)
        assertNull(listOf(row("a", 100, null), row("b", 300, null)).currentRow()!!.lastPublicAddress)
        assertNull(emptyList<DeviceData>().currentRow())
    }

    @Test fun `another account still sees a session on a speaker whose newest row has no address`() = runBlocking {
        val db = createDatabase(dbPath)
        val devices = RaviloDeviceService(db)
        val sessions = PlaybackSessions(db)
        sessions.describe = { id, _ -> SessionKind.MUSIC to SessionItem(id, "Song $id", "The Lanterns") }
        val publisher = SessionPublisher(sessions, devices, bus = null, canSee = { _, _, _, _ -> true })
        fun login(id: String, user: String, kind: String) = devices.loginDevice(id, id, user, user, "jf", false, false, kind = kind).first
        // The speaker was used by one account (address stamped), then a second account's row was made after it, with none.
        login("speaker-1", "u-owner", "screen").also { devices.recordAddress("speaker-1", "u-owner", "198.51.100.7") }
        platform.posix.usleep(20_000u)
        val a = login("speaker-1", "u-anna", "screen")
        login("phone-b", "u-ben", "phone"); devices.recordAddress("phone-b", "u-ben", "198.51.100.7")
        val viewerB = devices.listSessions("phone-b").single()   // re-read: loginDevice's return predates the stamp
        sessions.onStart(a, "song-1", 0)

        val list = publisher.listFor(viewerB)
        assertEquals(1, list.sessions.size)
        assertEquals(false, list.sessions.single().mine)
    }
}
