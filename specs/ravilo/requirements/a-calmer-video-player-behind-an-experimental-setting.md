# A calmer video player, behind an experimental setting

Task: DEB-9778

> Owner, on DEB-9778, 2026-12-21: *"Our media player seems a little bit clumsy. Let's try and create some new
> designs to make it very beautiful and modern and not too clumsy. With focus on colors, simplicity and modern, and
> features."* Then: *"When something is in focus the border becomes double in a weird not modern and proper design
> way"*, and *"I would love to keep the logo of the current thing playing and maybe show the current time as well."*
>
> On the first round (DEB-9779): *"A, but with the current time somewhere on the top"*; *"'Audio & Subs' are the most
> common feature, so it needs to be more easy to access"*; *"if paused for more than a short while it animates to
> B … people click pause because they need to read something on the screen"*; *"we just need to make sure we are only
> doing design changes here, and we keep on using the same logic"* (Skip Intro and Next up); *"Changin speed is a
> very uncommon and low priority feature"*; *"small animations are very important … Not too bouncy or 'too much'"*;
> *"Let's have it as a user setting for a while, so users will be kept on the current design and then they can enable
> the experimental new video player."*

## Scope

A second video player chrome for the `ravilo-ui` player (Android TV, the phone held sideways, Ravilo Web, desktop
Mac and Linux), switched on per device by one setting that is off by default. **With the setting off nothing
changes**: the shipped player and every spec that governs it stay as they are. This spec governs the new player only.
It amends no shipped spec. When the owner later makes the new player the default, that is a separate piece of work,
and it carries the amendments that the round's report lists (`REPORT.md` § *The spec lines each change would
amend*).

- **In:** the chrome's layout, words, focus and motion; the Audio & Subs panel's layout and keys; the paused card and
  the paused page; the look and place of Skip Intro and the Next-up card; one device-local setting.
- **Unchanged, everywhere:** what plays and how. That covers the playback engine, delivery, track choosing (which
  tracks exist, how same-language versions group, burned subtitles, an audio switch by restream), the auto-hide
  times, when Skip Intro and the card appear, the *Skip button countdown* setting, autoplay, *Are you still
  watching?*, the speakers, Back leaving the player, and the phone's gestures, lock and picture in picture.
- **Out:**
  - a colour per title (the round's "B" theme): it needs a new field from the server, so it is a second step with
    its own pictures on clearly different titles first;
  - the Samsung app (`ravilo-screen`) and the Chromecast receiver;
  - the phone held upright, music, audiobooks, radio and Live TV;
  - a speed control (the owner: low priority, and the video player has none today);
  - chapters; the next episode's synopsis and length.
- **No server change.** No route, no schema, no wire field. The clock and *Ends at* are computed on the device. The
  synopsis is already on the wire: `Episode.overview` is sent, and the client drops it at `PlayerEpisodeEntry`.

**Design:** `design/incoming/2026-12-21-player-calm-second-pass/` (`6206574e6`, DEB-9779). Read *Player - Calm,
second pass.html* first, then `REPORT.md`. Every number, word and duration in it comes from `pd-data.js`. The frames
are named `player-calm-<tv|phone|desktop>-<nn>-<state>.png` and are cited below by surface and number (*tv-07*).
The first round (`2026-12-21-player-directions/`, `231aa3503`) is background only.

**Decided by the owner, 2026-12-21 and 2026-12-22 (Decisions tab):**
- focus is a white face with a dark label and no ring;
- on the phone, *Next* lives in *More*;
- the Audio & Subs panel shows the lists side by side;
- this pass is built as the experimental player.

The direction question (A, B or C) was withdrawn: the owner's notes chose A with changes.

## Requirements

### FR-1 — The setting

- One row in Settings › Playback, below the rows that are there: *New video player* with the badge *Experimental*
  (tv-36, tv-37, phone-08). Help line: `settings.new_player_sub`.
- **Off by default.** It is kept **on the device**, not on the viewer's server settings, the same way
  `ListeningMode` is kept (`music/MusicDeviceStore.kt`). The owner read it this way on DEB-9778, 2026-12-21, and
  answered *build* on the pass that says so.
- It shows on every client this spec covers (Android TV, phone, Ravilo Web, Mac, Linux), and on no other.
- **A change takes effect at the next play.** A player that is already open keeps the chrome it opened with.
- With it off, the shipped `PlayerChrome` / `HandsetPlayerChrome` draw, unchanged. With it on, the new chrome draws
  over the same `PlayerScreenState`. **One state holder, two chromes:** nothing that plays, reports or chooses is
  forked.
- The badge gets its own key, with the words of `samsungtv.experimental`, so the two can later change apart.

### FR-2 — The chrome on the TV (tv-01, tv-02)

- **Bottom left, above the bar:** what is playing, by R303's rule. That is the logo; or the series name on a plate
  when the logo ink is dark or there is no logo; or for a film with no logo, the title in text. It is drawn at the
  frames' size (a mark, not a badge). Under it, for an episode, `S{s} · E{e} · {episode title}`
  (`player.season_episode`); for a film, the year.
- **Top right, alone:** the device's clock, 24-hour (`21:14`), on its own patch of shade.
  - It comes and goes with the chrome.
  - It is never focusable.
  - Its screen-reader name is `player.clock` (*Time {clock}*).
  - It is the only thing at the top: there is no Back button on the TV, and nothing to cast to.
- **The bar** runs full width inside the gutter. Under its left end: the position. Under its right end:
  `−{left} · Ends at {HH:MM}` (`player.ends_at`).
  - *Ends at* is the device clock plus the time left, **rounded up to the whole minute**.
  - It moves on while paused.
- **The row:** ▶/❚❚ centred, then on its right **Audio & Subs · Episodes · Next**, each by name with its glyph,
  then **Speakers** last, shown only while `TvSpeakers.shown` (as today).
  - *Episodes* and *Next* show only for an episode.
  - *Next* shows only when there is a next episode.
  - No −10 / +30 buttons on the TV.
- On a TV that offers them today, picture in picture and full screen stand after *Speakers*, unchanged.
- Subtitles rise above the chrome while it shows (R251, kept).
- **Amendment 2026-12-23 (DEB-10314, found on DEB-10106):** the film's year is also there when the play was pushed
  (`POST /api/remote/play`, the Jellyfin dashboard's *Play on*). A pushed play fetches nothing, so the `play_item`
  frame carries it: an additive `year` (integer), written for a film with a known year and left out otherwise; an
  older server writes none and an older app ignores it. Without it the line stays empty, as today.

### FR-3 — Keys on the TV

The shipped key rules hold, with three changes:
- **The bar:** with the bar in focus, Left and Right call `mediaScrub` (10 s back, 30 s forward). Each press is
  previewed with the scrub picture (`seek-previews-on-every-seek-and-every-client.md`) and lands by itself 1.5 s
  after the last press (tv-33).
  - Today Left and Right on the bar step by `scrubStep()` and wait for OK. In the new player they take over the
    removed −10 / +30 buttons' job.
  - OK on the bar while a scrub is pending lands it at once.
- **The row:** the order Left to Right is ▶, Audio & Subs, Episodes, Next, Speakers. From ▶, Audio & Subs is
  Right, OK.
  - Up from the row goes to the bar.
  - Down from the row opens the episode rail, as today (`PlayerScreenState.kt:1535`). *Episodes* on the row opens
    the same rail.
- **The first focus** when the chrome comes up is ▶.

These are unchanged:
- the hidden-chrome rules (R251, R350: which first presses act, and which only reveal);
- Skip Intro reached with Up (R363);
- Back hiding the chrome, then leaving.

### FR-4 — Focus is a white face

- **What every focusable control in the new player draws in focus:** a white face (`#ffffff`), a dark label
  (`#0a0c13`), and the control grown by 5 %.
  - No ring and no second stroke, anywhere in the new chrome or its panels.
  - The bar's focus is its own: it thickens and the knob grows (tv-33).
- A control's resting edge, if it has one, does not stay under the face.
- Phone, mouse and touch show no focus (R298). On the phone the card's button is a lifted grey fill (phone-07).
- **The floors are measured in `REPORT.md` § Contrast and must hold:**
  - the face against the control at rest, and against the page beside it: ≥ 3 : 1, over plain white video too;
  - Skip Intro stands on its own tight shade, which is what makes it pass over a white sky.
- The rest of the app's focus is DEB-9945's round, not this spec.

### FR-5 — Audio & Subs: the lists side by side

The panel opens bottom right, above the row (tv-07). The rows, their order, their grouping and what choosing one does
are today's (R180, R195, R197, FR-314-5). The layout and the keys are these:

1. **It always opens in Subtitles, on the row that is on.** That is *Off* when subtitles are off. It never opens
   on the list used last.
2. **One list is lit.**
   - The list the focus is in has its heading in full ink over a line.
   - The other lists are at 70 % ink, and their chosen row is a quiet lifted fill.
3. **Left and Right change list and land on that list's chosen row**, never on the row at the same height.
   - Left at the first list and Right at the last do nothing.
   - Up and Down stay inside a list and stop at its ends. Nothing wraps.
4. **OK chooses.**
   - The tick moves to the row.
   - The panel holds 240 ms so the tick is seen, then closes by itself, with the focus back on *Audio & Subs*.
   - A row with › (a language with several versions) opens its versions in place, in its own list (tv-10). Back
     returns to the list.
   - Back from a list closes the panel without choosing.

The lists:
- **Audio, then Subtitles**, left to right. *Sound plays on · This TV ›* is the Audio list's foot row, where it is
  today (tv-12); it opens today's speaker list.
- **Picture** is a third, narrow list, only for a title with more than one version (tv-13). It is not a row inside
  another list.
- A list longer than seven rows scrolls, with a thumb that shows where you are (tv-11).
- The panel stays inside the gutter. It covers about 14 % of the screen with two lists, 18 % with three.

On the phone the same lists are a sheet (phone-04), one tap from the row. On the desktop they are three lists in a
panel (desktop-04). Touch and mouse choose directly; the four key rules are the TV's.

### FR-6 — Paused: the card at once, the page after a while

- **At once (tv-03):**
  - the chrome comes up;
  - the dim deepens;
  - the logo and episode line rise to make room;
  - the synopsis fades in under them, at most two lines, ellipsized. For an episode the synopsis is
    `Episode.overview` (carried through `PlayerEpisodeEntry`); for a film it is the film's overview. With none, no
    line.
  - The row's left end shows the hint **Back · Hide controls** (`player.hide_controls`). It shows only while paused,
    on the TV only, and is not a control and takes no focus.
- **After 5 s with no key pressed (tv-04),** the page:
  - the logo travels to the top left and grows by half, with the episode line and synopsis;
  - the clock grows where it stands;
  - a dark wash comes in behind the words;
  - for an episode with a next one, its picture and title fade in last (FR-7's picture rule).
  - The picture does not move, scale or blur.
  - The bar and the row stay where they were.
  - After ten minutes the page is unchanged, apart from the clock and *Ends at* (tv-05).
- **Any key while the page is up acts as it would without it.** Arrows move focus. OK plays, and playing takes the
  same journey back in half the time.
- **Back while paused hides everything at once** (tv-06), the dim and the wash with it, as Back does today. Once the
  chrome was hidden that way, **the page never arrives**.
  - OK plays.
  - An arrow brings the chrome back, and with it a new 5 s wait.
- The page never arrives while a Next-up card is up.
- The screen is kept awake while paused, as today. This spec changes nothing about sleep.
- **Phone:** a tap on the picture hides and shows, as today (phone-02, phone-03). **Desktop and web:** Esc does.
  Neither draws the hint.
- **5 s is a starting value**, to be tuned on a set in the experimental build. It is one constant.

### FR-7 — Skip Intro and the Next-up card: the look only

Kept exactly from the shipped player:
- when each appears and for how long (R182 and its 2026-11-08 amendment, R363, R384);
- the viewer's *Skip button countdown* (4, 6 or 8 s);
- the four card modes and their words (tv-22, tv-24, tv-25, tv-26), including *Are you still watching?*;
- the keys the card holds;
- the card never hiding the chrome.

New:
- **One place.** Both stand bottom right, one gap above the bar, whether the chrome is up or not (tv-21, tv-23). The
  card never lies on the row.
- **The buttons:** the focused one is the white face, the other an outline.
  - While the card holds the keys, the row under it shows no focus.
  - Today the last transport button keeps its ring beside the card's.
- **Skip Intro** stands on its own tight shade. Its ring shows only when the viewer's setting skips by itself (tv-20),
  and none when it asks (tv-19).
- **The card's picture is the picture of the episode the card names**, or no picture at all.
  - It draws no empty box (the two film modes).
  - Today the picture comes from `episodes[currentEpIndex + 1]` of the current season (`PlayerScreen.kt:1112`).
    That is empty on a season's last episode and can be the wrong episode in a shuffle.
- ***Are you still watching?* is the card's big line**, with the title under it (tv-26).
- **The countdown ring runs down smoothly.** The number changes once a second.

### FR-8 — Motion

Two curves, no spring, no overshoot, nothing loops:
- arrivals and leavings ease out, `cubic-bezier(.22,.61,.36,1)`;
- journeys across the screen ease both ways, `cubic-bezier(.45,0,.2,1)`.

Arrivals rise a few dp as they fade in. Leavings only fade, and are always quicker than the arrival. Only position,
scale and alpha animate. The two exceptions are the colour of a face taking focus and the countdown ring.

| Motion | What happens | Duration |
|---|---|---|
| Chrome appears | fade in, rising 12 px: the bar first, the row 40 ms later, the logo 80 ms later | 300 ms |
| Chrome leaves | fade out together | 200 ms |
| ▶ / ❚❚ swap | the old glyph fades as the new one grows from 80 % (the centre flash is gone) | 120 ms |
| Paused: dim, synopsis | the dim deepens; the title rises; the synopsis fades in 80 ms later | 240 ms |
| The page arrives | the logo travels and grows; the clock grows; the wash comes in | 700 ms |
| The page: next episode | fade in, rising 12 px, starting 420 ms in | 320 ms |
| Play from the page | the same journey back | 360 ms |
| Back while paused | everything fades out, dim and wash with it | 200 ms |
| Focus moves | the old face fades to rest as the new one fills and grows 5 % | 150 ms |
| A panel opens / closes | fade in rising 12 px from its button / fade out | 200 / 160 ms |
| Left or Right between lists | one list goes quiet as the other lights; the heading line follows | 150 ms |
| A track is chosen | the old tick fades, the new one grows from 60 %; then the 240 ms hold, then close | 160 ms |
| Skip Intro arrives / leaves | fade in rising 12 px / fade out | 240 / 200 ms |
| Next-up card arrives / leaves | fade in rising 24 px, then it never moves / fade out | 340 / 200 ms |
| Countdown ring | runs down linearly | 1000 ms a second |
| The bar takes focus | the bar thickens and the knob grows; the preview fades in over 120 ms | 150 ms |

- **Reduced motion** (Android *Remove animations*, macOS *Reduce motion*, `prefers-reduced-motion`): every row
  above is a cut or jumps to its end value, and no state is lost.
  - The track-chosen 240 ms hold stays.
  - The ring steps once a second.
  - Today the player honours the setting only in three places. The new player honours it in every motion.
- The durations, the 5 s and the 240 ms are starting values. They are tuned on a set in the experimental build,
  each one a named constant in one place.

### FR-9 — The phone, held sideways (phone-01 … phone-07)

- **Top strip:** Back on the left. On the right, the clock, then *Play on a TV* when there is something to cast to
  (R360).
- **Bottom left:** the logo and the episode line. Then the bar with FR-2's times.
- **The row:** −10 · ▶ · +30 centred, with the amounts under the arrows (R244). On the right, **Audio & Subs** by
  name (one tap; it opens the FR-5 sheet), then **⋯** (`player.more`).
  - ⋯ holds *Episodes*, *Next*, *Lock* and *Picture in picture* (phone-05).
  - *Next* is in ⋯ by the owner's decision of 2026-12-21.
- The gestures (double tap, brightness, volume, pinch), lock and picture in picture work as today. They are reached
  from ⋯ instead of the side rail.
- Targets are ≥ 48 × 48 dp and text ≥ 13 sp, as the house floors require.
- Held upright, the phone plays as today: this spec draws no upright chrome.

### FR-10 — Desktop and Ravilo Web (desktop-01 … desktop-04)

- **Top strip:** Back on the left (on the Mac after the window buttons, as today), the clock on the right.
- **Bottom:** the logo and the line under it, the bar, FR-2's times.
- **The row:** volume on the left. −10 · ▶ · +30 centred. On the right: *Audio & Subs*, then for an episode
  *Episodes* and *Next*, then picture in picture (web only) and full screen.
- The keyboard's shortcuts are unchanged (the arrows still seek 10 / 30 s). Esc hides and shows while paused
  (FR-6).
- Audio & Subs is FR-5's panel. With a mouse, any list is chosen directly.

- **Amendment 2026-12-23 (DEB-10072, piece 5)** — what the build settled where the frames and the text above are silent:
  - **The surface is read once, with the setting.** The phone's player (`handset`), the TV, and every other window — Ravilo Web, the Mac and Linux at any
    width — are the three surfaces. The Settings row shows on all of them.
  - **Upright is today's player, mid-play too.** A play that opened the calm phone chrome draws the shipped one while the phone is held upright and the calm
    one again when it is turned sideways; nothing that plays changes either way.
  - **No focus on a pointer.** The phone's touch and the desktop's mouse draw no white face (FR-4, R298): the control the mouse is over is a lifted grey fill.
    The phone's Skip Intro and card buttons are the same lifted grey for the one the card would press, and on the desktop too a click presses them.
  - **The volume is the film's own level**, the one a dashboard's volume command moves (`RemoteControl.videoVolume`), so the two never disagree; the speaker beside
    the slider mutes and restores the level it had. The Mac and Linux have no picture in picture, so the desktop row draws none there.
  - **Esc is Back.** On the desktop and the web it hides the chrome while paused (so the page never arrives for that pause, FR-6) and any key or the mouse brings
    it back with a new wait; it is the shipped rule, unchanged.
  - **⋯ closes like a sheet:** Back or a tap outside it closes it, it holds the chrome up while it is open, and a row closes it and does its work.
  - **Amendment 2026-12-23 (DEB-10359, rulings on QA's two readings)** — settled, no code change:
    - **A narrow Ravilo Web window is the phone's surface.** The web reads the phone layout at a handset-sized window (smallest side < 600 dp), as the shipped
      player does, so there it draws the phone's chrome (upright: today's player; sideways: FR-9). Only the Mac and Linux are the desktop's *at any width*; the
      line above that says Ravilo Web is the desktop's "at any width" means any width of a window that is not handset-sized.
    - **Full screen is drawn only where the host has it.** Ravilo Web has it (the browser tab); the Mac and Linux windows have none (`PlayerFullscreen.available`
      is false there, as it is for picture in picture), so their row ends at *Next*, or at *Audio & Subs* for a film. The row in desktop-01 is the web's.

### FR-11 — Words and names

New keys in all three languages. The owner checked the da and fo words on 2026-12-28, before v1.88 was cut
(amendment of 2026-12-28 below). The fo `player.ends_at` is the one word that check changed.

| Key | en | da | fo |
|---|---|---|---|
| `player.hide_controls` | Hide controls | Skjul knapper | Fjal knøttar |
| `player.ends_at` | Ends at {time} | Slutter {time} | Liðugt kl. {time} |
| `player.clock` | Time {clock} | Klokken {clock} | Klokkan {clock} |
| `player.more` | More | Mere | Meira |
| `player.next_episode` | Next episode | Næste afsnit | Næsti partur |
| `settings.new_player` | New video player | Ny videoafspiller | Nýggjur filmsspælari |
| `settings.new_player_sub` | A new look for films and episodes, on this device only. It is still being tried out: switch back here at any time. | Et nyt udseende til film og afsnit, kun på denne enhed. Det er stadig på prøve: du kan altid skifte tilbage her. | Ein nýggj útsjónd til filmar og partar, bert á hesi eindini. Hon er enn á royndarstigi: tú kanst altíð skifta aftur her. |
| `settings.new_player_badge` | Experimental | Eksperimentel | Royndarútgáva |

- Where `player.season_episode` exists, its shipped value wins. Everything else on the frames is a shipped key.
- **Names:** `REPORT.md` § *Controls with no visible label* has each icon-only control's name. On the TV the only
  unworded control is ▶ / ❚❚. The bar speaks *{position} of {duration}*. The countdown ring and the clock glyph are
  decoration, and are hidden from a screen reader. The chrome does not hide while a screen reader is on.
- **Reading order** is the visual order: what is playing, the clock, the bar and its times, the row.

### FR-12 — Contrast and size floors

- Text ≥ 4.5 : 1, and a focus mark ≥ 3 : 1, against the worst pixel under it, **including over plain white video**,
  on aurora, midnight and noir. `REPORT.md` § Contrast has the measured values. The thinnest are the desktop clock
  over white (4.79 : 1) and Skip Intro over white (3.67 : 1); the shades that make them pass are part of the design.
- On the TV, anything read to act is ≥ 24 px on the 1920 stage, and only captions and chips are 20 px. Every panel
  and every focused control at its grown size stays inside the gutter.
- The player stays dark in every skin, including daylight (`KeepDark`).

## Acceptance

1. **The setting.**
   - With it off, a play on every client draws today's player, pixel for pixel.
   - With it on, the next play draws the new one.
   - Turning it off returns today's player at the next play.
   - It survives an app restart on that device and does not follow the viewer to another device.
2. **The TV.**
   - The clock is top right and *−{left} · Ends at {HH:MM}* is right of the bar. *Ends at* rounds up and moves on
     while paused.
   - The row is ▶ · Audio & Subs · Episodes · Next (· Speakers), and Audio & Subs is two presses from ▶.
   - Left and Right on the bar jump 10 s / 30 s with a preview and land after 1.5 s.
   - No focus anywhere in the new player draws a ring or two strokes.
3. **The panel.**
   - It opens in Subtitles on the chosen row.
   - Right from any Audio row lands on the subtitle that is on.
   - OK shows the tick, then closes 240 ms later with the focus on Audio & Subs.
   - Back closes the panel without choosing.
   - A 20-row list scrolls with a thumb.
   - A film with two versions shows Picture as a third list.
4. **Paused.**
   - The synopsis shows at once.
   - The page arrives after 5 s.
   - OK from the page plays.
   - After Back, the picture is clean and the page never arrives.
   - An arrow brings the chrome back and restarts the wait.
5. **Skip Intro and Next up** appear at exactly the times the shipped player shows them, with the same countdown,
   one gap above the bar. The row shows no focus while the card has the keys. A season's last episode draws no
   empty picture box.
6. **Reduced motion on:** every motion in FR-8 is a cut or an end value, and nothing is lost.
7. **The phone sideways and the desktop/web** match their frames. ⋯ holds Episodes, Next, Lock and Picture in
   picture.
8. **Unit tests** cover:
   - the *Ends at* rounding and the paused-page timer, including that Back cancels it and an arrow re-arms it;
   - the panel's four key rules on lists of different lengths;
   - the Next-up picture rule;
   - the setting's default and its persistence.

   On-device proof goes to the QA queue, TV first.

## Build order

Pieces for one engineer, each `blocked` by the one before. All run behind FR-1's setting, so a piece that lands
alone ships nothing a viewer sees until the setting is turned on.

1. **The setting, and the new TV chrome:** FR-1, FR-2, FR-3, FR-4, the chrome rows of FR-8, FR-11, FR-12.
2. **The side-by-side Audio & Subs panel:** FR-5 on the TV, and its FR-8 rows.
3. **Paused:** FR-6, with the synopsis plumbing through `PlayerEpisodeEntry`.
4. **Skip Intro and the Next-up card:** FR-7 and its FR-8 rows.
5. **The phone sideways and the desktop/web:** FR-9, FR-10, and FR-5's sheet and mouse panel.

## Open, not blocking

- *"Let's go with B and C here"* (Skip Intro and Next up, first round): read as the white button now, with the card
  tinted in the title's colour as part of the later colour step. The owner has not contradicted that reading.
- The colour per title is its own spec, once the owner has seen it on clearly different titles.
- When the new player becomes the default: a separate piece, carrying the amendments listed in the round's report.
  Settled by the amendment of 2026-12-27 below (DEB-11088).

## Amendment 2026-12-26: the episode row has no key hint (DEB-10830)

> Owner, on DEB-10830, after living with the new player on the TV: *"'Switch', 'play' and 'back up' labels in the
> episode overlay is useless and feels like it makes it look less good, lets remove this text"*

The new player opens the shipped player's episode row (*Episodes* on the row, or Down; FR-3). The row's header carries
the season (`playerRailSeasonLabel`, R350 FR-R350-6) and, beside it, a key hint, `player.rail_hint`
(*← → switch · ↵ play · ↑ back*). That hint dates from R14/R15 and no spec since has asked for it.

### FR-13 — The episode row's header is the season alone

- **With the new player on**, the episode row's header draws only the season label. The `player.rail_hint` text is not
  drawn, and nothing takes its place: the header keeps its height, and the cards do not move.
- This holds on every surface that opens the row in the new player (the TV, and the keyboard on Ravilo Web and the
  desktop).
- **With the new player off**, the shipped player is unchanged and keeps its hint (Scope: *"With the setting off nothing
  changes"*). Making the new player the default (*Open, not blocking*) drops the hint everywhere with it, and then
  `player.rail_hint` is deleted from en, da and fo.
- The hint was never spoken, so screen-reader names don't change.

Acceptance: with the new player on, open the episode row on the TV: the header reads *Season 2* (or the series' one
season label) and nothing else. With it off, the shipped row still shows the hint. A desktop test covers both.

## Amendment 2026-12-26: ▶ stays centred, with Previous and Episodes on its left (DEB-10830)

> Owner, on DEB-10830: *"in the overlay where the pause/play buttons are, we have some nice buttons on the right side
> of the play/pause button but on the left side we have nothing and it feels pretty empty."*
> Picked in the Decisions tab, 2026-12-26 22:29Z (decision `ef187acc`): **B, ▶ stays centred, with Previous and
> Episodes on its left**, over A (the row from the left gutter, recommended), D (the times move left of ▶) and C
> (−10 ▶ +30, which failed the two-press rule).

The round is `design/incoming/2026-12-26-player-row-left/` (DEB-10840), frames `tv-B-1` … `tv-B-5` and
`tv-B-previous`. Its `REPORT.md` has the measured sizes. The owner picked B knowing that a film's row is as empty on the
left as today: Previous and Episodes show only for an episode. This amendment is **for the TV only**. The phone (FR-9) and
the desktop and web (FR-10) keep their rows.

### FR-14 — The TV row splits around ▶

This replaces FR-2's *The row* bullet and FR-3's *The row* order.

- **▶/❚❚ stays centred on the screen**, as in FR-2.
- **Left of ▶, held against the left gutter: Previous · Episodes**, in that order, each by name with its glyph (FR-2's
  look). There is a gap between Episodes and ▶, so the two groups don't touch it.
- **Right of ▶, held against the right gutter: Audio & Subs · Next (· Speakers)**, then picture in picture and full
  screen where the TV offers them (FR-2, unchanged).
- **What shows:**
  - *Episodes* shows only for an episode (unchanged).
  - *Next* shows only when there is a next episode (unchanged).
  - *Previous* shows only for an episode **with one before it** (FR-15). A season's first episode has one, the last
    episode of the season before. A series' very first episode has none, and then the left holds Episodes alone.
  - A film draws nothing left of ▶.
- **Speakers never moves ▶.** The round measured ▶ centred at x = 960 with Speakers shown. If a TV ever offers so many
  right-hand controls that the right group would reach ▶, the right group drops picture in picture and full screen
  into nothing (the shipped TV has neither today), and ▶ stays centred.
- **Keys (FR-3's *The row*, rewritten):**
  - The order Left to Right is **Previous, Episodes, ▶, Audio & Subs, Next, Speakers**.
  - The first focus when the chrome comes up is still ▶.
  - **From ▶, Audio & Subs is Right, OK** (two presses, as the round promised).
  - Left from ▶ is Episodes, and Left from Episodes is Previous. Left from the leftmost control and Right from the
    rightmost do nothing.
  - Up from any control goes to the bar, and Down opens the episode rail, as FR-3 says.
- **The paused hint** (FR-6, *Back · Hide controls*) moves from the row's left end to **the middle of the times line**
  under the bar, because both ends of the row now hold buttons (`tv-B-5`).

### FR-15 — Previous

- **Which episode:** the entry just before the playing episode in the episode rail's own list (`PlayerEpisodeEntry`),
  in the rail's order, crossing into the season before when needed (*S3 E1* → the last episode of season 2). Whatever
  the rail lists comes into it, and that includes specials when the rail shows them.
- **Not drawn:**
  - when the rail's list has no entry before the playing episode (a series' first episode, or no list loaded);
  - on a newest-first series (DEB-2916), which has no Next either;
  - while a shuffle plays (the shuffle has no *before*).
- **OK on Previous** plays that episode exactly as picking it in the episode rail does: the same start, resume point
  and track choices. The current episode's position is saved first, as a pick in the rail saves it.
- **Words:** `player.previous`, new in all three tables: *Previous* · *Forrige* · *Undanfarni* (da and fo are the
  shipped `mac.dock.previous`'s words). The glyph is ⏮, drawn in the row's style. The screen-reader name is the word
  with the episode's code, `{Previous} · S02E10`.
- FR-11 and FR-12's floors hold for it as for every control on the row.

### FR-16 — The episode rail in the new player takes the TV's card focus

Rannvá's round found three shipped flaws in the rail the new player opens (REPORT, *Open, for Bárður*, 1–3). With
the new player on:

- **Focus on a card is DEB-9945's tile look, not a ring.** The still lifts, and the card's title under it becomes a
  white plate with a dark label (`#0a0c13`), grown 10 %. The 2 dp `#8e82ff` ring is gone, and so is the confusion with
  the playing card's resting accent edge (FR-4: *"no ring … anywhere in the new chrome or its panels"*).
- **A focused card never leaves the gutter.** The first card grows from its left edge and the last from its right
  edge (the title page's rule, DEB-9839 FR-12), so the first card's left edge stays at the gutter (it sat 10 px past
  it).
- **The length line (`52m`) is drawn in `textSecondary`**, which is at least 4.5 : 1 on the rail's dark, in place of
  40 % white (about 3.6 : 1).

With the new player off the shipped rail is unchanged.

Acceptance:
- On an episode that has one before it, the TV row reads *Previous · Episodes* at the left gutter, ▶ in the middle,
  and *Audio & Subs · Next* at the right gutter. A film's row has nothing left of ▶.
- From ▶: Right, OK opens Audio & Subs; Left reaches Episodes, Left again Previous.
- Previous on S03E01 plays the last episode of season 2, as the rail would. On S01E01 there is no Previous.
- Paused, *Back · Hide controls* sits in the middle of the times line.
- In the rail, a focused card's title is a white plate, there is no ring, the first card stays inside the gutter, and
  the length line passes 4.5 : 1.
- Unit tests cover the previous-episode rule (across a season, none for the first episode, none on a newest-first series
  or a shuffle) and the row's key order. Desktop tests draw the split row and the rail's focus.

Build note (DEB-10879): the *right group reaches ▶* rule of FR-14 is decided from the row's items alone, on the TV's 960 dp stage (a worded pill about
124 dp with its gap, an icon about 52 dp, against the half-stage less the 48 dp gutter, ▶'s own half and a 16 dp gap), so the keys' order and what is drawn
cannot disagree. With *Audio & Subs*, *Next* and *Speakers* shown, picture in picture and full screen are dropped from the row and the walk. The rail's lift
(FR-16) is 10 % over 150 ms (`CALM_FOCUS_MS`), a cut under reduced motion.

## Amendment 2026-12-27: the new player is the default from v1.88, and the old one goes in v1.89 (DEB-11088)

> Owner, Decisions tab, 2026-12-27 (decision `0be83f04`, asked on DEB-11083): *"yes, in the release after next"*. The
> new player is the default on every client that has it. Samsung and the Chromecast receiver keep their own players.
> The old player stays reachable as a switch for one release, as a fallback, then goes. It ships in v1.88, not
> v1.87, which carries the round 5/6 title page and the player's Previous · Episodes row.

This is the separate piece that Scope and *Open, not blocking* promised. **From v1.88** it ends two things: FR-1's
*off by default*, and Scope's *with the setting off nothing changes*. Until v1.88, FR-1 holds as written. These are
not this player and do not change: the Samsung app, the Chromecast receiver, the phone held upright, music,
audiobooks, radio, and Live TV (`LiveTvPlayerScreen`, a player of its own).

### FR-17 — From v1.88 every film and episode plays in the new player

- On Android TV, the phone held sideways, Ravilo Web, the Mac and Linux, every film and episode play draws the new
  chrome (FR-2 … FR-16). The surface is the one FR-10's amendment of 2026-12-23 names. No setting has to be on.
- **A device that had turned the switch off gets the new player, like every other device.** The switch stored *off*
  as no value at all: `new_video_player` was absent (`NewVideoPlayerSetting`). So a device that turned it on and then
  off cannot be told from one that never touched it, and the owner's decision is the default for every viewer. A
  device that had it on gets the new player, as before.
  - v1.88 no longer reads `new_video_player`. It removes the key from the device store the first time it starts.
- The *New video player · Experimental* row leaves Settings › Playback. `settings.new_player`,
  `settings.new_player_sub` and `settings.new_player_badge` are deleted from en, da and fo.
- **The episode row's hint goes everywhere** (FR-13). In v1.88 the episode row's header is the season alone, in the
  new player and in the old player behind FR-18's switch. **`player.rail_hint` stays in en, da and fo**, which
  corrects FR-13's last bullet: the Samsung app reads the same tables and draws the hint in its own episode rail
  (`ravilo-on-a-samsung-tv-is-a-full-app.md` FR-54), and the Samsung app does not change.
- There is no notice in the app: no first-run note and no toast. The release notes say it.
- **Words:** FR-11's da and fo words, and FR-18's two new keys, were checked by the owner before v1.88 was cut
  (amendment of 2026-12-28 below). FR-11 asked for that check before the setting left *Experimental*, and v1.88 is
  that moment.

### FR-18 — The fallback switch, in v1.88 only

- **Where:** Settings › Playback, in the place the *New video player* row held. It is the last row of Playback, with the
  same focus neighbours above and below it on the TV.
- **What it says:** *Old video player* (`settings.old_player`), with the help line `settings.old_player_sub`, and no
  badge.
- **Off by default.** It is kept on the device, in the same store FR-1 used, under a **new** key: `old_video_player`.
  On is `"1"`. Off is no value. A store that throws reads as off.
  - It is not the old key read backwards. A new key means no device carries the experiment's value into the fallback.
  - Like FR-1, it is the device's, never the viewer's. It does not reach the server and does not follow the viewer to
    another device. A sign-out leaves it alone.
- **On** draws the shipped player exactly as v1.87 draws it with the new player off: `PlayerChrome` on the TV, the
  desktop and the web, and `HandsetPlayerChrome` on the phone held sideways. The one difference is FR-17's: there is
  no hint in the episode row.
- A change takes effect at the next play (FR-1's rule). A player that is already open keeps the chrome it opened with.
- It shows on the same clients as FR-1's row did, and on no other.

| Key | en | da | fo |
|---|---|---|---|
| `settings.old_player` | Old video player | Gammel videoafspiller | Gamal filmsspælari |
| `settings.old_player_sub` | The player as it was before this update, on this device only. It will be removed in the next update. | Afspilleren, som den var før denne opdatering, kun på denne enhed. Den fjernes i næste opdatering. | Spælarin, sum hann var fyri hesa dagføringina, bert á hesi eindini. Hann verður tikin burtur í næstu dagføring. |

### FR-19 — v1.89 removes the old player

- **When:** the release after the one that ships FR-17. That is v1.89 as planned. If FR-17 slips a release, this
  slips with it, so the switch is always there for exactly one release.
- **What goes:**
  - the *Old video player* row, and `settings.old_player` and `settings.old_player_sub`;
  - the `old_video_player` key: it is no longer read, and it is removed from the device store;
  - the shipped TV, desktop and web chrome (`PlayerChrome`, `PlayerTvChromeHost`);
  - the film and episode player's path to the phone's shipped chrome when the phone is held sideways.
- **What stays:**
  - The phone held upright keeps today's upright player (FR-10's amendment of 2026-12-23). So does a handset-sized
    Ravilo Web window held upright. This spec draws no upright chrome, so that player is not the old player.
  - **Live TV keeps `HandsetPlayerChrome`, sideways too.** `LiveTvPlayerScreen` draws it (FR-R244-15), and Live TV is
    not this player. The removal takes away the film and episode player's use of it, not the composable.
  - One state holder (FR-1). The removal deletes a chrome. It deletes nothing that plays, reports or chooses.
- A viewer who had the fallback switch on gets the new player at the first play of v1.89. There is no notice in the
  app.
- From v1.89 the shipped specs' requirements on the old chrome govern nothing. Each one this flip touches carries an
  amendment dated 2026-12-27 that names the requirement here that replaces it.

### FR-20 — Before the flip: what the old player does that the new one must do too

Read against the build, the new player lacks four things that the old player gives on the same surface. Once the old player
goes, a viewer would lose them, so they come into the new player **before FR-17 ships**. Each one is a row in a list
the round already drew, in that list's style, or a position rule, so no design round is needed for any of them.

- **Subtitle size** (FR-R244-10 on the phone, FR-R329-5 on the Mac and Linux): the shipped S / M / L row
  (`SubtitleSizeRow`, with `pl.sub_size_note`) is the **foot row of the Subtitles list**, in the phone's sheet and
  in the desktop panel. It sits where *Sound plays on* sits under Audio (FR-5). It works as it does today: on this
  device, for this play. The TV has none today, and gets none.
- **Rotate** (FR-R244-1, FR-R244-7): when the phone's system rotation is locked, ⋯ carries *Rotate*, last, as a row
  in FR-9's list. It does what the shipped button does. Without it, a phone turned sideways by that button has no way
  back upright.
- **Full screen on a handset-sized Ravilo Web window held sideways** (FR-R376-4b): where `PlayerFullscreen.available`,
  ⋯ carries *Full screen* (or *Exit full screen*), after *Picture in picture*, with the shipped words.
- **The episode rail under reduced motion:** FR-8's *every motion* includes the rail. With reduced motion on, it opens
  and closes as a cut on every surface. Today it keeps its 300 / 250 ms slide.

Three things the frames do not settle:
- **On Linux the clock stands left of the window's close button**, the way Back stands after the Mac's window buttons
  (FR-10). The two never overlap.
- **On the TV the speaker volume readout stands under the clock**, right-aligned to it, inside the gutter. Today it is
  drawn top right (`a-films-sound-plays-on-a-cast-speaker-in-sync.md` FR-8), which is where FR-2 puts the clock. It
  shows and hides as that FR says.
- **The Speakers panels take FR-4's focus.** Opened from the new player, the TV's speaker list and the film-sound
  panel are the new player's panels: focus is the white face, with no ring (FR-4). Today they draw R350's ring.

### What the flip amends

Each spec below carries its own amendment dated 2026-12-27 (DEB-11088), naming what this spec replaces and from
which release. They follow the list in the round's `REPORT.md` § *The spec lines each change would amend*, read
against what the build shipped. A line on that list whose promise the new player keeps gets no amendment.

### Acceptance

1. **v1.88, a fresh install** on each client this spec covers: the first play of a film and of an episode draws the
   new player, with no setting turned.
2. **v1.88, upgraded from v1.87** with the experimental switch off, and again with it on: both draw the new player.
3. **The fallback:**
   - Settings › Playback shows *Old video player*, off, and no *New video player* row.
   - Turned on, the next play draws the shipped chrome, with no hint in the episode row.
   - Turned off again, the next play draws the new player.
   - It survives an app restart and does not follow the viewer to another device.
4. **Unchanged:** the Samsung app, the Chromecast receiver, the phone held upright, and Live TV play as in v1.87.
5. **v1.89:**
   - Settings › Playback has no player row.
   - A device that had *Old video player* on draws the new player.
   - The phone held upright still draws its upright player, and Live TV on a phone held sideways still draws its own.
6. **FR-20, before the flip:** the phone's sheet and the Mac and Linux panel end the Subtitles list with S / M / L.
   On a phone with rotation locked, ⋯ holds *Rotate*, and it brings the phone back upright. A handset-sized web tab
   held sideways has *Full screen* in ⋯. With reduced motion on, the episode rail is a cut. On Linux the clock clears
   the close button. On the TV the speaker volume readout sits under the clock, and the Speakers panels draw the
   white face with no ring.
7. **Unit tests** cover:
   - the default: no key draws the new player, whatever `new_video_player` held;
   - the fallback's default and its persistence;
   - the episode row's header without the hint, in both chromes.

   On-device proof goes to the QA queue, TV first.

### Build

Three pieces, filed `backlog` on DEB-11088, each `blocked` by the one before. Nothing from them lands on `main`
before v1.87 is tagged, and the flip waits for the Mac's round ▶ (DEB-11053) to pass.

1. **DEB-11096, the parity piece (v1.88):** FR-20. It is behind FR-1's setting, so it changes nothing a viewer sees until the flip.
2. **DEB-11091, the flip and the fallback (v1.88):** FR-17 and FR-18.
3. **DEB-11092, the removal (v1.89):** FR-19. It lands only after v1.88 is tagged.

## Amendment 2026-12-27: nothing on the row ever covers ▶ (DEB-11122)

> Owner, on DEB-11122: *"In the new media player, we need to make sure that the buttons never overlap with the play
> button. Example being when casting audio to an external speaker, then some new buttons are added and I can't really
> see the play button anymore. This has been verified on Stue TV on 1.86."*

**What happens today.** The row centres ▶ in one box and anchors the right group to the right gutter in another, and
nothing limits how wide that group grows. So when it is wider than the space between the gutter and ▶, it is drawn over ▶.
On the TV, the *Speakers* button appears when a film's sound moves to a speaker, and it carries the room's name
(*Speakers · Stue*, `a-films-sound-plays-on-a-cast-speaker-in-sync.md` FR-1). In v1.86 the right group is
*Audio & Subs · Episodes · Next · Speakers · {room}*, and in Danish or Faroese that is well past ▶. FR-14 moved
*Episodes* to the left in v1.87. Its *right group reaches ▶* rule (`calmRightGroupReachesPlay`) counts every worded
pill as 124 dp, which is roughly the English *Audio & Subs*. It never counts the room's name, and the only thing it
can drop is picture in picture and full screen. By that estimate, *Lyd & undertekster · Næste · Højttalere · Stue* still
reaches ▶ on a 960 dp stage, and so does an English row whose speaker has a long name. The desktop has the same
defect at narrow widths. From FR-10's amendment of 2026-12-23, the Mac and Linux draw the desktop row at any window
width down to the 360 dp minimum. Its right group, *Audio & Subs · Episodes · Next* plus the full-screen icon, and the
volume on its left both reach −10 · ▶ · +30 well before that.

FR-17 makes this player the default for every viewer in v1.88, so this lands **before FR-17 ships**, as FR-20's list
does.

### FR-21 — The row keeps a clear gap round ▶, on every surface

- **The rule:** no control on the row is drawn over ▶/❚❚, or over −10 and +30 where the row has them. No control
  comes closer than **16 dp** to that centre group either. The gap is measured with the nearer control at its
  **focused** size (FR-4's grow, `CALM_FOCUS_SCALE`), because a focused pill grows toward ▶.
- **▶ never moves** (FR-2, FR-14). It is the groups beside it that give way, in the order below. Each step is taken only
  when the one before it is not enough.
- **Fitting is measured, not estimated.** The decision reads the laid-out width of each control's actual text, in the
  viewer's language, on the actual row width. `calmRightGroupReachesPlay`'s 124 dp / 52 dp guess goes. The key walk
  (FR-3, FR-14) and the drawing still come from the same list, so they cannot disagree.
- **The TV, right group** (*Audio & Subs · Next · Speakers*, then picture in picture and full screen):
  1. Picture in picture and full screen go (FR-14's rule, unchanged except that it is now measured).
  2. **Speakers drops its word.** The button draws its glyph and the room alone (🔈 *Stue*, 🔈 *Stue + 1*). The
     speaker glyph already says what it is.
  3. **The room's name is shortened** with *…* at its end, down to one character and *…*. *+ n* stays whole.
  - *Audio & Subs*, *Next*, *Previous* and *Episodes* are never shortened. With Speakers at step 3, they fit on the
    960 dp stage in en, da and fo, and a test holds that (below). If a later word breaks it, the test fails. The
    row does not.
- **The TV, left group** (*Previous · Episodes*): it fits in all three tables with the same gap. It has no ladder,
  and the same test holds it.
- **The desktop and Ravilo Web** (FR-10's row; the volume on the left, −10 · ▶ · +30, then *Audio & Subs ·
  Episodes · Next*, picture in picture and full screen):
  1. **The worded pills drop their words**, from the right: *Next*, then *Episodes*, then *Audio & Subs*. Each keeps
     its glyph in a 44 dp target, the way picture in picture and full screen are drawn already.
  2. **The volume folds to its speaker button.** A click still mutes, and the slider is not drawn.
  3. **The row becomes the phone's sideways row** (FR-9): −10 · ▶ · +30, *Audio & Subs*, then ⋯ with what does not
     fit, in FR-9's order. The volume is not drawn; the keyboard's volume keys still work.
  Each step comes back, in reverse order, when the window grows.
- **The phone held sideways** (FR-9) already keeps its right group to *Audio & Subs · ⋯*. The rule holds for it, and
  the test proves it at a 640 dp row. It has no ladder.
  - **Amendment 2026-12-27 (DEB-11124), measured:** that premise was wrong. At a 640 dp row *Audio & Subs* starts 22 dp
    *inside* +30's right edge in English (392 dp against 414 dp), and the right group needs a row of about 716 dp to keep
    the gap. So the phone has one step: when the measured group (*Audio & Subs* with its word, 10 dp, ⋯) would come within
    16 dp of +30, *Audio & Subs* draws its glyph alone in a 48 dp square, in the pill's own fill. Its screen-reader name stays
    *Audio & Subs*. It comes back when the row is wide enough. The desktop's ladder (DEB-11125) ends on this row, so this
    is also what its step 3 lands on.
- **Amendment 2026-12-27 (DEB-11125), measured: what the desktop's ladder lands on, and where it stops holding.** The
  ladder above is built (`calmDesktopFit`, from the laid-out text in the viewer's language on the row's own width). Read
  from the composed row, an episode, English, the row being the window less 40 dp a side:
  - **A Mac or Linux window** (full screen is the only icon): step 0 at 1280 dp; step 1 at 960 dp (*Next* and *Episodes*
    have lost their words, *Audio & Subs* keeps its own) and from 816 to 720 dp (every word gone); step 3 from 600 dp.
    **Ravilo Web** (picture in picture as well) goes sideways from 720 dp. Danish gives way earlier, its words being longer.
  - **Step 2 is reached only by a short group**, a film (*Audio & Subs* and full screen) at about 492 to 640 dp. An
    episode's group with every word gone (206 dp on the Mac) is wider than the 172 dp the volume takes unfolded, so
    the episode goes sideways before its volume folds. The order is kept; the step simply has nothing to do there.
  - **Step 3 holds the 16 dp from a 492 dp window**: *Audio & Subs* as its glyph, 10 dp and ⋯ are 98 dp, and each
    half-row has its half less the centre group's 92 dp and the 16 dp gap, which is 98 dp at a 412 dp row. **Below it
    nothing can**: at the window's 360 dp minimum the
    row is 280 dp, each side has 32 dp, and the smallest control is 44 dp. The build lands on step 3 there as well and
    *Audio & Subs* stands inside +30; the test at 360 dp holds the step and says so, not the gap.
  - **Settled 2026-12-27 (Bárður, DEB-11125): a step 4, not a higher window minimum.**
    4. **When step 3 does not keep the gap, the side margin goes from 40 to 16 dp and *Audio & Subs* moves into ⋯**, at
       the top of its list, before FR-9's order. ⋯ then stands alone on the right. At the 360 dp minimum the row is
       328 dp and each side has 164 − 92 − 16 = 56 dp, which holds ⋯'s 44 dp. So the rule holds at every width the window
       allows. The key walk at step 4 is −10, ▶ and +30, because ⋯ is not a stop on this row (step 3). *Audio & Subs* is one
       click deeper, under ⋯. Its screen-reader name stays whole. Step 4 is measured like the rest, and it comes back
       before step 3 when the window grows.

    **Why not a 492 dp window minimum:** the minimum (`Main.kt`) covers every screen of the Mac and Linux app, not just
    the player, so raising it would take a narrow window away from Home and the library to fix one row. It also leaves
    Ravilo Web without a floor. Step 4 does the same thing the ladder already does: what does not fit goes into ⋯.
  - ⋯ on the desktop holds *Episodes*, *Next*, picture in picture and full screen, in FR-9's order and without *Lock*
    (the desktop has none) or *Rotate*. The key walk at step 3 is −10, ▶, +30 and *Audio & Subs*: ⋯ is not a stop, as on the phone.
- **Unchanged by the ladder:**
  - Every control's screen-reader name stays whole: *Speakers · Stue*, *Next*, and so on, whatever is drawn.
  - The key order (FR-14) and the first focus (▶) do not change. Step 1 on the TV drops picture in picture and full
    screen from the walk, as FR-14's build note says.
  - The speaker's panel, its words and its focus (FR-20) do not change.

### FR-22 — The panel still names the room in full

The room's name can now be shortened on the row (FR-21 step 3). The film-sound panel that Speakers opens already
names it: its header reads *Speakers* with *On {room}* beside it (`sound.on_speaker`), and each room has its own row.
A viewer who sees *🔈 Stofu h…* on the row reads the full name one OK away. This is the shipped panel, kept on
purpose. Nothing is built for it.

### Acceptance

1. **The owner's case, TV:** a film or an episode plays on Android TV in Danish and in Faroese, with the sound moved
   to a speaker named *Stue*, and then to one with a long name (24 characters or more). In every state, with any
   control focused, ▶ is whole, and no pill stands within 16 dp of it. Speakers draws *Højttalere · Stue* when that
   fits, 🔈 *Stue* when it does not, and 🔈 *{long nam…}* when even that does not fit.
2. **Desktop:** an episode in a Mac or Linux window, at 1280, 960, 720, 600 and 360 dp wide. ▶, −10 and +30 are
   clear at each width, and the steps come and go in FR-21's order as the window is resized.
3. **Unit tests** (`:ravilo-ui:desktopTest`, the row composed at the surface's width, measured from the laid-out
   nodes):
   - TV, 960 dp, en, da and fo: an episode with Previous, Next and Speakers on a 4-character room and on a
     32-character room. Each pill's bounds, at the focused size, stay 16 dp clear of ▶. The step the row lands on is
     asserted (en with *Stue*: step 0; the 32-character room: step 3).
   - TV: the left group in en, da and fo is clear of ▶.
   - Desktop at each width in acceptance 2, en and da: clear of the centre group, and the step asserted.
   - Phone sideways at 640 dp: clear.
   - The screen-reader name of Speakers is *Speakers · {room}* at every step.
   - The key walk equals the drawn items at every step.
4. **On-device proof** goes to the QA queue, TV first. That means the Stue TV's case, or the lab TV's with any Cast
   speaker. The Mac's case comes second.

### Build

Two pieces, each `blocked` by the one before, both before FR-17 ships:
1. **The TV:** FR-21's measuring, the TV's right-group ladder and the TV and phone tests.
2. **The desktop and web:** FR-21's desktop ladder and its tests.

## Amendment 2026-12-27: the slot sits low while the controls are hidden (DEB-11168)

> Owner, on DEB-11168: *"The up next section is shown too high in the new media player"*.

**What happens today.** FR-7 puts Skip Intro and the Next-up card in one slot, one gap above the bar, **whether the
chrome is up or not**, and FR-8 says the card then never moves. The build does exactly that (`calmSlotBottom`,
`PlayerCalmSlot.kt`). On the TV the card's foot stands 126 dp above the screen's bottom edge, which is about a quarter
of the way up the picture (tv-22). While the controls are hidden there is no bar under it, so the card floats
mid-picture over the credits. That is most of the time it is up, because the controls hide on their own while the
credits play. The old player draws the card at the very bottom.

The round chose the high place so that the card would not cover the row when a key brings the controls up (`REPORT.md`
§ *Skip Intro and Next up*, item 6). That reason holds only while the controls are up. So the slot now has two places,
and it follows the controls between them.

This replaces the following lines with FR-23:
- in FR-7, *one gap above the bar, whether the chrome is up or not*;
- in FR-8's table, *then it never moves*;
- in the first Acceptance, item 5's *one gap above the bar*.

### FR-23 — The slot stands at the foot while the controls are hidden, and above the bar while they show

- **Controls hidden:** the slot's foot stands on the chrome's own foot, which is the line the row's bottom edge stands
  on when the row is up. Its right edge stays where it is.
  - TV: 27 dp from the bottom (`tvSafeV`).
  - Phone held sideways: 8 dp, inside the notch and the gesture bar, as today.
  - Desktop and Ravilo Web: 26 dp.
  These are each surface's `padBottom` in `calmMetrics`.
- **Controls up:** the slot keeps today's place, one gap above the bar (`calmSlotBottom`), so it does not cover the row
  (tv-21, tv-23). Nothing about this place changes.
- **The slot follows the controls.** When the controls come up, the slot travels up with them. When they leave, it
  travels back down.
  - Up takes 300 ms, the chrome's arrival. Down takes 200 ms, the chrome's leaving.
  - Both use the journey curve, `cubic-bezier(.45,0,.2,1)`. It is a journey, so it does not fade.
  - Under reduced motion it is a cut, with the chrome.
  - The pause's dim, the paused card, a panel or the episode rail being open do not move the slot. Only the controls
    being up or hidden moves it.
- **Arrival and leaving are FR-8's, unchanged.** Skip Intro or the card appears in the place that matches the controls
  at that moment: fading in, rising 12 px for Skip Intro and 24 px for the card. It fades out where it stands. A
  journey that is under way when the card arrives or leaves carries on.
- **A journey changes nothing else.** The focused button, the keys the card holds, the countdown, and the ring all go on
  through it. Keys do what they do today while the card is up (FR-7): the press that brings the controls up does
  what it does today, and the card keeps Left, Right, OK and Back. A tap or click on a moving card presses it.
- **Both share the rule.** Skip Intro and the card are one slot (FR-7), so Skip Intro also stands at the foot while the
  controls are hidden. On the TV it is still reached with Up (R363), from wherever it stands.
- **The captions stand clear of the slot when it is low.** While the slot stands at the foot with Skip Intro or the card
  in it, the captions' bottom inset is the slot's top edge plus 8 dp. That means the foot, plus the slot's measured
  height, plus 8 dp. If R77's 28 dp floor is higher, the floor is used. When the slot is empty, the captions go back to
  the floor. They move on the chrome's fade timing, the way R251 lifts them. With the controls up, R251's lift above the
  band is unchanged.

### Acceptance

1. **The owner's case, TV:** play an episode to its credits marker and let the controls hide. The Next-up card stands
   bottom right, its foot level with where the row's foot would be, 27 dp from the bottom. Press a key: the controls
   come up, the card travels up to one gap above the bar, and it does not cover the row. When the controls hide again,
   the card travels back down. All the while the countdown runs and the focused button is the same.
2. **Skip Intro, TV:** in an intro with the controls hidden, Skip Intro stands at the same foot. Up still reaches it.
3. **Captions:** an episode with subtitles on reaches its credits with a long caption line on screen. The low card
   does not cover it.
4. **Phone held sideways and desktop:** the same three cases, on their own feet (8 dp inside the insets; 26 dp).
5. **Reduced motion on:** the journey is a cut.
6. **Unit tests** (`:ravilo-ui:desktopTest`):
   - In `PlayerCalmSlotTest`, compose the slot on each surface. With the controls hidden, the card's laid-out bottom
     edge is `padBottom` above the stage's bottom. With them up, it is `calmSlotBottom(surface)` above it. The same
     holds for Skip Intro.
   - In `SubtitleInsetTest`: the inset with a low slot of a given height is foot + height + 8 dp, never less than the
     28 dp floor; it is the floor with no slot; and with the controls up it is R251's value.

   On-device proof goes to the QA queue, TV first.

### Build

One piece, on DEB-11168: FR-23 on all three surfaces and its tests. It touches the slot (`PlayerCalmSlot.kt`) and the
caption inset (`PlayerScreen.kt`). There is no wire change, no new string, and no design round, because it is a
position rule between two places that were already drawn.

## Amendment 2026-12-28: the da and fo words are checked (DEB-11317)

> Owner, Decisions tab, 2026-12-28 (decision `49555bf5`, asked on DEB-11314): *"They're fine, cut v1.88"*. Then, on
> DEB-11314: *"Endar kl. {time} should be Liðugt kl. {time}"*.

This is the native-speaker check that FR-11 and FR-17's *Words* asked for before v1.88. It is done, and those two
sentences now record it rather than ask for it.

- **One word changes:** `player.ends_at` in fo is *Liðugt kl. {time}*, in place of *Endar kl. {time}*. FR-11's table
  carries the new word. The code change is DEB-11316's.
- **Every other word stands as drafted:** the rest of FR-11's table in da and fo, and FR-18's `settings.old_player` and
  `settings.old_player_sub` in da and fo.
- Nothing else changes: no key is added or removed, and the en words are untouched.

## Amendment 2026-12-31: focus in the player takes the theme's colour (DEB-11467)

The owner did not like the white face once he saw it across the TV app (DEB-11467, 2026-12-28): *"I feel that this
white color is not so beautiful."* He picked **B-flat** for the rest of the TV, where the face fills with the theme's
`focusRing` (`one-focus-look-on-the-tv-white-face-no-ring.md`, FR-13). Asked separately whether the player follows
(decision `66c88285`), he answered **"Player follows the new look"** (2026-12-29). He made that choice after he was
told that the theme colour misses this spec's 3 : 1 floor over white video in two themes. The pictures are Rannvá's
round DEB-11474 (`design/incoming/2026-12-29-tv-focus-colour-fill/`, frames `*-p1-player-bar`, `*-p2-player-button`,
`*-p3-player-tracks`).

### FR-24 — The player's focus is the theme's colour face

Replaces FR-4's first bullet. FR-4's other lines and FR-12 stand.

- **In focus**, every focusable control in the new player fills with the active theme's **`focusRing`** (aurora
  `#8E82FF`, midnight `#28E6D6`, noir `#FFCF6B`, graphite `#4F8EF0`) instead of `#ffffff`. Its label and glyph are
  `#0a0c13`, and it grows 5 %. This is the same face as the rest of the TV (that spec's FR-13): no glow, no lift, no ring,
  and the label changes colour in one step at the midpoint of the 150 ms.
- **The bar** keeps its own focus (it thickens and the knob grows). In focus, the played part and the knob take
  `focusRing`.
- **The panels** (Audio & Subs, the tracks panel, the episode rail's card focus in FR-16) follow. The rail's cards are
  pictures, so they take that spec's FR-7 line, which is already the same colour.
- **The theme's colour, never the title's.** A colour taken from the artwork can be near-white or near-black, and the
  dark label cannot sit on the latter.
- **The floor still holds.** In focus, a control is ≥ 3 : 1 against the page beside it, over plain white video too
  (FR-4, FR-12). Measured on the round's pictures, the bare `focusRing` there is 5.31 (midnight) and 5.71 (noir), but
  **2.69 (aurora) and 2.56 (graphite)**. In those two themes the shade behind the controls' row deepens until the focused
  face clears 3 : 1 over white video. Rannvá measures that shade value, and also Skip Intro and the Next-up card under the
  new face, before the build. If a value cannot be reached without the shade looking heavy on normal video, that goes
  back to the owner with the pictures. The floor is not silently dropped.
- **Unchanged:** the phone, the mouse and touch show no focus (R298). The player stays dark in every skin (`KeepDark`).
  The desktop's player is out of scope.

- **Amendment 2026-12-31 (DEB-11753, from DEB-11752's measurement, `design/incoming/2026-12-31-player-colour-focus-shade/REPORT.md`)** — what the build
  settled where FR-24 says "Rannvá measures":
  - **The starting numbers are 2.03 (aurora) and 1.93 (graphite), not 2.69 / 2.56.** Measured on the shipped chrome (a linear ramp to 82 %, resting buttons in
    white 14 % / 10 %), the bare `focusRing` against the page at the focused ▶'s top is 2.03 / 1.93 aurora / graphite and 4.00 / 4.30 midnight / noir.
  - **The shade becomes a shelf.** The bottom shade is clear at 300 dp as today, eases to its value at 117 dp (the top of the bar's band) and holds it to the foot,
    never lighter than today's ramp: **aurora 74 %, graphite 76 %, midnight 56 %, noir 54 %**. That holds the face ≥ 3 : 1 against the page for the row and the
    bar over white video in all four themes (3.23 / 3.33 for aurora / graphite at the ▶, 3.1 or more at the knob). The stops are `calmShelfStops`.
  - **The bar in focus has a dark groove.** The shelf alone leaves the `focusRing` knob under 3 : 1 against the white 24 % / 30 % track in every theme (1.6 and
    1.1 in aurora). While the bar has focus its unplayed track is `#0a0c13` at 60 % and the buffered part white at 12 % over it; the knob against them is 3.47 or more.
  - **Skip Intro's tight shade is drawn inside the face's growth** (so it grows with it), in every theme, and its strength is 1.00 (aurora) / 1.02 (graphite),
    midnight and noir keeping today's 0.64. **The Next-up card needs nothing** (5.57 or more against its own ground).
  - **▶ grows 5 %, as every control does** (it grew 7 %); a full-width row in a panel (Audio & Subs, the tracks panel, Speakers) fills with the colour and grows nothing.
  - **Decided by the owner 2026-12-31 (decision `3b9c8d75`, *Keep the gentle band*): the lighter shelf stands.** Holding the face ≥ 3 : 1 against its *own
    resting control* over white video (▶ against a resting ▶ is 2.14 / 2.18 in aurora / graphite on the shelf above) would take an 86 % / 88 % shelf, which reads
    like a letterbox bar on normal video. The owner chose the film over that one pair. So **in aurora and graphite, over plain white video, the focused face
    against a resting control of the row is an accepted exception to FR-4's 3 : 1** (2.14–2.46 : 1). The face against the page, the label, and every other
    floor in FR-4 and FR-12 still hold. The face is the row's only coloured control, and it grows 5 %.

- **Amendment 2027-01-01 (DEB-11994, QA's finding on DEB-11763)** — a *key's* focus is the theme's face on the desktop and Ravilo Web too. FR-10's "no focus on a
  pointer" is about the **mouse**: the desktop chrome drew every focused control as the lifted grey, so Tab and the arrows on Ravilo Web walked a grey face with a
  white label (`+30` about #3C3B3B, Audio & Subs about #504C4C) where FR-24 says the `focusRing` face with a #0a0c13 label.
  - **Who put the focus there decides the look.** A control the mouse entered (a hover) is the lifted grey and grows nothing, as FR-10 says. A control a key moved
    focus to (Tab, the arrows, the keyboard's walk of the row) is FR-24's face on every surface: the theme's `focusRing`, the #0a0c13 label and glyph, grown 5 %, no
    halo. The play button's accent gradient gives way to the face as it comes in (it does not paint over it) and its glyph takes the dark ink; −10 / +30 grow 5 % too.
  - **A later hover wins, and a later key wins back.** The last of the two to move focus is the one drawn; the mouse parked on a control does not turn a key's face
    into a lift, since a hover only fires on entering.
  - **Unchanged:** the phone draws no focus (its touch), the bar's own focus, and the row's layout: the 10 dp gap between pills already holds a 5 % growth.

- **Amendment 2027-01-01 (DEB-12011, QA's finding on DEB-12005)** — the same rule holds for **Skip Intro**. The pill lives in the slot, outside the chrome, so DEB-11994's
  flag never reached it: on the desktop a key's focus (Up from the bar inside the intro) drew the lifted grey (#4F434D in graphite) with a white label. A key's focus on
  Skip Intro is the theme's `focusRing` face, the #0a0c13 label and glyph, grown 5 %, on every surface; only the mouse's focus is the lifted grey. The phone draws no focus.
  **Not yet measured:** the Audio & Subs sheet's rows and the Next-up card's buttons keep their lift on a pointer surface, unmeasured after a key. A finding on either is a new row.

## Amendment 2027-01-01 (DEB-11787) — a tap jumps, a hold glides

Owner, DEB-11787, decisions `c1c57140` and `e4d9a19c`. [`fast-forward-and-rewind-a-tap-jumps-a-hold-glides.md`](fast-forward-and-rewind-a-tap-jumps-a-hold-glides.md) takes over:

- **FR-3's bar:** Left and Right still take −10 s and +30 s with the picture, but the seek lands **0.8 s** after the last
  press, not 1.5 s. A held key glides, from 30× and doubling every 0.8 s up to max(240×, runtime ÷ 5 s), instead of repeating a step (its FR-1 and FR-2).
- **FR-3's unchanged hidden-controls rules:** with the controls hidden, ← / → now seek, as ◀◀ / ▶▶ do, and the controls
  come up with focus on the bar. Up and Down keep R350's rule (its FR-2).
- **FR-10's keyboard:** the arrows still seek 10 / 30 s, with the same landing and glide. On Ravilo Web, ← / → with the
  controls hidden seek too.
- **FR-9's phone:** −10 / +30 and the double-taps add up and land once, and a sideways swipe on the video scrubs
  (its FR-4).

## Amendment 2027-01-02 (DEB-12228, QA's finding on DEB-11053) — a click on an episode card in the rail plays it

FR-16's rail drew its cards with no pointer handler: the phone's season sheet (R244 FR-R244-11) picks on a tap, the TV picks with OK, and a mouse on the Mac, the
desktop and Ravilo Web had no way to pick at all (a click on a card did nothing, the rail stayed open). FR-5's "Touch and mouse choose directly" holds for the rail too.

- **A click on a card picks it, as OK on it does.** The card takes the rail's focus and the pick is `chooseEpisode`: on the playing card the rail closes; on any other
  it starts that episode with the same start, resume point and track choices as OK and as *Previous* (FR-15). The whole card is the target, still and plate alike.
- **A click draws no focus** (FR-4, R298: the mouse shows none); the rail's key focus and its look are unchanged.
- **The keys keep working after a click.** A card is a focus target and goes with the rail, so when the rail closes the player's key handler takes the focus back
  (DEB-10460's rule for the panels), or the next Esc would reach nothing.
- **Not measured:** that Left / Right / OK move the rail's focus after the rail was opened by a mouse click on *Episodes* (DEB-11053 saw no card move). The keys are
  `PlayerScreenState`'s `epRailOpen` branches and are unchanged here; a finding on them after this lands is a new row.

Acceptance: a desktop test clicks the second card of a rail whose playing card is the first and sees that entry picked; a click on the playing card picks its own index
(`chooseEpisode` closes the rail). The real-mouse click on a Mac is the QA row's check.
