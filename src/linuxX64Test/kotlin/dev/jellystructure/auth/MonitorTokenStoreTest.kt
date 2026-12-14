package dev.jellystructure.auth

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8533 (FR-1, FR-2, FR-6) — the monitor token's store against the real schema and no socket: what is stored, that several
 * tokens live at once, that a revoke bites on the very next lookup, and that `last_used_at` moves at most once a minute.
 * The fence and the routes are in [MonitorTokenRoutesTest].
 */
class MonitorTokenStoreTest {
    private class Rig(tag: String) {
        private val path = "/tmp/jellystructure-test-montok-$tag-${getpid()}.db"
        var now = 1_800_000_000L
        val db: JellystructureDb = createDatabase(path)
        val store = MonitorTokenStore(db) { now }
        fun close() {
            dev.jellystructure.db.closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    private fun rig(tag: String, body: Rig.() -> Unit) { val r = Rig(tag); try { r.body() } finally { r.close() } }

    @Test fun issuingShowsAJsmTokenOnceAndStoresOnlyItsHash() = rig("issue") {
        val issued = store.issue("Home Assistant", "root")
        assertTrue(issued.token.startsWith("jsm_"), issued.token)
        assertEquals(4 + 52, issued.token.length, "jsm_ + 32 random bytes as unpadded base32 (52 characters)")
        assertTrue(issued.token.drop(4).all { it in 'A'..'Z' || it in '2'..'7' }, issued.token)
        val row = db.monitorTokenQueries.monitorTokenById(issued.monitorToken.id).executeAsOne()
        assertEquals(sha256Hex(issued.token), row.token_hash)
        assertNotEquals(issued.token, row.token_hash)
        assertEquals("Home Assistant", row.name)
        assertEquals("root", row.created_by)
        assertEquals(now, row.created_at)
        // Nothing the admin list carries can be turned back into the plaintext: no hash, no token.
        val listed = Json.encodeToString(kotlinx.serialization.builtins.ListSerializer(dev.jellystructure.model.MonitorTokenSummary.serializer()), store.live())
        assertTrue(issued.token !in listed && row.token_hash !in listed, listed)
        // The plaintext appears in no column of the table.
        assertTrue(listOf(row.id, row.name, row.token_hash, row.created_by).none { issued.token in it })
    }

    @Test fun twoTokensAreLiveAtOnceAndDifferent() = rig("several") {
        val a = store.issue("Home Assistant", "root")
        val b = store.issue("Grafana", "root")
        assertNotEquals(a.token, b.token)
        assertEquals(setOf("Home Assistant", "Grafana"), store.live().map { it.name }.toSet())
        assertEquals(a.monitorToken.id, store.validate(a.token)?.id)
        assertEquals(b.monitorToken.id, store.validate(b.token)?.id)
    }

    @Test fun aRevokeBitesOnTheVeryNextLookupAndTheRowIsKept() = rig("revoke") {
        val a = store.issue("Home Assistant", "root")
        val b = store.issue("Grafana", "root")
        assertNotNull(store.validate(a.token))   // a lookup that would have been cached
        now += 5
        assertEquals("Home Assistant", store.revoke(a.monitorToken.id, "root")?.name)
        assertNull(store.validate(a.token), "the next request after a revoke is refused")
        assertNotNull(store.validate(b.token), "the other token is untouched")
        assertEquals(listOf("Grafana"), store.live().map { it.name })
        val row = db.monitorTokenQueries.monitorTokenById(a.monitorToken.id).executeAsOne()
        assertEquals(now, row.revoked_at)
        assertEquals("root", row.revoked_by)
        assertNull(store.revoke(a.monitorToken.id, "root"), "revoking twice changes nothing")
        assertNull(store.revoke("no-such-id", "root"))
        assertEquals(now, db.monitorTokenQueries.monitorTokenById(a.monitorToken.id).executeAsOne().revoked_at, "the first revoke time stands")
    }

    @Test fun anUnknownOrWrongKindOfValueIsNeverAToken() = rig("unknown") {
        val a = store.issue("Home Assistant", "root")
        assertNull(store.validate("jsm_not-a-token"))
        assertNull(store.validate(""))
        assertNull(store.validate(a.token.removePrefix("jsm_")), "the bare secret without its prefix is not a token")
        assertNull(store.validate("jsk_" + a.token.removePrefix("jsm_")))
    }

    @Test fun lastUsedMovesAtMostOnceAMinute() = rig("touch") {
        val a = store.issue("Home Assistant", "root")
        fun lastUsed() = db.monitorTokenQueries.monitorTokenById(a.monitorToken.id).executeAsOne().last_used_at
        assertNull(lastUsed(), "a token never used shows never")
        store.validate(a.token)
        val first = now
        assertEquals(first, lastUsed())
        now += 59
        store.validate(a.token)
        assertEquals(first, lastUsed(), "59 s later is not written")
        now += 1
        store.validate(a.token)
        assertEquals(first + 60, lastUsed(), "a minute later it is")
        assertFalse(store.live().single().lastUsedAt == null)
    }

    @Test fun base32IsRfc4648WithoutPadding() {
        assertEquals("", MonitorTokenStore.base32(ByteArray(0)))
        assertEquals("MY", MonitorTokenStore.base32("f".encodeToByteArray()))
        assertEquals("MZXW6YTB", MonitorTokenStore.base32("fooba".encodeToByteArray()))
        assertEquals("MZXW6YTBOI", MonitorTokenStore.base32("foobar".encodeToByteArray()))
        assertEquals(52, MonitorTokenStore.base32(ByteArray(32) { it.toByte() }).length)
    }
}
