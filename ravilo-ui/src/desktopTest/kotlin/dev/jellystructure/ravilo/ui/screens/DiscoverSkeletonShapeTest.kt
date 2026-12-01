package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.FacetItem
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-6709 (DEB-5837 FR-2, FR-3) — a Discover taxonomy wall's skeleton is the loaded wall's shape: the same number of tiles
 * in its first row, starting at the same height, on a phone and on a TV, for Studios, Networks and Genres.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DiscoverSkeletonShapeTest {
    private val facets = BrowseFacets(
        genres = (1..14).map { FacetItem("g$it", it) },
        studios = (1..14).map { FacetItem("s$it", it) },
        networks = (1..14).map { FacetItem("n$it", it) },
        titles = mapOf("genres" to 40, "studios" to 40, "networks" to 40),
    )

    private data class FirstRow(val tiles: Int, val top: Float)

    private fun loadedFirstRow(handset: Boolean, segment: DiscoverSegment): FirstRow {
        var out: FirstRow? = null
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalHandset provides handset) {
                    RaviloTheme {
                        Box(Modifier.fillMaxSize()) {
                            TaxonomyContent(
                                store = TaxonomyStore { facets }, facets = facets, segment = segment,
                                listState = rememberLazyListState(), navBarFR = FocusRequester(), columnFR = FocusRequester(),
                                focusSegmentOnEntry = true, onTileSelect = { _, _, _ -> },
                            )
                        }
                    }
                }
            }
            val row = onNodeWithTag(TAXONOMY_FIRST_ROW, useUnmergedTree = true)
            out = FirstRow(row.onChildren().filter(hasTestTag(TAXONOMY_CELL)).fetchSemanticsNodes().size, row.getBoundsInRoot().top.value)
        }
        return out!!
    }

    private fun skeletonFirstRow(handset: Boolean, segment: DiscoverSegment): FirstRow {
        var out: FirstRow? = null
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalHandset provides handset) {
                    RaviloTheme { Box(Modifier.fillMaxSize()) { DiscoverLoading(segment) } }
                }
            }
            val row = onNodeWithTag(TAXONOMY_SKELETON_FIRST_ROW, useUnmergedTree = true)
            out = FirstRow(row.onChildren().filter(hasTestTag(TAXONOMY_SKELETON_CELL)).fetchSemanticsNodes().size, row.getBoundsInRoot().top.value)
        }
        return out!!
    }

    private fun assertSameShape(handset: Boolean) {
        for (segment in listOf(DiscoverSegment.STUDIOS, DiscoverSegment.NETWORKS, DiscoverSegment.GENRES)) {
            val loaded = loadedFirstRow(handset, segment)
            val skeleton = skeletonFirstRow(handset, segment)
            assertEquals(loaded.tiles, skeleton.tiles, "$segment (handset=$handset): tiles in the first row")
            assertEquals(taxonomyColumns(handset, segment), skeleton.tiles, "$segment (handset=$handset): the loaded columns")
            assertTrue(abs(loaded.top - skeleton.top) <= 1f, "$segment (handset=$handset): first row top ${skeleton.top} vs loaded ${loaded.top}")
        }
    }

    @Test fun `a phone's wall skeleton has the loaded wall's columns and first row`() = assertSameShape(handset = true)
    @Test fun `a TV's wall skeleton has the loaded wall's columns and first row`() = assertSameShape(handset = false)
}
