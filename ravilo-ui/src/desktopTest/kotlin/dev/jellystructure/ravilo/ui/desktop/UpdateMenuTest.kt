package dev.jellystructure.ravilo.ui.desktop

import dev.jellystructure.ravilo.ui.components.UpdateBlockState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R386 FR-R386-9 — the Ravilo menu item's title and what a click on it does. */
class UpdateMenuTest {
    @Test
    fun `Ready reads Restart to Update and every other state reads Check for Updates`() {
        assertEquals("mac.update.menu_restart", UpdateRules.menuTitleKey(UpdateBlockState.Ready("1.2", "https://example.invalid")))
        listOf(
            null, UpdateBlockState.UpToDate(null), UpdateBlockState.Checking, UpdateBlockState.Downloading("1.2", -1, -1),
            UpdateBlockState.Offer("1.2"), UpdateBlockState.HeldBack("1.2", "1.1"), UpdateBlockState.Failed(false),
            UpdateBlockState.CannotUpdate(false), UpdateBlockState.Offline(null), UpdateBlockState.Handover("1.2"),
        ).forEach { assertEquals("mac.update.menu_check", UpdateRules.menuTitleKey(it), "$it") }
    }

    @Test
    fun `a click restarts only when the last title set was the restart one`() {
        assertTrue(UpdateRules.menuClickRestarts("mac.update.menu_restart"))
        assertFalse(UpdateRules.menuClickRestarts("mac.update.menu_check"))
    }
}
