# Where a TV film's sound goes to a speaker — round report

Surface: the Ravilo Android TV player, 1920 × 1080, D-pad only. Both options drawn through every
state the brief names. Product design round; it lands under `design/incoming/`.

- **31 PNGs**, rendered with `scripts/render-design.sh` in Docker, **every one looked at magnified,
  one at a time**, before this was written. Nine defects came out of that pass and are listed at the
  end; five of them no fence could have seen.
- The round carries **no CSP meta** and needs none: `render-design.sh` answers `ravilo.css`'s and
  `ravilo-player.css`'s Google Fonts `@import` from `design/app/fonts/` itself (DEB-2922). Every
  render completed with no off-host request.
- `frames.html` **links** `../../ravilo/ravilo.css`, `../../ravilo/ravilo-player.css` and
  `../../flags.css`. Nothing is copied, so every token, radius, weight and easing in the pictures is
  the production one.
- Nothing in the round's inputs was a file that never lands under `design/`. Nothing was dropped.

## The recommendation

**Option A**, and it is not close. The two differ in cost almost everywhere and in *behaviour* in
exactly one place — and that place is a state FR-7 guarantees will happen.

When the speaker drops, the sound goes back to the TV. Under A the button is still on the screen,
reading *Speakers* again: trying the room once more is one press from where the viewer already was.
Under B the button is gone — B only shows it while the sound is on a speaker — so the viewer who was
using that control five seconds ago finds it missing, and getting back to *Stue* is eight presses
through a control named after which audio *track* plays. Compare `tv-sound-a-08b-after-drop.png` with
`tv-sound-b-08b-after-drop.png`; they are the same moment.

Everything else is cost, counted rather than asserted: two presses to a room against eight;
*This TV* as the first row of the panel you just used against two levels inside *Audio & Subs*; a
room that left coming back into the list against being reachable only through a row called *add*.

B's one real advantage is honest and is in the pictures: its panel is five rows and fits the shipped
`.pl-cols` without change, where A's group state needs a taller list.

## What the round found that the brief did not ask for

**1. Option B's premise is wrong in the shipped code, in two ways.** The brief says "the picker
already has an extra-row slot under the audio list; the subtitle-size row uses it today". The
`extraRow` parameter does exist on `TrackPicker` — but

- it sits at the foot of the **Subtitles** list, not the audio list; and
- **on a TV it is passed `null`.** `PlayerScreen.kt:1021` says so in its own comment: *"the Subtitle
  size row sits at the foot of the Subtitles list on a handset and on a desktop, **never on a TV**"*,
  and `subtitleSizeRowShown` is `pickerTab == 1 && pickerLevel == 0 && (handset || desktop)`.

That does not make B undrawable and it is drawn in full. It does mean B is **not** reuse of an
existing TV slot: it is the first row that slot has ever held on a TV, plus a second picker level,
so B's Kotlin is larger than A's rather than smaller.

**2. The shipped key hint cannot answer for the choice state.** `tv.speakers_keys` promises
*Left and right: volume · OK: mute*. In the state where nothing is on a speaker yet, Left and Right
change nothing and OK has to **choose**. And FR-9 gives Left/Right to the delay, which is the
panel's volume gesture, so that row needs its own line too — the brief says as much. Two new keys
are drafted (`tv.speakers_keys_pick`, `tv.speakers_keys_delay`), in all three languages.

**3. Two of the brief's new strings already ship, translated.** Mint neither:

- *Open Ravilo on an Android phone at home to add a speaker* is **`group.needs_phone`**, which has
  shipped Danish and Faroese. Both wordings are drawn in the strings frame; the pictures use the
  shipped one.
- *Connecting to {speaker}…* is **`cast.connecting`**, character for character.

**4. The transport button's shipped words are "Audio & Subs", not "Audio & Subtitles".**
`player.audio_subs` in `i18n/*.json` says *Audio & Subs*; `design/ravilo/ravilo-player.js` draws
*Audio & Subtitles*. The shipped string wins (SKILL-house.md) and that is what the pictures carry.
A design-mirror disagreement, reported rather than fixed.

**5. FR-8 needs a new element, and a decision the spec does not make.** The TV player has **no
volume readout of any kind** today, because on a TV the platform draws its own. Once the sound is on
a speaker, the platform's overlay is the wrong number for the wrong output. So this round adds one
(`.pl-tvvol`, top-right where Android TV's own overlay sits, naming the room) — and **it only works
if the app consumes the volume keys**. If it does not, Android TV draws its overlay for the TV's
output on top of ours and the viewer gets two bars and two numbers, one of them meaningless. FR-8
does not say. Worth a line in the spec.

**6. The TV Speakers panel has never been drawn.** `tv.speakers`, `tv.speakers_muted` and
`tv.speakers_keys` exist only as i18n strings; nothing under `design/` or `ravilo-ui/` draws a
speakers panel on a TV, for music or anything else. So this round does not extend a music-mode panel
— **it defines the panel's shape, and music mode should follow it** rather than the two diverging.

**7. `cast.busy_with` may be the wrong key for FR-1's busy reason.** It is *Busy · {app}*, and a
Cast device reports the **app** that holds it — *Spotify*, *YouTube Music* — not who started it. The
brief's stand-in is "Jógvan's music", a household member's media. Either the TV cannot learn that and
the busy reason can never name a person, or FR-1 wants a different sentence. Drawn as the brief asks;
raised as a question. The Faroese frame shows the consequence plainly: *Upptikið · Jógvan's music*,
an English possessive inside a Faroese line.

**8. English `group.left` is ambiguous in this panel specifically, and only the picture shows it.**
`tv-sound-a-10-room-left.png` has *Gæsteværelse left* three rows above *Left and right: volume*. The
shipped Danish and Faroese are unambiguous (*forlod gruppen*, *fór úr bólkinum*); only English reads
as a direction. Its other surface is a phone, which has no key hint, so this is a TV-only collision.
Worth an English rewording — *Gæsteværelse has gone* — but it is a shipped string and the call is
Bárður's, not mine.

**9. A shipped defect, in today's track picker as well as in this panel.** `.pl-cols` sets
`overflow-y: auto`, which makes the X axis `auto` too; `.pl-opt.focused` draws `translateX(2px)` plus
a 3 px outer box-shadow. **The focused row's focus ring is clipped flat 5 px short on the right and
1 px on the left.** On a D-pad that is the difference between "this row is the target" and "something
is wrong with this row", and it is in the shipped picker today. The round's own sheet gives the ring
room; the production fix is not mine to make.

**10. Two mockup defects in `ravilo-player.css`.** `.pl-back .chev` holds an inline SVG and nothing
anywhere sizes it; `.pl-more` likewise, because R195's own chevron is a text glyph. An inline SVG
with no width defaults to **300 × 150 px**. Patched inside the round's stage, named here, not fixed
from here.

## States drawn, and states skipped

Drawn: all eleven the brief names, under each option where it applies; plus the Speakers button's two
state-11 variants side by side; plus **aurora, midnight and noir**; plus **Danish and Faroese** on the
choice, the longest disabled reason and the longest transient line; plus the strings, flat.

Three of the brief's states do not depend on the option — connecting, the volume keys, the start
fallback — and are drawn once, named `shared-`.

Skipped, deliberately, and each one named rather than quietly omitted:

- **Empty — no speaker found.** Under both options nothing is added to the chrome, so the empty state
  *is* the shipped transport: `tv-sound-b-01-entry.png` is that picture.
- **Loading — the panel opened while the TV is still finding speakers.** Not drawn, because **the
  spec does not describe it.** FR-1 says what the list holds, not what it holds in the first second.
  A viewer who opens the panel immediately after the chrome gets an empty list with no explanation.
  **This is a gap in the spec, not in the round** — it wants a sentence before it is built.
- **Offline / lost connection.** FR-7's drop is this state, and it is drawn.
- **Phone, desktop, web, receiver, Tizen.** The brief scopes the round to the TV player.

## Still open — the owner's

1. **A or B.** Recommendation above: **A**.
2. **The state-11 indicator.** Both drawn at the same size in the same state. Recommendation:
   **the button keeps its name and adds the room** in the `.tk` slot it already has, rather than the
   brief's lean of replacing the label. A control that keeps the same name through the flow is the
   house copy rule, and in the *Stue + Gæsteværelse* group the replaced label would have to be a
   place line rather than a name — which does not fit at 19 px in Danish or Faroese with three rooms.
3. **"+0 ms" or "Auto" at the default.** Drawn as **+0 ms**, as the brief leans, and recommended: the
   row is a number the viewer moves in 10 ms steps, and a word at one end of a numeric range makes
   zero look like a different kind of value from +10. The measured per-model default stays applied
   underneath and unshown, which is what FR-9 asks for.
4. **What OK does on the *Audio delay* row** — new, raised by this round. The panel's standing OK is
   mute. A mute fired from the delay row is the kind of thing nobody would predict, so the hint
   deliberately omits OK, and the spec says nothing. This wants an answer before it is built.

## Two product lines, not canvas workarounds

Both are in `tv-speaker-sound.css` with the reason beside them:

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

- **`backdrop-filter: none`** — it breaks the render. `ravilo-player.css` uses it on `.pl-picker`,
  `.pl-pill`, `.pl-pausemark` and `.pl-skipintro`. Each gets a flat fill. **The panel's stand-in is
  opaque, not "the shipped alpha minus the blur"**: the blur is what makes the chrome behind it a
  smear, and at the shipped 94 % the focused white *Audio & Subs* plate reads straight through. The
  live player keeps its glass.
- **`animation: none`** — `plspin`, `epbob` and `plflash` are infinite or forward-filling. The
  buffering spinner is drawn frozen at a fixed rotation, which is what a screenshot of it looks like.
- The "film" is a CSS gradient. **No artwork file, no capture, nothing from the library.**

## The nine defects the look-at-every-PNG pass caught

Listed because it is the pass that keeps paying, and no fence can see any of them:

1. **Ten frames had no panel in them at all.** `.pl-picker` ships at `opacity: 0` and is raised by
   `.player.picker`; the Speakers panel reuses that shell and was not getting the class.
2. **The panel's flat fill let the transport read through it** — see above.
3. **The disabled reason was invisible at 4×**, grey on grey, in both the busy row and the Add row.
   Round 11's "vanished into the page at three metres", found the same way.
4. **The focus ring was clipped on three sides** by `.pl-cols`'s overflow — and it turned out to be a
   shipped defect, not the round's.
5. **Two focused things in one frame.** Every panel-open frame drew the transport button focused as
   well as the row inside the panel. A D-pad user reads that as two targets (round 11 again).
6. **The crumb collapsed into one run** — *"Sound plays onCannery Lights"* — because `.cr-t` and
   `.cr-s` were wrapped in a span instead of being direct flex children of `.pl-crumb`.
7. **The busy row was not dimmed at all in Option B's picker**, because the disabled styling was
   scoped to the Speakers panel.
8. **A stray empty tick circle** on the *Sound plays on* navigation row, which read as an option
   nobody had picked.
9. **The D-pad key rail drew ◀ where its own sentence said "two Rights".**

Plus one caught before the first render rather than in it: the round's new glyphs carried no
`fill`/`stroke` attributes, and the shipped CSS sets only `width`/`height` on `.pl-text-ctrl svg` and
`.pl-flag.none svg` — they would have painted as solid black shapes in exactly those two places,
which is round 8's defect.

## Files

| | |
|---|---|
| `frames.html` | every frame; the element id is the PNG name |
| `sound-data.js` | every number and every string, with each string's provenance |
| `sound-kit.js` | the markup, copied from the source it names at the top |
| `tv-speaker-sound.css` | the canvas, the two canvas overrides, and the four new product classes |
| `Sound on a Speaker - Directions.html` | the directions doc |
| `png/` | 31 PNGs, `tv-sound-<option>-<state>.png` |

Re-render with:

```sh
scripts/render-design.sh --html design/incoming/2026-12-14-tv-film-sound-on-a-speaker/frames.html \
  --viewport 1920x1240 --all .snd-frame
```
