# Age ratings set in jellystructure — round report

Round `age-rating-overrides`. **Revision 1** drawn 2026-11-29 (three directions out for a decision);
**revision 2** drawn 2026-11-30, after the owner answered. Admin only, two surfaces: the **Age rating**
card in the title page's left rail, and a new section on **Metadata → Age ratings**. Product design, so
it lands under `design/incoming/`.

This file supersedes revision 1's report. Revision 1's three questions are **closed** by the owner's
answer and the adopted spec `specs/requirements/an-age-rating-can-be-set-in-jellystructure.md`:

| Revision 1 asked | The owner chose | What that cost the drawing |
|---|---|---|
| region + code (`code`, recommended) vs. a bare age (`age`) | **a bare age 0–18** | the region row, the code chips, the *not on your scale* treatment and the NFO line all go; state (f) *code not in the age map* goes with them |
| a note vs. the comparison (`tmdb-later-alt`) | **the comparison** | it stops being one state's option and becomes the card's main shape, in **both** directions |
| ticked titles vs. a collection/studio scope | **ticked titles** | the scope row goes |
| — | **a new precedence rule** | the age set here now has a **kind**, and *TMDB took over* is a new state nothing in revision 1 drew |

**What is in the round**

| File | What it is |
|---|---|
| `frames.html` | every frame, parameterised `?set=card\|phone\|tab` × `&theme=dark\|light` |
| `agerating-data.js` | the one data file every number in every picture comes from |
| `agerating-kit.js` | the two builders (`card`, `tab`), the stepper, the comparison and the string table |
| `age-rating-overrides.css` | the canvas, and the `ar-*` components written for promotion |
| `png/` | 38 PNGs, `agerating-final-<state>[-light].png` |

**`Age Rating Overrides - Directions.html` is gone.** A directions doc exists to compare named
directions and let the owner pick one; revision 1's three picks are made and its doc describes the two
options he did not take as if they were still live, which is the most misleading thing a file in this
directory could be. Its content survives in revision 1's commit (`0d3b1a63a`) and in the table at the
top of this report. `frames.html`'s own captions carry what it carried for the drawing that remains.

`frames.html` **links** `../../app/wf.css`, `app.css`, `detail.css` and `metadata.css` — nothing is
copied, so every token, badge, chip, button, cascade row, certification chip, ladder chip **and the age
stepper itself** in the pictures is the shipped one, and the three faces resolve to `design/app/fonts/`
with no network reference.

Render (one line per pass):

```sh
scripts/render-design.sh --html design/incoming/2026-11-29-age-rating-overrides/frames.html \
  --query '?set=card&theme=dark'  --viewport 980x1200  --all .frame --prefix agerating-
scripts/render-design.sh … '?set=card&theme=light'  --viewport 980x1200
scripts/render-design.sh … '?set=phone&theme=dark'  --viewport 480x1200
scripts/render-design.sh … '?set=phone&theme=light' --viewport 480x1200
scripts/render-design.sh … '?set=tab&theme=dark'    --viewport 1520x1200
scripts/render-design.sh … '?set=tab&theme=light'   --viewport 1520x1200
```

The viewport widths are load-bearing: the admin's narrow tier is `max-width: 640px`, so the rail frames
are rendered at 980 (popover) and the phone frames at 480 (panel in the flow). The tab is rendered above
860 so the list keeps its columns. **Light and dark for every frame**, which revision 1 gave only to the
recommended options — there are no unrecommended options left.

---

## The states, and which FR each one is

The card, FR-5. Every one of these asks `AR.effective(tmdb, set)` — one transcription of FR-2's table —
for which age is in use and whether TMDB took over, so a picture cannot disagree with the spec by a typo.
Likewise an age's **kind** is never typed into a frame: it is `AR.kindAtSave()`'s answer against the TMDB
map the title had **at save time**, because under FR-1 the operator never picks it.

| PNG | State | What it is |
|---|---|---|
| `final-from-tmdb` | control | the shipped card, for diffing — and the evidence for FR-10's first fix |
| `final-unrated` | 1 | no TMDB rating, nothing set. **No bare 18 anywhere** |
| `final-stepper-gap` | 2 | the stepper at 0, *Used until TMDB rates this title* |
| `final-stepper-replace` | 3 | the stepper at 7, *Replaces TMDB's PG-13 (13) on this title, always* |
| `final-set-gap` | 4 | 0 set here, *until TMDB rates it*, with *Set by admin · 29 Nov 2026* |
| `final-set-replace` | 5 | 7 over `US PG-13 → 13`, side by side, *Always used, whatever TMDB says* |
| `final-tmdb-took-over` | 6 | `DK A → 0` in use, 7 stored and unused, *Use mine instead* / *Remove mine* |
| `final-cleared` | 7 | the toast |
| `final-saving` / `final-error` | 7 | pending, and *Couldn't save — nothing changed* |
| `final-series` | 7 | *Kelp & Kettle* in state 4 |
| `final-phone-stepper` / `final-phone-set` | 7 | 412 px |

The tab, FR-8 and FR-9: `final-list-all`, `final-list-selected`, `final-list-picker`,
`final-list-applied`, `final-list-sethere`, `final-list-empty`.

### Three things worth looking at specifically

**The comparison is one component used in both directions.** State 5 puts the age set here on top with
the `set here` badge; state 6 puts TMDB's rating on top with the `TMDB` badge and dims the stored age.
That is what makes the owner's rule *structural*: the operator sees two candidates and which one is in
force, and never has to parse a sentence to find out which won. State 6 is the only amber one of the
two, because it is the only state where **what is stored and what is used differ**.

**The stepper's one line is the kind, before it is a kind.** It says what the server *would* decide if
it saved now, computed by the same function the saved card's kind comes from. So the promise in frame 3
and the result in frame 5 cannot drift apart, and the operator is told which of the two rules he is
about to get without ever being asked to choose it.

**The selection bar is drawn being sticky, not described as sticky.** `final-list-picker` is a frame
**scrolled to row ~35 of 148**: the list has moved and the bar has not. The bulk panel opens *upward*
out of the button that raised it, because that button is at the bottom of the viewport. With 148 unrated
titles on prod, a bar at the end of the list is a bar nobody ticking can reach — the rule is
`position: sticky; bottom: 14px` and it is in the promotion.

---

## What only the pictures showed

Seven, all found in the look-at-every-PNG pass. Six are fixed; the seventh is a **shipped defect this
revision found and deliberately did not fix**, for the reason under it.

1. **The band put the age on a line of its own.** At the 240 px rail the age plus `Set by admin ·
   29 Nov 2026` come to within a pixel or two of the content box, and `flex-wrap: wrap` answers that by
   wrapping — so the `0` sat above an unrelated label and read as a stray digit. The band no longer
   wraps; the text column takes the remaining space and wraps inside itself. The age also went from
   1.15rem to 1.7rem: it is the card's headline figure and it was not sized like one.
2. **The *Set here* view listed the same title twice.** The seven titles the bulk frames set to 0 are
   the first seven rows of the no-rating list, and *…and the Night Pirates* is both one of them and the
   *TMDB took over* stand-in — so it appeared once in each group, which reads as a defect in the list
   rather than as two states. The seven now exclude it.
3. **The 125 generated titles were not generated well enough.** The minting LCG used `seed % m`, whose
   low bits have a very short period, and the first render came back with *Ledger in Winter*, *Ledger in
   Winter II*, *Tidy Ledger*, *The Ledger Again* and *Ledger on a Tuesday* within ten rows. It reads as
   a bug in the list, not as a library. It takes the high bits now.
4. **The ticked rows were off-screen in the only frame that had ticks.** Scrolling `list-picker` to
   prove the bar is sticky scrolls the seven ticked rows out of the picture, so the frame said
   *7 selected* and showed none of them. `final-list-selected` was added at scroll 0 and the two frames
   now say one thing each.
5. **The stepper popover reserved 330 px of canvas and needed 250.** `.frame.pick` is canvas only and
   the slack read as a layout hole in the picture.
6. **`.cert` loses its code half at the 240 px rail — live today.** Unchanged from revision 1, and it is
   FR-10's first fix: `.cert` is an inline-flex of two spans with no `flex` of its own, so wherever it
   is a flex child it may shrink, and `US PG-13` renders as `P 13` inside the **shipped** cascade trace.
   `final-from-tmdb.png` is that card with the fix applied.
7. **A THIRD shipped defect, reported rather than fixed — this one needs you.** The cascade trace's rows
   paint their outcome **outside the trace box's own rounded border** at 240 px. `.rc-tr` (detail.css) is
   a flex row of `.rc-cc`, `.rc-tn` and `.rc-tv` and none of the three may shrink, because a flex item's
   min-width is its own min-content: after the padding, the ~26 px region code and two 9 px gaps the row
   has about 188 px, and `Medierådet` plus `no certification` needs more. It is live on **every** cascade
   row whose region has a long system name, which is all five of the stand-in cascade's, and you can see
   it in `final-from-tmdb.png` and `final-stepper-replace.png`.

   It is **not in FR-10** and the promotion commit does not carry it, because fixing it is a decision
   about what the row gives up at that width and that is the spec's call, not this file's. Three
   one-property fixes were rendered and all three are worse: `overflow-wrap: anywhere` on the name breaks
   `Medierådet` across lines mid-word; `min-width: 0` on both cells lets each shrink below its longest
   word, so the name and the outcome overlap *inside* the box instead of leaving it; `min-width: 0` on
   the name with the outcome `flex: none` leaves the name 69 px for a 72 px word and it overlaps again.
   What the row needs is to stop being one line at this width — the outcome under the name, or the
   system name dropped from the rail. **Over to you**; state 1's card sidesteps it entirely by replacing
   the five rows with `.ar-walk`.

## States drawn, and states skipped

Against `SKILL-house.md`'s list: **loading** (`final-saving`), **error** (`final-error`), **empty**
(`final-list-empty`), **the round's own states** 1–9, **both themes for every frame**, and the **narrow
tier** at 412 px. **Skipped, and why:** *10-foot focus* (no TV surface in this round), *offline / lost
connection* (the admin's socket-loss treatment is page-wide and this round adds no control that needs
its own), and *Danish and Faroese* — see below, the admin has no i18n layer.

## Canvas substitutions, and what is canvas only

- `--blur: none` inside every frame. `backdrop-filter` **is** production CSS (`wf.css` gives every card
  `var(--blur)`); the canvas rule forbids it because it breaks the render. The live admin keeps its
  glass; these pictures show the flat fill it resolves to.
- `.toast`'s one-shot `toast-in` animation is switched off, so `final-cleared` draws the toast settled.
- `.frame`, `.frame.rail/.ph/.tab/.pick/.scrolled`, `.cap`, `.shot`, `.canvas-head` and the static
  two-stop approximation of the aurora wash are the canvas and are not promoted. **`.frame.scrolled` in
  particular:** it makes the frame a fixed-height scrollport so `position: sticky` resolves against it
  and the picture can show the bar holding. In production the scrollport is the window.
- The 125 minted titles are deliberately not hand-typed. A long hand-typed list is 125 more chances to
  put something real into a public repository; a generated one cannot name anything the household owns.

## Promotion

Promoted in the commit named on the task, hand-edited, through `design/PROCESS.md`'s gate.

- **`design/app/detail.css`** — the card: `.ar-wrap`, `.override.ar-none/.ar-set/.ar-took`, `.ar-band*`,
  `.ar-hd`, `.ar-note*`, `.ar-dim`, `.ar-walk`, `.ar-arrow`, `.ar-cmp*`, the whole `.ar-menu*` stepper
  popover, its `≤640px` tier, the card's light-theme amber, and FR-10's `.cert { flex: none }`.
- **`design/app/metadata.css`** — the tab: `.ar-sec`, `.ar-filters`, `.ar-list`, `.ar-row` (and
  `.ar-srow`), `.ar-po`, `.ar-tnm`, `.ar-why`, `.ar-go`, `.ar-chk`, `.ar-agec`, `.ar-kindc`, `.ar-who`,
  `.ar-grp`, `.ar-bulk`, `.ar-menu.ar-panel`, `.ar-empty`, `.age-chip.ar-nochip`, the `≤860px` tier, and
  FR-10's light-theme amber **including the tab's existing `n unmapped` chip**.
- **One token's worth of `wf.css`**: `.ar-menu.open` joins the
  `:is(.card, .box, .rav-tab-section):has(…)` list, the same way `.lmenu.open` is in it, or an open
  stepper is painted under the next card.
- **No new stylesheet** — so no `syncDesignAssets` row, no `index.html` `<link>`, no `SCOPED_FILES` row.
  `.ar-` is unused across every served sheet (re-checked class by class against all fifteen).
- Every hand-authored rule the promotion introduces gets a line in `scripts/check-mobile-css.sh` in the
  same commit (`PROCESS.md`, invariant 6).

---

## New strings

English only, grouped. Placeholders in `{}`. **The admin frontend has no i18n layer** — its copy is
English in Kotlin string templates (`MediaDetail.kt` is the card's), and `i18n/*.json` is Ravilo's, so
there are no Danish and Faroese drafts to give and none are implied. That is a departure from
`SKILL-house.md`'s "every new string gets da/fo drafts", and it is a property of the surface rather than
a decision of the round.

Four strings are **shipped and unchanged**, quoted so the promotion can tell them apart: `Age rating`,
`region cascade`, `Stored on the item & filterable in the Library workbench.` and `TMDB also has:
{list} — add a region to your cascade to use one.`

**The card**

- `Age rating` *(shipped)* · `region cascade` *(shipped)* · `no rating` · `set here` · `TMDB`
- `TMDB has no certification for this title, and neither has any country on your cascade. Set an age here and Ravilo uses it everywhere.`
- `Treated as 18` · `hidden from kids profiles`
- `Set an age rating…`
- `Cascade walked · no certification in any of its 5 regions`
- `TMDB has` · `no rating for this title`
- `Set in jellystructure. Re-scans, TMDB pulls and Jellyfin imports never overwrite it.`
- `Set by {who} · {when}`
- `Used until TMDB has a rating for this title.` *(kind: until TMDB rates it)*
- `Always used, whatever TMDB says.` *(kind: replaces TMDB)*
- `TMDB has rated this title since. Its rating is used.` *(TMDB took over)*
- `In use` · `From TMDB` · `Set here, not used`
- `Use mine instead` · `Remove mine` · `Change…` · `Clear`
- `Age rating cleared · this title is treated as 18 again`
- `Age rating cleared · this title follows TMDB again`
- `Saving…` · `Try again` · `Couldn't save — nothing changed.`
- `Applies to the whole series. Episodes keep the series' rating.`
- `The title's NFO is not changed: Jellyfin keeps whatever rating TMDB gives it. Ravilo reads the age from jellystructure.`
- `Stored on the item & filterable in the Library workbench.` *(shipped)*
- `TMDB also has: {list} — add a region to your cascade to use one.` *(shipped)*

**The stepper**

- `Set age rating` · `Set age rating for {n} titles` · `Age` · `In Ravilo`
- `all ages` · `{n} and over`
- `Used until TMDB rates this title`
- `Replaces TMDB's {code} ({age}) on this title, always`
- `None of the {n} has a TMDB rating, so each is used until TMDB rates it.`
- `Save` · `Apply to {n} titles` · `Cancel`

**The tab's section**

- `Titles with no age rating` · `{n} of {total} · treated as 18 and hidden from kids profiles in Ravilo`
- `Age ratings set in jellystructure` · `{n} titles · newest first`
- `No rating ({n})` · `Set here ({n})` · `All reasons` · `TMDB has nothing ({n})` · `Outside your cascade ({n})`
- `TMDB has no rating` · `TMDB has {chip}, outside your cascade` · `Open →`
- `{n} selected` · `Clear selection` · `Clear`
- `{n} titles set to age {age} — {label} in Ravilo.`
- `Every age set in jellystructure. Clearing one puts the title back above.`
- `TMDB took over ({n})` · `TMDB has since rated these, so its rating is used and the age set here is not. Check each one.`
- `In use ({n})` · `until TMDB rates it` · `replaces TMDB`
- `Every movie and series has an age rating. Nothing is being treated as 18 for want of one.`
- `no rating` *(ladder chip)* · `incl. {n} set here`

**Gone with the region and code picker**, so the promotion does not look for them: `Region`, `Code`,
`not on your scale`, `Set {region} {code}`, `Replaced`, `Use TMDB's {region} {code} instead`, `Clear
override`, `Map {code} on Metadata → Age ratings`, `Written to this title's NFO as <mpaa>{code}</mpaa>…`,
`Ticked titles` / `A collection` / `A studio`, and every string about an unmapped override code.

---

## For Bárður — open, and things the brief did not settle

1. **The third shipped defect, above.** The only item on this list that wants a decision rather than a
   note: the cascade trace overflows its own box at the 240 px rail, it is live on prod now, and the
   three cheap fixes are each worse than the defect. It is not in FR-10 and the promotion left it alone.
2. **"Hidden from kids profiles" versus "there is no kids concept in jellystructure."** Unchanged from
   revision 1 and the spec now ships the wording (FR-5, FR-8), so the round follows it. Flagged once more
   only because `SKILL-house.md` still says the opposite in those words; if the house rule is meant
   literally, every one of those strings loses its second clause.
3. **The library total moved, and it is stand-in arithmetic, not a measurement.** The brief gave prod's
   148 unrated titles, so the stand-in library is now 537 = 384 mapped + 5 on an unmapped code + 148 with
   no rating. The ladder's per-rung counts are unchanged from revision 1. If any of those three figures
   matters to the spec, only the 148 came from prod.
4. **The bulk apply's one line assumes the ticks came from *No rating*.** `None of the 7 has a TMDB
   rating, so each is used until TMDB rates it.` is true because ticking happens on that list and
   everything on it has no TMDB rating by definition (FR-9). If ticking is ever offered anywhere else,
   that sentence needs a second form and the server's per-title decision becomes visible to the operator
   for the first time. Worth a line in the spec rather than a redraw.
5. **`Clear` versus `Remove mine`.** FR-5 names the action **Clear** in the set-here states and **Remove
   mine** in *TMDB took over*. The round draws both, as written, because in state 6 "clear" would be
   ambiguous about *which* of the two visible ratings goes. Flagged in case you want one word in both.
6. **Nothing was dropped from the round's inputs.** No `STATUS.md`, nothing under
   `specs/research-reports/`, nothing under `scripts/`, no `CLAUDE.md`. The brief carried no phase number
   and no task id into the drawing, and neither does any file or PNG in the round.
