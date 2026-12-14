package dev.jellystructure.auth

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.model.MonitorTokenIssued
import dev.jellystructure.model.MonitorTokenSummary

/** DEB-8533 (FR-3) — who a live `jsm_` bearer is: the row id the routes and the limiter key on, and the name the Activity log prints. */
data class MonitorTokenData(val id: String, val name: String)

/**
 * DEB-8533 (FR-1, FR-2, FR-6) — the monitor token: a `jsm_` bearer that is no one's account and reads the server read-only. Several
 * rows may be live at once; only `sha256Hex` of the plaintext is ever stored, and a revoked row stays as the audit record. Built
 * like the support seat token, **without a cache**: a lookup is one indexed read (at most 60 a minute per token, FR-5), and a
 * cache is exactly how a revoke would outlive its click (FR-2: it takes effect on the next request).
 *
 * The plaintext, its hash and the row id never reach a log line or a wire other than the response that issues it (the id is the
 * admin list's handle for *Revoke* and is not a credential).
 */
class MonitorTokenStore(private val db: JellystructureDb, private val clock: () -> Long) {
    private val q get() = db.monitorTokenQueries

    /** FR-1 — issues a token named [name]; returns the plaintext once. */
    fun issue(name: String, by: String): MonitorTokenIssued {
        val plaintext = PREFIX + base32(hexBytes(generateSecureToken()))
        val id = generateSecureToken()
        q.insertMonitorToken(id, name, sha256Hex(plaintext), clock(), by)
        return MonitorTokenIssued(plaintext, summary(id)!!)
    }

    /** FR-1 — the live tokens, newest first. A revoked row is not listed. */
    fun live(): List<MonitorTokenSummary> = q.liveMonitorTokens().executeAsList().map {
        MonitorTokenSummary(it.id, it.name, it.created_at, it.created_by, it.last_used_at)
    }

    /** FR-2 — revokes [id]. The revoked token's summary, or null when there is no such live token. */
    fun revoke(id: String, by: String): MonitorTokenSummary? {
        val row = summary(id, liveOnly = true) ?: return null
        q.revokeMonitorToken(clock(), by, id)
        return row
    }

    /**
     * The live token [plaintext] is, or null when it is unknown or revoked. `last_used_at` moves at most once a minute (FR-6).
     * A value that is not a `jsm_` is never looked up.
     */
    fun validate(plaintext: String): MonitorTokenData? {
        if (!plaintext.startsWith(PREFIX)) return null
        val row = q.liveMonitorTokenByHash(sha256Hex(plaintext)).executeAsOneOrNull() ?: return null
        val t = clock()
        q.touchMonitorToken(t, row.id, t - TOUCH_EVERY)
        return MonitorTokenData(row.id, row.name)
    }

    private fun summary(id: String, liveOnly: Boolean = false): MonitorTokenSummary? =
        q.monitorTokenById(id).executeAsOneOrNull()?.takeUnless { liveOnly && it.revoked_at != null }?.let {
            MonitorTokenSummary(it.id, it.name, it.created_at, it.created_by, it.last_used_at)
        }

    companion object {
        const val PREFIX = "jsm_"
        const val TOUCH_EVERY = 60L

        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

        private fun hexBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        /** RFC 4648 base32, no padding: 32 bytes → 52 characters. */
        internal fun base32(bytes: ByteArray): String {
            val out = StringBuilder()
            var buffer = 0
            var bits = 0
            for (b in bytes) {
                buffer = (buffer shl 8) or (b.toInt() and 0xFF)
                bits += 8
                while (bits >= 5) {
                    out.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                    bits -= 5
                }
                buffer = buffer and ((1 shl bits) - 1)
            }
            if (bits > 0) out.append(ALPHABET[(buffer shl (5 - bits)) and 31])
            return out.toString()
        }
    }
}
