package dev.jellystructure.advisor

import dev.jellystructure.auth.JellyfinLibrary
import dev.jellystructure.auth.JellyfinLibraryOptions
import dev.jellystructure.auth.JellyfinTypeOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-9433 (FR-5) — what the advisor says about a library kept out of matching (and DEB-9243 FR-9 for a home-videos library). */
class NoMatchAdvisorTest {
    private fun library(type: String?, opts: JellyfinLibraryOptions) = JellyfinLibrary(id = "l", name = "Library L", collectionType = type, libraryOptions = opts)
    private val nfo = JellyfinLibraryOptions(metadataSavers = listOf("Nfo"))

    @Test
    fun `a managed home videos library raises no NFO saver finding`() {
        assertTrue(JellyfinAdvisorService.metadataOwnershipFindings(library("homevideos", nfo)).none { it.id.startsWith("nfo_saver_") })
    }

    @Test
    fun `a library kept out of matching by its switch raises no NFO saver finding either`() {
        assertTrue(JellyfinAdvisorService.metadataOwnershipFindings(library(null, nfo), keptOut = true).none { it.id.startsWith("nfo_saver_") })
    }

    @Test
    fun `a library that is not kept out still raises the NFO saver critical`() {
        val f = JellyfinAdvisorService.metadataOwnershipFindings(library("movies", nfo)).single { it.id.startsWith("nfo_saver_") }
        assertEquals(JellyfinAdvisorService.CRITICAL, f.severity)
    }

    @Test
    fun `the fetcher finding on a kept out library stays a warning and says the switch does not stop Jellyfin`() {
        val opts = JellyfinLibraryOptions(typeOptions = listOf(JellyfinTypeOptions(type = "Movie", metadataFetchers = listOf("TheMovieDb"))))
        val f = JellyfinAdvisorService.metadataOwnershipFindings(library(null, opts), keptOut = true).single { it.id.startsWith("metadata_fetchers_") }
        assertEquals(JellyfinAdvisorService.WARNING, f.severity)
        assertTrue(f.costHere.contains("switch does not stop Jellyfin's own downloaders"))
        // And the same finding outside such a library keeps its old words.
        val plain = JellyfinAdvisorService.metadataOwnershipFindings(library("movies", opts)).single { it.id.startsWith("metadata_fetchers_") }
        assertTrue(plain.costHere.contains("two sources of truth"))
    }
}
