package dev.jellystructure.ai

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.util.epochTicksToIso
import kotlinx.serialization.Serializable

/**
 * DEB-2826 (DEB-2823, FR-1.7) — one row of `GET /api/ai/viewers`: a Jellyfin user, whether the AI re-ranks them, and the sentences the
 * admin shows as they are (FR-12 of DEB-1664: built here, not in the browser). Additive wire.
 */
@Serializable
data class AiViewerDto(
    val userId: String,
    val name: String,
    /** The effective switch: the stored choice, else the default. */
    val rerank: Boolean,
    /** True when the switch is a stored choice; false when it is the default. */
    val explicit: Boolean,
    /** Why the switch reads as it does: *off — test account*, *on by default*, or who set it and when. */
    val reason: String,
    val lastSeen: String,
    val lastSeenAt: Long? = null,
    val aiOrder: String,
    val aiOrderAt: Long? = null,
    /** DEB-2830 (FR-1.1) — a test account beyond the first [AiViewers.SHOWN_TEST_ACCOUNTS]: the list folds it behind its own count. */
    val test: Boolean = false,
    val folded: Boolean = false,
    /** What a switch-off just did, on the answer to `PUT` only: the request and AI order it removed. */
    val said: String? = null,
)

/** DEB-2830 (FR-1.1) — the list's own sentences: the count line, the three tabs and what the fold holds. */
@Serializable
data class AiViewersSummary(
    val line: String,
    val tabs: List<String>,
    val people: Int,
    val testAccounts: Int,
    val shownLine: String? = null,
    val foldedHead: String? = null,
    val foldedSub: String? = null,
    /** Why every switch is shown disabled (the installation's AI is off), else null. */
    val aiOff: String? = null,
)

object AiViewers {
    /** FR-1.1 — a list of every user stays usable by showing this many test accounts and folding the rest behind their own count. */
    const val SHOWN_TEST_ACCOUNTS = 9

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private fun dayOf(sec: Long): Pair<Int, Int> = epochTicksToIso(sec * 10_000_000L).take(10).split("-").let { it[1].toInt() to it[2].toInt() }

    /** `27 Oct`: the day without the year, as the row says when an AI order was written. */
    private fun short(sec: Long) = dayOf(sec).let { (m, d) -> "$d ${MONTHS[m - 1]}" }

    private fun ago(sec: Long, now: Long, what: String): String {
        val d = ((now - sec).coerceAtLeast(0)) / 86_400
        return when (d) { 0L -> "$what today"; 1L -> "$what yesterday"; else -> "$what $d days ago" }
    }

    /**
     * Every user in [users] (id to name), by name, with the newest Ravilo device of theirs from [devices] (`lastSeen` is in milliseconds). Every sentence is built
     * here (FR-1.7): *Seen 2 days ago* / *Never seen*, *AI order · written 27 Oct* / *Standard order* / *No AI order yet*, and the switch's own reason.
     */
    fun rows(users: List<Pair<String, String>>, devices: List<DeviceData>, switch: RerankSwitch, nowSec: Long = dev.jellystructure.nowEpochSec()): List<AiViewerDto> {
        val seen = devices.groupBy { RerankSwitch.key(it.jellyfinUserId) }.mapValues { (_, d) -> d.maxOf { it.lastSeen } / 1000 }
        val stored = switch.stored()
        var testShown = 0
        return users.sortedWith(compareBy({ it.second.lowercase() }, { it.first })).map { (id, name) ->
            val k = RerankSwitch.key(id)
            val row = stored[k]
            val choice = row?.rerank?.let { it != 0L }
            val testAccount = dev.jellystructure.suggestions.SuggestionEngine.isTestAccount(name)
            val on = choice ?: !testAccount
            val reason = when {
                choice != null -> "switched ${if (choice) "on" else "off"}".let { w -> row.set_at?.let { ago(it, nowSec, w) } ?: w }
                testAccount -> "off — test account"
                else -> "on by default"
            }
            val lastSeenAt = seen[k]?.takeIf { it > 0 }
            val ordered = switch.orderedAt(id)
            // A test account that is switched on is somebody's decision and is never folded away.
            val folded = testAccount && !on && ++testShown > SHOWN_TEST_ACCOUNTS
            AiViewerDto(
                userId = id, name = name, rerank = on, explicit = choice != null, reason = reason,
                lastSeen = lastSeenAt?.let { ago(it, nowSec, "Seen") } ?: "Never seen", lastSeenAt = lastSeenAt,
                aiOrder = when {
                    !on -> "Standard order"
                    ordered != null -> "AI order · written ${short(ordered)}"
                    else -> "No AI order yet"
                },
                aiOrderAt = ordered, test = testAccount, folded = folded,
            )
        }
    }

    /** FR-1.1 — the count line, the three tabs and the fold's own sentences, for the list [rows] shows. [aiOff] is why every switch is disabled, if it is. */
    fun summary(rows: List<AiViewerDto>, aiOff: String?): AiViewersSummary {
        val on = rows.count { it.rerank }
        val test = rows.count { it.test }
        val people = rows.size - test
        val folded = rows.count { it.folded }
        val offTest = rows.count { !it.rerank && it.test }
        return AiViewersSummary(
            line = "${rows.size} ${if (rows.size == 1) "user" else "users"} · $on switched on · ${rows.size - on} off" + if (offTest > 0 && offTest == rows.size - on) " — test account" else "",
            tabs = listOf("All ${rows.size}", "People $people", "Test accounts $test"),
            people = people, testAccounts = test,
            shownLine = if (folded > 0) "Showing ${rows.size - folded} of ${rows.size} — $folded test ${if (folded == 1) "account is" else "accounts are"} folded away" else null,
            foldedHead = if (folded > 0) "$folded more test ${if (folded == 1) "account" else "accounts"}" else null,
            foldedSub = if (folded > 0) "Every one of them off by the test-account rule. Open it to switch one on." else null,
            aiOff = aiOff,
        )
    }
}
