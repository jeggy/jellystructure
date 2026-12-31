package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-2051 FR-2 (amended; DEB-2275) — the message produced by an ApplyResult after applyChanges(). */
class ApplyResultTest {

    private fun result(
        failed: Boolean = false,
        refused: Boolean = false,
        othersApplied: Boolean = false,
        reorderQueued: Boolean = false,
    ) = ApplyResult(failed, refused, othersApplied, reorderQueued)

    @Test fun `refusal only produces no message`() {
        assertEquals(null, result(refused = true).messageOf())
    }

    @Test fun `refusal with other applied changes shows applied`() {
        assertEquals("Changes applied", result(refused = true, othersApplied = true).messageOf())
    }

    @Test fun `refusal with reorder queued shows reorder message`() {
        assertEquals("Changes applied — reorder queued, see Activity ▸ Jobs", result(refused = true, othersApplied = true, reorderQueued = true).messageOf())
    }

    @Test fun `refusal with failure shows failure`() {
        assertEquals("Some changes failed — see details", result(failed = true, refused = true).messageOf())
    }

    @Test fun `normal path with no refusal shows applied`() {
        assertEquals("Changes applied", result().messageOf())
        assertEquals("Changes applied", result(othersApplied = true).messageOf())
    }

    @Test fun `normal path with reorder queued shows reorder message`() {
        assertEquals("Changes applied — reorder queued, see Activity ▸ Jobs", result(reorderQueued = true).messageOf())
    }

    @Test fun `failure without refusal shows failure`() {
        assertEquals("Some changes failed — see details", result(failed = true).messageOf())
    }

    @Test fun `failure with a detail shows the detail`() {
        val r = ApplyResult(failed = true, refused = false, othersApplied = false, reorderQueued = false, failureDetail = "Could not write header for output file #0")
        assertEquals("Some changes failed — Could not write header for output file #0", r.messageOf())
    }

    @Test fun `failure with a blank detail shows today's text`() {
        assertEquals("Some changes failed — see details", ApplyResult(true, false, false, false, "  ").messageOf())
    }
}
