# Age-rating overrides — round report

Round `age-rating-overrides`, drawn 2026-11-29. Admin only, two surfaces: the **Age rating** card in the
title page's left rail, and a new section on **Metadata → Age ratings**. Product design, so it lands under
`design/incoming/`.

**What is in the round**

| File | What it is |
|---|---|
| `frames.html` | every frame, parameterised `?set=card\|phone\|tab` × `&theme=dark\|light` |
| `agerating-data.js` | the one data file every number in every picture comes from |
| `agerating-kit.js` | the two builders (`card`, `tab`) and the string table |
| `age-rating-overrides.css` | the canvas, and the `ar-*` components written for promotion |
| `Age Rating Overrides - Directions.html` | the directions doc |
| `png/` | 45 PNGs, `agerating-<option>-<state>[-light].png` |

`frames.html` **links** `../../app/wf.css`, `app.css`, `detail.css` and `metadata.css` — nothing is copied, so
every token, badge, chip, button, cascade row, certification chip, ladder chip and stepper in the pictures is
the shipped one, and the three faces resolve to `design/app/fonts/` with no network reference.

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

The viewport widths are load-bearing: the admin's narrow tier is `max-width: 640px`, so the rail frames are
rendered at 980 (popover) and the phone frames at 480 (panel in the flow). The tab is rendered above 860 so the
list keeps its six columns.

**Light and dark** for every frame of the recommended option in both decisions (`code-*`, `list-*`); dark only
for `age-*` (decision 1's other option) and `collection-bulk` (decision 3's other option).

---

## Decision 1 — what the operator picks

**Option `code` (a region and one of its codes) is what this round recommends.** It gives the system one kind of
rating instead of two: the override is a `{region, code}` exactly like TMDB's, so it walks the same cascade,
reads the same age map, colours the same `.cert lvl-N` chip, and goes into `<mpaa>` the way every rating already
does. That is what makes states (d) and (e) drawable at all — you cannot strike through a rating that has no
code, and you cannot compare an override with TMDB's if the two are different kinds of thing. It costs the
operator a second choice, and the picker pays most of that back by printing the age beside every code
(`A → 0`, `7 → 7`) so the second choice answers itself; the first region is preselected from the cascade, so the
common case is one tap.

**Option `age` (a bare 0–18 stepper)** gives one control and almost no new CSS — it reuses the tab's own
`.age-step` as it stands. Its cost is the sentence in `agerating-age-picker.png`: no certification code is
stored, so `<mpaa>` stays empty and **Jellyfin still sees no rating on a title the operator has just rated**.
The override would also be the one rating in the system that does not travel the pipeline every other rating
travels, and the card loses its ability to say what it replaced. Frames `agerating-age-unrated.png` and
`agerating-age-picker.png`; the first is pixel-identical to the recommendation's (a), deliberately, because the
two options do not differ until something is set.

## Decision 2 — precedence

Drawn to the lean: **the override always wins, and a later TMDB rating is reported but never applied.** The card
says it in those words — *nothing changes by itself* — and offers one action to switch, which is the same thing
as clearing the override. Two shapes are drawn and **this round recommends the second**:

- `agerating-code-tmdb-later.png` — the brief's amber note. Cheap, familiar, one component.
- `agerating-code-tmdb-later-alt.png` — **recommended**: the two ratings as two rows, *In use* and *From TMDB*,
  each with its code and its age. It makes the precedence rule **structural** instead of a sentence: the
  operator sees two candidates and which one is in force, and the switch is the second row's own action. It
  costs one more component (`.ar-cmp`) and it reads as a choice rather than as a warning — which is what it is.
  A disagreement is `--warn` in both shapes, never `--bad`.

## Decision 3 — bulk scope

**Option `list` (ticked titles) is what this round recommends**, and it is also the cheaper half of the other
option. One selection model, one picker — literally the card's picker, as a panel — and no new vocabulary; it
works for any seven titles whether or not they share a collection. It costs seven ticks for a seven-film series.

**Option `collection`** (`agerating-collection-bulk.png`) adds a scope row — *ticked titles · a collection · a
studio* — and answers "all of these" in one gesture, with the Apply button naming the scope. But the ticks it
produces are the same ticks option `list` produces by hand, so it is an **addition to that option, not an
alternative to it**: if the owner wants it, it can follow later without redrawing anything.

---

## What only the pictures showed

Six things, all found in the look-at-every-PNG pass and all fixed before this report. Listed because two of them
are **defects in shipped CSS**, not in the round.

1. **`.cert` loses its code half at the 240 px rail — live today.** `.cert` (detail.css) is an inline-flex of two
   spans with no `flex` of its own, so wherever it is a flex child it may shrink. In the first render `DK A`
   rendered as `DK` and nothing else, and **`US PG-13` was clipped to `P 13` inside the shipped cascade trace**
   on the card as it ships (`agerating-code-from-tmdb.png` is that card). One property fixes both:
   `.cert { flex: none; }` plus `white-space: nowrap` on its two halves. **This is a shipped bug the round
   happens to have found; it is not caused by anything the round adds.**
2. **Amber text is unreadable in the light theme.** `--warn` (#f5b542) is tuned for dark surfaces. `wf.css`
   already overrides `.badge.warn` to `#9a6a06` under `[data-theme="light"]` and nothing else — so every amber
   *text* this round introduces takes that same value, **and so does the tab's existing `2 unmapped` ladder
   chip**, which has the problem today and would otherwise sit beside the new chip looking different. The second
   of those is a second small shipped correction.
3. **The picker was anchored to the card, not to the button.** `position: absolute` on the card put the popover
   below *everything* — and, contributing no height, it painted over the **next frame in the document**, which
   the element screenshot of that frame then captured. Two fixes: the picker now hangs off the pill-row holding
   the button that opens it (which is also where it belongs), and a canvas-only `.frame.pick` reserves the room.
4. **Five cascade rows that all say "no certification" is five wrapped lines of one sentence** at 240 px, and
   double-dimming made them nearly invisible. State (a) now draws the heading plus a compact strip of the five
   region codes in walk order. The brief allows the rows "if that helps"; at this width they did not.
5. **The band's text column was four words wide** once the chip, the arrow and the age were in it. *Set by admin
   · 29 Nov 2026* moved to its own line under the band.
6. **`Map 9 on Metadata → Age ratings →`** wrapped its trailing arrow onto a line of its own. Dropped — the
   breadcrumb already has one.

## States drawn, and states skipped

Against `SKILL-house.md`'s list: **loading** (`code-saving`), **error** (`code-error`), **empty**
(`list-empty`), **the round's own states** (a)–(n), **both themes** for the recommended option, and the **narrow
tier** at 412 px. **Skipped, and why:** *10-foot focus* (no TV surface in this round), *offline / lost
connection* (the admin's socket-loss treatment is page-wide and this round adds no control that needs its own),
and *Danish and Faroese* — see below, the admin has no i18n layer.

## Canvas substitutions, and what is canvas only

- `--blur: none` inside every frame. `backdrop-filter` **is** production CSS (`wf.css` gives every card
  `var(--blur)`); the canvas rule forbids it because it breaks the render. The live admin keeps its glass; these
  pictures show the flat fill it resolves to.
- `.toast`'s one-shot `toast-in` animation is switched off, so `code-cleared` draws the toast settled.
- `.frame`, `.frame.rail/.ph/.tab/.pick`, `.cap`, `.shot`, `.canvas-head` and the static two-stop approximation
  of the aurora wash are the canvas and are not promoted.

## Promotion, when it comes

- **`design/app/detail.css`** — the card: `.ar-wrap`, `.override.ar-none`, `.override.ar-set`, `.ar-band*`,
  `.ar-hd`, `.ar-note*`, `.ar-was`, `.ar-dim`, `.ar-arrow`, `.ar-walk`, `.ar-cmp*`, the whole `.ar-menu*`
  picker, the `≤640px` tier, and the two shipped corrections (`.cert { flex: none }`, the light-theme amber).
- **`design/app/metadata.css`** — the tab: `.ar-sec`, `.ar-filters`, `.ar-list`, `.ar-row`, `.ar-po`, `.ar-tnm`,
  `.ar-why`, `.ar-go`, `.ar-chk`, `.ar-bulk`, `.ar-menu.ar-panel`, `.ar-empty`, `.ar-scope`,
  `.age-chip.ar-nochip`, the `≤860px` tier.
- **No new stylesheet**, as the brief asks — so no `syncDesignAssets` row, no `index.html` `<link>`, no
  `SCOPED_FILES` row. `.ar-` is unused across every served sheet (checked class by class).
- **One token's worth of `wf.css`**: `.ar-menu.open` joins the
  `:is(.card, .box, .rav-tab-section):has(…)` list on line 210, the same way `.lmenu.open` is in it, or an open
  picker is painted under the next card. Flagging it because it is the round's only implied edit outside the two
  files the brief names.
- Every hand-authored rule the promotion introduces gets a line in `scripts/check-mobile-css.sh` in the same
  commit (`PROCESS.md`, invariant 6).

---

## New strings

English only, grouped. Placeholders in `{}`. **The admin frontend has no i18n layer** — its copy is English in
Kotlin string templates (`MediaDetail.kt` is the card's), and `i18n/*.json` is Ravilo's, so there are no Danish
and Faroese drafts to give and none are implied by this round. That is a departure from `SKILL-house.md`'s "every
new string gets da/fo drafts", and it is a property of the surface rather than a decision of the round.

Four strings in the list below are **shipped and unchanged**, quoted so the promotion can tell them apart:
`Age rating`, `region cascade`, `Stored on the item & filterable in the Library workbench.` and
`TMDB also has: {list} — add a region to your cascade to use one.`

**The card**

- `Age rating` *(shipped)* · `region cascade` *(shipped)* · `no rating` · `set here`
- `TMDB has no certification for this title, and neither has any country on your cascade. Set one here and Ravilo uses it everywhere.`
- `Treated as 18` · `hidden from kids profiles`
- `Set an age rating…`
- `Cascade walked · no certification in any of its 5 regions`
- `Cascade would pick` · `TMDB has` · `no rating for this title`
- `Set in jellystructure, not by TMDB. Re-scans and TMDB pulls never overwrite it.`
- `Set by {who} · {when}`
- `Replaced` · `from TMDB, via your cascade ({region})` · `Use TMDB's {region} {code} instead`
- `TMDB now has a different rating` · `In use` · `From TMDB`
- `TMDB now has {region} {code} ({age}) for this title. Your override still applies — nothing changes by itself.`
- `Nothing changes by itself. The override stays until you clear it.`
- `{region} {code} is not on your scale yet, so Ravilo still treats this title as 18 and hides it from kids profiles.`
- `Map {code} on Metadata → Age ratings`
- `Change…` · `Clear override` · `Override cleared · this title follows TMDB again`
- `Saving…` · `The server refused the rating, so nothing changed. Try again.`
- `Applies to the whole series. Episodes keep the series' rating.`
- `Written to this title's NFO as <mpaa>{code}</mpaa>, which is how Jellyfin sees it.`
- `Nothing is written to this title's NFO <mpaa> until a rating is set.`
- `Stored on the item & filterable in the Library workbench.` *(shipped)*
- `TMDB also has: {list} — add a region to your cascade to use one.` *(shipped)*

**The picker**

- `Set age rating` · `Set age rating for {n} titles` · `Region` · `Code` · `In Ravilo`
- `{age}, {label}` · `all ages` · `{n} and over` · `treated as 18`
- `Overrides TMDB for this title. TMDB has no rating for it.`
- `Overrides TMDB's {region} {code} ({age}) for this title.`
- `Overrides TMDB on all {n} titles. None of them has a TMDB rating.`
- `not on your scale` · `{code} has no age on your scale, so this stays treated as 18 until you map it.`
- `Set {region} {code}` · `Set age {age}` · `Apply to {n} titles` · `Apply to {n} titles in {scope}` · `Cancel`
- `No certification code is stored, so the NFO's <mpaa> stays empty and Jellyfin still sees no rating.` *(option `age` only)*

**The tab's section**

- `Titles with no age rating` · `{n} of {total} · treated as 18 and hidden from kids profiles in Ravilo`
- `Age ratings set in jellystructure` · `{n} titles · set here, and never overwritten by TMDB`
- `No rating ({n})` · `Set here ({n})` · `All reasons` · `TMDB has nothing ({n})` · `Outside your cascade ({n})`
- `TMDB has no rating` · `TMDB has {chip}, outside your cascade` · `Open →`
- `{n} selected` · `Clear selection` · `Clear`
- `{n} titles set to {region} {code} — {age}, {label} in Ravilo.`
- `Every rating set in jellystructure, newest first. Clearing one puts the title back above.`
- `Every movie and series has an age rating. Nothing is being treated as 18 for want of one.`
- `no rating` *(ladder chip)* · `incl. {n} set here`
- `Set a rating for` · `Ticked titles` · `A collection` · `A studio` · `{n} titles · {m} with no rating`

---

## For Bárður — open, and things the brief did not settle

1. **"Hidden from kids profiles" versus "there is no kids concept in jellystructure."** The brief asks for that
   wording, the tab ships it today (*"anything with no (mapped) rating is treated as 18 when filtering, never
   shown as an 18+ badge"* sits beside *"hidden from kids profiles"* in `metadata.html`), and `SKILL-house.md`
   says jellystructure has no kids concept and none is to be drawn. The round follows the brief and the shipped
   string, reading the house rule as "jellystructure has no kids *feature*; Ravilo's kids profiles are what the
   number feeds". Flagged rather than decided — if the house rule is meant literally, every one of those strings
   loses its second clause and I will redraw.
2. **The ladder gains a chip.** The brief says the chips stay; this round adds one — `23 no rating`, amber,
   beside the existing `2 unmapped`, same component. It is the natural home for the section's count and it goes
   to zero and disappears in (m). It is an addition beyond the brief, so it is yours to keep or drop.
3. **Titles carrying an *unmapped* code are deliberately not in the list.** `NO 9` resolves to a rating whose
   *age* is missing, which is the tab's existing *Unmapped certifications* queue; the list is only titles that
   resolve to **no rating at all**. The stand-in library is therefore 412 = 384 mapped + 5 on an unmapped code +
   23 with no rating. Worth being explicit about in the spec, because "resolves to 18" is true of both groups
   and they have different fixes.
4. **The card renders in a state where today it renders nothing.** `buildAgeRatingTrace` returns `""` when
   `item.certifications.isEmpty()`. No wire change is needed for that — the frontend already has the cascade and
   the empty map — but the override itself implies **one additive field** on the admin's item (region, code, who,
   when) and nothing retyped or removed. Ravilo is untouched: it keeps receiving one integer.
5. **State (e)'s shape** — the round recommends the comparison over the note (above). Your call whether that
   goes to the owner as a choice or as a recommendation.
6. **Nothing was dropped from the round's inputs.** No `STATUS.md`, nothing under `specs/research-reports/`,
   nothing under `scripts/`, no `CLAUDE.md`. The brief carried no phase number and no task id into the drawing,
   and neither does any file or PNG in the round.
7. **Two shipped corrections are proposed above** (the `.cert` shrink, the light-theme amber). They are small
   enough to ride along with the promotion, and the first one fixes a clipped certification chip that is on the
   title page today.
