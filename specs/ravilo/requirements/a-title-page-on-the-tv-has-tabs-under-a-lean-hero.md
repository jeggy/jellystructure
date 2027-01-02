# A title page on the TV has tabs under a lean hero

Task: DEB-9839

## The ask

The owner, on the player round (2026-12-21): *"And if you think something else should get a design overhaul as well,
then let's also do that. We have TVs is our main clients and then Android phones and then all the rest."* The film and
series page was named by the designer's review and confirmed in the code: it is the page before every play, and it has
grown by addition. Up to eight lines sit above a series' buttons, the resume point is said three times, a film can show
six buttons, and three labels are 18 px on the 1920 stage, under the house floor of 20.

Three directions were drawn (`design/incoming/2026-12-21-title-page-directions/`, `REPORT.md` there). The owner picked
in the Decisions tab on 2026-12-22:

- **Direction B, tabs under the hero** (08:49Z). The designer and the investigator had recommended A; B was picked
  with its costs shown beside the pictures (below).
- **Marking one episode watched keeps the button under each episode, as today** (07:36Z), not a held OK. No held key is
  added anywhere.

## Scope

- **Applies to** every layout that is not the phone's: `LayoutFamily.TV` (Android TV, and Ravilo Web in a computer's
  browser) and `LayoutFamily.DESKTOP` (a desktop window 600 dp and wider). Both pages, `MovieDetailScreen.kt` and
  `SeriesDetailScreen.kt`. FR-13 has what differs on a pointer device.
- **The phone (`LayoutFamily.PHONE`)** gets the same page in its own shape. The owner picked it on 2026-12-22, from
  the pictures shown beside today's phone page. Its requirements are FR-18 to FR-20, in the amendment at the end of this
  file.
- **The Samsung app** (`ravilo-screen/.../ScreenDetail.kt`, `wgt/screen.css`) draws its own copy of this page. It
  follows as its own build piece, under FR-14.
- **Not here:** the player (DEB-9778); the focus look, which is already decided (white face, dark label, no ring, on
  every screen; owner, 2026-12-21); the title's own colour, which is not on the wire and belongs to DEB-9778's pick.
- **No wire change.** Everything drawn is on the wire today: the quality, the season count, the runtime, per-season and
  per-episode watched state and progress, the next air date, About (R325 FR-2). *One exception, added 2026-12-23
  (DEB-10262): the SDH badge's field, FR-21, which is additive.*
- **Amends, in their own files (2026-12-22):** R343 FR-5 and FR-9; R350 FR-1; R325 FR-1; R296 FR-2 and FR-3;
  Continue Watching (DEB-5840) FR-6; newest-first series (DEB-2916) FR-12. For the phone (FR-18 to FR-20), those
  files' amendments carry a phone line, and phone downloads (DEB-3995) FR-5 and FR-8 are amended in their own file.
- **Supersedes on these layouts, with no amendment of its own:** where R221's genre row, R239's flag strip and the
  hero's watched count are drawn (they move into *Details*, FR-9); the hero's resume line and next-episode line (FR-2,
  FR-3); the film's *✓ Watched* meta chip (FR-4); the synopsis' *▾ more* (FR-1). What each of those shows is unchanged.
- **Accepted costs (shown to the owner beside the pictures before the pick):** another season is 7 presses from the page opening
  (5 today), a genre 6 (3 today), marking one episode watched 5 (4 today); the next episode in the same season is 5
  (4 today). Resume, My List, the trailer and Cast are unchanged.

## Requirements

### The hero

**FR-1 — The hero carries only these.** Top to bottom, at the page's left gutter, anchored to the bottom of the
full-screen backdrop as today:

1. the *SURPRISE* kicker, only on a page opened by *Surprise me* (unchanged);
2. the logo, or the title as text (unchanged, up to two lines);
3. **one meta line** (FR-2);
4. **the status line** (FR-3), only when it has something to say; it takes no space otherwise;
5. **the synopsis, at most two lines**, cut with an ellipsis. It is **not a focus stop** and has no *▾ more*. When it is
   cut, its full text is in *Details* (FR-9);
6. the buttons (FR-4).

Nothing else is in the hero. Genres, the audio and subtitle flags and the watched count are in *Details*.
*Amended 2026-12-26 (DEB-10830): the flags come back to the hero, on their own line under the meta line (FR-22).*

**FR-2 — One meta line.** Each piece is its own box and the line wraps by pieces (R307 FR-1):

- year · age rating (today's `CertBadge`) · IMDb chip (unchanged, R387's tap still opens IMDb) ·
- a series: **{n} seasons** (`detail.n_seasons`, with the shipped table's plural forms), counting seasons with index ≥ 1;
  a film: its **runtime** as *1 h 52 min* (`migrate.timeHourMin`) or *48 min* (`up.runtime_min`) ·
- **the quality badge last**, by the tile's rule (R325 FR-3): *4K*, *HDR*, *4K HDR*, *Dolby Vision*; nothing for 1080p
  or less.

A piece with no value is left out with its separator. No genre is ever in this line (R307 FR-2 holds: the genres are
always shown, in *Details*).

**FR-3 — The status line**, under the meta line:

- **A finished series** (R343 FR-1): *✓ All {n} episodes watched* (`detail.all_watched`), and beside it, when an air date
  is known, a dot and *Next episode · S03E01 · {title} · {date}* (`sonarr.next_ep`; which episode is DEB-7410's rule).
- **A newest-first series** (DEB-2916 FR-12): the *Newest first* pill and the state pill.
- **Anything else:** no status line. The resume point is on the button (FR-4). The next not-yet-aired episode of an
  unfinished series is a card at the end of its season's row (FR-7).

**FR-4 — The buttons, at most five.** In this order, each with a word:

1. **The primary button** (focus opens here):
   - a series, resuming: **Resume · S02E03 · 32 min left** (`detail.resume_episode`), the minutes being the episode's
     runtime × (1 − its progress), rounded up. A thin progress line runs inside the button, under the label. No runtime
     on the wire: *Resume · S02E03*.
   - a series, the next episode not started: *Play · S02E04*, no progress line.
   - a finished series: *Start over · S01E01* (R343 FR-2).
   - a newest-first series: unchanged (DEB-2916 FR-10).
   - a film: unchanged (*Play*, *Resume · 71 min left* with the progress line, *Play again*, *Play on {device}*).
2. **Another one**, only on a *Surprise me* page (unchanged).
3. **My List** (+) / **In My List** (✓) (`nav.my_list`, `detail.in_my_list`). Always a word, never icon-only.
4. **Trailer**, only when there is one (unchanged).
5. **More** (`action.more`, a `⋯` glyph and the word). It opens Continue Watching FR-6's TV panel, which now holds:
   - on a **film**, always: **Mark Watched** / **Mark Unwatched** (`action.mark_watched`, `action.mark_unwatched`), with
     today's behaviour (DEB-5835 FR-6: at once, put back with a note if the save fails);
   - on a film or a series, when the playstate gives one: the Continue Watching item (DEB-5840 FR-6, unchanged).
   A series with no Continue Watching item has no *More* at all. A film's *Mark Watched* is no longer a button in the
   row, and the meta line has no *✓ Watched* chip: *Play again* already says the film is watched.
   *Round 2 (2026-12-22):* the TV panel opens above the row, **anchored to More's right edge**, so it stays inside the
   gutter when More is the last button (round 2, frame 14). *Amended 2026-12-26 (DEB-10680): the left edge, see the last section.*
*Amended 2026-12-26 (DEB-10861): Shuffle joins the row after Another one, and Trailer moves into More when the row would
hold six (FR-28). Not on the phone.*
*Amended 2026-12-29 (DEB-11497): My List leaves the row and is More's first row, so every title has More, and the ⋯
stands 8 dp from its word (FR-30). Not on the phone.*

**The episode code keeps the house spelling, S02E03** (R346 FR-R346-5: *"Episode codes are S01E05 on every viewer
screen"*), from the shared `episodeCode`. The round drew *S2 E3* on this page alone; that would bring back the mixed
spellings R346 removed, so the round's drawing does not win here. Round 2 draws *S02E03*. The examples in this file are
written that way.

### The tabs

**FR-5 — A row of tabs under the buttons.** A series: **Episodes · More Like This · Cast & Crew · Details**. A film:
**More Like This · Cast & Crew · Details**. Labels: `detail.episodes`, `section.related`, `detail.cast`,
`detail.details`.
*Amended 2026-12-26 (DEB-10830): the order is now Episodes · Details · Cast & Crew · More Like This, and a film opens on
Details (FR-23).*

- **A tab with nothing in it is not drawn.** No related titles, no *More Like This*; no cast or crew, no *Cast & Crew*;
  no genre, no language, no About value and no cut synopsis, no *Details*. *Episodes* is always drawn on a series (a
  series with no episodes shows today's empty message in it). A film with no tab at all has no tab row.
- **The open tab** is marked by its ink **and** a bar under the word (state is never colour alone). On opening, a
  series opens *Episodes* and a film its first drawn tab.
- **Only the open tab's content is drawn** under the row.
- **The tabs are words on an underline**, not pills, so they never read as a second row of buttons. They are one focus
  stop each.

**FR-6 — Moving through the tabs (D-pad and keyboard).**

- **Down from any button** focuses the **open** tab, never the first one (R350 FR-1 as amended).
- **Left and Right** move along the tabs, and **the tab that has focus opens**: its content replaces the last one's as a
  cut, with no animation. Left from the first tab and Right from the last do nothing.
  *Amended 2026-12-26 (DEB-10830): the new tab's content slides in from its side (FR-25).*
- **Down from a tab** enters its content at its entry point (FR-7 to FR-10).
- **Up from a tab** returns to the button focus last left, the primary button the first time.
- **Up from the top of a tab's content** returns to the open tab.
- **Back** closes an open list or panel first (FR-8, FR-4). Otherwise it leaves the page, from anywhere on it, as today.
- **Coming back to the page** (from the player, a cast member's page, a related title) opens the same tab with focus on
  the same item: R350 FR-1/FR-2's and DEB-5839's return targets keep working, inside their tab.
  *Build note (2026-12-22, DEB-10103):* a row's tab is built again each time it is opened, so Down from a tab enters its row on the
  tile that row was left on (DEB-9984 FR-4), else at its first tile. The page's scroll is not kept across the player on a computer
  (R350 FR-2's 2026-10-02 amendment): the hero is one screen tall there, Play is where focus lands, and it is scrolled into view.

**FR-7 — The Episodes tab.** Top to bottom:

1. **The season line**: the season control (FR-8), *{w} of {n} watched* for the shown season (`detail.season_watched`;
   not on a newest-first series), and **Shuffle** at the line's right end (R343 FR-5 as amended; only with 9+ counted
   episodes, never on a newest-first series). A series with one season has no season control; its line keeps the count
   and Shuffle. A line with nothing in it is not drawn.
   *Amended 2026-12-26 (DEB-10861): on every layout but the phone this line is not drawn, and Focus inside the tab below
   is replaced (FR-27, FR-28).*
2. **The episode row**, today's row of cards for the shown season, unchanged: a card's title is *S02E03 · {title}*
   (R350 FR-R350-10), and the *UP NEXT* ribbon, the ✓, the progress bar, the runtime and the air date stay on it. The
   round drew *3 · {title}*; R350 FR-10 already turned that down.
   The row opens scrolled where today's rule opens it (R350 FR-3, `railOpeningIndex`: the card focus comes back to,
   else the primary button's episode, else the first unwatched). Round 2 draws the row unscrolled in frames 1–3, 5, 6
   and 8; the rule wins.
   *Round 2 (2026-12-22): three changes to the card*, because its words measured under 4.5 : 1 as drawn today:
   - a watched card dims **its still only** (to 62 %), never its title, date or overview;
   - the date and overview are drawn in `textSecondary` (the reference's `--ink-soft`), not `textDim`;
   - the *UP NEXT* ribbon, and newest-first's *NEW* (DEB-2938 FR-12), is a **solid accent with the accent's own ink**,
     not the accent gradient with white (3.94 : 1).
3. **Under each card, its Watched toggle, as today** (owner, 2026-12-22). R296 FR-1 holds: Up from a toggle focuses
   its card. Down from a card focuses its toggle. *Round 2 (2026-12-22):* the toggle's word is **26 px and the toggle
   56 px tall** (FR-12: it is read to act on), where today it is a 12 sp chip.
4. **The next episode that has not aired** (DEB-7410's pick) on a series that is not finished: a card at the end of
   its own season's row, or at the end of the last season's row when its season is not in the library yet (the usual
   case: *S03E01* after two seasons), reading *Coming {date}* (`detail.coming_on`) over *S03E01 · {title}*. It is **not** focusable, has no toggle, and Right from the last
   real card does not land on it.
   *Round 2 (2026-12-22), a newest-first series:* its row runs newest to oldest, so the *Coming* card **leads** the
   row, before the newest episode: it stays on the future side of the row, as it does at the end of an oldest-first
   one. Left from the first real card does not land on it, and Down into the row lands on the first real card (round 2,
   frame 16).

Focus inside the tab:

- **Down from the Episodes tab** focuses the season control; with no season control, Shuffle; with neither, the row.
- **Right from the season control** reaches Shuffle. **Down from either** enters the row on the *UP NEXT* card when the
  shown season has one, and on its first card otherwise.
- **Up from a card** returns to the season control (Shuffle if focus came from there; the Episodes tab when the line has
  no focus stop). It never jumps to the hero.
- *Amendment (2026-12-25, DEB-10666):* **Shuffle is never reached by a jump across the screen.** The three rules above sent
  Down from the *Episodes* tab, on a one-season series of 9 or more, to Shuffle at the line's far right, past the row right
  under the tab, and Up from the row's first card made the same jump back (the owner's own example on DEB-10662). They now read:
  - **Down from the Episodes tab** focuses the season control; with no season control, the row (on its *UP NEXT* card, else
    its first card, as before). **Never Shuffle.**
  - **Shuffle sits above the card under it**, the last card fully on screen in the row (the *Coming* card is not a card here; a
    multi-episode card counts as one). **Up from that card** focuses Shuffle, and **Down from Shuffle** focuses that card.
    Right from the season control still reaches Shuffle, and Left from it still reaches the control.
  - **Up from any other card** returns to the season control, and with no season control to the *Episodes* tab. Where focus
    was before no longer counts (today's "Shuffle if focus came from there" is gone): the card decides.
  - **Down from the season control** is unchanged; Up from the control or from Shuffle still focuses the open tab.

  On a one-season series Shuffle is reached by walking the row to the right and pressing Up. This applies wherever FR-7's
  focus rules apply (the TV, and the keyboard on Ravilo Web and the desktop); the Samsung app draws no Shuffle (FR-14).
- *Amendment (2026-12-26, DEB-10700):* **Left from Shuffle with no season control stays on Shuffle.** The rule above says
  Left from Shuffle reaches the control and is silent when there is none; there Left was left to the native search, which
  found the rightmost tab, focused *Details* and swapped the page under the viewer. With no control there is nothing to the left
  on the line, so Left is consumed: focus stays on Shuffle and the open tab never changes. Right is already consumed.

**FR-8 — The season control** is one filled pill, **Season 2 ▾** (`detail.season_n`), drawn only on a series with two
or more seasons. It does not read as a tab: it is filled, and there is only one.
*Amended 2026-12-26 (DEB-10861): on every layout but the phone it is the first tab, Season 2 ▾, and the list opens under
the tab (FR-27).*

- **OK opens a short list** anchored under it: one row per season, in today's season order, each *Season {n}* with its
  *{w} of {n} watched* (not on a newest-first series), the shown season marked with a ✓. Focus opens on the shown season.
- **Up and Down** move in the list; **OK** chooses: the list closes, the row shows that season, and focus returns to
  the control. **Back** closes the list without a change, focus on the control.
- The list never leaves the screen and never leaves the gutter. A long list (14 seasons) scrolls inside itself with the
  focused row always on screen. It is an always-composed column, not a lazy list (the R201 failure).
- The page opens on the season today's rules pick (R150-2 as amended by R343 FR-2, R375, DEB-2916).

**FR-9 — The Details tab.** Two columns.

- **Left:** the full synopsis, only when the hero cut it; **Genres**, every genre as a chip, each one a focus stop that
  opens that genre's page (R221); **Audio** and **Subtitles**, each language as its flag **and** its name in the
  viewer's language (R247), an SDH track with an *SDH* badge (`player.badge_sdh`), in the order and with the honesty
  rules of R239; on a series, **{w} of {n} episodes watched** (`detail.episodes_watched`; not on a newest-first series,
  and not on a finished one, where the status line says it).
- **Right:** **About**, R325 FR-1's grid, unchanged in content.
- **Down from the Details tab** focuses the first genre chip. With no genre the tab has no focus stop, and its content
  fits the screen.
- *Amendment (2026-12-25, DEB-10668):* **Everything on the Details tab can be brought on screen with the remote, on a film and on a
  series.** The TV's tab body has no scroll of its own, and About is read, not focused, so a Details tab taller than the screen was cut
  at the foot with nothing that moved it (seen on the lab TV: About cut in the middle of *Size*, Down from a genre chip does nothing).
  On the TV layout (not Ravilo Web or the desktop, whose page scrolls, FR-13) the open Details tab is a window from under the tab row to
  the screen's foot, and its content scrolls inside it. **Down** from a genre chip, or from the *Details* tab itself when there is no
  genre, scrolls the content down by three quarters of the window and keeps focus where it is; at the end it does nothing. **Up**
  scrolls it back first, and only at the top does it do what it did (a chip goes to the tab, the tab goes to the buttons). Opening
  another tab, or Details again, starts at the top. Content that fits is not a window: nothing scrolls, and the paths above
  are unchanged, so *"With no genre the tab has no focus stop"* still holds. The Samsung app is not changed by this amendment.
- *Build note (2026-12-22, DEB-10103), superseded 2026-12-23 (DEB-10262):* the first build did not draw the SDH badge,
  because the detail carried subtitle language codes only. Tróndur approved the wire field on DEB-10262, and **FR-21 now
  says where the badge comes from and how it is drawn.** Until FR-21 is built, each language is its flag and its name.

**FR-10 — More Like This and Cast & Crew** carry today's related row and cast row, unchanged in content and in what OK
does. Down from the tab enters the row on its first item.
*Amended 2026-12-26 (DEB-10830): both are grids that run downwards now (FR-24).*

### The page as a whole

**FR-11 — The hero folds.** While focus is on a tab or below it, the hero folds to a band at the top of the page: the
logo (or title) small, with the meta line beside it, over the backdrop's own top. The top bar is not drawn while folded.
Focus back on a button or in the top bar unfolds it. The fold animates `transform` and `opacity` only, at most 250 ms;
under reduced motion it is a cut. The fold changes no focus target.

**FR-12 — Sizes, scrims, skins.** On the 1920 × 1080 stage at 100 %: nothing on this page is under **22 px**, and
anything read to act on (every button, tab, pill, chip, list row, card title, cast name) is **26 px** or more, so both
survive the 92.5 % screen scale above the house floor (20 and 24). Every scrim is the page's own background (R255
FR-1). The page works in every skin; in noir the accent bar under the open tab is amber. No focused item and no panel
leaves the gutter (`raviloHPad`).
*Round 2 (2026-12-22), what keeps that true, measured on every frame:* a focused item grows from its edge nearest the
gutter (the first item of a row from its left edge, Shuffle from its right); a tab's word sits 26 px inside the gutter,
so its focused face begins at the gutter; the More panel and the season list are **opaque** (the page's background
under a 7 % white lift), because a 98 % panel let the synopsis read through.

**FR-13 — On a pointer (desktop, Ravilo Web).** The same page, with these differences:

- A tab opens on a click, never on hover.
- The hero does not fold; the page scrolls as one column (hero, tabs, the open tab's content).
- *More* and the season list open as the computer's pointer menus (DEB-5840 FR-6's desktop shape), below the control.
- Keyboard focus follows FR-6 to FR-10.

**FR-14 — The Samsung app** draws the same page, under the same FRs except FR-13, in its own code. Nothing in it may need
what Chromium 47 lacks: no `backdrop-filter`, `filter`, `mask`, CSS grid or flex `gap`; values written out rather than
custom properties, as `wgt/screen.css` does today. The round measured that B needs none of them.
*Round 2 (2026-12-22):* the Samsung app keeps its own top bar. The reference's `.brand` (`design/ravilo/ravilo.css`)
uses `gap` and `filter`, so it must not be copied (round 2, frames 20a/20b).

*Build note (2026-12-22, DEB-10104):* what the Samsung build settled where this app has no counterpart. None changes what the page promises; each is something this app cannot draw yet, and none is a wire change.

- **No *Another one*, *Trailer*, *Shuffle* or Continue Watching item.** The app has no *Surprise me*, no trailer player, no shuffle play and no Continue Watching removal, so the hero's row is *Play · My List* and, on a film, *More*, and a series has no *More* at all (FR-4). A film's *More* holds *Mark Watched* / *Mark Unwatched*, which is what it always holds. *Amended 2026-12-29 (DEB-11497): the row is *Play · More* on a film and a series, and *More* holds *+ My List* first (FR-30).*
- **Genres in *Details* are text, not focus stops.** The app has no genre page to open (FR-9). *Details* then has no focus stop under it.
- **The newest-first pills are not drawn.** A newest-first series' primary button still names its newest episode (DEB-4660). Its row order is drawn since 2026-12-23 (DEB-10329, below).
- **The shell's top bar stays drawn while the hero is folded** (FR-11). The bar belongs to the shell, and the page's body is laid out under it, so drawing the band where the bar is would move the page. The band sits at the top of the page under the bar; the fold, the unfold and what they move are as written.
- **The season list's rows and the More panel are the page's own focus targets**, one `.shell-target` each. While one is open, Up and Down walk its rows, Left and Right stay in it, and Back closes it with focus on its control (FR-6, FR-8).
- **Up from a button goes to the bar at once**, on the item it last had, and not by the spatial move. Pressed while the hero is still unfolding (250 ms), the spatial move measures the tab row where the fold has it, above the button, and goes back to it. For the same reason, when a fold or an unfold has finished the focused target is brought into view again from where it now rests.
- **Tests.** The tab, fold, minutes and Coming-card rules are `ScreenDetailTabsTest` under `:ravilo-screen:jsNodeTest`; the page's DOM and its focus walk need a browser and go to the QA row on the lab Tizen.

*Build note (DEB-10873, 2026-12-27):* the Samsung build of FR-22 to FR-25 and FR-27. None of it changes what the page promises.

- **The tabs run Episodes · Details · Cast & Crew · More Like This** (FR-23), a film opens on its first drawn tab, and **the first tab of a series of two or more seasons reads *Season 2* with a ▾ drawn in CSS** (a border triangle, as the old pill's was: the face has no ▾ to set). OK on it opens FR-8's list under it, its left edge on the gutter; **Back** and **OK on a row** return focus to the tab. The tab speaks `detail.season_tab_a11y`. The season line (FR-7 item 1) is gone, so *{w} of {n} watched* is only on each season's row in the list and the series' total in *Details*. Down from the tab is the *UP NEXT* card (two presses from Play), Up from a card is the tab.
- **The flags line** is the hero's, under the meta line, in the TV's sizes (40 × 30 flags at radius 4, 10 px apart, 34 px between the groups, a 36 px glyph with 12 px after it, *+N* at 26 px), `flags/<cc>.png` from the package, and one `aria-label` sentence. **It is not fitted**: five flags and a *+N* in each group is about 650 px of the 1210 px the hero's text may take, so the rule *the line fits by drawing fewer flags* cannot trigger on this app, and nothing is measured to apply it.
- **The grids are rows of six, each row its own box** of inline-blocks 278 px wide with a 12 px margin (1728 px, the page's column), so no row wraps by itself and nothing needs CSS grid or `gap`. **Focus in a grid is the page's own walk by index** (`gridStep`, the same as `ravilo-ui`'s), not the router's spatial move, which would let Right from a short last row find a tile in the row above. The page's scroll is the page's own (this app has no window): a row rests wholly on screen, 24 px clear of the foot going down, the page's top when it is the first row, and the tab row brings the page back to its top.
- **The move (FR-25) is script-driven and in place.** `TabMove` is the pure model `ravilo-ui`'s `TabMove` is, in px (48 out, 120 in); the page keeps the tab row and moves a layer for each tab built, by `transform` and `opacity` only, so the row's one bar can travel (an 88 px bar under the open word's centre, `transform` over 176 ms). A key that goes into the open tab's content (Down) cuts a move short and builds the tab first. Reduced motion is read from `prefers-reduced-motion` and makes every change a cut; the bar's `transition: none` for it is written after the bar's own rule, because equal rules go by source order.
- **Tests.** `ScreenDetailTabsTest` (the order, the season tab's word, the flags counting, `gridStep` and the window's scroll, `TabMove`'s restart, build and fade rules), and `tests/e2e/ravilo-screen-detail.spec.ts` in CI for the DOM: the flags line, the six-across grids and their sizes, the focus paths, the move's frames, reduced motion, the season list under the tab. What stays with QA on the lab Tizen is the picture on Chromium 63 and the feel of the move on the set's own GPU.

**FR-15 — Focus is guarded, and a test walks it.** R343 FR-9's rules carry over: no `FocusRequester` attached inside a
lazy item that focus is sent to from outside it; the tab row, the season line and the buttons are always composed; the
row is entered only through its `focusRestorer()`. `SeriesDetailFocusTest` and `MovieDetailFocusTest` gain the paths
below, asserting the focused node after every key, and every existing case in them keeps passing with its path
rewritten for the tabs:

- primary → Down → the open tab → Right ×3 → *Details* open → Down → first genre chip → Up → *Details* → Up → primary;
- Down, Down → season control → OK → list on the shown season → Up → OK → the control, the row now Season 1 → Down →
  its first card → Down → its toggle → Up → the card → Up → the control;
- a one-season series of 6: Down, Down → the row's *UP NEXT* card → Up → the Episodes tab;
- a one-season series of 13: Down, Down → Shuffle → Down → the row;
- 14 seasons with the 14th shown: the list opens with Season 14 focused and on screen;
- a film: Down → *More Like This* → Up → primary; More → *Mark Watched* → Back → More;
- coming back from a cast member's page: *Cast & Crew* open, that face focused.

*Amendment (2026-12-25, DEB-10666):* the fourth path is now **a one-season series of 13: Down, Down → the row's entry card → Up →
the Episodes tab; Down → the entry card → Right to the last card on screen → Up → Shuffle → Down → that card**. And a series of
3 × 13 walks: Down, Down → the control → Right → Shuffle → Down → the last card on screen → Up → Shuffle → Left → the control →
Down → the entry card → Up → the control.
*Amended 2026-12-26 (DEB-10861): the episode paths are rewritten for FR-27 and FR-28, in the DEB-10830 amendment's Tests.*

**FR-16 — Strings** × en · da · fo. Drafts; the shipped table wins, and a native speaker checks da and fo:

| Key | en | da | fo |
|---|---|---|---|
| `detail.resume_episode` | {resume} · {code} · {n} min left | {resume} · {code} · {n} min tilbage | {resume} · {code} · {n} min eftir |
| `detail.n_seasons` | {n} seasons (one: 1 season) | {n} sæsoner (one: 1 sæson) | {n} sesongir (one: 1 sesong) |
| `detail.season_n` | Season {n} | Sæson {n} | Sesong {n} |
| `detail.season_watched` | {w} of {n} watched | {w} af {n} set | {w} av {n} sædd |
| `detail.details` | Details | Detaljer | Smálutir |
| `detail.coming_on` | Coming {date} | Kommer {date} | Kemur {date} |
| `detail.in_my_list` | In My List | På min liste | Í mínum lista |
| `action.mark_unwatched` | Mark Unwatched | Marker som ikke set | Merk sum ikki sætt |
| `player.badge_sdh` | SDH | SDH | SDH |

`detail.n_seasons` has its singular as the shipped table's own convention, a sibling key `detail.n_seasons_one` (*1 season*, *1 sæson*,
*1 sesong*), as `fd.season_one` is to `fd.seasons`; the nine keys above are the nine of the round, the tenth is that sibling.
The code is never written into a string: the button joins the label, `episodeCode`'s code and the minutes.
`player.badge_sdh` is the player round's key; whichever lands first adds it.

**FR-17 — Names for a screen reader.** Every control carries its word. A tab speaks its name and *selected* when open;
the season control speaks *Season 2* and that it opens a list; a list row speaks its season and its count; the
*Coming* card is announced as text, not a button. Reading order is the visual order.

## Acceptance

On Android TV (lab-tv), the 1920 × 1080 stage, aurora, with the design corpus' stand-ins or any series of two seasons
with one episode in progress:

1. A series in progress opens with focus on *Resume · S02E03 · {n} min left*, its progress line inside the button. Above
   it: the logo, one meta line ending in *2 seasons*, two lines of synopsis. No genre, flag, watched count or resume
   line in the hero.
2. Down → *Episodes* (focused, open) → Down → *Season 2 ▾* → Down → the *UP NEXT* card → Right → OK plays S02E04. Five
   presses.
3. From the page opening: Down, Down, OK, Up, OK, Down, OK plays S01E01. Seven presses.
4. From the page opening: Down, Down, Down, Down (the toggle under S02E03), OK marks it watched. Up from the toggle
   focuses S02E03.
5. Down → *Episodes* → Right, Right, Right → *Details* opens as focus reaches it → Down → the first genre → OK opens
   that genre. Six presses.
6. A film resuming at 0:41:12 reads *Resume · 71 min left*; its row is at most *Resume · Another one · My List ·
   Trailer · More*; *More* holds *Mark Watched* and, when it is in Continue Watching, *Remove from Continue Watching*.
   No *✓ Watched* anywhere when it is unwatched.
7. A finished series: *Start over · S01E01*, the status line *✓ All 14 episodes watched · Next episode · S03E01 · …*, no
   *{w} of {n}* in *Details*.
8. A film with no cast, no related titles and nothing for *Details* has no tab row; one with only related titles has one
   tab.
9. Play S02E04 from the row, then Back from the player: the page opens on *Episodes*, Season 2, S02E04 focused.
10. Noir: the open tab's bar is amber. Screen scale 92.5 %: nothing under 20 px on the stage.
11. The focus-path tests (FR-15) pass in CI.
12. Ravilo Web on a computer: a click on *Cast & Crew* opens it, hovering a tab does nothing, the hero does not fold.

## Build order

After round 2 is drawn, reviewed and promoted:

1. Android TV, Ravilo Web and desktop: FR-1 to FR-13, FR-15 to FR-17, in `ravilo-ui`. The tests run under
   `:ravilo-ui:testDebugUnitTest` (Robolectric), so this is not a junior piece.
2. The Samsung app: FR-14.
3. The phone: FR-18 to FR-20. Before this step, the phone CSS from rounds 2 and 3 is promoted into
   `design/ravilo/mobile/ravilo-phone.css`. Both rounds' `REPORT.md` files list it under *Phone CSS for promotion*.
   Round 4's direction B (`.pr-line`, `.pr-ib` and B's two-line fallback in its `primary.css`) is promoted the same
   way and replaces the full-width primary and the worded icon row.

Round 2 (`design/incoming/2026-12-22-title-page-tabs/`, DEB-10095) was reviewed on 2026-12-22 and its TV and computer
frames are adopted, with the lines marked *Round 2* above. Its TV CSS is promoted into the reference before step 1.
Round 2 drew the phone without downloads, which today's phone page has, so a third round drew them. That round is
`design/incoming/2026-12-22-title-page-tabs-phone/` (DEB-10102). The owner picked the phone from it, beside today's
phone page, and the amendment below is written from that pick.

## Amendment 2026-12-22: the phone (DEB-10102)

The owner answered two questions in the Decisions tab on 2026-12-22, after seeing round 3's pictures beside today's
phone page:

- **The phone as drawn**, not today's page (decision `4bf8125b`).
- **The season line as one line of icons**, not a second line of words (decision `1adc4dd9`).

The reference is round 2's phone frames 21–24b and round 3's frames 1–6. Each round's `REPORT.md` has the measured
sizes. For the line under the hero, it is round 4 (`design/incoming/2026-12-22-title-page-phone-primary/`,
DEB-10128) frames 05–08 instead. There the owner picked **B**, *Play shares its line with My List and More*, over a
button that hugs its label and a centred two-thirds button (decision `5fcbecb2`, 2026-12-22).

The phone is `LayoutFamily.PHONE`, which includes a desktop window narrower than 600 dp, as today.

- **Applies to the phone, with the differences below:** FR-1 to FR-5, FR-7 to FR-10, FR-16 and FR-17.
- **Not on the phone:** FR-6, FR-11, FR-12, FR-13 and FR-15. They cover the D-pad, the fold, the TV stage, the pointer
  and the TV focus tests.
- **No wire change, and no new string.** Every download word is already shipped in en, da and fo.

**FR-18 — The phone's page.** Top to bottom:

1. **The hero, about 330 dp tall** (today's is a whole screen tall), so the tab row reaches the first screen. It holds
   FR-1's items in FR-1's order, at the phone's gutter.
2. **The primary line: Play, then icon buttons, on one line** (round 4, B). **The primary button does not span the
   screen from gutter to gutter.** The owner, on DEB-10102 (2026-12-22 11:21Z): *"The phone as drawn" but please
   update something with that huge width on the play button. I don't like it's all the way from left to right.*
   - **The primary button** is first: 52 dp tall, radius 14 dp, accent fill and dark ink, with FR-4's label and its
     progress line inside. It takes the line's width that the icon buttons leave (252 dp at 412 on a series, 140 dp at
     360 on a film).
   - **Then the icon buttons**, each 52 × 52 dp, radius 14 dp, a 24 dp glyph on a 12 % white fill, 8 dp apart, with
     **no word**:
     - a series: *My List*, *More*;
     - a film: *My List*, *Download* (FR-19), *More*.

     *More* is always last. Each speaks its name (FR-17): `pm.my_list` or `detail.in_my_list`, the FR-19 state's
     word, and `action.more`.
   - **The minutes leave the button, always.** The label inside is FR-4's label without its minutes part
     (*Resume · S02E03*, *Resume*); the progress line stays inside. The minutes are a 13 sp line in `textSecondary`
     directly under the line, from `fd.min_left` (*32 min left*). With no minutes, there is no such line. The button's
     spoken name is still FR-4's whole label, minutes included.
   - **A label that still does not fit beside the icons goes on two lines inside the button**: the verb above at
     15 sp, the episode code under it at 13 sp, the progress line under both. Round 4 met it once: Faroese
     *Byrja av nýggjum / S01E01* at 360 dp. **The episode code is never cut.** A label with no episode code that does
     not fit (*Play on {device}* with a long device name, *Play newest · {day} · {time}*) cuts its last part with an
     ellipsis, the device name or the time, and never the verb.

   Rounds 2 and 3's full-width primary and their worded icon row are not the reference.
3. **What the line moved:**
   - **My List is an icon button with no word.** Its glyph is ＋, or the tick when the title is in My List. Today's
     phone has a 44 dp icon-only My List beside *Download* (DEB-3995's 2026-11-09 amendment); it becomes this 52 dp
     button on the primary line.
   - **Trailer moves into More**, as the sheet's first row, with its glyph and `action.trailer` (round 4, frame 08).
     There is no room for it on the line: with three icon buttons, a film's button is already 140 dp at 360.
   - **More opens today's phone bottom sheet.** It holds, in order: *Trailer* when the title has one; on a film,
     *Mark Watched* / *Mark Unwatched*; then the Continue Watching item when there is one. **When the sheet would be
     empty, there is no *More***, for example a series with no trailer and no Continue Watching item.
   - **On a *Surprise me* page**, *Another one* keeps today's phone button, on its own line under the primary line
     (and under the minutes line when there is one). No round drew it.
4. **The tab row**: FR-5's tabs as words on an underline, 48 dp tall, with a 3 dp accent bar under the open tab.
   - It scrolls sideways when the tabs don't fit.
   - It **sticks under the top bar** once the page scrolls past it. The top bar is opaque, so nothing under it reads
     through.
   - A tap opens a tab. *Amended 2026-12-26 (DEB-10830): a sideways swipe on the open tab's content changes tab too,
     and the Episodes tab is a vertical list (FR-26).*
   - The open tab's content is at least one screen tall under the stuck row, so the page does not jump when a short tab
     opens (round 3, frame 3b).
5. **The open tab.** The page scrolls as one column, and the hero **does not fold** (FR-11 is not on the phone).
   - **Episodes:** FR-7, with the season line and the line under each card as FR-19 has them. The card changes from
     round 2 hold: the still dims, the words take `textSecondary`, and the ribbon is a solid accent. The *Coming* card
     holds too.
   - **The season control** (FR-8) opens **today's phone season sheet**, not a list anchored under the control. It has
     one row per season with its *{w} of {n} watched* (not on a newest-first series), and the shown season is ticked.
     A tap chooses a season and closes the sheet.
   - **Details:** FR-9's items in **one column**: the cut synopsis, Genres (each chip opens its genre), Audio,
     Subtitles, the watched count, then About. The SDH badge follows FR-21 here too.
     *Amended 2026-12-28 (DEB-11358): About comes before Audio and Subtitles, and every item starts at one left edge
     (FR-29).*
   - **More Like This** and **Cast & Crew:** FR-10, unchanged.

**FR-19 — Downloads on the phone** (DEB-3995).

They are drawn only where today's phone draws them: when the phone's config says `downloads` and the viewer is allowed
(DEB-3995 FR-2).

- **A film: *Download* is the primary line's second icon button, after *My List* and before *More*** (FR-18). It has
  today's five states. On the line it shows **the glyph only**, and the word is its spoken name. Round 4 drew only
  *Not downloaded*; the other four are the glyphs below, inside the 52 dp button:

  | State | Glyph | Word |
  |---|---|---|
  | Not downloaded | the arrow into a line | *Download* |
  | Queued | a clock | *Queued* |
  | Downloading | a 28 dp ring filling in the accent, with an 8 dp stop square inside | the percent, *42 %* |
  | Downloaded | the arrow into a line, in green `#7FE4C0` | *Downloaded* |
  | Failed | an amber triangle `#F0C07A` | *Retry*, in amber |

  - **Downloaded is the green arrow, not today's tick,** because the tick already means *In My List* on the same line.
  - A tap does what today's control does in that state.
  - **The percent, a wait or a failure goes on today's status line under the primary line**, at 13 sp (today's is
    12.5 sp), after the minutes line when there is one. While downloading, it reads the percent (*42 %*), because the
    button shows only the ring.
  - A viewer who may not download gets no *Download* button. Today's `download.not_allowed` line stays under the
    primary line.
- **A series: the season line** is *Season 2 ▾ · {w} of {n} watched*, then **two round icon buttons at its right
  end**:
  - **Download season** first, then **Shuffle**.
  - Each is a 44 dp circle with a 48 dp hit area, named for a screen reader by `download.season` and `detail.shuffle`.
  - Download season's glyph is a tray. It is deliberately not the episode control's arrow, so it does not read as a
    bigger copy of it.
  - **When the line does not fit, the count gives way.** The season control and both buttons stay. The count is still
    in the season sheet and in *Details*. An example: *Season 14 · 3 of 10 watched* needs 371 dp, which is too wide at
    360 dp.
  - **Shuffle is icon-only on the phone in every case,** with or without downloads, so it has one look. When it is
    drawn is unchanged: R343 FR-5, 9+ counted episodes, never on a newest-first series.
  - With no downloads, the line has the season control, the count and Shuffle.
  - **Today's separate chip row is gone.** Its *Download season* and *Shuffle* chips were a 44 dp row of their own.
- **Under each episode card**, the line of DEB-3995's 2026-11-24 amendment stays, now **320 × 48 dp** (today's is
  44 dp):
  - the Watched toggle is at its start;
  - the 58 × 44 dp download control is at its end, flush with the card's right edge.

  The control's phases, colours and taps are unchanged. A downloaded still keeps its 18 dp mark at the bottom left,
  raised above an *UP NEXT* ribbon. With no downloads, the line has the toggle alone, centred under the card.

**FR-20 — Sizes, names and motion on the phone.**

- **Text:** nothing on the page is under **13 sp**.
- **Targets:** every hit area is at least **48 dp**. The Watched toggle and the genre chips are drawn 36 dp tall, and
  their hit areas are extended to 48 dp, centred on what is drawn.
- **Contrast:** text is 4.5 : 1 or more. The rounds measured 4.96 : 1 as the dimmest, the primary's dark ink on the
  accent. The primary line's glyphs are 13.3 : 1 on their fill; the fill itself is 1.34 : 1 against the page, the
  same treatment as the season line's round buttons, so the glyph is what marks the control.
- **Names:** FR-17 holds. Every icon-only control speaks its name.
- **Motion:** the sheets rise as today's do (220 ms), and are a cut under reduced motion.

*Build note (2026-12-22, DEB-10127):* what the build settled where the lines above left a choice. None changes what the amendment promises.

- **The season sheet is new.** Today's phone page drew season pills, not a sheet, so FR-18 item 5's *today's phone season sheet* is the handset's one bottom sheet (`HandsetSheet`) with the round's rows: one 52 dp row per season, its count at the right, the shown season ticked.
- **A paused download reads *42 % · Paused*** on the line under the primary line (FR-19): the ring shows the percent and a pause was already worded there. *Queued* and *Downloaded* say nothing there, because the button's glyph and its name already say them.
- **The tab row sticks by moving with the scroll** (a translation that holds it at the bottom of the top bar), so it is one composable at every scroll position. The top bar turns opaque from the first pixel of scroll.
- **The loading shell follows the phone's hero** (about 330 dp, its text 6 dp above the foot, the primary line's three shimmer blocks under it), so the title and the year hold still when the detail lands (DEB-6773 FR-4).
- **The episode card's 13 sp floor holds on every layout**, not only the phone: the runtime badge, the *UP NEXT* ribbon and *NEW* were 12 and 11 sp.

**Acceptance on a phone** (412 dp wide, and 360 dp), aurora, a viewer who may download:

13. A series in progress opens with these all on the first screen:
    - the hero;
    - *Resume · S02E03* with the ＋ and ⋯ icon buttons beside it on one line, and *{n} min left* under that line
      (FR-18);
    - the tab row;
    - the season line;
    - the top of the first card.

    No genre, flag or resume line is in the hero.
14. At 360 dp in Faroese, the season line fits on one line. On a 14-season series showing Season 14, the count gives
    way and the two buttons stay.
15. A film's primary line is *Play* then *My List*, *Download* and *More* as icon buttons, and a screen reader names
    each. Starting a download turns *Download* into the ring, with the percent on the line under it. A finished
    download shows the green arrow, named *Downloaded*. *More* opens the sheet with *Trailer* first, then *Mark
    Watched*.
16. A viewer who may not download:
    - the film has no *Download* button and shows `download.not_allowed` under the primary line;
    - the series has no *Download season* and no control under its cards;
    - Shuffle is the same icon as with downloads.
17. Scrolling the page sticks the tab row under the top bar. Opening a short tab from there does not move the page.
18. A tap on *Season 2 ▾* opens the season sheet. A tap on *Season 1* shows Season 1 and closes the sheet.
19. At 360 dp in Danish, *Fortsæt · S02E03* fits whole beside the two icon buttons, with *32 min tilbage* under the
    line. In Faroese, *Byrja av nýggjum* and *S01E01* go on two lines inside the button, and the code is whole.

## Amendment 2026-12-23: the SDH badge (DEB-10262)

FR-9 promised an *SDH* badge in *Details*, and both rounds drew it (*English*, then *English* with the badge). The
first build left it out, because the detail did not say which subtitle track is SDH (DEB-10103). Tróndur approved one
additive wire field for it on DEB-10262 on 2026-12-23. The owner was not asked, because the field breaks no installed
app. This amendment replaces FR-9's build note.

**FR-21 — The detail says which subtitle languages have an SDH track, and *Details* badges them.**

- **The field.** `MovieDetail` and `SeriesDetail` (`shared/.../tv/Models.kt`) gain `subtitle_variants`: a list of
  `{ "language": <code>, "sdh": <bool> }`. It is optional and defaults to an empty list. **`subtitle_languages` is
  unchanged and still sent.** No other DTO changes: the browse card, the focus detail and the hero's flags carry no badge.
- **What the server puts in it** (`DetailService.kt`). It sends one entry for each distinct pair of language and SDH
  among the subtitle tracks that `subtitle_languages` already counts. Those are the same tracks, with the same lowercased
  code, and a sidecar the player will not offer is left out of both (Phase 273 FR-273-17). Languages come in
  `subtitle_languages`' order. Within a language, the plain entry comes before the SDH entry. A series takes the union
  over its episodes, as `subtitle_languages` does.
- **What counts as SDH.** A track is SDH when either:
  - its sidecar marker says so (`Track.sdh`, Phase 200 FR-200-3), or
  - its title matches `:shared`'s rule, `variantKind(title, forced) == VariantKind.SDH`.

  The server calls the shared function rather than a copy of it, so the page and the player's track list read a title
  the same way. **Not here:** ffprobe's `hearing_impaired` disposition. The stored track does not carry it, and adding
  it would change the scan, so that is its own piece.
- **How it is drawn**, under FR-9's *Subtitles*:
  - When `subtitle_variants` is not empty, each entry is the language's flag and its name (R247). An SDH entry carries
    the *SDH* badge (`player.badge_sdh`) after the name, at FR-12's floor on the TV and FR-20's on the phone.
  - A language with both kinds of track is drawn twice: first the name alone, then the name with the badge.
  - A language whose only tracks are SDH is drawn once, with the badge.
  - When the field is empty, because the server is older or the title has no subtitles, the list is `subtitle_languages`
    with no badge, as today.
- **Where.** The badge is drawn on:
  - TV, Ravilo Web and desktop: `MovieTabsPage.kt` and `SeriesTabsPage.kt`;
  - the phone: FR-18 item 5, `PhoneTitleParts.kt`;
  - the Samsung app: FR-14, `ravilo-screen/.../ScreenDetail.kt`.
- **For a screen reader** (FR-17), an SDH entry speaks the language's name and then *SDH*.
- **Backwards compatible.** An installed app ignores the field. A new app talking to an old server gets an empty field
  and draws no badge.

**Acceptance for FR-21:**

20. Take a film with an embedded plain English subtitle and an offered English SDH sidecar (`<name>.en.sdh.srt`).
    *Details* → *Subtitles* reads *English*, then *English* with the *SDH* badge, on the TV, Ravilo Web, the phone and
    the Samsung app. When the same app talks to a server without FR-21, it shows *English* once, with no badge, and
    nothing fails.
21. `DetailServiceLanguageUnionTest` (or a sibling test) shows that `subtitle_variants` is right in five cases, and
    that `subtitle_languages` is unchanged in each:
    - a film;
    - a series, taking the union across its episodes;
    - a rejected sidecar, which is not counted;
    - an embedded track titled *English SDH*, which counts as SDH;
    - a language with SDH tracks only, which has one entry.
22. A desktop test draws *Details* from a detail that has both entries, and from one with an empty `subtitle_variants`.

**Build.** One piece, for Sjúrður: the DTO, the server and the three clients' drawing. It is not junior work, because
it changes the wire. It shares no file with `PlayerScreen.kt`.

## Amendment 2026-12-23: the Coming card is read whole (DEB-10292)

FR-7 point 4 made the *Coming* card text, not a target, and round 2's frame 7 (`title-page-tabs-tv-07-row-end-coming`) draws
it fully on screen beside the last real card, with focus still on that card. The Samsung build slid the row only far
enough to keep the focused card inside its gutter, so the card, which is not a target, was left 64 px on screen and its
date and episode name could not be read (found on DEB-10204, lab Tizen).

- **The row's extent includes the *Coming* card.** With focus on the row's last real card, the row slides until the card's
  far edge rests inside the end gutter (`GUTTER_PX`, 96 px), and on a newest-first series, with focus on the first real
  card, until the card's near edge rests inside the start gutter. The focused card never leaves its own gutter for it.
- **It stays text.** Right from the last real card still does not focus it (point 4 holds).
- **Tests.** `ScreenLaneRailShiftTest` under `:ravilo-screen:jsNodeTest` (in CI) covers the rail's rule; that the card's
  text lies inside 0..1920 is read on the lab Tizen (DEB-10204's *Coming card* leg).

## Amendment 2026-12-23: a newest-first series' row runs newest to oldest on the Samsung app (DEB-10329)

The build note under FR-14 said the Samsung app drew every series oldest-first, which left FR-7 point 4's round 2 (the row runs newest
to oldest and the *Coming* card leads it) undrawable there. It is drawn now (found on DEB-10293, lab Tizen: the 12-episode newest-first
series ran S…337 to S…356 left to right and Down landed on the newest card at the row's end). The *Newest first* and state pills stay
undrawn.

- **The row.** On a newest-first series the season's cards run newest to oldest, left to right, each toggle under its card.
- **The *Coming* card leads the row**, before the newest card, still text and not a stop; the toggles' rail carries a blank of the
  card's width so each toggle stays under its card. DEB-10292's second clause (the card's near edge inside the start gutter with
  focus on the first real card) now has a card to apply to.
- **Down into the row lands on the first real card** (the newest) on a newest-first series, not on an *UP NEXT* card.
- **Tests.** `ScreenDetailTabsTest` (`episodeRowOrder`) under `:ravilo-screen:jsNodeTest`; the drawn order and the card's `left >= 96` are
  read on the lab Tizen (QA row).

## Amendment 2026-12-25: the focused card of the episode row sits between the gutters (DEB-10671)

FR-7 point 2 left the episode row "today's row, unchanged", and `seven-small-tv-papercuts` FR-11 (a row's focused tile sits inside both
gutters) was written for `StaticContentRow` only. The series page's own rows kept Compose's default reveal, which moves a row just far
enough to put the focused card flush with the screen's edge: Left along the episode row left the focused card at the edge and the card
before it cut mid-word beside it (found on `lab-tv`, Android TV, `1.85-40-g1ca1b3357`, on DEB-10662).

- **The rule is FR-11's.** When a card of the episode row takes focus, the row scrolls only as far as it must to put the whole card
  between the two `raviloHPad` gutters (48 dp on the TV); a card already wholly between them does not move the row. A card without
  focus may still peek into a gutter.
- **Cast & Crew and More Like This** are drawn by the same row and follow the same rule. *Superseded for these two on
  2026-12-26 (DEB-10830): they are grids now, and FR-24 says how a grid keeps its focused item whole.*
- **Unchanged:** where the row opens (`railOpeningIndex`), the *Coming* card as text, touch and wheel scrolling, the page's vertical scroll.
- **Tests.** `SeriesDetailFocusTest` (`:ravilo-ui:testDebugUnitTest`), Right then Left along a 13-card row: after every key the focused card's
  edges are no closer than 48 dp to either edge of the window. It fails on the old code at the second Right.

## Amendment 2026-12-25: the bar marks the section the page was opened from (DEB-10678)

The bar a film's or a series' page draws on the TV layout was `activeNav = -1`: no tab marked, and the bar's entry (the
`navFR` Up lands on) fell back to the first item, *Home*. From a series page opened from *Series*, Up to the bar landed on
*Home*, and getting back to the Series grid took two presses Right (found on `lab-tv`, Android TV, `1.85-40-g1ca1b3357`,
on DEB-10662). Nothing above promised "no tab active" for these two pages; that wording is `seven-small-tv-papercuts` FR-9's,
for Coming Soon's detail page and the request page, and `search-pages-keep-the-top-bar`'s for Search. Those stay as they are.

- **The marked tab is the section the page was opened from**: the nearest page below it on the stack that is a tab's own page.
  *Home* is tab 0, *Movies* 1, *Series* 2, *Discover* 3. A seeded browse page that carries a tab (`activeNav` ≥ 0) counts as that
  tab. A drill-in page that is not a tab (a person's, a genre's, a collection's, *My List*, Search) is looked through. A film
  or series opened from another film or series page, from its *More Like This* or its cast, keeps the section the chain began in.
- **That tab is marked and is where Up from the page lands.** The mark is the bar's own (ink, semibold; R52), the same as on
  the tab's own page. Left and Right from it walk the other tabs as before.
- **No section below** (a deep link or a cast's cold start with nothing under the page): unchanged, no tab marked and Up lands on *Home*.
- **A collection opened from Home** is not a title page and is not touched: its bar keeps `activeNav = -1`
  (`a-collection-opens-on-its-first-title`).
- **Unchanged:** the phone and the computer (no tab row), what a tab press does (`titlePageBar`, `openTab`), the loading shell's bar
  (it takes the same mark, so the bar does not change when the page arrives), Coming Soon's detail page and the request page.
- **Tests.** `TitlePageSectionTest` (`:ravilo-ui:desktopTest`) covers the rule over stacks; `SeriesDetailFocusTest` and
  `MovieDetailFocusTest` (`:ravilo-ui:testDebugUnitTest`) press Up from the page with the section provided and assert focus on that tab.

## Amendment 2026-12-26: the TV's More panel starts on More's left edge (DEB-10680)

Round 2 (FR-5, item 5) anchored the TV's *More* panel to **More's right edge**, so it stayed inside the gutter when More is the last
button. A panel wider than the button then hung out to the left of More and over the synopsis, not lined up with the control that opened
it (found on `lab-tv`, `1.85-40-g1ca1b3357`, on DEB-10662). The panel's left edge is now **More's left edge**; it moves left only as far
as it takes to keep its right edge `raviloHPad` inside the page, and never past the page's left edge. The gutter promise stands; the
anchor is the other edge. Everything else about the panel is unchanged. Spec and tests:
[`three-small-tv-things-cut-or-misplaced.md`](three-small-tv-things-cut-or-misplaced.md) FR-2.

## Amendment 2026-12-26: after the owner lived with it (DEB-10830)

The owner used the page from v1.85 and sent five notes on DEB-10830 (2026-12-26 20:20Z):

> **TV:** On a series it feels like too many clicks down to reach the episode picker. Not sure how to solve?
>
> **Shared:** would still like to see audio and preferably subtitle flags on the top section · animate between the tabs ·
> episodes page as first (series only), then details page, then cast, then More like this · more like this and cast would be
> downwards instead of a horizontal scroll. Then the horizontal scroll is to swipe between the tabs (mobile only)

Round 5 drew them (`design/incoming/2026-12-26-title-page-tabs-next/`, DEB-10836; its `REPORT.md` has every frame and its
measured sizes). Three notes were clear as written and are drawn once. For the phone's episodes the owner picked **P1, a
vertical list**, over keeping the sideways row with the swipe split by zone (decision `b59f4aeb`, 2026-12-26 20:53Z).

The TV's path from the buttons to the episodes took two picks. On round 5 the owner ruled out every option that skips a
row (*"The one thing i want to rule out is anything that magically skips any buttons"*) and asked for B, the season
control as the first tab, to be explored, adding *"One thing that is important is the shuffle button"*. Round 6
(`design/incoming/2026-12-26-title-page-season-tab-shuffle/`, DEB-10861) drew three homes for Shuffle under B. The owner
picked **S1, Shuffle as a button in the hero's row** (decision `e7dc6381`, 2026-12-26 21:47Z), over Shuffle at the end of
the tab row (5 presses) and B as round 5 drew it (Shuffle 3 presses away, the last a diagonal move). FR-27 and FR-28 are
that pick. **The rule both keep:** Down and Up go to the nearest thing that can take focus directly below or above, and
nothing passes over a visible row; presses are saved only by having fewer rows.

- **No wire change and no new dependency.** The flags are `audio_languages` and `subtitle_languages`, already on the detail.
- **Applies to** every layout: the TV, Ravilo Web and the desktop, the phone, and the Samsung app (FR-14). Where a layout
  differs, the FR says so.

**FR-22 — The flags in the hero.** FR-1's list gains one item, **directly under the meta line** (FR-2) and above the status
line (FR-3): **the flags line.**

- **Audio first**: each audio language as its flag, with no word before them. Then a **speech-box glyph** and each
  subtitle language as its flag. A group with no language at all is not drawn, and the glyph goes with its group.
  - Example: one audio track and no subtitles draws one flag and nothing else.
  - With no language in either group, the line takes no space.
- **The counting is R239's, unchanged**, from the shared `countFlagStrip` with `FLAG_STRIP_MAX` (5):
  - at most **5 flags per group**;
  - a language with no flag is passed over for the next one that has one;
  - each group's **+N** counts every one of its languages not drawn, flagless ones included;
  - a group whose languages have no flag at all is drawn as its glyph (for subtitles) and *+N*, never as nothing.

  The cap stays at 5. This is the deliberate choice FR-R239-6 asked for: the honest +N carries the overflow.
- **One flag per language.** An SDH track is a variant of its language, not another language, and its badge stays in
  *Details* (FR-21). The hero shows no language names; *Details* keeps the full list with names (FR-9).
- **The line fits by drawing fewer flags, never by clipping.** It keeps today's `AudioSubtitleFlagLine` rule (2026-09-24):
  while the line overflows, one flag moves from the larger group into its +N.
- **It is not a focus stop.** For a screen reader it is one sentence, for example: *Audio: English, Danish, Norwegian.
  Subtitles: English, Danish, Norwegian, Swedish, Finnish and 9 more.* The names come from R247, and *and {n} more* is
  `detail.languages_more_a11y`.
  - *Amended 2027-01-02 (DEB-12127):* the names are in the **viewer's language**, the same words *Details* reads (FR-9: `langname.<code>`,
    the English table when that language has no key). DEB-12037 measured Danish and Faroese reading `English, Arabic, Bulgarian` under a
    translated *Lyd:* / *Ljóð:*. English still reads English.
- **Sizes:**
  - **TV, Ravilo Web and the desktop:** flags 40 × 30 stage px at radius 4, 10 px apart, 34 px between the groups. The
    glyph is 36 px with 12 px after it; *+N* is 26 px semibold in the page's ink. The line is 36 px tall, 20 px under the
    meta line.
  - **The phone:** flags 22 × 16 dp, 6 dp apart, 16 dp between the groups; a 18 dp glyph; *+N* at 13 sp. The line adds
    28 dp to the hero, and acceptance 13 still holds: the tab row sits at 465–559 dp of a 915 dp first screen in the
    round's three cases.
  - **The Samsung app:** the TV's sizes, with no `gap`, `filter`, grid or `backdrop-filter` (FR-14).
- **The folded band (FR-11) is unchanged:** the logo and the meta line, with no flags.
- **Removed:** the flags are no longer "only in *Details*" (FR-1's last sentence, and the Scope's *R239's flag strip moves
  into Details*). *Details* still draws them with names.

**FR-23 — The tab order.** FR-5's lists become:

- a series: **Episodes · Details · Cast & Crew · More Like This**;
- a film: **Details · Cast & Crew · More Like This**.

A series still opens on *Episodes*, and a film on its first drawn tab, which is now *Details*. FR-5's other rules are
unchanged (a tab with nothing in it is not drawn, and so on). FR-15's first path becomes: primary → Down → the open tab →
Right → *Details* open → Down → the first genre chip → Up → *Details* → Up → primary.

**FR-24 — More Like This and Cast & Crew are grids that run downwards.** They replace FR-10's two rows. What each item
shows and what OK on it does are unchanged.

- **TV and the Samsung app: six across.** Each tile is 278 stage px wide.
  - More Like This: a 258 × 387 poster, with the title under it at 26 px.
  - Cast & Crew: a 160 px face, then the name at 26 px and the role at 22 px.
  - A name or a title too long for its tile is cut with an ellipsis. Six across is what keeps names at FR-12's 26 px;
    seven would cut most of them.
- **Focus (the TV, and the keyboard on Ravilo Web and the desktop):**
  - Down from the tab enters on the first item.
  - Left and Right move along a row. Left from the first of a row and Right from the last stay put; nothing wraps.
  - Down and Up move to the row below or above, in the same column. When the row below is shorter, focus goes to its
    last item. Down from the last row does nothing.
  - Up from the first row returns to the tab.
  - Coming back from a cast member's page or a related title opens the same tab with that item focused (FR-6).
- **The window.** On the TV the open grid is the DEB-10668 window, from under the tab row to the screen's foot, and it
  scrolls inside it only as far as the focused row needs. That row comes wholly into the window, 24 px clear of the foot
  going down, and wholly under the window's top going up. A grid that fits does not scroll. Opening the tab starts at the
  top.
- **The gutter.** A focused item grows from its edge nearest the gutter: the first of a row from its left edge, the last
  from its right. So nothing focused leaves `raviloHPad` (FR-12).
- **Ravilo Web and the desktop:** the same tile and type, as many across as the page's column holds (nine at
  1440 × 900). The last row may end short of the right edge. The page scrolls as one column (FR-13), with no window.
- **The Samsung app** builds the grid from inline-blocks with margins: no CSS grid, no flex `gap` (FR-14).
- **The phone:**
  - More Like This: posters **three across**, 116 × 174 dp, with the title at 13 sp under each.
  - Cast & Crew: **a list**, one 64 dp row per person: a 48 dp face, the name at 15 sp, the role at 13 sp in
    `textSecondary`, and a chevron at the row's end. A tap opens the person, as today. At three across a 116 dp column
    cut both long names and long roles (*Cinematographer*).
- **Superseded:** DEB-10671's line that Cast & Crew and More Like This are drawn by the episode row and follow its reveal.
  The episode row itself keeps that rule.

**FR-25 — The tabs move.** Replaces FR-6's *as a cut, with no animation*. When a tab opens, by Left/Right on the TV, a
click, a tap or the end of a swipe (FR-26), its content slides in from the side it lies on:

- **The move is 220 ms**, animates `transform` and `opacity` only, and applies on every layout, the Samsung app included
  (Chromium 47 has both).
  - The outgoing content moves 48 px (TV stage; 19 dp on the phone) toward the side it lies on, and has faded out by
    45 % of the move (100 ms).
  - The incoming content starts at 25 % (55 ms) and comes in from 120 px (48 dp on the phone) on the side it lies on,
    fading in, on an ease-out.
  - The fades are staggered so the two tabs are never drawn over each other at full strength.
  - The open tab's bar travels between the two words on an ease-out, arriving at 80 % of the move (176 ms).
- **Holding a key never queues moves.** Each press moves focus and the bar at once. A press during a move cancels it and
  starts the next move from where the content is drawn at that moment, so only one move is ever on screen. The content
  lands 220 ms after the last press. **A tab passed through in under 120 ms is never built**: only its word lights up.
- **Under reduced motion, every change of tab is a cut**, the bar included.
- **Unchanged:** the hero's fold (FR-11), which tab is focused when, and every focus target.
- **Build note (DEB-10870, 2026-12-27):** the incoming content cannot start at 55 ms *and* be unbuilt until 120 ms, so the
  build is the later of the two: a tab is built 120 ms after the press that came to it, and then comes in over what is left of
  the move (offset and fade from 120 px / 0 to 0 / 1 at 220 ms). The outgoing content stays built until then, so the tab's
  height does not collapse between the two. A press that finds nothing on screen yet (between 100 and 120 ms) draws nothing
  until its own tab is built. The 220 ms landing and the *never built* rule are exactly as written above.

**FR-26 — The phone: the episodes are a list, and a sideways swipe changes tab** (decision `b59f4aeb`).

- **The Episodes tab is a vertical list** instead of FR-18's row of cards. The season line (FR-19, with Download season and
  Shuffle) stays above it. Each episode is one row:
  - **the still at the left**, 136 × 77 dp, carrying the *UP NEXT* ribbon, the progress bar, the ✓ and the downloaded
    mark exactly as the card carried them (FR-18 item 5's card changes hold: the still dims, the ribbon is a solid
    accent);
  - beside it, **S02E03 · {title}** at 15 sp, and under that **{runtime} · {air date}** at 13 sp in `textSecondary`;
  - under both, **two lines of overview** across the list's full width, cut with an ellipsis;
  - under that, **FR-19's line across the full width**: the Watched toggle at its start and the 58 × 44 dp download
    control at its end. With no downloads, the line has the toggle alone at its start.
  - Rows are separated by a hairline. The episode code is S02E03 (R346).
- **The list starts at the season's first episode.** It does not open scrolled to the *UP NEXT* row, because the page
  scrolls as one column and that would scroll the hero away. The primary button already resumes that episode, and the
  row is marked *UP NEXT*.
  - On a newest-first series the list runs newest to oldest, as the row did (FR-7 point 4).
  - Coming back to the page (from the player, a person, a related title) opens the same tab with the page where it was
    left.
- **The next episode that has not aired** is the list's last row, or its first on a newest-first series. It reads
  **Coming {date} · S03E01 · {title}** as text, with no still and no line under it, is not a tap target, and is read whole by a screen
  reader (FR-17).
- **A sideways swipe on the open tab's content changes tab.** The phone keeps the tap (FR-18 item 4).
  - A drag that starts mostly sideways, past the touch slop, takes the tab. A mostly vertical drag scrolls the page, as
    today. A swipe on the tab row scrolls the tab row, as today; on the hero it does nothing.
  - **The content follows the finger 1 : 1**, with no fade, and the neighbouring tab's content comes in beside it. The bar
    under the tab row moves between the two words in step with the finger.
  - **On release**, past half the content's width or on a fling, the move finishes into the neighbouring tab with FR-25's
    ease. Otherwise it springs back.
  - From the first tab rightwards, or from the last leftwards, the content resists and springs back, and the tab does
    not change.
  - Under reduced motion the content still follows the finger, and the finish or the spring back is a cut.
  - The swipe changes neither the page's scroll nor the stuck tab row. FR-18 item 4's one-screen floor holds, so the
    page does not jump.
- **Nothing else on the page scrolls sideways:** the episodes are a list, and More Like This, Cast & Crew and *Details*
  run downwards (FR-24, FR-18 item 5).
- **Replaces:** FR-18 item 5's *Episodes: … the line under each card*, and FR-19's *Under each episode card … 320 × 48
  dp*. The line now runs under each row at the list's width. Its states, colours and taps are unchanged.

- **Build note (DEB-10872, 2026-12-27):** what the build settled where FR-26 left a choice. None changes what it promises.
  - **A fling is 600 dp/s or more along the drag**, and it finishes whatever the distance; a finger that turns back at speed is not a fling. Past half is *more than* half of the content's width. The edge's resistance is 35 % of the finger's travel.
  - **A finish lands over what is left of the move**, never longer than FR-25's 220 ms and no shorter than 60 ms, on FR-25's ease-out; the open tab changes only when it has landed, so nothing moves twice. A tap on a word moves as FR-25 does with the phone's 19 dp out and 48 dp in; the bar travels between the words over 176 ms on that tap, and with the finger on a swipe.
  - **A row has no download word on its second line.** The 58 × 44 dp control at the line's end already shows the percent, the wait and the retry (acceptance 27), so the card's *word line* is not carried over. A file of several episodes is one row, as it was one card: *Episodes 3–4* over *2 episodes · 1 file · 80 min*, and up to three *S02E03 · title* lines in the overview's place.
  - **The Coming row reads the date plainly** (*Coming 3 January*, `detail.coming_on` over the viewer's date text), as this FR says. The TV's Coming card puts `sonarr.airs` into the date, so it reads *Coming airs 3 January*; that is a separate fix on the TV.
  - **Coming back from a person or a related title** opens the same tab with the page's scroll where it was left (the rows' own scroll of FR-24's old rows is gone, with the rows).
  - **More Like This's poster is 116 dp at 412 dp and narrower (98 dp at 360 dp) when three with their 12 dp gaps would not fit**, always 2 : 3.

**FR-27 — The season control is the first tab** (every layout but the phone; round 5's B, decision `e7dc6381`). Replaces
FR-8's pill and FR-7 item 1's season control.

- **On a series with two or more seasons, the first tab reads *Season 2 ▾*** (`detail.season_n` and a ▾ glyph at the
  word's size) instead of *Episodes*. It names the shown season. It is still a word on the underline, one focus stop,
  marked open by its ink and its bar like any tab (FR-5); it is not filled. A series with one season keeps *Episodes*.
- **It is the Episodes tab.** Focus on it opens the episodes, Left and Right move along the tabs, and *Details · Cast &
  Crew · More Like This* follow it (FR-23). A series still opens on it.
- **OK on it opens FR-8's season list**, anchored under the tab, and everything FR-8 says about the list holds: its
  rows and counts, focus on the shown season, Up and Down, never outside the screen or the gutter, an always-composed
  column. **OK on a row** closes the list, shows that season, and the tab's word becomes that season (*Season 1 ▾*);
  focus returns to the tab. **Back** closes the list with no change, focus on the tab.
- **Removed:** FR-8's *"It does not read as a tab: it is filled, and there is only one."* FR-5's *"never read as a second
  row of buttons"* still holds; this is the one tab that also opens a list, and its ▾ says so.
- **The phone is unchanged.** Its season control stays on its season line (FR-19, FR-26).

**FR-28 — Shuffle is a button in the hero, and the season line is gone** (every layout but the phone; round 6's S1,
decision `e7dc6381`).

- **FR-4's row becomes, in this order:** the primary button · *Another one* (only on a *Surprise me* page) · **Shuffle**
  · *My List* · *Trailer* (only when there is one) · *More*. Shuffle is drawn when R343 FR-5 draws it (9 or more
  counted episodes, never on a newest-first series), with its shuffle glyph and its word (`detail.shuffle`), like every
  button in the row. OK starts shuffled playback, as today. Example: *Resume · S02E03 · 32 min left · ⤨ Shuffle · + My
  List · Trailer · ⋯ More*.
- **Still at most five.** When the row would hold six (a *Surprise me* page with Shuffle, a trailer and a Continue
  Watching item), **Trailer moves into *More***, as its first row, with its glyph and `action.trailer` (as the phone
  does, FR-18). With five or fewer, Trailer stays a button: a *Surprise me* page with a trailer and nothing in Continue
  Watching reads *Play · Another one · Shuffle · My List · Trailer*, with no *More* (FR-4: a series with no Continue
  Watching item has no *More*). Round 6 measured the widest rows inside the gutter: 1584 px (fo) and 1591 px (da) for
  the five buttons, 1636 px for the Faroese *Surprise me* row. Six buttons end at 1852 px, past it.
- **The season line (FR-7 item 1) is not drawn.** Its control is the first tab (FR-27), Shuffle is in the hero, and
  the shown season's *{w} of {n} watched* is on that season's row in the season list (FR-8), with the series' total in
  *Details* (FR-9). So the Episodes tab holds the episode row, then the toggles: under the hero there are two levels,
  the tabs and the episodes.
- **Focus.** Each press goes to the nearest thing directly below or above; nothing passes over a row.
  - Right from the primary button reaches Shuffle (on a *Surprise me* page, *Another one* first). Left and Right move
    along the row as today.
  - **Down from any button, Shuffle included,** focuses the open tab (FR-6, unchanged). Up from a tab returns to the
    button last left, so Shuffle → Down → Up is Shuffle again. Down from Shuffle passes over no row, and the hero folds
    on that press (FR-11).
  - **Down from the Episodes tab (or *Season 2 ▾*)** enters the row: on the *UP NEXT* card when the shown season has
    one, else its first card (on a newest-first series, its first real card, FR-7 item 4).
  - **Up from any card returns to the tab.** Down from a card still focuses its toggle, and Up from a toggle its card
    (R296 FR-1).
- **No longer apply on these layouts:** FR-7's *Focus inside the tab* list, and its amendments of 2026-12-25 (DEB-10666,
  Shuffle above the last card on screen) and 2026-12-26 (DEB-10700, Left from Shuffle). Nothing on the episode row is
  under Shuffle any more. FR-12's *"Shuffle from its right"* edge goes too: Shuffle is not at an edge.
- **Presses from the primary button** (round 6's sheet, Nordvest resuming S02E03): Shuffle **1** (today 3); the *UP
  NEXT* card **2** (today 3); the season list open **2** (today 3); *Details* 2 (unchanged); the *UP NEXT* card back to
  the primary **2** (today 3).
- **The Samsung app** gets FR-27 and the missing season line, under FR-14. It draws no Shuffle (FR-14's build note), so
  its row is unchanged.
- **The phone is unchanged.** Shuffle stays the icon at the end of its season line (FR-19, R343 FR-5's phone bullet).
- **Amends R343 FR-5 and FR-9 in their own file** (dated amendment 2026-12-26, DEB-10861).

*Amended 2026-12-29 (DEB-11497): My List is no longer in the row, so the row is at most five without moving Trailer, and
Trailer stays a button (FR-30).*

**Strings (FR-16)** gain two keys. Both are spoken only: on screen *+N* is a plus and a number, and the season tab shows
its word and ▾.

| Key | en | da | fo |
|---|---|---|---|
| `detail.languages_more_a11y` | and {n} more | og {n} mere | og {n} afturat |
| `detail.season_tab_a11y` | Season {n}, episodes, opens a list of seasons | Sæson {n}, afsnit, åbner en liste over sæsoner | Sesong {n}, partar, letur ein lista við sesongum upp |

**Names (FR-17):** the season tab speaks `detail.season_tab_a11y`, and *selected* when open. Shuffle speaks *Shuffle*
as a button, as it did on the line.

**Tests (FR-15)** gain these paths, asserting the focused node after every key:

- More Like This with 20 titles: Down from the tab → the first title → Right → the second → Down, Down → the second title
  of the third row (the same column, FR-24), wholly inside the window → Up ×3 → the tab (*amended 2026-12-27, DEB-10870: the
  line said the first title of the third row, which Down, Down in the second column does not reach*);
- Cast & Crew with 7 faces: Down → the first face → Right ×5 → the sixth, its right edge inside the gutter → Right → still
  the sixth → Down → the seventh → Down → still the seventh;
- a film opens on *Details*, and Down from Play focuses the *Details* tab.

FR-27 and FR-28 rewrite FR-15's episode paths (and drop the DEB-10666 ones), in `SeriesDetailFocusTest`:

- 2 seasons, 14 episodes, resuming S02E03: primary → Right → Shuffle → Down → *Season 2 ▾* → Up → Shuffle → Left →
  primary → Down → *Season 2 ▾* → Down → the *UP NEXT* card S02E03 → Down → its toggle → Up → the card → Up →
  *Season 2 ▾* → Up → primary;
- the same series: Down → *Season 2 ▾* → OK → the list on Season 2 → Up → OK → the tab reads *Season 1 ▾*, focused, the
  row now Season 1 → Down → its first card; and *Season 2 ▾* → OK → Back → the tab, unchanged;
- a one-season series of 13: primary → Right → Shuffle; Down → *Episodes* → Down → the row's entry card → Right to the
  last card on screen → Up → *Episodes*;
- a one-season series of 6: no Shuffle in the row (primary → Right → *My List*); Down, Down → the row's entry card → Up
  → *Episodes*;
- a *Surprise me* page with a trailer, a Continue Watching item and 14 episodes: the row is *Resume · Another one ·
  Shuffle · My List · More*, and *More* opens with *Trailer* first; with no Continue Watching item the row is *Play ·
  Another one · Shuffle · My List · Trailer*;
- the existing walk to *Details*: primary → Down → *Season 2 ▾* → Right → *Details* open.

The row's composition (which buttons, in which order, and when Trailer moves into *More*) is a pure function with
`:ravilo-ui:desktopTest` cases covering the six combinations above.

The move's timing (FR-25) and the swipe's finish-or-spring-back decision (FR-26) are pure functions with
`:ravilo-ui:desktopTest` cases:

- a press at 60 ms restarts the move from the drawn offset;
- a tab passed through in 80 ms is never composed;
- a release at 0.4 of the width with no fling springs back;
- a release at 0.6, or a fling, finishes;
- an edge tab never finishes outward.

**Acceptance** (the TV, `lab-tv`, aurora; the phone at 412 and 360 dp; the lab Tizen):

23. A series with two audio and three subtitle languages shows a flags line under its meta line: two flags, the glyph,
    three flags. A film with three audio and fourteen subtitle languages shows three flags, the glyph, five flags and
    *+9*. A title with one audio track and no subtitles shows one flag and no glyph. The folded band shows no flags.
24. A series' tabs read *Episodes · Details · Cast & Crew · More Like This*. A film opens on *Details*.
25. More Like This on the TV is six across. From the tab, Down, Down, Down reaches the third row with the focused poster
    wholly on screen and inside the gutter. Up ×3 returns to the tab. On the Samsung app, the same grid draws with no CSS
    grid.
26. Right along the tabs slides the new content in from the right, and Left from the left. Holding Right from *Episodes*
    lands on *More Like This* with one move on screen at a time. With reduced motion on, each change is a cut.
27. On the phone, a series resuming S02E03 with an unaired S03E01 has an Episodes tab that is a list from S02E01 down to
    the *Coming* row. S02E03 carries *UP NEXT* and its
    progress, and a downloading row shows its percent at the line's end. Swiping *Details* left part way and letting go
    springs back. Swiping it past half opens *Cast & Crew*, and the bar follows the finger.
28. On the phone, Cast & Crew is a list with whole names and roles, and More Like This is posters three across.
29. On the TV, a series of 2 seasons and 14 episodes resuming S02E03 reads *Resume · S02E03 · … · Shuffle · My List ·
    …* and, under it, the tabs starting *Season 2 ▾*, then the episode row, with no season line. Right from Resume
    focuses Shuffle; Down from Resume, then Down, focuses the *UP NEXT* card; Up, Up returns to Resume. Down from
    Shuffle focuses *Season 2 ▾*, and Up returns to Shuffle. OK on *Season 2 ▾* opens the list under it; choosing
    Season 1 makes the tab read *Season 1 ▾*.
30. A one-season series of 13 has Shuffle in the row and a first tab reading *Episodes*. A series of 6 episodes has no
    Shuffle. A newest-first series has no Shuffle.
31. A *Surprise me* page for a series of 9+ episodes with a trailer and a Continue Watching item has five buttons, ending
    with *More*, and *More* opens with *Trailer* first. The row stays inside the gutter in en, da and fo.
32. On the lab Tizen, a series of 2+ seasons has *Season 2 ▾* as its first tab, OK opens the season list, and there is no
    season line.

**Build order:**

1. Promote round 5's and round 6's settled CSS into the reference (`ravilo.css`, `ravilo-phone.css`): the flags line,
   the grids, the move, B's season tab and S1's row. P2's zone frame, S0 and S2 are not promoted.
2. Android TV, Ravilo Web and the desktop: FR-22, FR-23, FR-24 and FR-25 in `ravilo-ui`. The tests run under
   `:ravilo-ui:testDebugUnitTest` (Robolectric) and `:ravilo-ui:desktopTest`, so this is not a junior piece.
3. Android TV, Ravilo Web and the desktop: FR-27 and FR-28 (the season tab, Shuffle in the row, the season line gone,
   the focus paths), after piece 2 because both rewrite `SeriesDetailFocusTest`.
4. The phone: FR-22 to FR-26.
5. The Samsung app: FR-22 to FR-25 and FR-27 under FR-14.

## Amendment 2026-12-28: the phone's Details reads About first (DEB-11358)

The owner, on the phone's *Details* tab of a film with many subtitle languages (DEB-11358, 2026-12-28, with a
screenshot): *"As we already have some of the flags further up, lets move these to the bottom, so the about comes first.
And one big, it needs to be aligned, currently it's more to the left than the left section"*. Since FR-22, the hero
already shows the flags, so a long *Subtitles* list in *Details* pushed About below the first screen and gave the
viewer the same flags twice before any new fact. The screenshot also shows About indented by a second gutter: in
`PhoneDetailsTab` the column already pads to the 20 dp phone gutter, and `AboutSection` pads by the gutter again inside
it, so About's heading and rows start 20 dp to the right of Genres and *Audio*. (The owner wrote *to the left*; the
picture shows it to the right. The rule below is one edge, whichever way it is off.)

**FR-29 — The phone's Details: About before the languages, on one edge.** Amends FR-18 item 5.

- **Order, top to bottom:** the cut synopsis, Genres, the watched count, **About**, then **Audio** and **Subtitles**.
  What each item shows is unchanged (FR-9, FR-21: each language as its flag and its name, the *SDH* badge, R239's
  order and honesty rules; About is R325 FR-1's grid, one column).
- **One left edge.** About's heading and its label · value rows start at the same x as the synopsis, the first genre
  chip and the *Audio* and *Subtitles* labels: the tab's own gutter, once. On the screenshot's phone this moves About
  20 dp to the left. The right edge is the gutter too.
- **Unchanged:** the TV, Ravilo Web and the desktop keep FR-9's two columns with About on the right, and the Samsung
  app keeps its page. The TV's `SeriesTabsPage` uses the same `AboutSection` in its right column, and its picture must
  not move. The hero's flags line (FR-22) is not changed.
- **No wire change, no new string, no design round.** The rule is a reorder and the removal of a doubled padding.

**Tests** (`:ravilo-ui:desktopTest`, `PhoneTitlePageTest`): on a film with a synopsis, two genres, About facts, two audio
languages and three subtitle languages, with *Details* open at 412 dp and at 360 dp,

- About's heading is above the *Audio* label, and the *Audio* label is above the *Subtitles* label;
- About's heading's left edge equals the *Audio* label's left edge and the first genre chip's left edge, within 1 dp;
- on a series with a watched count, the count is above About's heading.

**Acceptance** (the phone at 412 and 360 dp):

33. A film with one audio and fourteen subtitle languages opens on *Details*. Under Genres comes *About*, then *Audio*,
    then *Subtitles* with every language. *About*, its labels, *Audio*, *Subtitles* and the genre chips all start at
    the same left edge. On the TV the same film's *Details* still has About in the right column.

## Amendment 2026-12-29: My List moves into More (DEB-11497)

The owner (DEB-11497, 2026-12-29): *"Let's move "+ My List" into the "More" section. Let's also add a little bit more
padding between the 3 dots and the "More" text. Just a little bit"*. *+ My List* and *⋯ More* are the words of the hero's
row on the TV, Ravilo Web and the desktop (FR-4, FR-28). The phone's line has no words: its My List is a ＋ icon and its
More a ⋯ icon (FR-18), so the ask is read as the worded row, and the phone is unchanged. Today *⋯ More* is one label
with an ordinary space between the glyph and the word, about 4 dp at the label's size, while the row's other glyphs
(Shuffle's, In My List's tick) stand 8 dp from their word.

**FR-30 — My List is More's first row, and the ⋯ stands 8 dp from its word** (every layout but the phone; the Samsung app
under FR-14). Amends FR-4 items 3 and 5, FR-28's row and its Trailer rule, and FR-14's row.

- **The row, in this order:** the primary button · *Another one* (only on a *Surprise me* page) · *Shuffle* (when FR-28
  draws it) · *Trailer* (only when there is one) · **More**. My List is not a button any more. Example: *Resume · S02E03 ·
  32 min left · ⤨ Shuffle · Trailer · ⋯ More*.
- **More is on every title page**, film and series alike, because it always holds My List. FR-4's *"A series with no
  Continue Watching item has no More at all"* and FR-18's sheet rule do not apply on these layouts.
- **The row is at most five without moving anything:** primary, *Another one*, *Shuffle*, *Trailer* and *More*. So
  FR-28's *"Trailer moves into More"* never happens on these layouts any more, and Trailer is always a button when the
  title has one. The cap of five stays in the row's composition function, which can no longer reach it.
- **More's panel holds, in order:**
  1. **My List**, with the button's words and glyphs: **+ My List** (`nav.my_list`), or **✓ In My List**
     (`detail.in_my_list`) when the title is in the list;
  2. on a film, *Mark Watched* / *Mark Unwatched* (FR-4, unchanged);
  3. the Continue Watching item when the playstate gives one (DEB-5840 FR-6, unchanged).

  Focus opens on My List, so adding a title is More → OK → OK.
- **OK on My List** does what OK on the button did (add, or take out), closes the panel like every row, and returns
  focus to More. Because nothing on the page now shows the change, it shows a short note, as the Continue Watching row
  does: *Added to My List* (`toast.my_list_added`) or *Removed from My List* (`toast.my_list_removed`). If the save fails,
  the behaviour is the button's today. The Samsung app has no note surface, so there the row only closes the panel; the
  row's word on the next open says where the title stands.
- **The first stop.** On a series with nothing to play (no primary button), My List was the first button and took the
  page's opening focus. **More** now does. Every other rule on where focus opens, and Up from a tab returning to the
  button last left, is unchanged.
- **The ⋯ and the word.** The ⋯ is drawn as the button's leading glyph, **8 dp before the word**, in the label's ink,
  as Shuffle's glyph and the tick are. On the 1920 px stage that is 16 px. The button's spoken name stays *More*. The
  Samsung app draws the same 16 px gap on its stage. Nothing else about the button changes, and the panel still opens
  from More's left edge (DEB-10680).
- **The empty My List page** (`browse.mylist_empty_hint`, Browse on these layouts and on the Samsung app) names the way
  in: its `{button}` becomes *⋯ More › + My List*, built from the shipped words (`action.more`, `nav.my_list`), so it
  reads *Add a title with ⋯ More › + My List on its page.* The phone's own empty text (`profile.mylist_empty`) is
  unchanged.
- **Unchanged:** the phone (FR-18, FR-19); what My List does on the wire (no wire change); every other row of the
  panel; Trailer's button; the season tab and the tabs.
- **No design round.** The panel's row and the leading glyph are both shipped components; nothing new is drawn.

**Accepted cost:** adding a title to My List is one press more than before (More, OK, OK where it was My List, OK), and
the hero no longer says at a glance whether the title is in My List.

**Strings (FR-16)** gain two keys. The texts are the shipped music notes' (`music.my_list_added`,
`music.my_list_removed`), which already read for any title:

| Key | en | da | fo |
|---|---|---|---|
| `toast.my_list_added` | Added to My List | Føjet til Min liste | Lagt afturat Mín listi |
| `toast.my_list_removed` | Removed from My List | Fjernet fra Min liste | Tikið úr Mín listi |

**Tests** (`:ravilo-ui:desktopTest` for the pure row; `MovieDetailFocusTest` and `SeriesDetailFocusTest` for the paths,
asserting the focused node after every key):

- the series row's composition function: no `MY_LIST` in any combination; *More* in every combination; `trailerInMore`
  false in every combination, the *Surprise me* row with Shuffle, a trailer and a Continue Watching item included
  (*Resume · Another one · Shuffle · Trailer · More*);
- FR-28's paths change where they named My List: a one-season series of 6 is primary → Right → *More*; the *Surprise me*
  page with a trailer and a Continue Watching item is *Resume · Another one · Shuffle · Trailer · More*, and *More* opens
  on *+ My List* with the Continue Watching item under it; with no Continue Watching item it is *Play · Another one ·
  Shuffle · Trailer · More*, and *More* holds only My List;
- a film: More → OK → focus on *+ My List* → Down → *Mark Watched* → Back → More (replaces FR-15's More → *Mark Watched*);
- More → OK → OK on *+ My List*: the favourite is set, the panel is closed, focus is on More, and opening More again
  reads *✓ In My List*;
- a series with nothing to play opens with focus on More;
- the More button's ⋯ is a leading glyph: its right edge is 8 dp (± 1) left of the word's left edge.

**Acceptance** (the TV, `lab-tv`, aurora; Ravilo Web; the desktop; the lab Tizen):

34. A film's and a series' rows have no *My List* button. Each ends with *⋯ More*, a series with no Continue Watching item
    included. A series resuming S02E03 with Shuffle and a trailer reads *Resume · S02E03 · … · Shuffle · Trailer · More*.
35. *More* opens on *+ My List*. OK on it closes the panel, shows *Added to My List*, and leaves focus on More. The title is
    on the My List page. *More* now reads *✓ In My List*, and OK on it shows *Removed from My List*.
36. On a film, *More* reads *+ My List*, then *Mark Watched*, then the Continue Watching item when it has one.
37. The gap between ⋯ and *More* is visibly wider than a word space, the same as between Shuffle's glyph and its word. The
    row stays inside the gutter in en, da and fo.
38. The empty My List page reads *Add a title with ⋯ More › + My List on its page.*, in da and fo with their words.
39. On the lab Tizen, a series' row is *Play · ⋯ More*, and *More* holds *+ My List*; a film's *More* holds *+ My List*
    and then *Mark Watched*.
40. On the phone, nothing has changed.

**Build order:** one piece for Android TV, Ravilo Web and the desktop in `ravilo-ui` (the focus paths run under
`:ravilo-ui:testDebugUnitTest`, so it is not a junior piece), then the Samsung app's row, panel, gap and empty hint under
FR-14.
