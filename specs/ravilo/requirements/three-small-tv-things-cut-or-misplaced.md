# Three small things the TV cuts or misplaces

Task: DEB-10680

## Scope

Found on `lab-tv` (Google TV 16 emulator), Ravilo `1.85-40-g1ca1b3357`, demo backend, in the UI/UX pass of DEB-10662. Touches
`:ravilo-ui` only, in the TV layout family. No wire change, no string, no migration. Nothing here changes a shipped promise
except FR-2, which is a dated amendment inside
[`a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md`](a-title-page-on-the-tv-has-tabs-under-a-lean-hero.md) as well (its round 2
anchored the panel to More's right edge). FR-1 and FR-3 restore promises already made:
[`phase-R180-audio-subtitle-picker-overhaul.md`](phase-R180-audio-subtitle-picker-overhaul.md) never says the picker may stand over the
player's buttons, and [`phase-R187-browse-page.md`](phase-R187-browse-page.md) FR-RV-BROWSE1-4a says no chip is cut against Sort.

## Requirements

**FR-1 — The Audio & Subtitles popup stands above the transport band.** On the TV and the desktop, with the shipped picker
(`TrackPicker`, not the calm player's panel), the popup's bottom edge is `12 dp` above the top of the bottom transport band
(`transportBandPx`, which `PlayerChrome` measures), and never lower than the `36 dp` it had. It no longer covers *Audio & subtitles*
or any other control of the row, and none of that button's focus glow shows under it. A list taller than the room left scrolls
inside the popup. Unchanged: the calm player's panel (its own bottom edge), the handset's sheet, the popup's width and right edge.

**FR-2 — On a TV the More panel starts on More's left edge.** The title page's TV panel opens above the action row with its left edge
on More's left edge. When that would put its right edge closer than `raviloHPad` to the page's right edge (More as the last
button of a narrow window), it moves left only as far as that takes, and never past the page's left edge. The panel is still above the
row, still opaque, focus still opens on its first row and Back closes it onto More. Amends *More*'s round-2 line (FR-5, item 5) of the
title-page spec. The computer's menu (below the control, left edges together) is unchanged.

**FR-3 — A filter chip that grows while its popover is open is brought back between the gutters.** On the TV layout of the browse
bar, picking a value in a facet's popover adds it to the chip's label, and the chip grows to the right. A chip that already rested at
the strip's right gutter was left partly under the right fade, in the middle of its name, because the strip is re-aimed only for the
focused chip and focus is in the popover. While its popover is open the chip is re-aimed on a size change as the focused one is
(FR-RV-BROWSE1-4a, *the chip that has focus*), and the popover, which hangs from the chip's left edge, follows the chip when it moves.

## Proof (CI)

- FR-1: `PlayerPickerBottomInsetTest` (`:ravilo-ui:desktopTest`): the inset is the band plus 12 dp, and 36 dp with no band measured.
- FR-2: `MorePanelLeftTest` (`:ravilo-ui:desktopTest`): left edge on the control's, held a gutter inside the right edge, never below 0.
- FR-3: `BrowseFocusTest` (`:ravilo-ui:testDebugUnitTest --tests '*BrowseFocusTest*'`, 440 dp wide): on the last chip, OK opens its
  popover, OK ticks the first row; the chip is longer and its span is between the gutters.

## Proof on a TV

`lab-tv`, a release APK: on a film, play, open *Audio & subtitles*, the popup's foot is above the row and no glow of the button shows
under it; on a series' page, OK on More, the panel's left edge is on More's left edge; on Film, open *Cast or crew*, tick a name with a
long label, the chip ends before the right fade, not under it.
