# Seven small things the TV gets wrong

Task: DEB-9828

> Part of the owner's 15-hour TV push, DEB-9818 (plan approved 2026-12-21 22:19Z). Its code-reading audit
> ([`tv-audit`](/DEB/issues/DEB-9818#document-tv-audit), items U2, U3, U4, U8, U9, U11 and U12) found these. Each one was
> re-read against `524ca1b42` before it went in here. None of them changes a shipped promise. Each is a page that
> loses the highlight, hides part of itself from the remote, or sits off the TV's edge and text sizes.

## Scope

Touches `:ravilo-ui` only, in the TV layout family (`LayoutFamily.TV`: Android TV, and Ravilo Web in a window that is not
phone-sized), unless an FR says otherwise. Ravilo Samsung (`ravilo-screen`) has its own pages and is out.

- **In:** the Live TV guide (`LiveTvGuideScreen.kt`), Coming Soon's detail page (`UpcomingDetailScreen.kt`), the request
  detail page (`DiscoverDetailScreen.kt`), the after-film page (`PostFilmScreen.kt`), TV sign-in (`TvSignInScreen.kt`),
  Apps (`AppsScreen.kt`), and the TV layout's `EmptyState` and profile picker.
- **Out:** the phone and desktop layouts of every page here, which keep their gutters, text and keys. Also out are the
  four calls the audit marked for the owner (U1, U6, U10, U13), which went to him as one decision on this task. A top bar
  on Coming Soon's or the request detail page (U10) would come in a later amendment to this file, not here.
- **Restores, does not amend:** FR-6's first half makes the after-film page keep the promise of
  [`something-to-watch-when-a-film-ends.md`](something-to-watch-when-a-film-ends.md) FR-5, *"There is always exactly
  one focus target"*, during the wait its FR-3 allows.
- **Extends, does not amend:** FR-3 adds one row to the empty-state table of
  [`one-look-for-waiting-and-for-nothing-here.md`](one-look-for-waiting-and-for-nothing-here.md) FR-5, using its
  `EmptyState`. FR-8 does not touch the browse surfaces that
  [`tv-screen-scale-and-slim-header.md`](tv-screen-scale-and-slim-header.md) describes at 10 sp (tiles, badges,
  captions). Those are shared with the phone, and they are a separate question.
- No wire change, no migration, no design round. One new string (FR-3).

## Requirements

### FR-1 — Back from a programme returns to the cell that opened it (U2)

In the guide, Back from a programme's details puts the highlight back on the cell that opened them, and the guide does
not scroll. Today Back always asks for the first channel's row
(`LiveTvGuideScreen.kt:375-381`). Twenty channels down that row has left the lazy list. The request fails silently and
the highlight is lost. When the row is still there, the guide jumps back to channel 1. The page remembers which cell
opened the details, and only that cell carries the focus requester.

### FR-2 — A Down pressed while the guide loads is not lost (U8)

While the guide shows its loading skeleton (DEB-5837 FR-2), focus stays on the top bar. A Down pressed during that time
is remembered. When the channel rows arrive, focus lands on the first channel's programme that is on now, exactly where
it would have gone had the rows been there. Without a Down, focus goes where arrival puts it today. Up, Left and Right on the bar keep working while it loads.

### FR-3 — A guide with no channels says so (U8)

When the guide's answer has no channel at all, after any hiding the guide already does, the page shows
`EmptyState(title = "livetv.empty")` in the region below the title. The time ruler and the category chips are not
drawn. Focus stays on the top bar. New key: `livetv.empty`, *No channels yet*. It goes into `en.json`, `da.json` and
`fo.json` in the same change, and the Danish and Faroese values carry a `note` marking them a draft for review. A failed
load stays the failure card it is today and is never this line.

### FR-4 — Coming Soon's detail page scrolls with the D-pad (U3)

On the TV layout, on Coming Soon's detail page (`UpcomingDetailScreen`), Down scrolls the page about 120 dp a press
until its last line (the schedule and the footer) is fully on screen, and Up scrolls back to the top. Today the only
focus target is the page's background box (`UpcomingDetailScreen.kt:140-144`), and the page scrolls only by touch, so
on a TV the schedule and the footer can never be seen. Back leaves in one press from any scroll position, as it does
today. Nothing new takes focus. Scrolling uses the page's existing scroll state with no animation of its own beyond
`animateScrollBy`.

### FR-5 — The request detail page's cast row can be walked (U4)

On the TV layout, on the request detail page (`DiscoverDetailScreen`), Down from the request button lands on the first
cast face. A focused face draws the standard TV focus ring (R298), and Left and Right walk the row. The page scrolls so
the focused face is fully on screen, and Up returns to the request button. Selecting a face does nothing: a title not
in the library has no person page to open. Today the faces take focus (`DiscoverDetailScreen.kt:276`) but draw no
ring, so the highlight seems to vanish. On a phone and a computer the faces stay as they are.

### FR-6 — The after-film page is never blank while it waits, and its kicker ends in "…" (U9)

- **The wait.** While the page waits, for up to the 3 s that DEB-5841 FR-3 allows, it draws six placeholder tiles in
  the row, in the loaded tiles' shape (R304's placeholder tile, DEB-5837's waiting look), under the kicker and the
  heading. This applies only when the film was not started from its own page, the case where it fetches
  (`PostFilmScreen.kt:53`, `:76-97`). The first placeholder holds focus, and selecting it does nothing. When the picks
  arrive they replace the placeholders in that frame, and focus moves to the first tile. When none arrive, the page
  closes exactly as FR-3 says. Back leaves at any moment, as it does today. This is what *"There is always exactly one
  focus target"* (FR-5) needs. Today the wait is up to 3 s of backdrop with nothing focused.
- **The kicker.** The kicker line (*End of film* with the title) stays one line and ends in "…" when the title is too
  long (`TextOverflow.Ellipsis`). Today it is cut off mid-letter (`PostFilmScreen.kt:99-103`). On every layout.

### FR-7 — One 48 dp edge on the TV (U11)

In the TV layout, every page's left and right content edge sits on `raviloHPad` (48 dp, `RaviloDimens.screenPadH`), the
gutter every browse page already uses:

| Where | Today | After |
|---|---|---|
| TV sign-in (`TvSignInScreen.kt:150`) | 32 dp | 48 dp |
| Apps, signed-out header (`AppsScreen.kt:332`) | 32 dp | 48 dp |
| `EmptyState` (`components/EmptyState.kt:40`), TV layout | 32 dp | 48 dp |
| Profile picker (`ProfilePickerScreen.kt:153,163`), TV layout | 24 dp | 48 dp |
| Guide title and category chips (`LiveTvGuideScreen.kt:305,310`), TV layout | 28 dp | 48 dp |
| Guide channel column's logo and number, TV layout | 0 dp | 48 dp from the screen's edge |

The guide's grid may still run to the right-hand edge, as the tiles of a row that has more to show do. Where a row
puts the tile that has focus, and where a row ends, is FR-11. `EmptyState` and the profile picker are
centred, so on the TV they only wrap earlier. On a phone and a computer each keeps the gutter it has today: the
phone and desktop values in the shared components are not changed.

### FR-8 — No text under 12 sp on the TV-only surfaces (U12)

On the surfaces below, no text is set smaller than **12 sp** before the TV screen scale
([`tv-screen-scale-and-slim-header.md`](tv-screen-scale-and-slim-header.md) FR-2) applies. At 100 % on a 1080p set that
is 24 px, and at the 85 % setting about 22 px. Weight and colour are unchanged. Every line that was one line stays one
line and ellipsises.

| Where | Text | Today |
|---|---|---|
| `TvSignInScreen.kt:205` | the *Back to profiles* hint | 10 sp |
| `TvSignInScreen.kt:226` | the sign-in code's label | 11 sp |
| `TvSignInScreen.kt:253` | *THIS TV* | 9 sp |
| `AppsScreen.kt:92`, `:339` | the signed-out header's Back hint | 10 sp |
| `AppsScreen.kt:415` | the pinned badge | 9 sp |
| `LiveTvGuideScreen.kt:465`, TV layout | the ruler's hour labels | 11 sp |
| `LiveTvGuideScreen.kt:528`, TV layout | the channel number | 11 sp |
| `LiveTvGuideScreen.kt:536`, TV layout | a radio station's category line | 10 sp |
| `LiveTvGuideScreen.kt:555`, TV layout | the *LIVE* badge | 10 sp |
| `LiveTvGuideScreen.kt:699`, TV layout | a programme cell's time range | 10 sp |

The guide's rows keep their 78 dp height. At 12 sp the time line and up to two lines of title still fit in it. The
person panel (10.5–11 sp, a design pick on DEB-8824 that the desktop shares), shared tiles and badges, Coming Soon's
cards and the request page's chips are not in this table, and they keep their sizes.

## Acceptance

1. **FR-1:** a desktop test of the guide with 40 channels opens a programme on channel 25's on-now cell and presses
   Back. Focus is on that same cell and the list's first visible index has not changed. (`LiveTvGuideBarReturnTest`,
   `:ravilo-ui:desktopTest`.)
2. **FR-2:** the same test with the channel load held: Down on the bar, then release the load. Focus is on channel 1's
   on-now cell. Without the Down, focus is where arrival puts it today.
3. **FR-3:** a guide answer with zero channels shows *No channels yet* and no ruler. `en`, `da` and `fo` all carry
   `livetv.empty` (`scripts/check-ravilo-strings.sh` stays green).
4. **FR-4:** a desktop test of `UpcomingDetailScreen` in the TV layout, with a long schedule: repeated Down reaches the
   footer (its bounds inside the window), and Up returns the scroll to 0. New `UpcomingDetailScrollTest`.
5. **FR-5:** `DiscoverRequestStateTest` in the TV layout: Down from the request button focuses the first face, which
   draws the ring; Right moves to the second face, and Up returns to the button.
6. **FR-6:** `PostFilmScreenTest`: with the fetch held, six placeholders are drawn and one has focus. When the fetch is
   released, focus is on the first real tile. A held fetch that never answers closes the page at 3 s. A kicker with a
   long title has one line and ends in "…".
7. **FR-7 and FR-8:** `TvSignInScreenTest` (`:ravilo-ui:testDebugUnitTest`) and `AppsScreensTest`
   (`:ravilo-ui:desktopTest`) assert the 48 dp edge and the sizes in FR-8's rows, and a guide test asserts the TV
   layout's title edge and the cell's time-range size.
8. **On a TV:** one QA pass on `lab-tv`, then the Stue TV, walks each FR with the D-pad. It also checks the guide's
   12 sp rows at the 85 % screen scale for clipping.

## Build pieces

Four pieces with no file shared between them, so they can run in parallel. None is a wire change.

1. **The guide:** FR-1, FR-2, FR-3, and the guide's rows of FR-7 and FR-8. `LiveTvGuideScreen.kt` and the three
   language tables.
2. **The two detail pages:** FR-4 and FR-5. `UpcomingDetailScreen.kt` and `DiscoverDetailScreen.kt`.
3. **The after-film page:** FR-6. `PostFilmScreen.kt`.
4. **Sign-in, Apps and the TV edge:** the other rows of FR-7 and FR-8. `TvSignInScreen.kt`, `AppsScreen.kt`,
   `EmptyState.kt` and `ProfilePickerScreen.kt`.

## Amendment 2026-12-21 — Coming Soon's detail page and the request page draw the top bar (FR-9, FR-10)

> Owner, decision `137a52cc` in the DEB-9828 bundle, 2026-12-21 22:47Z: option **A**, *"Same bar, every layout"* (audit
> item U10). This replaces the Scope's line that kept U10 out.

Checked against `c71a8afaa`: a film's page draws `AppBar(...)` (`MovieDetailScreen.kt:622`). Neither
`UpcomingDetailScreen.kt` nor `DiscoverDetailScreen.kt` draws one, and their routes pass only the Back action
(`RaviloApp.kt:3262-3267`, `:3282-3284`). These are the only two pages reached in the app with no Ravilo bar. On a TV the
only way out is Back. A phone loses the brand · cast row, and a computer loses the toolbar's Back and Forward. This is
the same family as [`search-pages-keep-the-top-bar.md`](search-pages-keep-the-top-bar.md) (DEB-9812).

### FR-9 — Both pages draw their layout's bar

Coming Soon's detail page and the request detail page draw the bar a film's page draws, on every layout:

- **TV layout:** the brand, the four tabs with none active, Search and the avatar.
- **Phone:** the brand · cast row (R267 FR-R267-2).
- **Computer:** the platform toolbar (R337 FR-R337-5).

Each item does what it does on a film's page. A tab opens its page by the same rule a film page's bar uses (FR-14, on
the TV), and never by a rule of its own. The page's content starts below the bar, as a film's page does. Nothing else on either page moves or changes.

### FR-10 — The D-pad between the page and the bar (TV layout)

- Arrival is unchanged. Coming Soon's page holds focus as FR-4 says; the request page lands on its request button.
- **Coming Soon's detail page:** Up at the top of the page (scroll 0) moves focus to the bar's Search. An Up while the page
  is scrolled keeps scrolling up as FR-4 says. Down from any bar item returns focus to the page, at the scroll it had.
- **Request detail page:** Up from the request button moves focus to the bar's Search. Down from any bar item returns
  focus to the request button.
- Back from the bar leaves the page in one press, as Back from the page does today.

### Acceptance (FR-9, FR-10)

9. A desktop test of each page in the TV layout finds the brand and the four tab labels on screen. With the phone layout
   it finds the brand row, and with the desktop layout the toolbar.
10. A D-pad test on each page in the TV layout covers the Up and Down moves of FR-10.

### Build piece 5

FR-9 and FR-10: `UpcomingDetailScreen.kt`, `DiscoverDetailScreen.kt` and their two routes in `RaviloApp.kt`, reusing
DEB-9812's `SearchPageBar` hand-off. It shares both screens with piece 2, so it waits for piece 2 to land.

## Amendment 2026-12-22 — A row of tiles keeps its gutter at both ends (FR-11)

> DEB-9886, found on `lab-tv` and the Stue TV in the DEB-9829 D-pad sweep. Tróndur's call on that task, 2026-12-22
> 00:51Z: the gutter rule below, on every layout. This changes one sentence of FR-7's last paragraph. It also restates
> two promises of the pruned legacy specs R42 and R45, which have no file left to amend (read them at `95d7e04af^`).

Checked against `3ba93142e`: a row's `contentPadding` is `raviloHPad` on both sides (`ContentRow.kt:472`), so a row at
rest starts and ends on the gutter. The row's focus reveal keeps only the start one. A tile cut off at the start is
revealed at the gutter. A tile cut off at the end is revealed flush with the screen's edge (`ContentRow.kt:198-199`).
A Home row walked to its end with Right therefore stops with its last tile at 0 dp, its focus ring cut and the caption
under it cut. R45 (requirement B.3) promised the start inset, and nothing promised the end. R42 (requirement B)
promised that a focused tile's scale and glow never overflow the row's edge space, and at a row's end they do. The
season row already follows the rule this FR gives every row (R250 FR-R250-6, `rememberGutterBringIntoViewSpec`).

### FR-11 — The tile that has focus sits inside both gutters

In every row drawn by `StaticContentRow` (Home, a channel's or a collection's page, Request and Coming Soon), on every
layout:

- **The rule.** When a tile takes focus, the row scrolls only as far as it must to put the whole tile between the two
  gutters. The tile's start edge is no closer than `raviloHPad` to the row's start, and its end edge is no closer than
  `raviloHPad` to the row's end. On the TV that is 48 dp from each edge of the screen.
- **The two ends.** The first tile rests at `raviloHPad` from the start (R45 B.3, kept). The last tile rests with its
  end edge at `raviloHPad` from the end. A leading tile and a trailing tile, such as *See all*, count as the row's first
  and last tile.
- **What does not move.** A tile that is already wholly between the two gutters does not move the row when it takes
  focus. This replaces R42's *"an already-fully-visible focused tile does not trigger a scroll"*. A tile that is fully
  on screen but reaches into a gutter now moves by the part that is in the gutter, never more than `raviloHPad`.
- **What still peeks.** A tile without focus may be drawn in a gutter and cut by the screen's edge: the next tile at
  the end, the previous one at the start. That is how a row shows it has more.
- **A tile wider than the space between the gutters** rests with its start edge on the start gutter.
- **Unchanged:** a row moved by touch, by the wheel or by the desktop's arrow buttons, the place a row opens at after
  Back (DEB-5839 FR-2, R139), the open panel's end at the end gutter (R250 FR-R250-4 and FR-R250-5), and the page's
  vertical scroll.

### Acceptance (FR-11)

11. A desktop test beside `HomeRowScrollKeptTest` (new `RowEndGutterTest`, `:ravilo-ui:desktopTest`) draws a
    `StaticContentRow` of 30 focusable 120 dp tiles in the TV layout, 960 dp wide:
    - Right to the last tile: its right bound is the row's width less `raviloHPad` (912 dp).
    - Left back to the first tile: its left bound is `raviloHPad` (48 dp).
    - A move between two tiles that are both wholly between the gutters does not change the row's scroll.
    - With a trailing tile as the row's last item, Right to it: its right bound is 912 dp.
12. **On a TV:** `lab-tv`, then the Stue TV. On Home, on the live row and on one poster row, hold Right to the end. The
    last tile's right bound in the UI dump is 48 dp from the screen's edge, its ring is whole and the caption under it
    is not cut. Left back to the start puts the first tile at 48 dp. The same on one row of a channel's page.

### Build piece 6

FR-11: `components/ContentRow.kt` only. The row's own inline reveal gives way to the shared gutter rule
(`rememberGutterBringIntoViewSpec(raviloHPad)`, `focus/BringIntoView.kt`), and the test above is added. No file is
shared with pieces 1 to 5.

## Amendment 2026-12-22 — What the player draws over the picture stays inside the TV's safe area (FR-12, FR-13)

> DEB-9892, measured on `lab-tv` and the Stue TV in the DEB-9829 sweep. FR-7 and FR-8 name sign-in, Apps, the guide,
> the empty state and the profile picker. Neither names the player, so this adds to both. The numbers below are in dp
> from the screen's edge on a 960 × 540 dp set.

Checked against `582f73845`: the film player's bottom band ends 16 dp above the screen's edge
(`PlayerScreen.kt:1269`), so the control row, or the *Episodes* pill under it, sits at 16 dp. The Up Next card is
28 dp from the right and 24 dp from the bottom (`:2457`). In the live player the *LIVE* badge is 20 dp from the top
and the left (`LiveTvPlayerScreen.kt:400`), and the channel banner's content is 28 dp from the sides and 18 dp from
the bottom (`:482`). A set that overscans cuts these. The radio layout scales its design's 1920 × 1080 px to the
screen, so its key hint is 18 px of 1080, which is 9 sp on the set, 21 dp above the bottom
(`RadioNowPlaying.kt:118-119`). The burn-in orbit then moves it down by up to 18 dp, to 3 dp.

### FR-12 — The player's overlays sit inside the TV's safe area

**The rule.** In the TV layout, everything the film player, the live player and the radio layout draw over the picture
for the viewer to read or press is at least **48 dp** from the left and right edges (`RaviloDimens.screenPadH`) and at
least **27 dp** from the top and bottom edges (new `RaviloDimens.tvSafeV`). That is 5 % of the screen on each side, the
part a set that overscans may cut. A scrim, a gradient and a panel's own background may still run to the edge.

| What | Edge | Today | After |
|---|---|---|---|
| Film player's bottom band: title, seek bar, control row, *Episodes* pill | bottom | 16 dp | 27 dp |
| Film player's top bar: Back and the title's logo or name | top | Back at 17 dp, the logo from 13 dp | Back at 31 dp, the logo from 27 dp |
| Skip Intro pill | right | 28 dp | 48 dp |
| Up Next card, in all of its modes | right, bottom | 28 dp, 24 dp | 48 dp, 27 dp |
| Live player's *LIVE* badge | left, top | 20 dp, 20 dp | 48 dp, 27 dp |
| Live player's channel banner: logo, texts and progress line | left and right, bottom | 28 dp, 18 dp | 48 dp, 27 dp |
| Live player's typed channel number | top | 20 dp | 27 dp |
| Live player's zap banner | right, top | 20 dp, 20 dp | 48 dp, 27 dp |
| Live player's Now/Next panel: heading and rows | right, top, bottom | 20 dp each | 48 dp, 27 dp, 27 dp |
| Radio layout's key hint | bottom | 21 dp at rest, 3 dp at the orbit's lowest step | 27 dp or more at every step of the orbit |

- **The bottom band is 11 dp taller.** The Skip Intro pill rises by the same 11 dp (160 → 171 dp from the bottom), so
  it keeps the space it has above the band. Subtitles already sit above the band's measured height (R251 FR-R251-4)
  and follow it.
- **The Now/Next panel** is 448 dp wide in the TV layout, 28 dp more than today, so its rows keep their width. Its
  background still reaches the top, right and bottom edges.
- **The radio key hint** rests 27 dp plus the orbit's lowest step above the bottom, which is 45 dp on a 540 dp set.
  It still moves with the block (DEB-2628 FR-8). Where the orbit is not run it rests at 27 dp or where the design puts
  it, whichever is higher.
- **The radio block and the hint never touch.** The block stays centred. If that would leave less than 12 dp between
  the block and the hint, the block sits 12 dp above the hint instead. That happens when a stopped station has a
  two-line programme and a *Next* line.
- **Already inside, and unchanged:** the bottom band's and the top bar's 48 dp sides, the Audio & Subtitles panel
  (48 dp, 36 dp), the episode rail (48 dp, 40 dp) and everything the player centres: the loading states, the error
  page and the radio block's sides.
- **Phone and computer:** every value stays as it is today. A browser window that draws the TV layout follows the TV
  values.

### FR-13 — The player's hints are 12 sp on the TV

In the TV layout these lines are no smaller than **12 sp**. Weight and colour are unchanged, and each stays one line.

| Where | Text | Today |
|---|---|---|
| `RadioNowPlaying.kt` | the key hint at the foot (`radio.key_hint`) | 9 sp on a 540 dp set |
| `RadioNowPlaying.kt` | *Press play to tune in again* on a stopped station (`radio.tune_in_again`) | 9 sp on a 540 dp set |
| `LiveTvPlayerScreen.kt` | the hint under a typed channel number (`livetv.enter_channel`) | 11 sp |
| `LiveTvPlayerScreen.kt` | the *Next* line of a Now/Next panel row | 11 sp |

The two radio lines are the larger of 12 sp and the design's scaled size, so a bigger screen keeps the design's
proportion. The radio layout's other lines keep the sizes its design gives them (the owner's pick on DEB-2628): the
*RADIO* label, the *LIVE* chip, the bar's two times and the *Next* line.

### Acceptance (FR-12, FR-13)

13. Desktop tests draw each overlay in the TV layout at 960 × 540 dp (new `PlayerTvSafeAreaTest`,
    `:ravilo-ui:desktopTest`):
    - The film player's chrome for an episode: the *Episodes* pill's bottom is at 513 dp or above, the control row's
      buttons are above it, Back's top is at 27 dp or below, and each is between 48 dp and 912 dp across.
    - The Up Next card's right edge is at 912 dp and its bottom at 513 dp.
    - The *LIVE* badge is at 48 dp and 27 dp, the typed number's box at 27 dp, and the zap banner ends at 912 dp, 27 dp
      down. The channel banner's texts start at 48 dp or more and its progress line ends at 912 dp and 513 dp. The
      Now/Next panel's heading is 27 dp from the top, its rows end 48 dp from the right and are as wide as on a
      computer.
    - With the orbit run, the radio key hint rests with its bottom at 495 dp: 27 dp and the orbit's lowest step, 18 dp,
      above the edge. With no orbit it rests at 513 dp. It is set at 12 sp. A stopped station with a two-line
      programme and a *Next* line keeps 12 dp between the block and the hint.
    - The same overlays in the computer's layout keep today's numbers.
14. **On a TV:** `lab-tv`, then the Stue TV. In the UI dump the control row and the *Episodes* pill of an episode, the
    Up Next card, the *LIVE* badge, the channel banner, the zap banner and the Now/Next panel's rows are 48 dp or
    more from the sides and 27 dp or more from the top and bottom. On a radio station the key hint reads at viewing
    distance and is 27 dp or more above the bottom.

### Build piece 7

FR-12 and FR-13: `PlayerScreen.kt`, `LiveTvPlayerScreen.kt`, `RadioNowPlaying.kt`, `RadioPlayback.kt` (the orbit's
lowest step) and `theme/Dimens.kt` (`tvSafeV`). No file is shared with pieces 1 to 6. Each value is chosen by
`LocalLayoutFamily`, as FR-7's are.

## Amendment 2026-12-22 — On a TV a tab replaces the page, and Back from a tab goes Home (FR-14)

> Owner, decisions in the DEB-9828 bundle, 2026-12-21: `ab9c8b9f` (audit item U1) at 22:49Z, option **A**, *"Back goes
> to Home"*; and `660af72b` (U6) at 22:48Z, option **A**, *"A tab replaces, on both TVs"*. Both are settled by one rule.
> FR-9's "the rule a film page's bar uses" is this rule.

Checked against `c71a8afaa`:

- **Back closes the app (U1).** A title page's bar replaces the whole stack with the tab page it opens
  (`RaviloApp.kt:3328-3330` for films, `:3391-3393` for series). R275's Back-goes-Home is gated on `handset`
  (`RaviloApp.kt:2640`), so on a TV the next Back reaches Android, and Android finishes the app.
  [`phase-R275-…`](phase-R275-phone-back-scrolls-to-top-then-goes-home.md) left this open as a non-goal (*"It currently
  exits; that is a separate question"*). This FR answers that question for the TV. R275's handset rule is unchanged.
- **Tab hops pile up (U6).** From Movies or Series, Discover is a push (`RaviloApp.kt:3134`), and from Discover, Movies
  and Series are pushes (`:3209-3210`). So Movies → Discover → Movies → … builds a stack that Back walks one page at a
  time. On Ravilo Samsung every bar press pushes (`ScreenRouter.kt`), Movies ↔ Series included.
- The phone's bottom bar (FR-R278-3) and the computer's sidebar already replace the stack, so nothing piles up there.

### FR-14 — A tab sets the stack to Home and that tab

On the TV layout (Android TV, and Ravilo Web in a window that is not phone-sized) **and on Ravilo Samsung**
(`ravilo-screen`):

- Choosing **Movies**, **Series** or **Discover** in the bar, from any page, leaves the stack as **Home with that tab on
  top**. It does not push onto what was there. Choosing **Home** leaves Home alone, as it does today.
- **Back on a tab page goes to Home**, in one press. Where a first Back scrolls a long page to its top today (R55's
  `backToTopOnBack`), that press is kept, and the next Back goes Home. Home restores its focus as it does when it is
  returned to (R295).
- **Back on Home** is unchanged: it leaves the app as it does today. On Samsung it first moves focus to the bar's Home.
- **Unchanged:** Discover on Discover stepping to the next segment (R170); Search, which keeps its push and its Back to
  the page it came from (R295, DEB-9812); the avatar's pages; the Live TV guide; a title's page, opened from any page,
  which still pushes; and the phone and computer layouts.

### Acceptance (FR-14)

15. A desktop test of the app's navigation in the TV layout: open a film's page from Home, choose Movies in its bar,
    and press Back. Home shows, and one more Back is the app's exit. Home → Movies → Discover → Movies → Discover, then
    Back, shows Home.
    (DEB-9987: the stack rule is `TvTabStack.kt`'s `tvTabStack` and `isTvTabPage`, which `RaviloApp`'s bar and both Back
    entrances call; `TvTabStackTest` walks it under `:ravilo-ui:desktopTest`, and the remote walk is Acceptance 17.)
16. The same two walks in a `ravilo-screen` test of `ScreenRouter`, plus Movies → Series → Back, which shows Home.
    (DEB-9988: the stack rule is `ScreenTabStack.kt`'s `setTab`, tested under Node by `:ravilo-screen:jsNodeTest`, which `ci.yml`'s desktop-test step
    now runs; `ScreenRouter`'s DOM wiring of it is walked on the lab Samsung in Acceptance 17.)
17. **On a TV:** `lab-tv`, then the Stue TV, and the lab Samsung: walk the three cases above with the remote.

### Build pieces 8 and 9

- **Piece 8, FR-14 on Android TV and the TV layout:** one helper that sets the stack to Home plus a tab, used by the bar's
  handlers in `RaviloApp.kt` (about 9 of its 11 nav handlers), and Back from a lone tab page sent to Home. It shares
  `RaviloApp.kt` with piece 5's two routes, so it waits for piece 5 to land.
- **Piece 9, FR-14 on Ravilo Samsung:** `ravilo-screen`'s `ScreenRouter.kt` bar press. No file is shared with any other
  piece.

## Amendment 2026-12-22 — Back from a channel finds the guide where it was left (FR-15)

> DEB-10005, found on `lab-tv` in the DEB-9953 batch (DEB-9927, step 1), debug build `1.83-176-gc99461e23`. It is the
> other half of audit item U2: the sweep saw *"Back from channel 8 returns the guide to the top, channel 1
> highlighted"*. FR-1's words stop at a programme's details, so this adds to FR-1 and changes nothing in it.

Checked against `49d5dfb83`. Only the top page of the stack is composed, so tuning a channel takes the guide away and
Back builds it again. The guide's store was made with the page (`RaviloApp.kt:3629`), so the page that came back loaded
the guide again, drew it from the top and put the highlight on channel 1's name. A viewer who zaps from the guide lost
their place after every channel.

### FR-15 — Back from a channel tuned from the guide returns to the control that tuned it

Three controls of the guide tune a channel: a channel's name, *Watch live* in a programme's details, and the
*Live radio* block of a station with no guide. Back from the player after any of them shows the guide as it was left:

- The channel list is scrolled as it was. The grid shows the same stretch of time. The same category chip is chosen.
- The highlight is on the control that tuned: the channel's name, the *Live radio* block, or, after *Watch live*, the
  cell that opened the details (FR-1's cell). The details are closed.
- The guide is not loaded again on that Back. There is no skeleton and nothing moves. Which programme is on now is
  worked out from the clock again.
- A channel change inside the player (a zap, a typed number) does not move the place. Back returns to where the guide
  was left.
- The place is read once. Opening the guide from Home is a new visit: the guide loads and opens at the top with the
  highlight on channel 1's name, as it does today.
- If the control cannot take the highlight, the highlight goes to the first channel's name, as in FR-1.

The scroll, the time and the chip come back on every layout. The highlight is the D-pad's and the keyboard's part.

The cell that Back returns to keeps its other jobs. Right from that channel's name still lands on it
([`tv-guide-right-from-channel.md`](tv-guide-right-from-channel.md) FR-3), and channel 1's on-now cell still takes a
Down pressed while the guide loads (FR-2).

### Acceptance (FR-15)

18. `LiveTvGuidePlayerReturnTest` (`:ravilo-ui:desktopTest`) tunes from a guide of 40 channels and builds the page
    again on the same store, as the app does on Back. After *Watch live* on channel 25's on-now cell, after OK on
    channel 30's name and after OK on a station's *Live radio* block, the highlight is on that control, the row sits
    where it sat, and the channels were asked for once. A cell left after the grid had moved on in time comes back at
    the same place on screen, and so does a programme wider than the window, after Back from its details too. A
    chosen category chip is still chosen. A page built again on that store without a tune loads and opens on
    channel 1's name, and so does the second return after one tune. A control that is no longer there gives the
    highlight to channel 1's name. After a return to an on-now cell, Right from that channel's name lands on it.
19. **On a TV:** `lab-tv`, then the Stue TV: the finding's steps (channel 6 through the details, channel 8 through its
    *Live radio* block, a channel's name), then Home, the guide again, which opens at the top. The app keeps the guide's
    store while the channel plays and drops it when Home opens the guide (`RaviloApp.kt`, two lines). The app shell has
    no desktop harness, so that wiring is walked here.

### Build piece 10

FR-15: `LiveTvGuideScreen.kt`, `LiveTvGuideStore.kt` and the guide's route in `RaviloApp.kt`. No wire change.

## Amendment 2026-12-22 — FR-12's top and bottom hold for a control at the size it has with focus (FR-12)

> DEB-10045, measured on `lab-tv` in the DEB-9950 walk of acceptance 14. FR-12 gives the edges. It does not say at
> which size a control that grows with focus is measured, and one of them ends inside the margin.

Checked against `2097fd6f0`: play/pause rests at 44 dp and is drawn at 50 dp when it has focus
(`PlayerScreen.kt:1563`), 3 dp more on every side. On a film the control row is the last thing in the bottom band, so
the button rests on the 27 dp line and ends 24 dp above the edge with focus. It has focus every time the controls come
up. The row's other buttons are 40 dp high, rest 29 dp up and grow by about 1 dp. On an episode the *Episodes* pill is
under the row, and nothing but the pill reaches the line. Back rests 31 dp from the top and grows by 1 dp.

**Added to FR-12's rule.** At the top and the bottom, the 27 dp holds for a control at the size it is drawn at when it
has focus. The glow around a focused control is not counted: like a scrim, it may run past the line. At the sides the
48 dp is where a control rests, which is how FR-11 measures a tile. A focused control that rests on that line is drawn
over it by its growth, as a row's first tile is on every page. In the film player that is 1 to 4 dp: Back, −10s, the
row's last button and the Skip Intro pill.

- **A film's control row rests 3 dp higher on the TV.** Play/pause rests 30 dp above the bottom edge and ends at 27 dp
  with focus. The other buttons rest at 32 dp. The same holds for an episode whenever the pill is not drawn under the
  row. The bottom band is 3 dp taller there, and the subtitles follow its height (R251 FR-R251-4).
- **Unchanged:** an episode's band with the pill at 27 dp, the Skip Intro pill's 171 dp, the size play/pause grows to
  (DEB-2204 FR-2), and the phone and the computer.

### Acceptance (FR-12, a focused control)

20. `PlayerTvSafeAreaTest` draws a film's chrome in the TV layout at 960 × 540 dp. With focus, play/pause is drawn
    50 dp high and ends at 513 dp. Without focus it is 44 dp high and ends at 510 dp. Back with focus starts at 27 dp
    or below. An episode's focused play/pause ends 9 dp above the pill, and the pill still ends at 513 dp. On a
    computer a film's play/pause still ends at 524 dp.
21. **On a TV:** `lab-tv`, then the Stue TV. Play a film and press a key. In a screenshot the focused play/pause ends
    27 dp or more above the bottom edge.

## Amendment 2026-12-26 — The film player draws no Back button on a TV (FR-16)

> DEB-10676, found on `lab-tv` in the UI/UX pass of DEB-10662 (Ravilo `1.85-40-g1ca1b3357`, the film player that is on
> by default). FR-12 gave the film player's Back a place in the TV's safe area. It never said the remote could reach it,
> and it cannot: R232 FR-R232-1 took `PlFocus.BACK` out of the transport order, so Up from the seek bar does nothing
> and the button is drawn for nobody to press. The calm player already says it plainly: "there is no Back button on
> the TV" (`a-calmer-video-player-behind-an-experimental-setting`, the TV's top).

### FR-16 — On a TV the film player's top bar has no Back button

In the TV layout (`LayoutFamily.TV`) the film player draws no *‹ Back* button. The remote's Back key already does what
the button did (R112's two steps: close the picker, the rail or the chrome, then leave). The title's logo or name stays
where FR-12 put it, at the top right, from 27 dp. R232 FR-R232-1 is unchanged: Back is still not in the transport order,
and nothing in the D-pad order is added. FR-12's table row for the film player's top bar reads, for the TV, *the logo
from 27 dp* and no Back. The phone and the computer keep the button, its place and its hover (FR-R232-1).

### Acceptance (FR-16)

22. `PlayerTvSafeAreaTest` draws a film's chrome in the TV layout: no node is tagged `player-back`, with an episode pill
    and without one. On a computer the button is still there at 17 dp.
23. **On a TV:** `lab-tv`. Play a film and press a key. No *‹ Tilbage* is drawn in the top left corner. Back on the
    remote hides the controls, and a second Back leaves the player.
