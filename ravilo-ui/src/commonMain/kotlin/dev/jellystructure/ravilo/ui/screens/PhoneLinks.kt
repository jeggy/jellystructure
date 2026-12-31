package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.isCastIntentToJoin

/** DEB-2233 (FR-11) — the sign-in return's address: `dev.jellystructure.ravilo:/signin?…`. */
fun isSsoReturnLink(scheme: String?, path: String?): Boolean = scheme == "dev.jellystructure.ravilo" && path == "/signin"

/** DEB-5850 (FR-5) — an invite link's address: `/join` on the app's scheme or on the App Link host. */
fun isServerInviteLink(path: String?): Boolean = path == "/join"

/**
 * DEB-11727 (FR-1, acceptance 1) — the one inbox a `VIEW` link's address is for. The Intent to Join URI reaches only [PhoneLink.CAST_JOIN]; `/signin`,
 * `/join` and a TV link never do. A TV link's code is read from `/tv` ([tvCodeFromLocation]).
 */
enum class PhoneLink { SSO_RETURN, SERVER_INVITE, TV_LINK, CAST_JOIN, NONE }

fun phoneLinkOf(scheme: String?, host: String?, path: String?): PhoneLink = when {
    isCastIntentToJoin(scheme, host, path) -> PhoneLink.CAST_JOIN
    isSsoReturnLink(scheme, path) -> PhoneLink.SSO_RETURN
    isServerInviteLink(path) -> PhoneLink.SERVER_INVITE
    path == "/tv" -> PhoneLink.TV_LINK
    else -> PhoneLink.NONE
}
