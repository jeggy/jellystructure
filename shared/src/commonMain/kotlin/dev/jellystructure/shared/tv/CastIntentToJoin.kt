package dev.jellystructure.shared.tv

// DEB-11727 — the Cast sheet's Ravilo icon (Play services' Cast remote control) opens the phone app through the console's
// *Intent to Join* URI. One constant, so the admin card (FR-5), the phone's check (FR-2) and the manifest filter (FR-1,
// proved against this by a test) cannot drift.

/** DEB-11727 (FR-1) — the app's own reverse-domain scheme (DEB-2233), so one APK serves every deployment with no App Link to verify. */
const val CAST_INTENT_TO_JOIN_SCHEME = "dev.jellystructure.ravilo"
const val CAST_INTENT_TO_JOIN_HOST = "cast"
const val CAST_INTENT_TO_JOIN_PATH = "/intent-to-join"

/** DEB-11727 (FR-1) — what the console's *Intent to Join URI* field holds. */
const val CAST_INTENT_TO_JOIN_URI = "$CAST_INTENT_TO_JOIN_SCHEME://$CAST_INTENT_TO_JOIN_HOST$CAST_INTENT_TO_JOIN_PATH"

/**
 * DEB-11727 (FR-1, FR-2) — is a `VIEW` intent's data the Intent to Join URI? Scheme, host and path only: a query is ignored (open question 2),
 * and `/signin`, `/join` and a TV link (`https://…/tv`) are never it. [path] is the URI's decoded path, `null` or empty when it has none.
 */
fun isCastIntentToJoin(scheme: String?, host: String?, path: String?): Boolean =
    scheme.equals(CAST_INTENT_TO_JOIN_SCHEME, ignoreCase = true) && host.equals(CAST_INTENT_TO_JOIN_HOST, ignoreCase = true) && path == CAST_INTENT_TO_JOIN_PATH

/** DEB-11727 (FR-4) — how long after joining the server's session list has to name the cast. */
const val CAST_JOIN_MATCH_WINDOW_MS = 5_000L

/** DEB-11727 (FR-4) — what the phone does with the Cast link it just joined. */
enum class CastJoinDecision {
    /** No decision yet: the session list has not named this cast, and the window is still open. */
    WAIT,
    /** The server's row for this cast is controllable: keep the link, open the one remote. */
    KEEP,
    /** The server's row is not controllable (someone else's cast, household switch off): end the link without stopping the receiver, open the remote view-only. */
    DROP_VIEW_ONLY,
    /** The server did not name the cast within the window: end the link the same way, and stay where it was. */
    DROP_STAY,
}

/** DEB-11727 (FR-4) — the server's live row for the Cast device [deviceId] (`target.cast_device_id`); the newest when two name it. */
fun castJoinRow(deviceId: String?, sessions: List<SessionView>): SessionView? =
    deviceId?.takeIf { it.isNotBlank() }?.let { id -> sessions.filter { it.state != "ended" && it.target.castDeviceId == id }.maxByOrNull { it.createdAt } }

/**
 * DEB-11727 (FR-4) — the one rule, the server's (one-remote FR-8, R369 FR-R369-3), as a pure function of the joined Cast device's id, the session list
 * and how long ago the phone joined. It is evaluated on every list change and once when the window ends; a cast named at or before the window's end is
 * decided on that row, and the first evaluation past it (nothing earlier decided) is [CastJoinDecision.DROP_STAY] whatever the list holds.
 */
fun castJoinDecision(deviceId: String?, sessions: List<SessionView>, elapsedMs: Long): CastJoinDecision {
    if (elapsedMs > CAST_JOIN_MATCH_WINDOW_MS) return CastJoinDecision.DROP_STAY
    val row = castJoinRow(deviceId, sessions) ?: return if (elapsedMs >= CAST_JOIN_MATCH_WINDOW_MS) CastJoinDecision.DROP_STAY else CastJoinDecision.WAIT
    return if (row.controllable) CastJoinDecision.KEEP else CastJoinDecision.DROP_VIEW_ONLY
}
