package dev.jellystructure.ravilo.ui.samsungtv

import dev.jellystructure.shared.tv.SamsungTvRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-6188 (FR-16) — a request's card always has an action, except an Approved card waiting for a release. */
class TvOverviewTest {
    private fun row(state: String) = SamsungTvRequest(
        id = 1, duid = "EXCKEBBVWCGFC", model = "UE55RU7445", tizenVersion = "5.0", name = "Living", state = state, createdAt = 1, readyFromRelease = "v1.71",
    )

    @Test fun anUnfoundReadyCardInstalls() {
        val card = TvCard(null, row("READY")); assertEquals(CardAction.INSTALL, card.action); assertTrue(card.unfound)
    }

    @Test fun anUnfoundRejectedCardAsksAgain() = assertEquals(CardAction.ASK_AGAIN, TvCard(null, row("REJECTED")).action)

    @Test fun anApprovedCardWaitingForAReleaseStillHasNoAction() = assertEquals(CardAction.NONE, TvCard(null, row("APPROVED")).action)

    @Test fun aRequestedCardKeepsWithdrawWhetherOrNotItWasFound() {
        assertEquals(CardAction.WITHDRAW, TvCard(null, row("REQUESTED")).action)
        assertEquals(CardAction.WITHDRAW, TvCard(SamsungTv("1.1.1.1", "UE55RU7445", "Living", "5.0", true, null), row("REQUESTED")).action)
    }
}
