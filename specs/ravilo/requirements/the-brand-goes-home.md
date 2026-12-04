# The brand goes Home: a tap on the logo and wordmark, on the web and a phone, never a focus stop

Task: DEB-6526

> Owner, 2026-11-30 (DEB-6526): *"On web, I would like the logo + the Ravilo text to be clickable, just like the Home
> is clickable. But I don't want it to be focusable, so for TVs etc, it won't be used ever. But for web or mobile
> clients it may be used. And when clicked/pressed it should just have the exact same action as clicking on Home"*

## Scope

All in `ravilo-ui` `commonMain`: the top bar's brand lockup (`components/AppBar.kt`) and the phone frame that
provides the phone's action (`RaviloApp.kt`).

- **In:** Ravilo Web (the bar's single wide row) and the Android phone (the bar's handset row).
- **Unchanged:** Android TV. The TV draws the same wide row as the web, so the tap exists there too, but only a pointer
  can fire it. A remote never sends one, and the lockup never takes focus (FR-3), so a TV viewer cannot reach anything
  new.
- **Out:** the desktop app. On Linux the sidebar's brand sits inside the header that moves the window
  (`components/DesktopNav.kt:194-203`, `windowDragArea()`), and Home is the first sidebar row just below it. The Mac
  draws no brand. Also out: Ravilo Samsung (`ravilo-screen`, its own DOM, a TV) and the Chromecast receiver (no bar).
- **Builds on** R51 (the brand lockup), R67 (the bar's focus placement), R267 (the handset row and the phone's bottom
  bar; FR-R267-9 makes a re-tap scroll to the top), R321 (music mode's bar and badge), DEB-4270 (the TV bar's collapse)
  and DEB-5838 (`readable-touchable-and-speakable.md`: FR-3's pressed look, FR-4's screen-reader roles).

No wire change, no server change, no schema, no new string, no design round. The lockup keeps its look. The only new
visuals are the hand cursor and the pressed look, and both already exist.

## Why

Today the lockup is a plain `Row` with no input at all: the handset row at `AppBar.kt:238-252` and the wide row at
`AppBar.kt:272-285`. Netflix, YouTube and most web apps take a click on the logo to their home page, so a web viewer
expects it. Home itself already has one meaning on each surface, and this spec reuses that meaning instead of adding a
second one:

- **Web (wide row):** the Home tab is the bar's `onNavSelect(0)`. Every page passes its own handler. On any other page
  it does `resetTo(Dest.Home(...))` (for example `RaviloApp.kt:2761`). On Home itself it does nothing (`RaviloApp.kt:2714`).
- **Phone:** Home is the bottom bar's item, not a tab in the top row (R267). The tap is handled at
  `RaviloApp.kt:3847-3849`: `resetTo(Dest.Home(...))` from anywhere else, and `reselectTick++` on Home itself, which
  scrolls Home to its top (FR-R267-9).

## Requirements

### FR-1 — On Ravilo Web, a click on the brand does what a click on Home does

- The wide row's lockup (the mark, the wordmark and the gap between them) takes a pointer click. A click calls the
  bar's own `onNavSelect(0)`, the same callback the Home tab calls. Index 0 is Home in every list the bar is given
  (`raviloNavItems()` and the bar's default list).
- So the brand goes Home from any other page and does nothing on Home, exactly as the Home tab does. When a page
  changes what its Home tab does, the brand follows with no further change.
- The page-context label (`PageContextLabel`, R136) is not part of the lockup and is not clickable.

### FR-2 — On a phone, a tap on the brand does what a tap on the bottom bar's Home does

- The handset row's lockup takes a tap. The tap runs the **same branch as the bottom bar's Home item**: `resetTo` Home
  from any other page, and the re-tap scroll to the top (`reselectTick`, FR-R267-9) on Home itself.
- There is one action, provided by the frame and shared with the bottom bar. A frame-provided `CompositionLocal`, like
  `LocalOpenApps`, works. The bar never builds its own copy of Home's navigation, so the two cannot drift apart.
- It works on every page that draws the handset row, whether or not the bottom bar is showing.

### FR-3 — The brand is never a focus stop, on any platform

- The lockup takes **no input focus**. D-pad, Tab and the arrow keys never stop on it. Left from the first tab still
  goes nowhere (`AppBar.kt:328`). The bar's focus walk, R67's `navFR` placement, R365's return to the avatar and
  DEB-4270's collapse (`barHasFocus`) are unchanged.
- So it is **not** built on bare `clickable` or on `dpadFocusable`, because both of those are focusable. Use a pointer
  tap detector, or `clickable` with `focusProperties { canFocus = false }`.
- On Android TV the tap exists only for a pointer. Nothing a remote can reach changes.

### FR-4 — It looks clickable to a pointer, and nothing else about the lockup changes

- **Web:** the hand cursor on hover (`handCursor()`). There is no hover colour, no underline and no focus ring.
- **Phone and web:** a press shows DEB-5838 FR-3's pressed look (`pressedLook`, 0.97 scale and an 8 % `fg` overlay)
  from pointer-down until release. A TV shows none, as FR-3 there already says.
- **No layout change.** The lockup keeps its size, place, type and colours. On the phone the touch target is the
  lockup's width × the bar's full height (60 dp), so it clears 48 dp without the row growing.
- **Screen reader:** the lockup reads as one node, "Ravilo", with `Role.Button` and a click action whose label is
  "Home" (`nav.home`), and that action runs the same callback as the tap. Accessibility focus is not input focus, so
  this does not contradict FR-3. Ravilo Web's accessibility tree stays off, as DEB-5838 FR-4 says.

### FR-5 — In music mode on a phone, the brand goes to Listen

- Music mode's bar has no Home. Listen is its first item and the page where music mode opens. The lockup, including
  the note badge beside it (R321 FR-R321-4), runs the **bottom bar's Listen branch**: `resetTo` Listen, or scroll Listen
  to its top when already there (`RaviloApp.kt:3852-3854`).
- The brand never switches the listening mode. Only the profile item's double tap does that (DEB-2686).
- Owner, 2026-11-30 (DEB-6526, Decisions tab): Listen, over the film Home (which would leave music mode) and over
  no tap in music mode.

> **Correction, 2026-12-04 (DEB-6526; found by QA on DEB-6544).** Scope and acceptance 2 said Ravilo Web always draws
> the wide row. It does not: in a phone-width window it draws the handset row. So FR-2 and FR-4's phone behaviour
> apply to Ravilo Web there as well, with the frame's shared Home action and the re-tap scroll to the top. QA saw
> exactly that at 412 px with touch emulation: the brand opened Home from Library and from Discover, and scrolled Home
> to its top. No code changes; acceptance 2 now checks the row the window actually draws.

## What this does not do

- It does not change what Home does on any surface. In particular, a second click on the web's Home tab (or on the
  brand) on Home still does nothing. It does not scroll to the top as the phone does.
- It adds no brand click to the desktop app (see Scope).
- It adds no keyboard shortcut for Home.

## Acceptance

1. **Ravilo Web, Chrome on a computer:** on Movies, a click on the logo or the word "Ravilo" opens Home, as a click on
   Home does. On Home, a click on either does nothing. The pointer is a hand over the lockup. Pressing Tab from the top
   of the page never stops on the lockup.
2. **Ravilo Web in a phone-width window** (it draws the handset row; see the correction under FR-5): a tap on the
   lockup opens Home, and on Home it scrolls to the top.
3. **Android phone, video mode:** from Library, from a film's page and from Discover, a tap on the lockup opens Home,
   and Back from there behaves as it does after a Home tap. On Home scrolled down, a tap scrolls Home to its top. A
   press shows the pressed look.
4. **Android phone, music mode:** from Browse, a tap on the lockup or its note opens Listen. On Listen scrolled down,
   it scrolls to the top. The mode does not change.
5. **Android TV:** the D-pad walk across the bar is the same as before. Left from the first tab goes nowhere, and the
   brand never shows a focus ring.
6. **TalkBack on a Pixel:** the lockup reads "Ravilo, button", and a double-tap opens Home.

## Build order

Junior-ready slices, each one commit citing `(DEB-6526, FR-k)`.

1. **FR-1, FR-3, FR-4 on the wide row.** `components/AppBar.kt` (the wide row's lockup, `:272-285`). Proof: a new
   `ravilo-ui/src/desktopTest/.../components/BrandHomeTapTest.kt`. It renders `AppBar` with `LocalHandset` false and
   a recording `onNavSelect`. A click on the "Ravilo" node records `0`. Moving focus forward from the bar's entry never
   lands on the lockup, and the lockup's node is not focusable. The node has `Role.Button` and a click action that
   records `0`. Run `JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew :ravilo-ui:desktopTest --tests '*BrandHomeTap*'
   --console=plain`, then `:ravilo-ui:compileKotlinWasmJs`. About 60 lines.
2. **FR-2, FR-5 on the phone.** `RaviloApp.kt` (lift the bottom bar's `onSelect` out of the
   `if (handset && barShows(dest))` block, then provide one brand action: Listen's branch in music mode, Home's
   otherwise). `components/AppBar.kt` (the handset row's lockup, `:238-252`, reads it). Proof: cases in
   `BrandHomeTapTest` with `LocalHandset` true and the local provided. A tap and the semantics click both run it, and
   the lockup is not focusable. About 60 lines.

After both land, a QA row covers acceptance 1–6 (Ravilo Web, a Pixel, the BRAVIA).
