# Where a TV film's sound goes to a speaker — round report

Surface: the Ravilo Android TV player, 1920 × 1080, D-pad only. Both options drawn through every
state the brief names. Product design round; it lands under `design/incoming/`.

**Round 2 (2026-12-14).** The owner rewrote FR-7 and FR-2 while round 1 was being drawn, and Bárður
sent the changes back as a revision brief. What that changed is in *The revision* below; everything
else in this report describes the round as it now stands.

- **33 PNGs**, rendered with `scripts/render-design.sh` in Docker, **every one looked at magnified,
  one at a time**, before this was written.
- The round carries **no CSP meta** and needs none: `render-design.sh` answers `ravilo.css`'s and
  `ravilo-player.css`'s Google Fonts `@import` from `design/app/fonts/` itself (DEB-2922). Every
  render completed with no off-host request.
- `frames.html` **links** `../../ravilo/ravilo.css`, `../../ravilo/ravilo-player.css` and
  `../../flags.css`. Nothing is copied, so every token, radius, weight and easing in the pictures is
  the production one.
- Nothing in the round's inputs was a file that never lands under `design/`. Nothing was dropped.

## The revision (Bárður, 2026-12-14)

| Asked | Done |
|---|---|
| **State 8 redrawn: pause and ask** (FR-7, `de076398e`) | `tv-sound-shared-08-drop.png`, plus Danish and Faroese. The old `tv-sound-a-08-drop.png` is **deleted**, not kept beside it. |
| **State 8b: the moment after *Play on the TV*, and how much gap the in-question retry leaves** | Both 8b frames redrawn and the gap measured in their bands — see below. |
| ***Rói*, not *Jógvan*; the busy reason is an app** | `S.OTHER = 'Rói'` in `sound-data.js`; the busy row reads *Busy · Spotify*. |
| **Shipped `cast.connecting` and `group.needs_phone` everywhere; add the question's three strings; drop `tv.speaker_stopped`** | Done, and the whole table re-pointed at FR-14 — see *Strings*. |

**The question is option-independent, so it is drawn once.** It is a player card, not a panel: under
both A and B the speaker drops, the film pauses, and the same question appears. The file is named
`shared-08-drop` rather than `a-08-drop` for that reason. **The 8b frames are where A and B still
differ**, and they carry the comparison.

### How much of the A-vs-B gap the rewrite leaves

Round 1's case for A rested on the drop, so this is the honest accounting rather than a restatement:

- **Gone:** the *first* retry. The question itself carries *Try Stue again*, so under both options
  the viewer who wants the room back right now is one press away. That part of round 1's argument
  does not survive and is not repeated.
- **Left:** every retry **after the question has closed** — the viewer who picked *Play on the TV*,
  watched two minutes, and then wants the room back. A: one press on a button that never moved.
  B: eight, through a control named after which audio track plays.
- **And the rewrite makes that the ordinary path rather than the rare one.** FR-7's Back closes the
  question, leaves the film paused with the sound on the TV, and offers **no** retry. So a viewer who
  dismisses the question — the most ordinary thing to do with a question — lands in exactly the state
  where B has no Speakers button and nothing inside the question to go back to.

**The recommendation is unchanged: Option A.** It is a narrower margin than round 1 claimed, and the
report says so rather than leaving the old sentence standing.

## The recommendation

**Option A.** The two differ in cost almost everywhere and in behaviour in one place, above.

Counted rather than asserted: two presses to a room against eight; *This TV* as the first row of the
panel you just used against two levels inside *Audio & Subs*; a room that left coming back into the
list against being reachable only through a row called *add*.

B's one real advantage is honest and is in the pictures: its panel is five rows and fits the shipped
`.pl-cols` without change, where A's group state needs a taller list.

## The drop question, as drawn

- **Over the player's own paused dim** (`rgba(4,5,9,.5)`), not a scrim of its own. The film is paused,
  not failed, and `.pl-fail`'s 86 % would hide the frame it stopped at. **How much of that frame a
  viewer sees is the scene's business, not the design's** — the stand-in still is a dark one and at 1×
  it reads as nearly black. The question carries its own contrast and does not depend on it.
- **Centred.** FR-7: *nothing plays until the viewer chooses*. This player's bottom-right corner is
  where it puts what a viewer may ignore — Next Up, the track picker, *Skip Intro* — so a question
  that stops everything cannot live there.
- **The pause glyph is suppressed while the question is up.** Both are centred, both say the same
  thing, and on a 1920 stage they would overlap outright.
- **Only the retry carries the speaker glyph**, deliberately: at three metres it is what tells the two
  choices apart before either is read.
- Built from `.pl-fail .pf-h`'s title face at 46 px, `.pl-nu-btn` / `.pl-nu-btn.primary` and
  `.focused`'s own plate and lift. No new focus treatment, no new face, no new radius.

**One thing the frame cannot say, and it needs an answer.** FR-7 gives Back two effects — it closes
the question **and** moves the sound to *This TV*. A viewer pressing Back to dismiss a question has no
way to know the second one happened. FR-14 has three strings for this state and a fourth would be
minting, so it is raised here rather than drawn: either Back's consequence wants a line, or FR-7 wants
Back to leave the choice open and the sound where it was.

## Strings

**Eleven of the twenty-one ship today**, Danish and Faroese included. Of the rest, **eight are now in
the spec** — FR-14 in `de076398e`, drawn verbatim — and **two are still this round's drafts**.

- The spec settled round 1's drafts under `sound.*` names and **reworded two of the Danish ones**
  (`Dette TV`, `TV'et`). The frames carry FR-14's wording, not round 1's.
- **Two of round 1's drafts are gone rather than reworded.** `tv.speaker_stopped`
  (*… sound is back on the TV*) described the drop the owner overruled and nothing shows that
  sentence any more; and the brief's *Open Ravilo on an Android phone at home…* was a second way of
  saying the shipped `group.needs_phone`, which FR-14 now names as reused.
- **The two still outstanding**, neither of which FR-14 has a key for: *Sound plays on* (the section
  label over A's choice list, and the row label in B's picker) and *{n} speakers found* (B's crumb
  count). Both want a native speaker, and both want a decision about whether they are worth a key.

`tv-sound-strings.png` is the whole table with each row's provenance.

## What the round found that the brief did not ask for

Round 1's findings #2, #4, #5, #6 and #7 are **settled in the spec** (`de076398e`) and are not
repeated here. What remains:

**1. Option B's premise is wrong in the shipped code, in two ways.** `TrackPicker`'s `extraRow`
exists — but it sits at the foot of the **Subtitles** list, not the audio list, and **on a TV it is
passed `null`**. `PlayerScreen.kt:1021`: *"the Subtitle size row sits at the foot of the Subtitles
list on a handset and on a desktop, never on a TV."* B is drawn in full and is drawable; it is just
not reuse. It is a new row **and** a second picker level, so B's Kotlin is larger than A's, not
smaller — the opposite of what the brief assumed.

**2. The TV Speakers panel had never been drawn.** `tv.speakers`, `tv.speakers_muted` and
`tv.speakers_keys` exist only as i18n strings; nothing under `design/` or `ravilo-ui/` draws a
speakers panel on a TV, for music or anything else. This round defines its shape, and music mode
should follow it rather than the two diverging.

**3. The transport button's shipped words are "Audio & Subs", not "Audio & Subtitles".**
`player.audio_subs` says the former; `design/ravilo/ravilo-player.js` draws the latter. The shipped
string wins (SKILL-house.md) and that is what the pictures carry. Reported, not fixed.

**4. Rói cannot be drawn, and that is a finding rather than an omission.** The brief names him as the
other household member "only in a busy reason" — but the busy reason is the shipped
`cast.busy_with` = *Busy · {app}*, and a Cast device reports the **app** holding it, never who
started it. The spec settled the key; the consequence is that the household member is unreachable
from this screen. He is in `sound-data.js` as the brief names him and appears in no frame.

**5. A spec gap the state list exposed, still open: the panel opened while the TV is still finding
speakers.** FR-1 says what the list holds, not what it holds in the first second. Not drawn, because
there is nothing to draw it from. (FR-1 now covers speakers found *while the panel is open* — this is
the second before that, when the list is empty.)

**6. A QA line rather than a redraw.** The question is the only state with two choices side by side,
so it is the only one where a translation can break the **layout** rather than merely wrap. Faroese
is the wider pair and holds inside the 1400 px it is given. A fourth language that pushes past it
wraps to two stacked buttons, which the D-pad reads as up/down instead of left/right.

## The three reference-CSS defects — fixed at source

Bárður confirmed (2026-12-14) that `.pl-cols`, `.pl-back .chev` and `.pl-more` exist only in
`design/ravilo/ravilo-player.css`, the design reference, and that no Kotlin or shipped CSS carries
them. All three are **fixed there in the same commit as this round**, and the round's own sheet no
longer patches them:

1. **`.pl-cols` clipped its own focus ring.** `overflow-y: auto` makes the X axis `auto` too, and
   `.pl-opt.focused` draws `translateX(2px)` plus a 3 px outer box-shadow — so the focused row's ring
   was cut flat 5 px short on the right and 1 px on the left, in the **track picker** as well as this
   panel. On a D-pad that is the difference between "this row is the target" and "something is wrong
   with this row".
2. **`.pl-back .chev svg`** — an inline SVG that nothing anywhere sized. 300 × 150 px by default.
3. **`.pl-more svg`** — same, because R195's own chevron is a text glyph so nothing ever sized one.

`ravilo-player.css` is named by neither `check-mobile-css.sh` nor `check-css-scoping.sh`. Invariant 6
would want a fence line for a hand-authored fix in a design-managed file; **I do not write
`scripts/`**, so whether these three get one is Bárður's or Sjúrður's call, not mine. Nothing can
copy over them any more — the sync that made that invariant necessary is retired — so the risk it
guards against is gone for this file.

## Two product lines that are not canvas workarounds

- **The panel's list is 820 px, not the shipped 640.** A's group state — the choice list, a master
  Volume, two rooms, the delay and *Add a speaker…* — is about 740 px, and at 640 the last rows fall
  out of the panel's own picture. 820 is what the bottom-right anchor allows on a 1080 screen.
- **The dimming stops at the control.** `.spk-row.off` and `.pl-opt.off` fade to .46, and
  `--ink-dim` under that fade is about 2:1 against the panel — at 4× it is grey on grey and at three
  metres it is not there at all. The owner's shown-and-disabled rule is only worth something if the
  **reason** can be read, so the plus, the label and the room name carry the fade and the reason does
  not.

## Canvas overrides, named so nobody reads one as a decision

Scoped to `.snd-stage`, never promoted:

- **`backdrop-filter: none`** — it breaks the render. **The panel's stand-in is opaque, not "the
  shipped alpha minus the blur"**: the blur is what makes the chrome behind it a smear, and at the
  shipped 94 % the focused white *Audio & Subs* plate reads straight through. The live player keeps
  its glass.
- **`animation: none`** — `plspin`, `epbob` and `plflash` are infinite or forward-filling. The
  buffering spinner is drawn frozen at a fixed rotation.
- `.pl-opt .tick` nudged 1 px; it centres its ✓ with `font-size: 15px` on a 26 px circle.
- The "film" is a CSS gradient. **No artwork file, no capture, nothing from the library.**

## States drawn, and states skipped

Drawn: all eleven the brief names, under each option where it applies; the Speakers button's two
state-11 variants side by side; **aurora, midnight and noir**; **Danish and Faroese** on the choice,
the longest disabled reason, the longest transient line **and the new question**; and the strings,
flat.

Four states do not depend on the option — connecting, the volume keys, the start fallback and now the
drop question — and are drawn once, named `shared-`.

Skipped, each named rather than quietly omitted:

- **Empty — no speaker found.** Under both options nothing is added to the chrome, so the empty state
  *is* the shipped transport: `tv-sound-b-01-entry.png` is that picture.
- **Loading — the panel opened while the TV is still finding speakers.** Finding #5 above.
- **Offline / lost connection.** FR-7's drop is this state, and it is drawn.
- **Phone, desktop, web, receiver, Tizen.** The brief scopes the round to the TV player.

## Still open — the owner's

1. **A or B.** Recommendation: **A**, on a narrower margin than round 1 claimed.
2. **The state-11 indicator.** Settled in the spec from round 1 — the button keeps its name and adds
   the place — so this is no longer an open row. Both variants stay drawn for the comparison.
3. **"+0 ms" or "Auto".** Settled: **+0 ms**.
4. **New, from this round: what Back does after the drop question.** Its second effect — moving the
   sound to *This TV* — is invisible, and the state has no string left to say it with.

## The defects the look-at-every-PNG pass caught

**Round 2.** (1) The new question's band claimed the paused frame behind it stays visible; **the
picture showed it reading as nearly black**, so the claim is now about contrast rather than the
scene. (2) Four band notes still argued for findings the spec had since settled — a round that
re-renders after a spec change has to re-read its own prose, not just its pictures. (3) The strings
preamble still described a row that had been deleted and did not explain the new `spec` badge.
(4) The Danish and Faroese frames still called FR-14's wording "this round's draft".

**Round 1**, kept because it is the pass that keeps paying: ten frames rendered with no panel in them
at all (`.pl-picker` ships at `opacity: 0`); the flat fill let the transport read through the panel;
the disabled reasons were invisible at 4×; the focus ring was clipped on three sides (a shipped
defect, now fixed at source); every panel-open frame drew two focused things at once; the picker
crumb collapsed to one run; the busy row was undimmed in B's picker; a stray empty tick circle on a
navigation row; and the key rail drew ◀ where its own sentence said "two Rights". Plus, before the
first render: the round's new glyphs carried no `fill`/`stroke` attributes and would have painted as
solid black in the two places the shipped CSS sizes but does not paint.

## Files

| | |
|---|---|
| `frames.html` | every frame; the element id is the PNG name |
| `sound-data.js` | every number and every string, with each string's provenance |
| `sound-kit.js` | the markup, copied from the source it names at the top |
| `tv-speaker-sound.css` | the canvas, the canvas overrides, and the five new product classes |
| `Sound on a Speaker - Directions.html` | the directions doc |
| `png/` | 33 PNGs, `tv-sound-<option>-<state>.png` |

Re-render with:

```sh
scripts/render-design.sh --html design/incoming/2026-12-14-tv-film-sound-on-a-speaker/frames.html \
  --viewport 1920x1240 --all .snd-frame
```
