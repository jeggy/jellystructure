package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.TvApiError
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-5835 FR-5 — the cause of a write that did not happen picks the toast line. */
class WriteFailedToastTest {
    private fun http(status: Int) = TvApiError.Http(status, "x")

    @Test fun noAnswerAndServerErrorsSayTheServerWasNotReached() {
        assertEquals("toast.not_saved_offline", writeFailedToastFor(RuntimeException("no route"), false).key)
        assertEquals("toast.not_saved_offline", writeFailedToastFor(http(500), false).key)
        assertEquals("toast.not_saved_offline", writeFailedToastFor(http(503), true).key)
    }

    @Test fun reauthCarriesSignInOffTvAndNothingOnTv() {
        val pointer = writeFailedToastFor(http(401), false)
        assertEquals("error.load.reauth.title", pointer.key)
        assertEquals(true, pointer.signInAction)
        val tv = writeFailedToastFor(http(401), true)
        assertEquals("error.load.reauth.title", tv.key)
        assertEquals(false, tv.signInAction)
    }

    @Test fun anythingElseSaysItWasNotSaved() {
        assertEquals("toast.not_saved", writeFailedToastFor(http(400), false).key)
        assertEquals("toast.not_saved", writeFailedToastFor(http(404), false).key)
        assertEquals(false, writeFailedToastFor(http(400), false).signInAction)
    }
}
