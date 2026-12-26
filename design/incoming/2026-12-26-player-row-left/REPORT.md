# The new player's TV row: what goes left of ▶

A product design round on the TV at 1920 × 1080, aurora skin, with the white focus face. It reuses the calm second
pass's kit (`pd-kit.js`, `pd-round.css`, `pd-data.js`, copied in; what this round adds is marked ROW-LEFT) and its
invented stand-ins: *Nordvest* S3 E1 *Heimferð* at 18:42 of 52:10, and *Cannery Lights* (2019) at 41:12 of 1:52:00.
The clock reads 21:14. `pr-round.css` holds this round's own rules, and `frames.html` builds every frame.
`measure.mjs` measured the numbers below from the DOM.

**The question.** The owner says the left of ▶ "feels pretty empty". `tv-today-1-episode` and `tv-today-3-film`
show the row as FR-2 has it today.

## Recommendation: A, the row starts at the left gutter

A is the only option that fixes the film. That's the emptiest case, and it decides this round. Two buttons cover
the left 470 px, and nothing on the row is pushed to the far side. ▶ sits under the logo, the episode line, the
position and the bar's left end, so the whole chrome reads from one edge. The order and the keys are exactly
FR-3's: ▶, Audio & Subs, Episodes, Next, Speakers. Only where the row stands changes. The busiest row, with
Speakers, ends at x ≈ 1076, so it never crowds anything. A adds no new control and no new string.

**What A costs.** ▶ is no longer in the middle of the screen. The row's right half is empty now, not its left. That
side already has a job, though: above it are `−33:28 · Ends at`, Skip Intro and the Next-up card (`tv-A-6`: the
card and the row don't meet). The paused hint *Back · Hide controls* moves to the row's right end (`tv-A-5`).

**Second choice: D.** D changes no keys at all. B adds a control and leaves the film as empty as today. C breaks
the two-press promise.

## Frames → option → focus

| Frame | Option | State | Focus |
|---|---|---|---|
| `tv-today-1-episode`, `tv-today-3-film` | FR-2 today | episode, film | ▶ |
| `tv-A-1-episode` … `tv-A-5-paused` | **A** | 1 episode · 2 the same · 3 film · 4 Speakers · 5 paused | ▶ · Audio & Subs · ▶ · ▶ · ▶ |
| `tv-A-6-next-up` | **A** | Next-up card up over the row | the card's *Play in 4s* (it holds the keys) |
| `tv-A-7-episode-row`, `tv-A-7b-episode-row-next` | **A** | episode row open (Down from the bar), header *Season 3* alone | E1 (now playing) · E2 |
| `tv-B-1-episode` … `tv-B-5-paused` | B | the five states | as A |
| `tv-B-2b-previous` | B | episode | Previous |
| `tv-C-1-episode` … `tv-C-5-paused` | C | the five states | as A |
| `tv-C-2b-plus30` | C | episode, the first Right from ▶ | +30 |
| `tv-D-1-episode` … `tv-D-5-paused` | D | the five states | as A |

PNG names are `row-left-<frame>.png`.

## The options

**A. The row starts at the left gutter.** ▶ · Audio & Subs · Episodes · Next (· Speakers), from x = 104.
- From ▶ to Audio & Subs is **2 presses** (Right, OK).
- The film frame is ▶ and Audio & Subs, side by side, under the title.

**B. ▶ stays centred and the row splits around it.** On the left: Previous · Episodes, against the left gutter.
On the right: Audio & Subs · Next (· Speakers), against the right gutter.
- From ▶ to Audio & Subs is **2 presses**. Right from ▶ lands on Audio & Subs.
- **The film is still empty on the left.** Episodes and Previous show only for an episode, so `tv-B-3-film` looks
  the same as `tv-today-3-film`. B doesn't fix the case that decides this round.
- B adds a control and a string: **Previous** (`player.previous`, *Previous / Forrige / Undanfarni*; da and fo are
  the shipped `mac.dock.previous`). S3 E1's previous episode is the last of season 2, so Previous has to cross
  seasons.
- The order changes. Left from ▶ is now Episodes, and FR-3's single run Left to Right becomes two runs.
- The paused hint moves to the middle of the times line (`tv-B-5`), because both ends of the row hold buttons.

**C. −10 ▶ +30, centred, with the rest on the right.**
- **This fails the two-press rule.** From ▶ to Audio & Subs is **3 presses** (Right to +30, Right, OK;
  `tv-C-2b`).
- The left still looks empty. −10 sits beside ▶, and the 700 px to its left hold nothing (`tv-C-1`, `tv-C-3`).
- **With Speakers, ▶ can't stay centred.** The right side is wider than half the row, so ▶ moves 164 px left
  (`tv-C-4`, x = 796).
- **Do the jump buttons earn their stops on a remote? No.** Left and Right on the bar already jump −10 s / +30 s,
  with the scrub picture (FR-3), and the bar is one Up from ▶. On a remote, each button is an extra stop between ▶
  and everything on the right. They earn nothing the bar doesn't already give. On the phone and the desktop a tap
  goes straight to them, and that's why they're right there.

**D (mine). ▶ stays centred, and the times come into the row.** Left of ▶, the row shows `18:42 / 52:10` and, under
it, `−33:28 · Ends at 21:48`. The line under the bar is gone.
- From ▶ to Audio & Subs is **2 presses**. Nothing new takes focus, so every key does what FR-3 says today.
- The left is filled in every state, the film included (`tv-D-3`). The chrome is one line shorter.
- What D costs:
  - The left is text while the right is buttons, so the row is level in weight but not in kind.
  - The position no longer sits under the bar's left end.
  - With Speakers, ▶ moves 73 px left (`tv-D-4`, x = 887). Today's row has the same right side, so it can't keep ▶
    centred with Speakers either. FR-2 doesn't say what gives way.
  - With the bar in focus, the `◀ −10 s · +30 s ▶` key hint lived in the middle of the times line. D has to give it
    a new home, and that state isn't drawn here.
  - The paused hint sits beside the times (`tv-D-5`).

## The FR-2 lines each option would amend

FR-2 today: *"The row: ▶/❚❚ centred, then on its right Audio & Subs · Episodes · Next, each by name with its glyph,
then Speakers last … No −10 / +30 buttons on the TV."*

- **A.**
  - FR-2's row line becomes: *"▶/❚❚ at the row's left end, in line with the title and the bar's left end, then
    Audio & Subs · Episodes · Next …, then Speakers last."*
  - FR-6: the hint moves from "the row's left end" to **"the row's right end"**.
  - FR-3 is unchanged.
- **B.**
  - FR-2's row line is rewritten for the split, and FR-2 gains a new *Previous* bullet (an episode with one before
    it, across seasons).
  - FR-3's order becomes "Previous, Episodes, ▶, Audio & Subs, Next, Speakers".
  - FR-6's hint moves to the middle of the times line.
  - FR-11/FR-12 rows for the new string.
- **C.**
  - FR-2's "No −10 / +30 buttons on the TV" is deleted, and the row line is rewritten.
  - FR-3's "From ▶, Audio & Subs is Right, OK" becomes **Right, Right, OK**. That breaks the round's promise.
- **D.**
  - FR-2's bar bullet ("Under its left end: the position. Under its right end: `−{left} · Ends at`") becomes:
    *"Left of ▶, on the row: the position over the length, and under it `−{left} · Ends at {HH:MM}`."*
  - FR-3's bar-focus hint needs a new place.
  - FR-6's hint moves beside the times.
  - FR-3's keys are unchanged.

## The episode row (FR-13)

`tv-A-7` and `tv-A-7b` draw the shipped row (`PlayerScreen.kt` `EpisodeRail`) at 2 px a dp. The header is the
season label alone, **Season 3**. `player.rail_hint` is not drawn and nothing takes its place. Per FR-13 the header
keeps its height. The brief's example said *Season 2*, but the stand-in episode is in season 3. The pictures showed
three things about the shipped row that this round doesn't change. They are open below.

## Open, for Bárður

1. **The episode row's focus is the shipped ring, not FR-4's white face.**
   - The focus ring is 2 dp `#8e82ff`. The playing card's resting ring is the accent, `#7b6ef0`. On aurora they're
     almost the same colour (magnified in `tv-A-7b`), so the only sign of focus is the 5 % growth.
   - FR-4 says *"no ring … anywhere in the new chrome or its panels"*. Whether that reaches the row it opens is
     your call. I didn't restyle it.
2. **The focused first card leaves the gutter.** It grows 5 % from its centre, which puts its left edge at x = 86,
   10 px past the gutter (`tv-A-7`). This is shipped behaviour, and it breaks the round's "nothing focused leaves
   the gutter".
3. **The episode row's length line is 40 % white**, about 3.6:1 on the row's near-black, under 4.5:1. Also shipped.
4. **Ravilo-wide: a centred ▶ plus Speakers doesn't fit** (today, C, D). If anything other than A is picked, FR-2
   needs to say what gives way.

## Measured from the DOM (`measure.mjs`)

| | Smallest text | Smallest target | ▶ centre x | From ▶ to Audio & Subs | Focused controls inside the 96 px gutter |
|---|---|---|---|---|---|
| A | 24 px | ▶ 88 × 88 | 148 | 2 | yes |
| B | 24 px | ▶ 88 × 88 | 960 | 2 | yes |
| C | 20 px (the −10 / +30 amounts) | −10 64 × 64 | 960 (796 with Speakers) | **3** | yes |
| D | 24 px | ▶ 88 × 88 | 960 (887 with Speakers) | 2 | yes |
| Episode row | 18 px (*NOW PLAYING*, shipped 9 sp) | a card 400 × 305 | — | — | **no**: the first card at 86 px (open point 2) |

The smallest TV text, 20 px, matches the calm round's floor. The ±10 / +30 amounts were 17 px in the first render
and were raised to 20 px.

**Contrast is not re-measured.** Every face and ink in this round is a token the calm second pass measured (its
`REPORT.md` § Contrast: text ≥ 5.17:1 over white video, focus face ≥ 3.67:1). This round moves things; it doesn't
repaint them. D's `/ 52:10` is the same `--ink-soft` as `−33:28` and sits lower on the same scrim, where the scrim
is darker.

**Motion.** No new motion. Every option uses FR-8's focus (150 ms) and glyph (120 ms), and the same reduced
variants.

**Names.** On the TV, ▶ / pause is still the only control without a word. In C, −10 and +30 are
`player.skip_back_10` / `player.skip_forward_30`, shipped: *Back 10 seconds / Tilbage 10 sekunder / Aftur 10
sekund*, *Forward 30 seconds / Frem 30 sekunder / Fram 30 sekund*.

**New strings.** B has one, `player.previous`. A, C and D have none.

## What I saw only in the PNGs, and fixed

- B's paused hint was jammed against *Previous*. It moved to the times line.
- C's Speakers row ran under +30 and ▶. ▶ now gives way to the left, and the frame says so.
- ▶ sat 13 px off centre once the right side got its gap. The left side got the same gap.
- The focused +30 had no white face, because my resting fill outranked it.
- The episode row's rings were painted under the stills. They now sit over them.

## Not in this round

There are no phone or desktop frames, because the brief is TV only. I didn't touch the title-page round (the other
round drawn today), which another run is drawing in its own folder. Nothing under `specs/`, `scripts/` or
`STATUS.md` came in with the brief, and nothing was dropped.
