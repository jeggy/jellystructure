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

    // ─── DEB-9203 (FR-12) — a Ready row with package_version is compared as a package ──────────────────────────

    private fun packaged(on: InstalledRavilo?, package_: String? = "2.0.0", tag: String = "v1.71") =
        TvCard(SamsungTv("1.1.1.1", "UE55RU7445", "Living", "5.0", true, null), row("READY").copy(readyFromRelease = tag, packageVersion = package_), on)
    private fun at(major: Int, minor: Int) = InstalledRavilo.Version(RaviloVersion(major, minor))

    @Test fun aPackageNotOnTheTvInstalls() {
        val card = packaged(InstalledRavilo.NotInstalled)
        assertEquals(CardAction.INSTALL, card.action); assertTrue(card.packaged); assertEquals("2.0", card.latestText)
    }

    @Test fun aTvWithAnOlderPackageUpdates() {
        val card = packaged(at(2, 0), package_ = "2.1.0")
        assertEquals(CardAction.UPDATE, card.action); assertEquals("2.1", card.latestText)
    }

    @Test fun aTvWithTheSamePackageIsUpToDate() = assertEquals(CardAction.UP_TO_DATE, packaged(at(2, 0)).action)

    @Test fun aTvStillOnAReleaseTagUpdatesToThePackage() = assertEquals(CardAction.UPDATE, packaged(at(1, 71)).action)

    @Test fun theTagIsNotWhatAPackagedRowIsComparedWith() {
        // 1.71 is not older than a 1.70 tag, but the row's package is 2.0: the package decides.
        assertEquals(CardAction.UPDATE, packaged(at(1, 71), tag = "v1.70").action)
    }

    @Test fun aRowWithoutThePackageFieldKeepsTheTagComparison() {
        assertTrue(!packaged(at(1, 70), package_ = null).packaged)
        assertEquals(CardAction.UPDATE, packaged(at(1, 70), package_ = null).action)
        assertEquals("1.71", packaged(at(1, 70), package_ = null).latestText)
        assertEquals(CardAction.UP_TO_DATE, packaged(at(1, 71), package_ = null).action)
        assertEquals(CardAction.INSTALL, packaged(InstalledRavilo.NotInstalled, package_ = null).action)
    }

    @Test fun aPackageVersionThatDoesNotParseFallsBackToTheTag() {
        val card = packaged(at(1, 70), package_ = "none")
        assertTrue(!card.packaged); assertEquals(CardAction.UPDATE, card.action); assertEquals("1.71", card.latestText)
    }

    @Test fun onlyAReadyRowIsPackaged() = assertTrue(!TvCard(null, row("APPROVED").copy(packageVersion = "2.0.0")).packaged)
}
