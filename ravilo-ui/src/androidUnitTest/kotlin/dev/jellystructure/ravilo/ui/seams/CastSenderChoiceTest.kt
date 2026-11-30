package dev.jellystructure.ravilo.ui.seams

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-5250 (FR-1) — a phone runs Google's sender when it can start, and our own when it cannot. */
class CastSenderChoiceTest {
    private val success = 0
    private val serviceMissing = 1

    @Test fun `play services present and the context starts is google`() {
        val c = chooseCastSender(success, contextFailure = null)
        assertEquals(CastSenderChoice.Google, c)
        assertEquals("cast sender: google", c.logLine())
    }

    @Test fun `play services missing is own, and says the code`() {
        val c = chooseCastSender(serviceMissing, contextFailure = null)
        assertEquals(CastSenderChoice.Own("play services unavailable, code 1"), c)
        assertEquals("cast sender: own (play services unavailable, code 1)", c.logLine())
    }

    @Test fun `a cast context that throws is own, and says why`() {
        assertEquals("cast sender: own (cast context failed: boom)", chooseCastSender(success, "boom").logLine())
    }

    @Test fun `the debug switch forces own even with play services`() {
        assertEquals(CastSenderChoice.Own("forced by the debug switch"), chooseCastSender(success, null, forcedOwn = true))
    }
}
