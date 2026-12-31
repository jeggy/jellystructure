package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.CAST_INTENT_TO_JOIN_HOST
import dev.jellystructure.shared.tv.CAST_INTENT_TO_JOIN_PATH
import dev.jellystructure.shared.tv.CAST_INTENT_TO_JOIN_SCHEME
import dev.jellystructure.shared.tv.isCastIntentToJoin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** DEB-11727 (FR-1, FR-2, acceptance 1) — the Intent to Join URI reaches only the join handler, and no other link reaches it. */
class PhoneLinksTest {
    private val s = CAST_INTENT_TO_JOIN_SCHEME
    private val h = CAST_INTENT_TO_JOIN_HOST
    private val p = CAST_INTENT_TO_JOIN_PATH

    @Test fun `the join URI reaches none of the sign-in return, the invite or the TV link`() {
        assertFalse(isSsoReturnLink(s, p))
        assertFalse(isServerInviteLink(p), "the invite inbox's path == \"/join\" check skips it")
        assertNull(tvCodeFromLocation(p, "?c=ABCD-EFGH"), "even with a code in its query: a TV link is read from /tv only")
        assertEquals(PhoneLink.CAST_JOIN, phoneLinkOf(s, h, p))
    }

    @Test fun `the other links never reach the join handler`() {
        assertEquals(PhoneLink.SSO_RETURN, phoneLinkOf(s, null, "/signin"))
        assertEquals(PhoneLink.SERVER_INVITE, phoneLinkOf(s, null, "/join"))
        assertEquals(PhoneLink.SERVER_INVITE, phoneLinkOf("https", "media.example.org", "/join"))
        assertEquals(PhoneLink.TV_LINK, phoneLinkOf("https", "media.example.org", "/tv"))
        assertFalse(isCastIntentToJoin(s, null, "/signin"))
        assertFalse(isCastIntentToJoin(s, null, "/join"))
        assertFalse(isCastIntentToJoin("https", "media.example.org", "/tv"))
        assertFalse(isCastIntentToJoin("https", h, "/join"))
    }

    @Test fun `the inbox is taken once`() {
        CastJoinInbox.take()
        CastJoinInbox.offer(CastJoinOpen("abc"))
        assertEquals(CastJoinOpen("abc"), CastJoinInbox.take())
        assertNull(CastJoinInbox.take())
    }
}
