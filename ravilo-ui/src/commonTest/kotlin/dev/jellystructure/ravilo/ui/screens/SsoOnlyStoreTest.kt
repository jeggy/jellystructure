package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.PairResult
import dev.jellystructure.shared.tv.TvApiError
import dev.jellystructure.shared.tv.TvSession
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-6523 (FR-5) — the sign-in screen's rules when the server signs in with single sign-on only, on a fake API and a fake platform: the one
 * provider that starts by itself on a fresh arrival, once per process, and every way it does not (the other providers, the other arrivals, the
 * ends of an attempt), the line for no provider, the redraw after a refused submit, and a held TV code that rides the attempt.
 */
class SsoOnlyStoreTest {
    private val pair = PairResult(TvSession("d", "u", "Anna", isAdmin = false), "token")
    private val tvHold = "/account/tv/K7P4QX"

    private class FakeApi(var names: List<String>, var passwordSignIn: Boolean = false) : SsoApi {
        var startAnswer: () -> SsoAttemptStart = { SsoAttemptStart("https://idp.example.net/authorize?state=x", SsoAttempt("a1", "s3cret")) }
        var claimAnswer: () -> PairResult = { error("no claim expected") }
        var listReads = 0
        val starts = mutableListOf<String>()
        override suspend fun providers(): List<String> = names
        override suspend fun list(): SsoList { listReads++; return SsoList(names, passwordSignIn) }
        override suspend fun start(provider: String, deviceId: String, deviceName: String?, returnTo: String): SsoAttemptStart {
            starts += provider
            return startAnswer()
        }
        override suspend fun claim(attemptId: String, secret: String, handoff: String): PairResult = claimAnswer()
    }

    private class FakeListener(override val returnTo: String) : SsoListener
    private class FakePlatform : SsoPlatform {
        val opened = mutableListOf<String>()
        var kept: SsoAttempt? = null
        override fun listen(closeTabText: String): SsoListener = FakeListener("app")
        override fun open(authorizeUrl: String) { opened += authorizeUrl }
        override fun persist(attempt: SsoAttempt?) { kept = attempt }
        override fun recall(): SsoAttempt? = kept
    }

    private fun TestScope.store(
        api: FakeApi, gate: SsoAutoStart = SsoAutoStart(), inbox: SsoReturnInbox = SsoReturnInbox(), attemptMs: Long = SSO_ATTEMPT_MS,
        held: () -> String? = { null }, restored: MutableList<String> = mutableListOf(), paired: MutableList<PairResult> = mutableListOf(),
    ) = SsoSignInStore(api, backgroundScope, { "dev-1" }, { "Anna's phone" }, { paired += it }, held, { restored += it }, inbox, attemptMs, gate)

    // ─── the setting reaches the screen ────────────────────────────────────────

    @Test fun `the store reads passwordSignIn from the list and a plain server leaves it true`() = runTest {
        val off = store(FakeApi(listOf("Harbour ID"), passwordSignIn = false)); off.attach(FakePlatform(), null); runCurrent()
        assertFalse(off.passwordSignIn.value)
        val on = store(FakeApi(listOf("Harbour ID"), passwordSignIn = true)); on.attach(FakePlatform(), null); runCurrent()
        assertTrue(on.passwordSignIn.value)
        assertTrue(store(FakeApi(emptyList())).passwordSignIn.value, "unknown until read")
    }

    @Test fun `an API that only knows the names reads as password sign-in on`() = runTest {
        val api = object : SsoApi {
            override suspend fun providers() = listOf("Harbour ID")
            override suspend fun start(provider: String, deviceId: String, deviceName: String?, returnTo: String) = error("no")
            override suspend fun claim(attemptId: String, secret: String, handoff: String) = error("no")
        }
        assertEquals(SsoList(listOf("Harbour ID"), passwordSignIn = true), api.list())
    }

    // ─── it starts by itself, once ─────────────────────────────────────────────

    @Test fun `one provider on a fresh arrival is started at once and waits`() = runTest {
        val api = FakeApi(listOf("Harbour ID")); val platform = FakePlatform()
        val s = store(api); s.attach(platform, null, fresh = true, closeTabText = "close"); runCurrent()
        assertEquals(listOf("Harbour ID"), api.starts)
        assertEquals(listOf("https://idp.example.net/authorize?state=x"), platform.opened)
        assertEquals(SsoState.Waiting("Harbour ID"), s.state.value)
    }

    @Test fun `it starts only once per process whatever screen asks next`() = runTest {
        val gate = SsoAutoStart(); val api = FakeApi(listOf("Harbour ID"))
        store(api, gate).attach(FakePlatform(), null, fresh = true); runCurrent()
        val second = store(api, gate); second.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertEquals(1, api.starts.size)
        assertEquals(SsoState.Idle, second.state.value)
    }

    @Test fun `with password sign-in on nothing starts by itself and the gate stays armed`() = runTest {
        val gate = SsoAutoStart(); val api = FakeApi(listOf("Harbour ID"), passwordSignIn = true)
        val s = store(api, gate); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty())
        assertEquals(SsoState.Idle, s.state.value)
        assertTrue(gate.take())
    }

    @Test fun `several providers draw their buttons and start nothing`() = runTest {
        val api = FakeApi(listOf("Harbour ID", "Fjord Login"))
        val s = store(api); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty())
        assertEquals(listOf("Harbour ID", "Fjord Login"), s.providers.value)
        assertEquals(SsoState.Idle, s.state.value)
    }

    @Test fun `an empty list starts nothing and says so by having no names`() = runTest {
        val api = FakeApi(emptyList())
        val s = store(api); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty())
        assertEquals(emptyList<String>(), s.providers.value)
        assertFalse(s.passwordSignIn.value)
    }

    @Test fun `a screen that is not a fresh arrival starts nothing and disarms the gate`() = runTest {
        // Add profile: a second person needs the chance to pick another account at the identity provider.
        val gate = SsoAutoStart(); val api = FakeApi(listOf("Harbour ID"))
        val s = store(api, gate); s.attach(FakePlatform(), null, fresh = false); runCurrent()
        assertTrue(api.starts.isEmpty())
        assertEquals(listOf("Harbour ID"), s.providers.value)
        assertFalse(gate.take())
    }

    @Test fun `a return in flight or an attempt kept across a reload never starts another`() = runTest {
        val inbox = SsoReturnInbox().apply { offer(SsoReturn("a1", "h")) }; val api = FakeApi(listOf("Harbour ID"))
        store(api, inbox = inbox).attach(FakePlatform(), null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty(), "?signin= on Ravilo Web")
        val platform = FakePlatform().apply { kept = SsoAttempt("a1", "s3cret") }
        store(api).attach(platform, null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty(), "an attempt the page kept")
    }

    @Test fun `a TV has no platform and starts nothing`() = runTest {
        val api = FakeApi(listOf("Harbour ID"))
        store(api).attach(null, null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty())
    }

    // ─── and never again ───────────────────────────────────────────────────────

    @Test fun `after Cancel the single button is drawn and nothing starts again`() = runTest {
        val gate = SsoAutoStart(); val api = FakeApi(listOf("Harbour ID"))
        val s = store(api, gate); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        s.cancel(); runCurrent()
        assertEquals(SsoState.Idle, s.state.value)
        assertEquals(listOf("Harbour ID"), s.providers.value)
        s.refresh(); runCurrent()
        store(api, gate).attach(FakePlatform(), null, fresh = true); runCurrent()
        assertEquals(1, api.starts.size)
    }

    @Test fun `after a failed start the error is drawn and nothing starts again`() = runTest {
        val gate = SsoAutoStart(); val api = FakeApi(listOf("Harbour ID")).apply { startAnswer = { throw TvApiError.Http(429, "never shown") } }
        val s = store(api, gate); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertEquals(SsoState.Errored(SsoErrorKind.UNREACHABLE), s.state.value)
        s.dismissError(); s.refresh(); runCurrent()
        assertEquals(SsoState.Idle, s.state.value)
        assertEquals(1, api.starts.size)
    }

    @Test fun `after a failed claim nothing starts again`() = runTest {
        val gate = SsoAutoStart(); val inbox = SsoReturnInbox(); val api = FakeApi(listOf("Harbour ID")).apply { claimAnswer = { throw TvApiError.Http(401, "never shown") } }
        val s = store(api, gate, inbox); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        inbox.offer(SsoReturn("a1", "bad")); runCurrent()
        assertEquals(SsoState.Errored(SsoErrorKind.FAILED), s.state.value)
        s.dismissError(); s.refresh(); runCurrent()
        assertEquals(1, api.starts.size)
        assertEquals(SsoState.Idle, s.state.value)
    }

    @Test fun `after the ten minutes nothing starts again`() = runTest {
        val api = FakeApi(listOf("Harbour ID"))
        val s = store(api, attemptMs = 600_000); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        advanceTimeBy(601_000); runCurrent()
        assertEquals(SsoState.Errored(SsoErrorKind.FAILED), s.state.value)
        s.dismissError(); s.refresh(); runCurrent()
        assertEquals(1, api.starts.size)
    }

    @Test fun `a tap disarms the gate for the rest of the process`() = runTest {
        val gate = SsoAutoStart(); val api = FakeApi(listOf("Harbour ID", "Fjord Login"))
        val s = store(api, gate); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        s.start("Fjord Login", "c"); runCurrent()
        assertFalse(gate.take(), "a tap is the viewer choosing")
    }

    @Test fun `a disarmed gate starts nothing on a fresh arrival`() = runTest {
        // What a profile at launch, or any sign-in (persistSignIn), leaves behind: a later sign-in screen is a sign-out's.
        val gate = SsoAutoStart(); gate.disarm()
        val api = FakeApi(listOf("Harbour ID"))
        store(api, gate).attach(FakePlatform(), null, fresh = true); runCurrent()
        assertTrue(api.starts.isEmpty())
    }

    // ─── no provider, and a refused submit ─────────────────────────────────────

    @Test fun `a start answered unavailable leaves no provider and Retry reads the list again`() = runTest {
        val api = FakeApi(listOf("Harbour ID")).apply { startAnswer = { throw TvApiError.Http(503, "never shown") } }
        val s = store(api); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertEquals(emptyList<String>(), s.providers.value)
        assertFalse(s.passwordSignIn.value, "the line, not the form")
        val reads = api.listReads
        api.startAnswer = { SsoAttemptStart("https://idp.example.net/a", SsoAttempt("a2", "s2")) }
        s.refresh(); runCurrent()
        assertEquals(reads + 1, api.listReads)
        assertEquals(listOf("Harbour ID"), s.providers.value)
        assertEquals(1, api.starts.size, "Retry offers the button and starts nothing")
    }

    @Test fun `refresh redraws a screen that had drawn the form`() = runTest {
        // The read failed (so the form was drawn, the setting unknown); the submit then answered 403 sso_only and the list is read again.
        val api = FakeApi(emptyList(), passwordSignIn = true)
        val s = store(api); s.attach(FakePlatform(), null, fresh = true); runCurrent()
        assertTrue(s.passwordSignIn.value)
        api.passwordSignIn = false; api.names = listOf("Harbour ID", "Fjord Login")
        s.refresh(); runCurrent()
        assertFalse(s.passwordSignIn.value)
        assertEquals(listOf("Harbour ID", "Fjord Login"), s.providers.value)
        assertTrue(api.starts.isEmpty())
    }

    @Test fun `only a 403 with the sso_only reason is the sso_only answer`() {
        assertTrue(TvApiError.Http(403, """{"reason":"sso_only"}""").isSsoOnly)
        assertFalse(TvApiError.Http(403, "").isSsoOnly, "an empty-body 403 is another answer")
        assertFalse(TvApiError.Http(403, """{"reason":"other"}""").isSsoOnly)
        assertFalse(TvApiError.Http(401, """{"reason":"sso_only"}""").isSsoOnly)
        assertFalse(TvApiError.Http(403, "not json").isSsoOnly)
    }

    // ─── a held TV code ────────────────────────────────────────────────────────

    @Test fun `a code held for Sign in a TV rides the attempt that started by itself and comes back with its claim`() = runTest {
        val platform = FakePlatform()
        val api = FakeApi(listOf("Harbour ID"))
        store(api, held = { tvHold }).attach(platform, null, fresh = true); runCurrent()
        assertEquals(tvHold, platform.kept?.heldRoute, "kept in the platform's memory (sessionStorage on the web)")
        // The page reloads: nothing in memory, the return in the inbox, and the gate does not start a second attempt.
        val inbox = SsoReturnInbox(); val restored = mutableListOf<String>(); val order = mutableListOf<String>()
        val reloaded = SsoSignInStore(
            FakeApi(listOf("Harbour ID")).apply { claimAnswer = { pair } }, backgroundScope, { "dev-1" }, { null },
            { order += "paired" }, { null }, { restored += it; order += "held" }, inbox, SSO_ATTEMPT_MS, SsoAutoStart(),
        )
        inbox.offer(SsoReturn("a1", "hand-off"))
        reloaded.attach(platform, null, fresh = true); runCurrent()
        assertEquals(listOf(tvHold), restored)
        assertEquals(listOf("held", "paired"), order)
        assertNull(platform.kept)
        assertIs<SsoState>(reloaded.state.value)
    }
}
