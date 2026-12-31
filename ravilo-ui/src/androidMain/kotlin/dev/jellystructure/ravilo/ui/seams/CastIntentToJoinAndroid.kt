package dev.jellystructure.ravilo.ui.seams

import android.content.Context
import android.content.Intent
import dev.jellystructure.ravilo.ui.TokenStore
import dev.jellystructure.ravilo.ui.raviloBaseUrl
import dev.jellystructure.ravilo.ui.screens.CastJoinInbox
import dev.jellystructure.ravilo.ui.screens.CastJoinOpen
import dev.jellystructure.ravilo.ui.screens.MultiTokenStore
import dev.jellystructure.shared.tv.isCastIntentToJoin

/** DEB-11727 (FR-2) — a viewer is signed in when the app has a server and a device token for the active profile. */
internal fun raviloSignedIn(): Boolean = raviloBaseUrl().isNotEmpty() && (MultiTokenStore.getActive()?.deviceToken ?: TokenStore.get()) != null

/** DEB-11727 (FR-1, FR-2) — [intent] is a `VIEW` of exactly the Intent to Join URI (scheme, host and path; a query is ignored). */
fun isCastIntentToJoinIntent(intent: Intent?): Boolean {
    val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return false
    return isCastIntentToJoin(uri.scheme, uri.host, uri.path)
}

/**
 * DEB-11727 (FR-2, FR-3) — acts on Play services' Intent to Join, from the activity's `onResume`. Ravilo is already in front: signed out, there is nothing
 * to do (the sign-in screen is what shows, and nothing is kept for after it); with the app's own sender (no Play services) nothing more either. With
 * Google's library the phone joins the cast ([CastSenderAndroid.joinFrom]) — or, holding a Cast link already, opens the remote of that cast.
 */
fun handleCastIntentToJoin(context: Context, intent: Intent) {
    if (!raviloSignedIn()) return
    val google = PhoneCastSenders.get(context.applicationContext) as? CastSenderAndroid ?: return
    if (!google.joinFrom(intent)) CastJoinInbox.offer(CastJoinOpen(null))
}
