package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8622 (FR-7) — Google's previous and next on a cast of an episode. */
class CastEpisodeQueueTest {
    private val film = listOf("PAUSE", "SEEK", "STREAM_VOLUME", "STREAM_MUTE", "EDIT_TRACKS")

    @Test fun nextOnlyTheFirstEpisode() =
        assertEquals(film + "QUEUE_NEXT", castEpisodeCommands(film, hasNext = true, hasPrevious = false))

    @Test fun previousOnlyTheLastEpisode() =
        assertEquals(film + "QUEUE_PREV", castEpisodeCommands(film, hasNext = false, hasPrevious = true))

    @Test fun bothInTheMiddle() =
        assertEquals(film + listOf("QUEUE_NEXT", "QUEUE_PREV"), castEpisodeCommands(film, hasNext = true, hasPrevious = true))

    @Test fun aFilmOrAnEpisodeWithNoListAdvertisesNeither() =
        assertEquals(film, castEpisodeCommands(film, hasNext = false, hasPrevious = false))

    @Test fun aBaseThatAlreadyNamesQueueCommandsIsNotDoubled() =
        assertEquals(film + "QUEUE_NEXT", castEpisodeCommands(film + listOf("QUEUE_NEXT", "QUEUE_PREV"), hasNext = true, hasPrevious = false))

    @Test fun nextAndPreviousMessagesRouteToTheirEpisode() {
        assertEquals(CastEpisodeQueueRoute.Next, castEpisodeQueueRoute("QUEUE_NEXT", null, hasNext = true, hasPrevious = true))
        assertEquals(CastEpisodeQueueRoute.Previous, castEpisodeQueueRoute("QUEUE_PREV", null, hasNext = true, hasPrevious = true))
    }

    @Test fun aJumpOfOneStepEitherWayRoutes() {
        assertEquals(CastEpisodeQueueRoute.Next, castEpisodeQueueRoute("QUEUE_UPDATE", 1, hasNext = true, hasPrevious = false))
        assertEquals(CastEpisodeQueueRoute.Previous, castEpisodeQueueRoute("QUEUE_UPDATE", -1, hasNext = false, hasPrevious = true))
    }

    @Test fun theLastEpisodeHasNoNextToRoute() {
        assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute("QUEUE_NEXT", null, hasNext = false, hasPrevious = true))
        assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute("QUEUE_UPDATE", 1, hasNext = false, hasPrevious = true))
    }

    @Test fun theFirstEpisodeHasNoPreviousToRoute() =
        assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute("QUEUE_PREV", null, hasNext = true, hasPrevious = false))

    @Test fun aFilmRoutesNothing() {
        for ((type, jump) in listOf("QUEUE_NEXT" to null, "QUEUE_PREV" to null, "QUEUE_UPDATE" to 1, "QUEUE_UPDATE" to -1))
            assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute(type, jump, hasNext = false, hasPrevious = false))
    }

    @Test fun anUpdateWithNoStepIsNotOurs() {
        assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute("QUEUE_UPDATE", null, hasNext = true, hasPrevious = true))
        assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute("QUEUE_UPDATE", 0, hasNext = true, hasPrevious = true))
        assertEquals(CastEpisodeQueueRoute.PassThrough, castEpisodeQueueRoute("PAUSE", 1, hasNext = true, hasPrevious = true))
    }
}
