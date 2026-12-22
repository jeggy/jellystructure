package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * R250 (FR-R250-4/5) — the panel ends at the end gutter whatever the tile did. Numbers are the stue
 * TV's own: 1920 px wide, 96 px gutters, a LANDSCAPE tile grown to 660 px, 32 px item gap.
 * The Compose UI test the spec asks for (960 × 540 dp, bounds assertion) is not built — ravilo-ui has
 * no UI-test source set; this covers the arithmetic the composable feeds.
 */
class FocusDetailPanelClampTest {
    private val endGutter = 1920f - 96f - 96f   // viewportEndOffset − afterContentPadding, in content space
    private val grown = 660f
    private val gap = 32f
    private val declared = endGutter - grown - gap   // what focusDetailPanelWidthFor declares for a tile AT the content start

    @Test
    fun `a tile that landed at the content start leaves exactly the declared width`() {
        val available = focusDetailPanelAvailableWidthPx(landedTileOffsetPx = 0f, grownTileWidthPx = grown, itemSpacingPx = gap, endGutterPx = endGutter)
        assertEquals(declared, available)
        assertEquals(declared, focusDetailPanelClampedWidthPx(declared, available, minPx = 280f))
    }

    @Test
    fun `a tile that landed 66 px short narrows the panel by 66 px so it still ends at the gutter`() {
        val available = focusDetailPanelAvailableWidthPx(landedTileOffsetPx = 66f, grownTileWidthPx = grown, itemSpacingPx = gap, endGutterPx = endGutter)
        assertEquals(declared - 66f, available)
        assertEquals(declared - 66f, focusDetailPanelClampedWidthPx(declared, available, minPx = 280f))
    }

    @Test
    fun `a sub-pixel rounding difference does not reflow the panel`() {
        assertEquals(declared, focusDetailPanelClampedWidthPx(declared, declared - 1.5f, minPx = 280f))
    }

    @Test
    fun `the clamp never widens and never drops below the floor`() {
        assertEquals(declared, focusDetailPanelClampedWidthPx(declared, declared + 400f, minPx = 280f))
        assertEquals(280f, focusDetailPanelClampedWidthPx(declared, 40f, minPx = 280f))
    }

    @Test
    fun `targeting the end gutter lands the tile at the content start (FR-R250-5)`() {
        // The old call site passed viewportEndOffset (= the screen edge, 1824 in content space) as the
        // viewport end: a tile at offset 900 then scrolled 96 px too little and landed at 96, not 0.
        val tileOffset = 900f
        val base = grown / (300f / 210f)
        val oldDelta = focusDetailRowOpenTargetScrollDelta(tileOffset, base, 300f / 210f, gap, declared, viewportEndPx = 1920f - 96f)
        val newDelta = focusDetailRowOpenTargetScrollDelta(tileOffset, base, 300f / 210f, gap, declared, viewportEndPx = endGutter)
        assertEquals(tileOffset - 96f, oldDelta)
        assertEquals(tileOffset, newDelta)
    }
}

/** R250 (FR-R250-6) — a focused pill is never closer than the gutter to either screen edge. */
class GutterBringIntoViewTest {
    private val container = 1920f
    private val gutter = 96f

    @Test
    fun `a pill fully inside the safe area does not move`() {
        assertEquals(0f, gutterBringIntoViewDistance(offset = 500f, size = 180f, containerSize = container, gutterPx = gutter))
        assertEquals(0f, gutterBringIntoViewDistance(offset = gutter, size = 180f, containerSize = container, gutterPx = gutter))
    }

    @Test
    fun `a pill 25 px from the right edge is pulled back to the gutter`() {
        val d = gutterBringIntoViewDistance(offset = container - 25f - 180f, size = 180f, containerSize = container, gutterPx = gutter)
        assertEquals(gutter - 25f, d)
    }

    @Test
    fun `a pill inside the left gutter or clipped left is revealed at the gutter`() {
        assertEquals(-56f, gutterBringIntoViewDistance(offset = 40f, size = 180f, containerSize = container, gutterPx = gutter))
        assertEquals(-296f, gutterBringIntoViewDistance(offset = -200f, size = 180f, containerSize = container, gutterPx = gutter))
    }

    // DEB-9894 (R187 FR-RV-BROWSE1-4a) — one step reaches the resting place from anywhere, and it stays there.
    @Test
    fun `a pill wider than the space between the gutters rests with its start on the start gutter`() {
        val wide = container - 2 * gutter + 40f
        for (start in listOf(-900f, 40f, gutter, 300f, container - 100f)) {
            val rested = start - gutterBringIntoViewDistance(offset = start, size = wide, containerSize = container, gutterPx = gutter)
            assertEquals(gutter, rested)
            assertEquals(0f, gutterBringIntoViewDistance(offset = rested, size = wide, containerSize = container, gutterPx = gutter))
        }
    }

    @Test
    fun `a pill that exactly fills the space between the gutters has one resting place too`() {
        val exact = container - 2 * gutter
        assertEquals(0f, gutterBringIntoViewDistance(offset = gutter, size = exact, containerSize = container, gutterPx = gutter))
        assertEquals(204f, gutterBringIntoViewDistance(offset = 300f, size = exact, containerSize = container, gutterPx = gutter))
    }
}

/**
 * DEB-9980 (FR-R250-4, FR-R250-5) — the room reserved for the open tile is its grown width, whatever the tile measures
 * when its panel opens. The lab TV's numbers: 1920 px wide, 96 px gutters, a POSTER tile of 254 px that grows to 362.9,
 * a 32 px gap. Back to the last tile of a row left it 90 and 113 px right of the start gutter there: the tile had been
 * caught part-way through closing, and its width at that moment was multiplied by the scale again.
 */
class FocusDetailOpenTileGrownWidthTest {
    private val scale = 300f / 210f     // FR-R240-7's ROW_OPEN_WIDTH_SCALE
    private val endGutter = 1920f - 96f - 96f
    private val gap = 32f
    private val base = 254f
    private val grown = base * scale
    private val declaredPanel = endGutter - grown - gap

    private fun panelFor(grownTile: Float): Float =
        focusDetailPanelClampedWidthPx(declaredPanel, focusDetailPanelAvailableWidthPx(0f, grownTile, gap, endGutter), minPx = 560f)

    @Test
    fun `a tile at rest grows to the declared width, and the measured form agrees`() {
        assertEquals(grown, focusDetailOpenTileGrownWidthPx(declaredPx = grown, measuredPx = base, widthScale = scale))
        assertEquals(grown, focusDetailOpenTileGrownWidthPx(declaredPx = 0f, measuredPx = base, widthScale = scale))
    }

    @Test
    fun `a tile caught part-way through closing still leaves the panel its declared width`() {
        val measured = 333f   // 79 px of its 109 still to give back
        val grownNow = focusDetailOpenTileGrownWidthPx(declaredPx = grown, measuredPx = measured, widthScale = scale)
        assertEquals(grown, grownNow)
        assertEquals(declaredPanel, panelFor(grownNow))
        // What moved the row: the measured form reserves 113 px too many, and the panel and the last tile give them up.
        val fromMeasured = focusDetailOpenTileGrownWidthPx(declaredPx = 0f, measuredPx = measured, widthScale = scale)
        assertEquals(113f, declaredPanel - panelFor(fromMeasured), 0.5f)
    }

    @Test
    fun `a tile that composes already open leaves the panel its declared width`() {
        val grownNow = focusDetailOpenTileGrownWidthPx(declaredPx = grown, measuredPx = 363f, widthScale = scale)
        assertEquals(declaredPanel, panelFor(grownNow))
    }

    @Test
    fun `the row's scroll target for a tile that is already grown is the tile's own offset, no further`() {
        // The last tile, grown, at the row's far end: the panel needs all the room to its left, and no more than that.
        val offset = endGutter - 363f
        val delta = focusDetailRowOpenTargetScrollDelta(offset, focusDetailOpenTileGrownWidthPx(grown, 363f, scale), 1f, gap, declaredPanel, endGutter)
        assertEquals(offset, delta, 0.5f)
    }
}
