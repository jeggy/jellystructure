package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.seams.CastRoute
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R329 (found live 2026-10-09, Mac) — a film is never cast to an audio-only speaker a music cast is on. */
class CastVideoTargetTest {
    private fun route(name: String, kind: String, selected: Boolean = false) = CastRoute(id = name, name = name, selected = selected, select = {}, kind = kind)
    private val routes = listOf(route("Guest room", "speaker"), route("Living room TV", "display"), route("Guest room + 1", "group"))

    @Test fun `a link on a speaker leaves a film to this device`() {
        assertFalse(castsVideoTo(routes, "Guest room"))
        assertFalse(castsVideoTo(routes, "Guest room + 1"))   // a group led by a speaker
    }

    @Test fun `a link on a display casts the film`() {
        assertTrue(castsVideoTo(routes, "Living room TV"))
    }

    @Test fun `a link whose route is not known yet still casts`() {
        assertTrue(castsVideoTo(emptyList(), "Somewhere"))
    }

    // DEB-6859 (DEB-2628 FR-11) — on the Pixel 7 the list had no route of its own for the linked speaker, the station went to the
    // phone ("a display is never sent one" read the unknown link as a display) and Play on… lost the row's route.
    @Test fun `a link whose route left the list stays on the speaker the list showed`() {
        val seen = mutableSetOf<String>()
        rememberSpeakers(seen, routes)
        val during = listOf(route("Living room TV", "display"), route("Guest room", "group", selected = true))
        assertFalse(castsVideoTo(during, "Guest room", seen))
        assertFalse(castsVideoTo(during, "Guest room + 1", seen))
        assertTrue(castsVideoTo(during, "Living room TV", seen))
    }

    @Test fun `a link whose route was never seen still casts`() {
        assertTrue(castsVideoTo(listOf(route("Guest room", "group", selected = true)), "Guest room", emptySet()))
    }

    @Test fun `a place listed twice reads as a speaker when either listing does`() {
        val twice = listOf(route("Guest room", "display"), route("Guest room", "speaker"))
        assertFalse(castsVideoTo(twice, "Guest room"))
        val seen = mutableSetOf<String>()
        rememberSpeakers(seen, twice)
        assertTrue("Guest room" in seen)
    }

    @Test fun `the selected listing speaks for the link`() {
        val twice = listOf(route("Guest room", "speaker"), route("Guest room", "display", selected = true))
        assertTrue(castsVideoTo(twice, "Guest room"))
    }

    @Test fun `a place shown as something else forgets that it was a speaker`() {
        val seen = mutableSetOf("Guest room")
        rememberSpeakers(seen, listOf(route("Guest room", "display")))
        assertFalse("Guest room" in seen)
    }
}
