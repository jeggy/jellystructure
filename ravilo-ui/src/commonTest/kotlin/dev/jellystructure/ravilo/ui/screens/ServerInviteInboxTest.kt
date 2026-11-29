package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-5850 (FR-5, FR-6) — what an invite link's `s` may become: an `https` origin, kept once, and dropped with a saved address. */
class ServerInviteInboxTest {
    private fun fresh() { ServerInviteInbox.takeFor("") }

    @Test fun `an https origin is kept once`() {
        fresh()
        ServerInviteInbox.offer("https://media.example.org")
        assertEquals("https://media.example.org", ServerInviteInbox.takeFor(""))
        assertNull(ServerInviteInbox.takeFor(""))
    }

    @Test fun `a port is kept and the scheme's case does not matter`() {
        fresh()
        ServerInviteInbox.offer("HTTPS://media.example.org:8443")
        assertEquals("HTTPS://media.example.org:8443", ServerInviteInbox.takeFor(""))
    }

    @Test fun `a path or a query or a fragment or user info or http or nothing is dropped`() {
        fresh()
        for (bad in listOf(
            "https://media.example.org/", "https://media.example.org/join", "https://media.example.org?x=1", "https://media.example.org#x",
            "https://user@media.example.org", "https://user:pw@media.example.org", "http://media.example.org", "media.example.org",
            "https://", "https://:8443", "https://media.example.org:", "https://media.example.org:99999999", "https://a b.example.org",
            "https://media.example.org\nhttps://other.example.org", "javascript:alert(1)", "", null,
        )) {
            ServerInviteInbox.offer(bad)
            assertNull(ServerInviteInbox.takeFor(""), "dropped: $bad")
        }
    }

    @Test fun `a bad link leaves a held value alone`() {
        fresh()
        ServerInviteInbox.offer("https://media.example.org")
        ServerInviteInbox.offer("https://other.example.org/join")
        assertEquals("https://media.example.org", ServerInviteInbox.takeFor(""))
    }

    @Test fun `a saved address drops the invite whatever it names`() {
        fresh()
        ServerInviteInbox.offer("https://other.example.org")
        assertNull(ServerInviteInbox.takeFor("https://media.example.org"))
        assertNull(ServerInviteInbox.takeFor(""), "and it is spent, not held for a later Wrong server?")
    }
}
