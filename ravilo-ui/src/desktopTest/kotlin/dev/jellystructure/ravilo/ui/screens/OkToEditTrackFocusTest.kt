package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-12225 (restores FR-14 of one-focus-look-on-the-tv-white-face-no-ring.md) — on Ravilo Web in a wide window the layout family is TV but `isTvPlatform` is
 * false, so the Search field's `focused` never turned true and its white face never drew. A field told to track focus follows it and stays always-editable.
 */
class OkToEditTrackFocusTest {
    @Test fun aNonTvPlatformThatTracksFocusFollowsIt() {
        val edit = OkToEdit(tv = false, trackFocus = true)
        edit.onFocus(true)
        assertTrue(edit.focused)
        assertFalse(edit.readOnly)
        edit.onFocus(false)
        assertFalse(edit.focused)
        assertFalse(edit.readOnly)   // never read-only off a TV platform
    }

    @Test fun aTvPlatformTracksFocusByDefault() {
        assertTrue(OkToEdit(tv = true).trackFocus)
    }

    @Test fun aHandsetDoesNotTrackFocusByDefault() {
        assertFalse(OkToEdit(tv = false).trackFocus)
    }
}
