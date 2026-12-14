package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-8494 (FR-7) — the keys of *{speaker} stopped playing*: Play on the TV is first, Back closes, nothing behind the question moves. */
class SpeakerDropDialogTest {
    @Test fun `OK chooses the focused answer`() {
        assertEquals(DropKey.Choose(DropChoice.PLAY_ON_TV), speakerDropKey(DropChoice.PLAY_ON_TV, Key.DirectionCenter))
        assertEquals(DropKey.Choose(DropChoice.TRY_AGAIN), speakerDropKey(DropChoice.TRY_AGAIN, Key.Enter))
    }

    @Test fun `the arrows move between the two answers`() {
        assertEquals(DropKey.Move(DropChoice.TRY_AGAIN), speakerDropKey(DropChoice.PLAY_ON_TV, Key.DirectionRight))
        assertEquals(DropKey.Move(DropChoice.PLAY_ON_TV), speakerDropKey(DropChoice.TRY_AGAIN, Key.DirectionLeft))
        assertEquals(DropKey.Move(DropChoice.TRY_AGAIN), speakerDropKey(DropChoice.PLAY_ON_TV, Key.DirectionDown))
    }

    @Test fun `Back closes the question and any other key is held`() {
        assertEquals(DropKey.Back, speakerDropKey(DropChoice.PLAY_ON_TV, Key.Back))
        assertEquals(DropKey.Ignore, speakerDropKey(DropChoice.PLAY_ON_TV, Key.MediaPlayPause))
    }
}
