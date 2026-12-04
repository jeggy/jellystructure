package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-7459 (DEB-7398, FR-1..FR-5, FR-8) — the browse page's header on one line: title left, `◂ breadcrumb · count` right. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SeededBrowseHeaderTest {
    private val long60 = "A Very Long Page Title That Goes On And On And On Forever Ok"
    private val long63 = "A Very Long Page Title That Goes On And On And On Forever Okay"

    private class Shot(val title: Rect, val cluster: Rect, val count: Rect?, val pad: Float, val width: Float, val density: Float)

    private fun ComposeUiTestShot(
        handset: Boolean, widthDp: Int, title: String, crumb: String?, role: String? = null, count: Int?, loading: Boolean,
        then: (Shot) -> Unit,
    ) = runComposeUiTest {
        var pad = 0f
        var density = 1f
        val countState = mutableStateOf(count)
        val loadingState = mutableStateOf(loading)
        setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(
                LocalHandset provides handset,
                LocalLayoutFamily provides if (handset) LayoutFamily.PHONE else LayoutFamily.TV,
            ) {
                RaviloTheme {
                    pad = if (handset) 18f else raviloHPad.value
                    Box(Modifier.width(widthDp.dp)) { BrowseHeader(title, crumb, role, countState.value, loadingState.value) }
                }
            }
        }
        fun shot(): Shot {
            val countNode = runCatching { onNodeWithTag(BROWSE_HEADER_COUNT).fetchSemanticsNode().boundsInRoot }.getOrNull()
                ?: runCatching { onNodeWithTag(SEEDED_COUNT_SKELETON).fetchSemanticsNode().boundsInRoot }.getOrNull()
            return Shot(
                onNodeWithTag(BROWSE_HEADER_TITLE).fetchSemanticsNode().boundsInRoot,
                onNodeWithTag(BROWSE_HEADER_CLUSTER).fetchSemanticsNode().boundsInRoot,
                countNode, pad * density, widthDp * density, density,
            )
        }
        then(shot())
    }

    private fun rowsOverlap(a: Rect, b: Rect) = a.top < b.bottom && b.top < a.bottom

    @Test fun `the seeded page's title and cluster share one row and the count ends at the page's padding`() =
        ComposeUiTestShot(false, 960, "Nordic Noir", "Home", count = 24, loading = false) { s ->
            assertTrue(rowsOverlap(s.title, s.cluster), "title ${s.title} and cluster ${s.cluster} share a row")
            assertTrue(s.title.right < s.cluster.left, "title is left of the cluster")
            assertEquals(s.width - s.pad, s.cluster.right, 1f, "the cluster's right edge is at the right padding")
            assertEquals(s.width - s.pad, s.count!!.right, 1f, "so is the count's")
        }

    @Test fun `a page without a breadcrumb shows the count alone on the right`() =
        ComposeUiTestShot(false, 960, "Movies", null, count = 132, loading = false) { s ->
            assertEquals(s.cluster.left, s.count!!.left, 1f, "the cluster is the count alone")
            assertEquals(s.width - s.pad, s.count.right, 1f)
        }

    @Test fun `a 60-character title at TV width keeps the count whole and ellipsises the title`() =
        ComposeUiTestShot(false, 480, long60, "Home", count = 132, loading = false) { s ->
            assertEquals(480f - s.pad, s.count!!.right, 1f)
            assertTrue(s.title.right <= s.cluster.left - 12f * s.density + 1f, "the title keeps 12 dp before the cluster: ${s.title} / ${s.cluster}")
            assertTrue(s.title.width > 0f && s.count.width > 30f, "the count is whole")
        }

    @Test fun `the skeleton and the landed count give the same header height and the same right edge`() {
        var loadingH = 0f; var loadingRight = 0f
        ComposeUiTestShot(false, 960, "Nordic Noir", "Home", count = null, loading = true) { s ->
            loadingH = maxOf(s.title.bottom, s.cluster.bottom) - minOf(s.title.top, s.cluster.top); loadingRight = s.count!!.right
        }
        ComposeUiTestShot(false, 960, "Nordic Noir", "Home", count = 24, loading = false) { s ->
            assertEquals(loadingH, maxOf(s.title.bottom, s.cluster.bottom) - minOf(s.title.top, s.cluster.top), 1f)
            assertEquals(loadingRight, s.count!!.right, 1f)
        }
    }

    @Test fun `a person page's role joins the cluster`() =
        ComposeUiTestShot(false, 960, "Some Person", "Home", role = "Acting", count = 12, loading = false) { s ->
            assertTrue(rowsOverlap(s.title, s.cluster))
            assertTrue(s.cluster.width > 100f)
        }

    @Test fun `an ellipsised breadcrumb ends at its ellipsis so the gaps around the dot are even`() = runComposeUiTest {
        var density = 1f
        setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalHandset provides false, LocalLayoutFamily provides LayoutFamily.TV) {
                RaviloTheme {
                    Box(Modifier.width(960.dp)) {
                        BrowseHeader("Movies", "Quite A Long Made Up Breadcrumb Text That Is Cut Off Here", "Acting", 1, false)
                    }
                }
            }
        }
        val crumb = onNodeWithTag(BROWSE_HEADER_CRUMB).fetchSemanticsNode().boundsInRoot
        val role = onNodeWithTag(BROWSE_HEADER_ROLE).fetchSemanticsNode().boundsInRoot
        val dot = onAllNodesWithTag(BROWSE_HEADER_DOT)[0].fetchSemanticsNode().boundsInRoot
        assertTrue(crumb.width < 210f * density, "the breadcrumb's box ${crumb.width} is narrower than its cap")
        assertEquals(dot.left - crumb.right, role.left - dot.right, 1f, "gap before the dot equals the gap after it")
    }

    @Test fun `a short title on a handset is one row`() =
        ComposeUiTestShot(true, 412, "Nordic Noir", "Home", count = 24, loading = false) { s ->
            assertTrue(rowsOverlap(s.title, s.cluster), "one row: ${s.title} / ${s.cluster}")
            assertEquals(412f - 18f, s.cluster.right, 1f)
        }

    @Test fun `a 63-character title on a handset puts the cluster above a title of two lines or fewer`() =
        ComposeUiTestShot(true, 412, long63, "Home", count = 24, loading = false) { s ->
            assertTrue(s.cluster.bottom <= s.title.top + 1f, "the cluster row is above the title: ${s.cluster} / ${s.title}")
            assertEquals(412f - 18f, s.cluster.right, 1f)
            assertEquals(18f, s.title.left, 1f)
            // 20 sp at line height 1.18 is 23.6 per line: two lines at most.
            assertTrue(s.title.height <= 2 * 23.6f * s.density + 2f, "the title is two lines or fewer: ${s.title.height}")
            assertTrue(s.title.height > 1.5f * 23.6f * s.density, "and it did wrap: ${s.title.height}")
        }

    @Test fun `the handset's layout is the same before and after the count lands`() {
        for (title in listOf("Nordic Noir", long63)) {
            var before: Shot? = null
            ComposeUiTestShot(true, 412, title, "Home", count = null, loading = true) { before = it }
            ComposeUiTestShot(true, 412, title, "Home", count = 1234, loading = false) { after ->
                val b = before!!
                assertEquals(b.title.top, after.title.top, 1f, "title top, '$title'")
                assertEquals(b.title.height, after.title.height, 1f, "title height, '$title'")
                assertEquals(b.cluster.top, after.cluster.top, 1f, "cluster top, '$title'")
            }
        }
    }
}
