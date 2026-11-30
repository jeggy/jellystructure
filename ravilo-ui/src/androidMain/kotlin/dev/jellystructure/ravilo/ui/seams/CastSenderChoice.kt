package dev.jellystructure.ravilo.ui.seams

import android.content.Context
import android.content.pm.ApplicationInfo
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.ui.castown.OwnCastHost
import dev.jellystructure.ravilo.ui.castown.OwnCastSender
import kotlinx.coroutines.flow.StateFlow

/** DEB-5250 (FR-1) — which Cast sender a phone runs: Google's library, or Ravilo's own (FR-2). */
internal sealed interface CastSenderChoice {
    data object Google : CastSenderChoice
    data class Own(val reason: String) : CastSenderChoice

    /** The line under `RaviloSessions`, once per process. */
    fun logLine(): String = when (this) {
        Google -> "cast sender: google"
        is Own -> "cast sender: own ($reason)"
    }
}

/**
 * FR-1 as a pure function. [availability] is `GoogleApiAvailability.isGooglePlayServicesAvailable` (SUCCESS = 0);
 * [contextFailure] is the message of what `CastContext.getSharedInstance` threw, or null when it started (or was not
 * tried). [forcedOwn] is the debug build's switch and is never true in a release build.
 */
internal fun chooseCastSender(availability: Int, contextFailure: String?, forcedOwn: Boolean = false): CastSenderChoice = when {
    forcedOwn -> CastSenderChoice.Own("forced by the debug switch")
    availability != ConnectionResult.SUCCESS -> CastSenderChoice.Own("play services unavailable, code $availability")
    contextFailure != null -> CastSenderChoice.Own("cast context failed: $contextFailure")
    else -> CastSenderChoice.Google
}

private const val PREFS = "ravilo_cast_own"
private const val KEY_FORCE_OWN = "force_own_sender"   // `run-as <pkg>` on a debug build; a release build never reads it

/** The debug switch: only a debuggable build honours it. */
internal fun debugForcesOwnSender(ctx: Context): Boolean =
    (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_FORCE_OWN, false) }.getOrDefault(false)

/** The own sender on a phone: the household's devices come from [AndroidCastDiscovery], browsed only while someone holds it (FR-3). */
private class PhoneCastHost(private val ctx: Context) : OwnCastHost {
    override fun log(line: String) = sessionLog(line)
    override fun getPref(key: String): String? = runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null) }.getOrNull()
    override fun putPref(key: String, value: String?) {
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { if (value == null) remove(key) else putString(key, value) }.apply() }
    }
    override val devices: StateFlow<List<CastDevice>> get() = AndroidCastDiscovery.found
    override fun acquire() = AndroidCastDiscovery.acquire()
    override fun release() = AndroidCastDiscovery.release()
}

/** One choice, one sender, per process; logged once. */
internal object PhoneCastSenders {
    private var chosen: Pair<CastSenderChoice, CastSender?>? = null

    /** The own sender when this phone runs it (FR-3's routes read it), else null: Google's library is in charge. */
    fun own(ctx: Context): OwnCastSender? = get(ctx) as? OwnCastSender

    @Synchronized
    fun get(ctx: Context): CastSender? {
        chosen?.let { return it.second }
        val forced = debugForcesOwnSender(ctx)
        val availability = runCatching { GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx) }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        var google: CastSenderAndroid? = null
        var failure: String? = null
        if (!forced && availability == ConnectionResult.SUCCESS) {
            runCatching { CastSenderAndroid(ctx) }.onSuccess { google = it }.onFailure { failure = it.message ?: it::class.simpleName }
        }
        val choice = chooseCastSender(availability, failure, forced)
        sessionLog(choice.logLine())
        val sender: CastSender = google ?: OwnCastSender(PhoneCastHost(ctx))
        chosen = choice to sender
        return sender
    }
}
