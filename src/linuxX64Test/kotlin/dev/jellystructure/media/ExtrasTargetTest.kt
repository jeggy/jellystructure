package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-11874 (a-title-shows-its-extras FR-12, *The columns*) — an extra with no name has no target, so *Goes to* draws the dashed `name` slot. */
class ExtrasTargetTest {
    private val dir = "/lib/films/Disc Film (2020)"

    @Test fun `a named extra goes into its kind's folder`() =
        assertEquals("$dir/extras/Making of.mkv", extraTarget(dir, "extra", "Making of", "mkv", null))

    @Test fun `an empty name has no target rather than a path ending in a bare extension`() =
        assertNull(extraTarget(dir, "extra", "", "mkv", null))

    @Test fun `a refused name has no target`() =
        assertNull(extraTarget(dir, "extra", "a/b", "mkv", "A name can't contain / or \\\\"))
}
