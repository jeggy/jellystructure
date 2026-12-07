package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.Person

/** A person credited twice (two roles) shows once: later repeats of an id are dropped, order kept.
 *  A cast `LazyRow` keyed by person id throws on a repeated key (FR-R167-2: never a blank screen). */
fun List<Person>.distinctPeople(): List<Person> = distinctBy { it.id }
