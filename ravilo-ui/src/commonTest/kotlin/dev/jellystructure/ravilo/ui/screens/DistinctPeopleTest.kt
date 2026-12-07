package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.Person
import kotlin.test.Test
import kotlin.test.assertEquals

class DistinctPeopleTest {
    private fun p(id: String, name: String) = Person(id = id, name = name, role = null, imageUrl = null)

    @Test fun repeatedIdShowsOnceKeepingTheFirst() {
        val cast = listOf(p("2839461", "First"), p("2839461", "Second"), p("2839461", "Third"), p("4459", "B"), p("98065", "C"))
        val out = cast.distinctPeople()
        assertEquals(listOf("2839461", "4459", "98065"), out.map { it.id })
        assertEquals("First", out.first().name)
    }

    @Test fun uniqueListIsUnchanged() {
        val cast = listOf(p("3", "A"), p("1", "B"), p("2", "C"))
        assertEquals(cast, cast.distinctPeople())
    }

    @Test fun emptyStaysEmpty() {
        assertEquals(emptyList(), emptyList<Person>().distinctPeople())
    }
}
