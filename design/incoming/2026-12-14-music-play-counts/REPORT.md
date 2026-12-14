# Play counts on Ravilo music's songs, albums and artists — phone + desktop

Task: DEB-8515 · drawn, rendered and measured 2026-12-14 · **product design**, so it lands under
`design/incoming/`. Surfaces: the phone's music mode (412 dp, plus 360 dp) and the desktop window
(1280, inside the real page shell with the sidebar). No TV and no Ravilo Web: neither has music
browse.

The package: `frames-phone.html` + `frames-desktop.html` (what the pictures render from),
`data.js` (**every number in every picture, once**), `round.css` (this round's rules, with the
canvas-only block fenced off), `measure.mjs` (every number this report states), and **96 PNGs** in
`png/`, in aurora, midnight and noir, with daylight probed.

**Every PNG in this round was opened one at a time and magnified before this report was written.**
Three of the eleven findings in § 9 are things no fence and no measurement could see, and two of
them were defects in my own first draft that the pictures caught.

---

## 1 · What I would do

**Option B, with the figure in the row's meta line (F3).**

Not because B is tidier — because of one measured fact: **the only rows that lose anything are the
rows option A adds the count to, and B adds it to none of them.**

| | A | B |
|---|---|---|
| Song titles cut, phone 412 dp | 1 of 6 on the album page | **0** |
| Song titles cut, phone 360 dp | 2 of 6 on the album page | **0** |
| Desktop: a number with no header over it | yes, on every album page | **no** |
| Screens that differ from today | 4 | 4 |
| Screens where A and B draw the same pixels | — | **9 of 13** |

If the owner wants A, it is drawable and it is in the pictures — § 5 says exactly what it costs and
what would have to change to make it safe.

---

## 2 · The choice is smaller than it looks

`measure.mjs` § 4 compares the two options' **screen markup**, caption excluded. **Nine of the
thirteen states are identical.** Both options show the count on Browse ▸ Songs / Albums / Artists
sorted *Most played*, on the artist page's *Songs*, on both tightest-row frames at 360, on the
big-number frame, on the Danish frame, and on the desktop Songs and Albums pages.

They differ in **four** places, and all four are the same question:

> **Does a list that is not ordered by plays show the number?**

1. `*-songs-added` — Browse ▸ Songs in *Recently added*
2. `*-album-page` — the album's tracklist, phone
3. `*-tight-tr-360` — the same tracklist at 360 dp
4. `*-album-desk` — the album's tracklist, desktop

That is worth putting to the owner as one question, not as two options with twelve states each.

---

## 3 · The figure — the brief's lean does not survive measurement, twice

The brief leans to **`214 plays` in the row's dim meta style**, at the row's right. The word and the
right-hand position are both right. The two words *dim* and *right* are not.

### 3a · `--ink-dim` fails contrast, and it is not close

`measure.mjs` § 1, computed from the shipped tokens over the composited surface (AA normal text
needs 4.5:1; the figure is 12.5–13 px, which is normal text):

| skin | surface | `--ink-dim` | `--ink-soft` |
|---|---|---:|---:|
| aurora | phone row on `--bg` | **4.13 FAIL** | 9.48 pass |
| midnight | phone row on `--bg` | **4.33 FAIL** | 10.14 pass |
| noir | phone row on `--bg` | 4.58 pass | 10.96 pass |
| daylight | phone row on `--bg` | 4.62 pass | 7.85 pass |
| aurora | desktop striped row | **3.96 FAIL** | 9.09 pass |
| midnight | desktop striped row | **4.13 FAIL** | 9.68 pass |
| noir | desktop striped row | **4.42 FAIL** | 10.57 pass |
| daylight | desktop striped row | **4.40 FAIL** | 7.47 pass |

So the figure is **`--ink-soft`**. `play-counts-aurora-fig-f1-dim.png` is the brief's lean drawn, so
the two can be compared with the eye as well as the number.

**A shipped fact that falls out of the same measurement, and is not this round's to fix:** the
desktop's existing *Length* and track-number cells are `--ink-dim` on that striped row and fail AA
in **all four skins**. The new column sitting one step brighter than the length next to it is
visible in the pictures and is, I think, correct — it is the column the list is sorted by — but if
Bárður would rather the whole dim tier were lifted, that is a separate piece of work and a bigger
one.

### 3b · At the row's right, the figure eats the song title

`.mu-tr`'s grid is `30px minmax(0,1fr) auto 46px` and `.mu-song` is a flex row. A figure placed in
`.ln` is `flex:none`; the **title column is the only thing that can give**. `measure.mjs` § 2, the
chipped row (*Slow Weather*, Remix + Bonus), px of title actually shown out of the 103 px it wants:

| | today | **F1** word, right | F2 glyph + number | **F3** meta line |
|---|---:|---:|---:|---:|
| 412 dp, English | 103 | 46 | 70 | **103** |
| 412 dp, **Danish** | 103 | **3** | — | **103** |
| 360 dp, English | 57 | **0** | — | **57** |

**At 360 dp F1 leaves the row with no title at all** — `play-counts-aurora-fig-f1-360.png` shows
`Remix` `Bonus` `12 plays` `5:12` `⋯` and not one word of the song's name, with the *Bonus* chip
clipped as well. **In Danish it does it at 412 dp**, the wide phone, with one character left
(`fig-f1-da.png`); `214 afspilninger` is 104 px where `214 plays` is 61.

So the brief's question 2 — *where does the count go in the fold order* — has an answer the brief
did not expect: **nothing folds.** There is no width-driven fold in this row. The chips fold at a
fixed two with `+N` (`ravilo-versions.js:9`), *Bonus* is `flex:none` and never folds
(`ravilo-editions.js:24`), and the figure would be `flex:none` too. The title absorbs all of it.

### 3c · F3 — in the meta line, where the row has one

`.mu-song` already carries *Artist — Album* in `.s`. Putting the figure there costs the title
**nothing**: 103 px of 103 at 412, 57 of 57 at 360, in English and in Danish — identical to today,
diffable against `today-songs-412.png` and `today-songs-360.png`, which are in the package for
exactly that reason.

**What F3 costs instead, honestly:** the album name's tail. At 412 the meta line goes from 1 of 6
cut to 5 of 6; row 1 reads `Lena Vík — Low Tide R… · 214 plays` where today it reads
`Lena Vík — Low Tide Radio`. That is the trade: **a truncated album name instead of a truncated
song title.** I think that is the right way round — the album is named on the card the row sits
under and on the page the row leads to; the song is named nowhere else.

`.mu-tr` (the album tracklist) has **no meta line**, so F3 does not exist there and F1 is the only
placement — which is § 5, and the strongest argument for option B.

**Two things that are not visible in the markup and that I got wrong first:**

- My first F3 put the figure at the end of `.s`'s plain text. `.s` ellipsizes, so **the count was
  what got cut** — `Lena Vík — Low Tide Radio · 214 p…`. Only the picture showed it. `.s` is now a
  flex row: the artist—album part gives way, the figure never does.
- On the artist page the chipped row's title *is* truncated (93 px) with F3 on. That is **not** the
  count: that page's rows sit in a narrower list (`.mu-dbody` padding plus `.mu-list`'s negative
  margin). `measure.mjs` removes the figures from the DOM and re-measures — **the titles do not
  move.** It is worth knowing before someone reads the picture and blames this round.

### 3d · F2, the glyph, drawn and not recommended

`fig-glyph.png` and `fig-tr-glyph.png`. It is the most compact (37 px against F1's 61) and the only
one that is language-free and column-alignable on a phone. Two reasons not to: a small filled
triangle beside a duration reads as a **control**, not a datum, and on the tracklist it lands beside
the lyrics mark and the length — three small marks in a row, visible in `fig-tr-glyph.png`. It also
still costs 33 px of the title where F3 costs none.

---

## 4 · The desktop

A right-aligned **Plays** column before the length, with the header carrying the word once so the
cells carry the bare number. The phone cannot do this — its rows have no header — which is why the
two surfaces differ on purpose.

- Column **84 px**, not 72. Measured: at 72 the Danish header `Afspilninger` (75 px of ink)
  overflowed 3 px leftwards into the chips column. It *looked* fine at 1280 because that cell is
  empty on the header row — but the row beneath it is not, and a narrower window closes the gap.
  At 84 both headers fit inside their own cell.
- A 0-play song leaves the cell **empty**, not `0`, the same rule as the phone.
- **The sort pill is drawn here and does not exist in the mockup today.** `ravilo-desktop.js`
  `P.songs` / `P.albums` / `P.artists` carry no sort control at all, so "sorted by *Most played*"
  has nowhere to be shown on the desktop. The brief's spec excerpt says the pill sits right of the
  page title with *Play all* after it, so that is what the frames draw, built from the desktop's own
  chip vocabulary rather than a new shape. **Information for you, not a defect** — but if the pill
  genuinely is not on the desktop yet, the desktop half of this work needs it first.

---

## 5 · What option A costs, drawn

A's extra reach is the album tracklist and the non-plays sorts. Four things the pictures show:

1. **The tracklist title loses width, and only on the rows that have a count.** 412 dp: *Slow
   Weather* 98 px of 103 — fine. 360 dp: *Harbour Static* and *Slow Weather* both cut, the latter to
   46 px (`a-tight-tr-360.png` against `b-tight-tr-360.png`, where nothing is cut).
2. **On the desktop album page, A's number has no label at all.** That tracklist has no header row
   today, so `214` and `12` sit bare beside `3:41` and `5:12` — `a-album-desk.png`. It reads as
   another duration or a disc number. Making A safe there means either giving the album page a
   header row it has never had, or putting the word in every cell.
3. **In a sort that is not by plays the column is noise**, by design: `a-songs-added.png` runs
   — · 1 play · 214 plays · 12 plays · 87 plays · —, three rows with and three without, in no
   pattern. That is the honest picture of what A buys and costs; `b-songs-added.png` is today.
4. **A does not change the cards.** Both options show card counts only while the list is sorted by
   plays, so states 2, 3 and 11 are identical — the brief already says so, and the comparison
   confirms it.

---

## 6 · The brief's questions, answered

1. **The figure** — `214 plays`, the word, in **`--ink-soft`**, and in the **meta line** on a
   `.mu-song` row rather than beside the length (§ 3). On `.mu-tr` and on the desktop, where there
   is no meta line, beside the length / in its own column. Glyph drawn and declined; the subtitle
   placement the brief offered as an alternative is the recommendation.
2. **The tightest phone row** — nothing folds; the title absorbs the whole figure, down to zero at
   360 dp. The lean "cut before *Bonus*, after the chips" describes an order the shipped row does
   not have. With F3 the question does not arise.
3. **Cards** — the lean holds exactly: `Artist · 226 plays` on the album card, `226 plays` in place
   of the album count on the artist card. One correction: a 0-play card falls back to **today's
   line** (the year / the album count), never `0 plays` and never an empty half-line. And the whole
   `.s` line lifts to `--ink-soft` while it carries a count, because lifting only the number inside
   a `--ink-dim` line makes a two-tone line — one rule, both systems.
4. **Big numbers** — the lean holds: `1,204` in English, `1.204` in Danish and Faroese, never
   `1.2k`. Grouping is **tabled in `data.js`, not `toLocaleString`** — Chromium has no Faroese
   locale and falls back to English silently.

---

## 7 · Where the brief's stand-in numbers do not add up, and what I did

**The album's six tracks.** The brief says *"214, 12, 0, 0, 3, 0 plays; track 3 is Slow Weather"*.
Three of its own facts cannot all hold at once:

- *Slow Weather* is **12** in the song list, and it is **track 3**;
- *Low Tide Radio* is **226**, in the albums list, on the album card, on the artist card and on the
  desktop Albums page;
- 214 + 12 = **226** exactly, so **a third played track breaks four other pictures to gain one.**

I kept the multiset, re-ordered so track 3 is *Slow Weather* at 12, and **dropped the 3-play
track**: 214 · — · 12 · — · — · —. The remaining four are invented titles, as the brief allows.

**This is yours to decide, not mine:** if you want a small count deep in a tracklist — and it is a
useful case, it is the only one that shows a mid-list figure — then *Low Tide Radio* becomes **229**
and Lena Vík becomes **229**, in four places. Say which and I will redraw; it is one number in
`data.js` and one render.

Two smaller ones, recorded and not acted on: the four artists claim 2 + 3 + 2 + 1 = 8 albums while
the Albums page lists 4 (no picture shows both); and *Kettle Song* (single, 1 play) is modelled as
homed under *Saltwork*, which is what makes Saltwork's 1 and Ása & the Gulls' 1 agree with the
4-album list.

**One shipped rule the brief did not have:** *Bonus* is drawn on a song's row **everywhere except
its own album page** (`ravilo-music.js` `trRow` calls `chips`, not `chipsB`). So the brief's
"tightest row — title + chip + *Bonus* + lyrics mark + length + ⋯" is two different rows in the
shipped code: `.mu-tr` has the lyrics mark and no *Bonus*, `.mu-song` has *Bonus* and no lyrics
mark. I drew both (states 7a and 7b) **and** the brief's combined row as a stress frame
(`stress-combined-360.png`), labelled as not reachable today — it loses its title entirely.

---

## 8 · Strings

New, English source. The Danish pair is the brief's own stand-in. Shipped strings win and are quoted
from `ravilo-i18n.js` unchanged (`music.sort_played` is already *Most played* / *Mest afspillet* /
*Mest spælt*).

| key | English | Danish | Faroese (draft) |
|---|---|---|---|
| `music.plays_n` | `{n} plays` | `{n} afspilninger` | `{n} spæl` |
| `music.plays_one` | `1 play` | `1 afspilning` | `1 spæl` |
| `music.plays_col` (desktop header) | `Plays` | `Afspilninger` | `Spæl` |

**The Faroese is a draft and I am not confident in it.** `spæl` as a count-noun for *plays* is
terse and fits the column; the natural alternative is `spælt {n} ferðir` ("played {n} times"), which
is ~40 px longer and would lead the meta line with a verb. Worth one line from someone who speaks
it before it ships. No Faroese frame is in this round — the brief asked for Danish — but the Danish
frame is the long-string test and F3 holds it.

---

## 9 · What broke, and what I saw only in the pictures

**Mine, found and fixed before the final render:**

1. The bottom-nav pill painted over *Listen* while *Browse* was lit. A `%` inside `translateX()`
   resolves against the **element's own width**, not the parent's. Now computed in px.
2. F3's first draft let the **count** be the thing that ellipsized (§ 3c).
3. The cast button was a blank grey circle: the phone surface loads `ravilo-mobile-player.css`
   (that is where `.rc-ic` lives) and I had not linked it.
4. The Danish desktop header overflowed its column by 3 px at 72 (§ 4).

**The round's findings, all four only visible in a picture:**

5. F1 erases the chipped row's title at 360 dp, and at 412 dp in Danish (§ 3b).
6. Option A's desktop album-page number has no header over it (§ 5.2).
7. The glyph reads as a control (§ 3d).
8. Option A in a non-plays sort is visibly patternless (§ 5.3).

**Shipped, seen in passing, none of them this round's to fix:**

9. **In noir, a playing `.mu-song` row is indistinguishable from the others.**
   `[data-skin="noir"] .mu-song.on .t { color: var(--ink) }` is the same colour as a row that is not
   playing, and `.mu-song` has no equaliser bars. `noir-a-songs-played.png`: *Harbour Static* is
   playing and nothing says so. `.mu-tr` keeps its bars, so the album page is fine
   (`noir-a-album-page.png`).
10. On the desktop Songs page the striping starts on row 2: `.hd` is `.trk`'s first child and
    `:nth-child(odd)` counts it.
11. The album/artist detail layer (`.detail`, z-index 70) covers the bottom nav (z-index 46), while
    `ravilo-music.js` has a bnav click handler that assumes the bar is reachable from a detail page.

**Nothing was dropped from this round's inputs** — the brief carried no `STATUS.md`, nothing under
`specs/research-reports/`, nothing under `scripts/`, and no phase number or task id to be drawn.

---

## 10 · What is still open, for you

1. **The choice**, as one question: *does a list that is not ordered by plays show the number?*
   (§ 2). My answer is no — option B.
2. **The album's arithmetic** (§ 7): keep 226 and a two-count tracklist, or make it 229 and get a
   3-play deep cut. One number, one render.
3. **The desktop sort pill** (§ 4): it is in the spec excerpt and not in the mockup. If it is not
   shipped either, the desktop half needs it before a Plays column means anything.
4. **The Faroese string** (§ 8).
5. **`--ink-dim` fails AA on the desktop striped row in all four skins** (§ 3a) — a shipped
   condition this round only measured. Separate work if you want it.

---

## Canvas notes

- `round.css` is fenced: the new rules above, the canvas-only block below, and the canvas block is
  never promoted. It carries the self-hosted `@font-face` set (`design/app/fonts/`), undoes the
  phone CSS's single-screen `html,body{height:100%;overflow:hidden}`, and adds `.phone.w360` because
  the shipped bezel is Pixel 9 412×915 only.
- **`backdrop-filter` is flattened on `.mside` and `.gl`.** It is production CSS on the desktop
  sidebar and the toolbar pills; it breaks the screenshot render. The live window keeps its glass.
- No network reference anywhere in the round: `scripts/render-design.sh` runs with `--network none`
  and the run is green.
- Every SVG `id` is minted from a counter — a document with many frames hides most of them, and
  Chromium will not resolve a paint server defined inside a `display:none` subtree.
- Covers are the **wordmark fallback** throughout: no cover art, no real cover, invented titles only.
