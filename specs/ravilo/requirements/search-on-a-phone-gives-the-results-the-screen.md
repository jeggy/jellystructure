# Search on a phone gives the results the screen

Task: DEB-8840

> Owner, on DEB-8840, 2026-12-15: *"When scrolling its using a lot of space. Lets make it even better, so when scrolling
> down, then the people bar is not sticky and the searchbar will hide and scrolling up, then the search bar will be
> shown again, while the people bar will only be shown when on the top"*

## Scope

Touches the Search page in `:ravilo-ui` (`SearchScreen.kt`) in the phone layout only: `LocalHandset` true, which is the
Android phone, Ravilo Web in a phone-sized window and a desktop window under 600 dp (R337, FR-R337-1).

- **Out:** Android TV and every D-pad layout (the page there scrolls by focus, and DEB-5842 FR-5's D-pad order and
  R350 stay as they are), the desktop layout (its field is the sidebar's, R337), Ravilo Samsung (`ravilo-screen`, its
  own Search), and the request search screen that *See all* opens (DEB-8493 FR-3).
- **Extends, does not amend:** R267's brand · cast row (FR-R267-2) stays where it is on every page, Search included.
  R267's re-tap to the top (FR-R267-9), R277's keyboard-on-a-tap rule, R275's Back-to-top, R295's and DEB-5842 FR-4's
  Back to the opened tile or face, DEB-5837 FR-2's kept results and DEB-8493's Request group keep every promise. No
  spec promised that the header stays pinned, so nothing is amended.
- No wire change. No new string. No design round: the owner described the behaviour, the page's parts keep their look,
  and only where they sit while the results scroll changes.

## Why

What the code does today (checked 2026-12-17 against `41144c31f`):

- `SearchScreen.kt:591-940` is one `Column`: the *Search* title row with *Clear* (R277 FR-R277-3), the 60 dp field, then
  the Genres chips (R325), the People row (DEB-5842 FR-4), Recent searches (DEB-5842 FR-7) and the count line, and only
  then the `LazyVerticalGrid`. Only the grid scrolls. Everything above it stays on the screen.
- On a phone with a query that finds people, the fixed part is the app bar plus roughly 330 dp (title 40, field 60,
  gaps, Genres about 60, People about 150, count line about 30). That leaves a 6.1-inch phone in portrait a strip of
  roughly one and a half rows of posters, and less with the keyboard up.
- The person page already has the *scrolls away with the page* half: `ProfileCollapse` (`PersonProfile.kt:135-160`,
  DEB-8652 FR-5) takes the header up with the grid's first scroll and brings it back only at the grid's top.

## Requirements

### FR-1 — On a phone, everything between the field and the results scrolls with the results

- The *Search* title row (with *Clear*), and the Genres, People and Recent searches groups and the count line, are part
  of the page's scroll. Scrolling the results down takes them up and off the screen with the first posters.
- They come back only when the page is scrolled to its very top. Scrolling up in the middle of the results does not
  bring them back.
- A vertical drag that starts on any of them scrolls the page, the same as one that starts on a poster. A horizontal
  drag on the Genres chips, the People row or the Recent chips still moves that row.
- The order on the page at its top is today's: title row, field, Genres, People, Recent searches, count line, results.

### FR-2 — The field hides while scrolling down and comes back on any scroll up

- At the page's top the field sits where it does today, under the title row.
- Scrolling the results down takes the field up and off the screen with the rest of the page. It does not stay pinned.
- Any scroll up, anywhere in the results, brings the field back at once, pinned directly under the app bar (R267's
  brand · cast row), over the results. It follows the finger: a short scroll up shows part of it, about 72 dp of scroll
  up shows all of it. Scrolling down again takes it away the same way.
- When the finger lifts or a fling ends with the field partly shown, it settles to whole or hidden, whichever is
  nearer, in no more than 150 ms. With reduced motion on (`LocalReducedMotion`), it settles at once.
- The pinned field is the same field: the same text, the same hint, and a tap raises the keyboard (R277). It casts no
  new shadow and gets no new background beyond its own rounded box. Results scroll under it.
- Only the field comes back. The title row, *Clear* and the groups stay away until the page is at its top (FR-1).
  *Clear* is reached by scrolling to the top, which a re-tap on the bottom bar's Search does in one tap (FR-R267-9).

### FR-3 — The field never hides while the viewer is typing

- While the field holds focus with the keyboard up, it stays whole and pinned. Scrolling the results does not take it
  away. Once the keyboard closes (Back, the keyboard's Search action, a tap on a result), FR-2 applies again from the
  next scroll.

### FR-4 — The page starts whole wherever it starts at the top

- A new answer for a different query, *Clear*, or a Recent search chip shows the page at its top, with every group and
  the field in place.
- A re-tap on the bottom bar's Search item scrolls to the top (FR-R267-9) and shows the title row, the field and the
  groups. Back with the results scrolled goes to the top first (R275), the same.
- Back from a title (R295) opens the page at that title's row, as today, with the field shown pinned and the groups away,
  since the page is not at its top. Back from a face in the People row (DEB-5842 FR-4) opens the page at its top, with the
  face on screen.
- A page with nothing to scroll (no results, a loading grid, a failure, the empty field with too few suggestions to fill
  the screen) never hides anything.

### FR-5 — Nothing else gets slower or moves

- The scroll does not add a layout pass per frame beyond the header's offset, and starts no request. The grid's tiles,
  their images and the 250 ms debounce are unchanged.
- The TV, desktop and Ravilo Samsung Search pages draw exactly as before (Scope).

## Non-goals

- Hiding the brand · cast app bar or the bottom bar on scroll. They stay as R267 places them on every page.
- A *Clear* inside the pinned field. If it is missed once the field returns alone, that is its own small piece.
- The same behaviour on Browse, Home, the person page or the request search screen.

## Acceptance

1. On a phone, search a name that finds people and enough titles to scroll. Scroll down: the title row, the field, the
   Genres and People rows and the count line go up and off; the posters take the screen under the app bar.
2. Scroll up a little in the middle of the results: the field comes back under the app bar; the People row does not.
   Scroll down again: the field goes.
3. Scroll all the way up: the title row, the People row and the rest are back in today's order.
4. Tap the field while scrolled: the keyboard comes up and the field stays put while the results are scrolled.
5. Open a title from the middle of the results and go Back: the same row is on screen with the field pinned. Open a
   face in the People row and go Back: the page is at its top with that face on screen.
6. Re-tap Search in the bottom bar while scrolled: the page is at its top and whole.
7. On an Android TV and on the desktop app, Search looks and moves exactly as before.

## Build order

1. **The phone's scrolling header** (FR-1 to FR-5). `SearchScreen.kt` only, plus a test. About 150 lines. Not
   junior-ready: it changes the page's scroll structure under the TV's focus code and the keyboard.
