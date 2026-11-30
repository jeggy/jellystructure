# An age rating can be set in jellystructure when TMDB has none, or has the wrong one

Task: DEB-6297

> Owner, 2026-11-29 (DEB-6297): *"Lets do a design round of adding these as overwrites in Jellystructure. As the
> usual case is seeing it in tmdb and not Jellystructure directly"*.
>
> Owner, 2026-11-30, on the round's card: the operator picks a **bare age 0–18**, a later TMDB rating is shown
> **side by side**, and bulk set works on **ticked titles**. Then, on precedence: *"I want TMDB to overwrite what
> was manually picked. And then if I overwrite a TMDB rating, then mine will always be used. But when I overwrote
> it because TMDB didn't have any, then TMDB will win, when it gets something"*.

## Scope

Backend and admin. Ravilo clients receive the same `ageRating: Int` they receive today (phase 155 FR-AGE1-5), so
no installed build changes and no Ravilo screen is drawn.

Why it is needed (measured on prod, 2026-11-29; no titles here, the repository is public): age ratings come only
from TMDB. A title whose region cascade resolves nothing is treated as 18 (phase 155 FR-AGE1-2), so a kids profile
cannot see it. **148 of 719** prod items have no TMDB certification at all. A seven-film children's series from a
country with no rating body is one of them, and TMDB will never rate it. Today the only fix is to get a rating
onto TMDB.

**Not in this spec:**
- Picking a country's code (e.g. DK `A`). The owner chose a bare age. So the title's NFO `<mpaa>` is **not**
  changed by an age set here (FR-7).
- Setting a whole collection or studio at once. It can be added later on top of FR-9's ticks without changing it.
- Episodes. A series is set once, as a series.

**UX surface:** admin, drawn in the round `design/incoming/2026-11-29-age-rating-overrides/` and its bare-age
follow-up (DEB-6297). The card is option `age`. The list, the *Set here* view and the side-by-side comparison
(`tmdb-later-alt`) are the drawn shapes, with the age stepper in place of the region and code picker.

## Words used here

- **TMDB rating:** the title's region cascade resolves a certification code **and** that code has a row in the
  age map. Its age is the map's value (phase 155 FR-AGE1-1/2).
- **No TMDB rating:** anything else. The raw map is empty, or it holds codes only from countries outside the
  cascade, or the resolved code has no row in the age map.
- **Age set here:** an age 0–18 the operator stored on a movie or a series in jellystructure.

## Requirements

### FR-1 — An age set here is stored on the title, with its kind

A movie or a series can hold at most one **age set here**: the age (0–18), who set it, when, and its **kind**:

- **Until TMDB rates it**: set while the title had *no TMDB rating*.
- **Replaces TMDB**: set while the title had a *TMDB rating*.

The server decides the kind at the moment of saving, from the title's state at that moment. The operator never
picks it. Setting a new age on a title that already holds one decides the kind afresh.

### FR-2 — Which age the title has

| Kind held | Title has a TMDB rating now | Age used | Source |
|---|---|---|---|
| none | no | 18 (the gate, phase 155) | none |
| none | yes | TMDB's | TMDB |
| Until TMDB rates it | no | the age set here | set here |
| Until TMDB rates it | **yes** | **TMDB's** | TMDB (*TMDB took over*) |
| Replaces TMDB | either | the age set here, always | set here |

This is the owner's rule. TMDB wins over an age that only filled a gap. An age that replaced TMDB's rating always
wins.

The table is evaluated **on every read**, like the cascade itself. Nothing is rewritten when TMDB gains a rating.
The age set here stays stored, and if TMDB later loses the rating it applies again. Changing the cascade or the age
map can therefore move a title between rows, as it does today.

A code that resolves but has no row in the age map is **not** a TMDB rating. An age set until TMDB rates it keeps
applying, and the code waits under *Unmapped certifications* as today (FR-AGE1-4). Mapping that code is what lets
TMDB take over. This keeps a kids title from jumping to 18 because a new TMDB code happens to be unmapped.

### FR-3 — Every age read uses it

The one function that turns a title into its age (`CertificationResolver.normalizedAge` today) gains the age set
here, and every reader goes through it. Known readers: `DetailService`, `BrowseService`, `HomeFeedService`, and
`SuggestionService`, which builds its own age lookup today. That covers kids-profile hiding, Ravilo's Maturity
filter, the detail responses and every rail. No reader may compute an age from `certifications` without it.

After a save or a clear, the next feed, browse and detail response carries the new age. Cached feeds and rails
are dropped, and `home_changed` is sent, the way hiding a title from Continue Watching does (DEB-5840 FR-4).

### FR-4 — It survives every write

A TMDB re-sync, a rescan, a re-pull, a Jellyfin re-import and a webhook ingest all rewrite `certifications` and
must leave the age set here untouched. This is the same rule phase 191 sets for the metadata-language override.
Only FR-5's clear, or deleting the title, removes it.

### FR-5 — The Age rating card on the title page

The card in the detail page's left rail (`buildAgeRatingTrace`) renders in **every** state. Today it renders
nothing when the raw map is empty. The cascade trace stays as it is, for a title that has one.

- **No TMDB rating, nothing set:** the card says why (no cascade country has a rating, or only countries outside
  the cascade do), that the title is **treated as 18 and hidden from kids profiles**, and offers **Set an age
  rating…**. It never shows a bare **18** as the title's rating, and never `18+` (FR-AGE1-2).
- **The stepper:** − / + over 0–18, starting at 0 on an unrated title and at the age in use otherwise, with
  Save and Cancel. Before saving it says what will happen in one line: *"Used until TMDB rates this title"* when
  there is no TMDB rating, *"Replaces TMDB's PG-13 (13) on this title, always"* when there is.
- **Set here, until TMDB rates it:** the age with the badge *set here*, *Set by admin · 29 Nov 2026*, and the
  line *"Used until TMDB has a rating for this title."*
- **Set here, replaces TMDB:** the comparison, side by side. *In use:* the age set here. *From TMDB:* TMDB's code
  and age (e.g. `US PG-13 → 13`). Also the line *"Always used, whatever TMDB says."* If TMDB's rating changes later,
  the same two rows show the new one.
- **TMDB took over:** the comparison the other way round. *In use:* TMDB's code and age, with the badge *TMDB*.
  *Set here, not used:* the stored age and its date, with *"TMDB has rated this title since. Its rating is used."*
  Two actions:
  - **Use mine instead** saves the stored age again. Under FR-1 it is then of the kind *replaces TMDB*.
  - **Remove mine** clears it.
- **Clear** (in every set-here state) removes the age set here at once. There is no confirmation and no undo,
  because setting it again is one step. The card returns to the state the title's TMDB data gives it.
- **Pending and failed:** while a save or clear is in flight, the card shows it pending. If it fails, the card
  says *"Couldn't save — nothing changed"*. Only the server's answer changes the card (constitution:
  *"the frontend renders server-pushed state only"*).

The same card serves a series, on the series page. The admin's phone layout keeps every state above.

### FR-6 — What the admin receives

The admin's item response gains, additively:
- the age set here, if any: age, kind, who and when;
- the title's resolved age and its source (`tmdb` / `set_here` / `none`), plus *TMDB took over* when an age set
  until TMDB rates it is no longer used.

The card renders those fields. It does not re-derive FR-2 itself. Nothing an installed client reads is retyped or
removed.

### FR-7 — Jellyfin and the NFO

Because the owner chose a bare age, an age set here **does not change the NFO**. `<mpaa>` is still written from
TMDB's cascade-resolved code, as today (phase 106), or left out when there is none. Saving or clearing an age
writes no file and makes no Jellyfin call. Jellyfin's own parental rating for the title stays what TMDB gives it.
The household's clients all read the age from jellystructure, so they are not affected.

### FR-8 — *Titles with no age rating* on Metadata → Age ratings

A new section on the existing tab, below the *Normalized scale* ladder and above *Certification mappings*:

- **No rating (n):** every movie and series with *no TMDB rating* because the cascade resolves nothing (raw map
  empty, or codes only from countries outside the cascade) **and** no age set here in use. Each row shows the
  poster, title, year, kind (movie / series) and the reason: *TMDB has no rating*, or *TMDB has FR U, outside your
  cascade*. Rows filter by reason and link to the title page. Titles whose code resolves but is unmapped are not
  listed here: they are *Unmapped certifications*' job (FR-AGE1-4), and mapping the code is their fix.
- **Set here (n):** every title holding an age set here, newest first: the age, its kind (*until TMDB rates it* /
  *replaces TMDB*), who and when, and Clear. Titles where **TMDB took over** are listed first under that heading,
  so the operator sees each one TMDB has since rated and can check it.
- **Nothing unrated:** one sentence, no table.
- The ladder gains one amber chip, **n no rating**, beside *n unmapped*. It is gone when n is 0. The existing
  chips are unchanged.

### FR-9 — Setting several at once

On *No rating*, rows can be ticked. With one or more ticked, a bar shows *n selected*, *Clear selection* and
**Set age rating for n titles**. That opens the same stepper as the card, with **Apply to n titles**. One request
sets them all, and the server decides each title's kind separately under FR-1. Applied titles leave *No rating*,
and the section says how many were set and where they are now (*Set here*). With a long list, the bar stays in
view while scrolling.

### FR-10 — Three fixes to shipped CSS found by the round

- `.cert` gets `flex: none` and `white-space: nowrap`. Today, as a flex child in the 240 px rail, it shrinks and
  clips its code: `US PG-13` renders as `P 13` in the shipped cascade trace.
- Amber **text** in the light theme takes the same darker value `wf.css` already gives `.badge.warn` under
  `[data-theme="light"]`. That includes the tab's existing *n unmapped* chip, which is hard to read in light today.

- **Added 2026-11-30, found by the round's second revision:** in the 240 px rail, a cascade-trace row
  (`.rc-tr`: region code, system name, outcome) paints its outcome *outside* the trace box whenever the
  system name is long (*Medierådet*, *Statens medieråd*), because none of the three cells may shrink.
  This is live on prod. Fix: in the rail, the row **stops being one line**. The region code and system
  name stay on the first line, and the outcome (*used* chip, *no certification*, *not reached*) goes on a
  second line under the name. One-property fixes (`overflow-wrap`, `min-width: 0`) were rendered and
  they break or overlap the name, so they are not it.

All of them are hand edits in production CSS. They go through the promotion gate in `design/PROCESS.md`, each with a
line in `check-mobile-css.sh`.

### FR-11 — Tests

- A resolver test covering every row of FR-2's table, including: the unmapped-code case (an age set until TMDB
  rates it keeps applying); TMDB gaining a rating and later losing it again; and *Use mine instead* turning the
  kind into *replaces TMDB*.
- A test that a TMDB re-sync replacing `certifications` keeps the age set here (FR-4), on the path phase 191's
  `MetadataLanguageOverrideTest` covers.
- A test that each FR-3 reader returns the age set here for a title that holds one.

## Acceptance

- A movie with no TMDB certification and an age of 0 set here is visible in a kids profile and in every Ravilo
  rail, with `ageRating` 0. Its card says *set here* and *used until TMDB has a rating*. Its NFO is unchanged.
- The same movie, after TMDB gains a mapped rating of 7: `ageRating` is 7, and the card shows *TMDB took over*
  with *Use mine instead*. After *Use mine instead*, `ageRating` is 0 again, and it stays 0 through every later
  re-sync.
- A movie rated `US PG-13` (13) by TMDB, with 7 set here: `ageRating` is 7 and the card compares the two side by
  side.
- Seven ticked titles set to 0 in one action all leave *No rating* and appear under *Set here*.
