# Each viewer chooses when, or whether, Ravilo asks "Are you still watching?"

Task: DEB-8666

> Owner, 2026-12-14 (DEB-8666): *"Now with the "are you still watching" feature. We want to provide a default, but also
> a user specific setting across the user devices for controlling when or if it should have this feature enabled"*.

## Scope

The ask itself is [`are-you-still-watching.md`](are-you-still-watching.md) (DEB-5843), asked after ten unattended
episodes since DEB-6167. This spec turns that fixed ten into a value with a household default and a per-viewer choice,
using the behaviour overlay every viewer setting already lives in (R162). The value is stored on the server against the
viewer, so a choice made on the phone holds on the TV, the Samsung, the Chromecast, the Mac and Ravilo Web.

- **In:** one new behaviour field, `still_watching_episodes`; the three players read it; a row in every client's
  Settings; a row in the admin's Ravilo page.
- **Unchanged:** what counts as input (FR-2 of DEB-5843), the ask's card on each player (FR-3, FR-5, FR-6), the
  30-minute close (FR-4), the Cast `still_watching` field (FR-7), the TV-class 90-minute clock, and *Autoplay next
  episode* off still meaning nothing advances and nothing asks.
- **Wire:** additive only (FR-2). No route, no schema migration: the overlay is already a JSON record per viewer.
- **No design round.** Each surface gets one more row built from the choice control it already draws for Language. No
  new layout, colour or motion.

Amends, each with a dated note in its own file: [`are-you-still-watching.md`](are-you-still-watching.md) (FR-1's *"No
setting"*), [`continue-watching-progress-is-not-a-viewer-setting.md`](continue-watching-progress-is-not-a-viewer-setting.md)
(FR-1, *Playback holds Autoplay alone*) and [`ravilo-on-a-samsung-tv-is-a-full-app.md`](ravilo-on-a-samsung-tv-is-a-full-app.md)
(FR-11's Playback section).

## What the code does today (read against `main` `c780314cf`)

- **The rule is one constant.** `STILL_WATCHING_EPISODES = 10` in `shared/.../tv/StillWatching.kt`;
  `stillWatchingDue(unattended, sinceInputMs, tvClass)` reads it, and `StillWatching.decide` / `askIsDue` call that.
  The `ravilo-ui` player (`PlayerScreenState.kt`, through `StillWatchingTracker`), the Samsung app (`Screen.kt:991`) and
  the Chromecast receiver (`Receiver.kt:2217`, `:2231`) all go through it.
- **Every player already holds the viewer's resolved config** and reads `autoplay_next` from it: `ravilo-ui` at
  `PlayerScreenState.kt:837`, the Samsung app through `config` (fetched when the viewer changes), the receiver through
  `api.getConfig()` with the sender's device token (`Receiver.kt:858`), so the caster's own value.
- **R162's overlay is built and shipped.** `BehaviourOverlay` (`Models.kt`) is stored per viewer as JSON
  (`raviloBehaviourQueries`); each field has a value and a writer (`viewer` from `PUT /api/tv/settings`, `admin` from
  `PUT /api/tv/admin/behaviour`). `RaviloConfigService.resolveBehaviour` resolves viewer → admin → global default, and
  the resolved value is written into the `RaviloConfig` each client reads. `skip_secs` is the precedent for a number:
  snapped to 4/6/8 (`snapSkipSecs`).
- **Settings already has a Playback section** holding *Autoplay next episode* alone (DEB-6479), on the TV/phone layout
  (`SettingsContent`), the Mac layout (`DesktopSettingsPanel`), the Linux layout (`GnomePreferences`) and the Samsung
  (`ScreenSettings.kt`, `#set-autoplay-next`). Each layout also draws a row of choices for Language: pills on TV and
  phone, `DeskChoice` on the Mac, `AdwCombo` on Linux, `set-choices` targets on the Samsung.

## Prior art

Netflix offers no count to choose; it asks after three episodes (on TVs, three and 90 minutes) and the only way out is
turning autoplay off. A per-device preference would have to be set again on every screen; this one follows the viewer,
which is what the owner asked for. Ten stays the default (DEB-6167); Off and a shorter run are the viewer's to pick.

## Requirements

### FR-1 — One value, with a default and a per-viewer choice
*Amended 2026-12-17 (DEB-8928): 0 or 1–99, clamped, not snapped — FR-1a below.*

`still_watching_episodes` is how many episodes in a row start by themselves before the next one asks. It takes one of
**0, 3, 5 and 10**; 0 means **never ask**.
- **The household default** is a field of the global Ravilo config, set on the admin's Ravilo page. It starts at
  **10**, today's behaviour, so nothing changes for anyone until someone picks something else.
- **A viewer's choice** is a field of R162's behaviour overlay, written by the viewer from Settings on any device
  (writer `viewer`) or by the admin for that viewer (writer `admin`). Resolution is R162's: viewer entry → admin entry →
  household default. A choice equal to the default is stored as *follow the default* (FR-R162-3), so a later change of
  the default still reaches that viewer.
- **The server snaps** any other number, on every write path (the global save, `PUT /api/tv/settings`, the admin's
  per-viewer PUT) and on resolve: below 1 → 0; 1–3 → 3; 4–7 → 5; 8 and above → 10. As `skip_secs` does, so a hand-made
  request can never store a value no client can draw.

### FR-2 — The wire (additive)
*Amended 2026-12-17 (DEB-8928): `still_watching_default` added — FR-2a below.*

- `RaviloConfig` gains `@SerialName("still_watching_episodes") val stillWatchingEpisodes: Int = 10`.
- `BehaviourOverlay` gains `still_watching_episodes: Int?` and `still_watching_episodes_writer: String?`.
- `ResolvedBehaviour` gains `still_watching_episodes: ResolvedBehaviourField<Int>`, defaulted to `(10, "global")` so an
  admin page from before this decodes the answer (as R338's theme fields are).
- `ViewerSettingsRequest` gains `still_watching_episodes: Int? = null` (null = unchanged), and the admin's reset
  (`DELETE /tv/admin/behaviour`) accepts the field name `still_watching_episodes`.

An installed app or receiver from before this ignores the field and keeps its built-in ten. A new app on a server from
before this reads the default, 10: the same behaviour as today. Nothing is removed or retyped.

### FR-3 — The rule takes the count
`stillWatchingDue` takes the count as a parameter, defaulted to `STILL_WATCHING_EPISODES` (which stays, as the default):
- **0 → never due.** The next episode always starts when the countdown runs out, as with no rule at all; the
  unattended count may go on counting and is harmless.
- **n → due** when this auto-advance would be the n-th unattended one, and on a TV-class player also only once 90
  minutes have passed since the last input (unchanged).
- `StillWatching.askIsDue` and `decide` take the count from their caller. The rule still runs only when a countdown
  ends (DEB-5843 FR-2's performance note): the count is one `Int` read from the config the player already holds.

### FR-4 — Each player asks with the viewer's own count
- **`ravilo-ui`** reads `stillWatchingEpisodes` from the config it already reads `autoplayNext` from, at the moment the
  countdown ends.
- **Samsung** reads it from `config` at `advanceOrAsk()`.
- **Chromecast** reads it from the caster's config (the one `api.getConfig()` loaded with the sender's device token),
  at the countdown's end and at DEB-8650's hold check (`Receiver.kt:2217`): the hold is kept only when the ask is due
  with this count, so with 0 an episode is never held short of its end.
- A choice changed during a play applies at the latest from the next episode on `ravilo-ui` and the Samsung, and from
  the next cast on the Chromecast. An ask already on screen stays until answered or closed.

### FR-5 — Settings on every client
*Amended 2026-12-17 (DEB-8928): a switch and a count replace the four choices — FR-5a below.*

In the **Playback** section, directly under *Autoplay next episode*, one row: **Ask if I'm still watching**
(`settings.still_watching`), with a line under it (`settings.still_watching_sub`): *After this many episodes in a row,
if nobody touches anything.* Four choices: **Off** (`off`, the existing key), **3**, **5**, **10**. The resolved value is
the one shown selected.
- **TV and phone (`SettingsContent`)**: a row of four pills, drawn as the Language pills are. On the TV, Down from
  *Autoplay next episode* goes to the selected pill; Left and Right move along the pills; Up goes back to *Autoplay next
  episode*; Down goes where Down from *Autoplay next episode* goes today. Select picks. Up from the row below the pills (Home screen, or Account)
  lands on the selected pill, so the row is not skipped going back.
- **Mac (`DesktopSettingsPanel`)**: four `DeskChoice` pills under the switch.
- **Linux (`GnomePreferences`)**: an `AdwCombo` row with the four choices and the line as its subtitle.
- **Samsung (`ScreenSettings.kt`)**: a `set-choices` group under `#set-autoplay-next`, ids `set-still-watching-0`,
  `-3`, `-5`, `-10`, drawn as the Language targets are. Down from `#set-autoplay-next` lands on the selected one; Down
  from the group goes to `#set-change-server`.
- **A pick writes at once** with `PUT /api/tv/settings {"still_watching_episodes": n}`, through the store each layout
  already uses for *Autoplay next episode*: the loaded config takes the new value at once, and a failed write puts the
  old one back (`SettingsStore`, `ScreenPlaybackSwitches.flip`).
- The row shows whether *Autoplay next episode* is on or off. With autoplay off nothing asks whatever the choice; the
  row is not greyed and does not move the focus chain.

### FR-6 — The admin's Ravilo page
*Amended 2026-12-17 (DEB-8928): a number field replaces the `<select>` — FR-6a below.*

In the Behaviour section (R162), one row: **Ask "Are you still watching?" after**, a `<select>` of *Never*, *3
episodes*, *5 episodes*, *10 episodes*.
- **Global scope** sets the household default (`#beh-still-watching`), saved with the rest of the global config.
- **User scope** (`#beh-u-still-watching`) shows R162's state chip for the field (*Following global* / *Overridden for
  ‹user›* / *✱ Set by viewer*), and a reset (`beh-reset-still_watching_episodes`). A viewer-set value is reset-only in
  the editor, as for every viewer-written field (R162 addendum 3).
- Existing `.beh-row` / `.beh-state` classes in `wf.css`; no new CSS. The admin page renders server state only.

### FR-7 — Viewer text
*Amended 2026-12-17 (DEB-8928): three more keys — FR-7a below.*

New keys in `i18n/en.json`, with Danish and Faroese in the same commit, each noted *"DEB-8666 — draft, review before
release"* in the `{"text", "note"}` form `player.still_watching` uses:

| Key | English | Danish (draft) | Faroese (draft) |
|---|---|---|---|
| `settings.still_watching` | Ask if I'm still watching | Spørg om jeg stadig ser med | Spyr um eg enn hyggi |
| `settings.still_watching_sub` | After this many episodes in a row, if nobody touches anything. | Efter så mange episoder i træk, hvis ingen rører noget. | Eftir so nógvar partar á rað, um eingin nertir við nakað. |

*Off* reuses `off`. The numbers are not strings. The admin's labels are English, like the rest of that page.

## Acceptance

1. A viewer with nothing chosen and the default at 10 sees exactly today's behaviour on every player.
2. Set **3** on the phone. Without touching the TV: on Android TV (as that viewer) episodes 2 and 3 start by
   themselves and the one after the 3rd asks, provided 90 minutes have passed; on the phone it asks after the 3rd
   untouched episode with no clock. The TV's Settings shows *3* selected.
3. Set **Off** on the Samsung. On the Samsung and when that viewer casts, a whole season plays through with no ask, and
   on the Chromecast no episode is held short of its end (DEB-8650's hold does not happen).
4. The admin sets the household default to **5**. A viewer who never chose gets 5 on their next episode; a viewer who
   chose 3 keeps 3, and the admin page shows *✱ Set by viewer* for them with only a reset.
5. `PUT /api/tv/settings {"still_watching_episodes": 7}` stores 5; `-1` stores 0.
6. An installed app from before this, against the new server, asks after ten as today. A new app against an old server
   asks after ten.
7. TV D-pad: Settings → Down from *Autoplay next episode* reaches the pills, Left/Right moves, Down leaves to the row
   below. No other hop in Settings changes.

## Build order

One engineer. Slices 2–4 follow slice 1; 3 and 4 are independent of each other.

1. **FR-1, FR-2, FR-3 — the value, the wire and the rule.** `shared/.../tv/Models.kt` (`RaviloConfig`,
   `BehaviourOverlay`, `ResolvedBehaviour`, `ViewerSettingsRequest`), `shared/.../tv/StillWatching.kt` (the count
   parameter), `shared/.../tv/TvApiClient.kt` (`putViewerSettings` gains the parameter),
   `src/linuxX64Main/.../tv/RaviloConfigService.kt` (snap, resolve, the viewer write, `setAdminStillWatchingEpisodes`,
   reset, the global save), `src/linuxX64Main/.../server/routes/TvRoutes.kt` (both PUTs). Proof:
   `:shared:desktopTest --tests '*StillWatching*'` (0 never due; 3 and 5 due at the 3rd and 5th; the TV clock still
   applies) and a new `linuxX64Test --tests '*StillWatchingConfig*'` beside `ThemeConfigTest` (resolution order, snapping on every
   path, follow-default on equal, reset), plus the wire contract test for the new fields' defaults.
2. **FR-4 — the three players read it.** `ravilo-ui/.../screens/PlayerScreenState.kt` (and `StillWatchingTracker`),
   `ravilo-screen/.../Screen.kt`, `ravilo-cast/.../Receiver.kt` (both call sites). Proof:
   `:ravilo-ui:desktopTest --tests '*StillWatchingPlayer*'` (a count of 3 asks at the 3rd; 0 never asks), and a case each
   in `tests/e2e/ravilo-screen-credits.spec.ts` and `tests/e2e/cast-receiver.spec.ts` with a config of 0 (no ask, no
   hold) and of 3 (`toThirdCard` with the count from the config).
3. **FR-5, FR-7 — Settings on every client.** `ravilo-ui/.../screens/SettingsScreen.kt` (the store's save, the three
   layouts, the TV focus chain), `ravilo-screen/.../ScreenSettings.kt`, `i18n/*.json`. Proof:
   `:ravilo-ui:desktopTest` (a pick writes the value and a failed write puts it back), `:ravilo-screen:compileKotlinJs`
   and `scripts/check-ravilo-strings.sh`.
4. **FR-6 — the admin row.** `src/wasmJsMain/.../ui/RaviloConfig.kt`. The admin has no unit tests; proof is the wasm compile
   and the page opened in both scopes, read against FR-6 (a screenshot on the task).

Device check on a QA row after slice 3: acceptance 2, 3 and 7 on Android TV, the phone, the Samsung lab TV and the
Chromecast.

## Amendment 2026-12-17 (DEB-8928) — a number the viewer sets, not four choices

> Owner, 2026-12-17 (on DEB-8728): *"just choosing "3", "5" or "10" is not very flexible. Can we make it better with a
> number input (friendly to touch, dpads and mouses, based on their environment). This way we can still default to our
> default, but the user can very easily change it to whatever they want"*. Scoped yes by Tróndur on DEB-8928.

This replaces FR-1's four values and its snap, FR-5's row of choices and FR-6's `<select>`, and adds one field to FR-2.
**FR-3 and FR-4 are unchanged:** `stillWatchingDue` already takes any count, so every player built from DEB-8666 on asks
after a stored 7 at the 7th without knowing this amendment exists. **Design round:** DEB-8930 drew the count's control on
the five layouts, and the owner's pick is written into FR-5a.

### FR-1a — Off, or a count from 1 to 99
`still_watching_episodes` is **0 (never ask) or 1 to 99**. The default stays **10**.
- **The server clamps** instead of snapping, on every path FR-1 names (the global save, `PUT /api/tv/settings`, the
  admin's per-viewer PUT) and on resolve: below 1 → 0; 1–99 as given; above 99 → 99. `snapStillWatchingEpisodes`
  becomes `clampStillWatchingEpisodes`; `STILL_WATCHING_OPTIONS` goes, and `STILL_WATCHING_MAX = 99` sits beside
  `STILL_WATCHING_EPISODES`.
- **Why 99:** two digits. Every control in FR-5a holds at most two, so a third key press cannot make 100 or 1000, and 99
  unattended episodes is more than a day of any series. **Why 1:** asking after every episode is a real choice. 0 is Off
  and means nothing else.
- Values already stored (0, 3, 5, 10) are all in range: no migration, nothing rewritten.
- R162's rules stand: a value equal to the household default is stored as *follow the default*.

### FR-2a — The wire (additive)
- `RaviloConfig` gains `@SerialName("still_watching_default") val stillWatchingDefault: Int = 10`: the household
  default, clamped, filled by the server into every resolved config. It is read-only. The global save takes the default
  from `still_watching_episodes` as today and ignores this field. A client writes it when the viewer turns the ask back
  on (FR-5a), so that viewer follows the household default again.
- Nothing else changes name or type. `still_watching_episodes` stays an `Int` everywhere.

**Compatibility, read against `main` `021954356`.** Nothing an installed client does breaks on a count that is not 0, 3, 5
or 10:

| Who | What it does with a stored 7 (or 25) |
|---|---|
| A player from before DEB-8666 | Ignores the field and asks after 10, as today. |
| A player from DEB-8666 on (`ravilo-ui`, Samsung, receiver) | Asks after the 7th: `stillWatchingDue` takes any count. |
| DEB-8666's TV and phone Settings | No pill lit. Down from *Autoplay next episode* lands on the 10 pill (`stillSelected` falls back to the last pill). Picking a pill writes it. |
| DEB-8666's Mac Settings | No `DeskChoice` lit. |
| DEB-8666's Linux Settings | The combo reads `7` (`AdwCombo` shows the raw value when no option matches) and ticks nothing in its list. |
| DEB-8666's Samsung Settings | No `set-still-watching-*` target has `.cur`; Down from `#set-autoplay-next` lands on the nearest target. |
| A new client against a server from before this | It writes 7; the old server stores 5 (its snap) and pushes `config_changed`; Settings reads the config again (`SettingsStore.refresh` on `LocalLiveConfig`, the Samsung's `config_changed`) and shows **5**. That is what the server stored, the same rule as DEB-8671's failed-write revert. `still_watching_default` is absent there, so turning the ask on writes 10. |
| A server rolled back to a DEB-8666 build | Its resolve snaps a stored 7 to 5 and 25 to 10, so the viewer gets a nearby count, not an error. A value it writes again is snapped. |

The admin page ships inside the server, so it is never older than the server it talks to.

### FR-5a — Settings: a switch, and the count under it
Replaces FR-5's four choices. In **Playback**, directly under *Autoplay next episode*, two rows:
1. **Ask if I'm still watching** (`settings.still_watching`): a switch, drawn as *Autoplay next episode*'s on each
   layout. On when the count is 1–99, off when it is 0. **This is Off in one gesture on every client.** Turning it off
   writes 0. Turning it on writes `still_watching_default`.
2. **Episodes before asking** (`settings.still_watching_count`): the count, 1–99, with `settings.still_watching_sub`
   under it. **Shown only while the switch is on.** While the switch is off the row is not drawn and is not in the focus
   chain.

Both rows show whether *Autoplay next episode* is on or off, as FR-5 says.

**The look (DEB-8930; the owner picked *A · − n + everywhere* on 2026-12-17).** The round is
`design/incoming/2026-12-17-still-watching-count/`, and its `REPORT.md` and CSS carry the exact sizes and tokens.
- **Android TV, phone and Samsung draw the same control:** a round − key, the number, and a round + key at the end of a
  row that has the shape of the switch row above it. The TV and the phone are one component sized per class. The Samsung
  draws the same control in its `.set-switch`-shaped row.
- **On a D-pad, focus rings the whole row, never one key.** While the row is focused, both keys are lit. The key that the
  last Left or Right pressed fills with the accent for 200 ms, and under reduced motion that fill is a cut. Arrows (◀ ▶)
  in place of the keys were drawn and not chosen.
- **The ends:** at 1 the − key is drawn disabled, and at 99 the + key. This holds on every layout, including the Mac's
  ▼/▲.
- **The count's label is the same size as the switch rows above it** (15 sp on the TV), not the 16 sp of FR-5's old
  title. The line `settings.still_watching_sub` sits under the row, outside it, as every switch's line does. On Linux
  it is the row's subtitle.
- **The Mac** draws the field and the `NSStepper` ▲/▼ at the end of a `ToggleRow`-shaped row in its 600 dp Settings
  column. **Linux** draws `AdwSpinRow`'s end: the number, then − and +, as 32 px round buttons.
- **The phone's field** shows the numeric keyboard. That pad also has `-`, `,` and `.`, so the field takes digits only,
  two at most.

Its behaviour, by environment:
- **Every client.** A step is −1 or +1 and stops at 1 and 99. It does not wrap, and the button at that end is shown
  disabled. The number shown changes at once. **The write goes 1 s after the last step or digit**, or at once when focus
  leaves the count, so a run of steps sends **one** `PUT {"still_watching_episodes": n}`. While a write is waiting or in
  flight, a pushed config does not move the number: the echo of an earlier step never undoes the viewer's later ones.
  After the write, the pushed config is shown. A failed write puts back the number from before the run, as FR-5 says.
- **D-pad: Android TV (`SettingsContent`) and the Samsung.** The count is **one focus target**. Left steps −1 and Right
  +1; a held key repeats at the remote's rate. The number keys type: a digit replaces the number, a second digit within
  1.5 s makes two digits (1 then 5 → 15), and a third starts again. 0 or 00 on its own is ignored, because Off is the
  switch. Select does nothing more, since the number is already taken. Up and Down leave the count.
  - **Focus chain:** Down from *Autoplay next episode* → the switch → the count → the row FR-5's pills led to (Home
    screen or Account on Android TV, `#set-change-server` on the Samsung). Up walks the same way back, and Up from that
    row lands on the count. While the switch is off, Down from it goes straight to that row and Up from that row lands on
    the switch. These are DEB-8728's verified hops with one stop added.
  - **Samsung ids:** the switch is `#set-still-watching` and the count `#set-still-watching-count`. The four
    `set-still-watching-0/-3/-5/-10` targets go, and with them the `data-enter="cur"` entry that only they used. The app
    registers the keys `0`–`9` with `tvinputdevice` while Settings is open.
- **Touch: the phone (`SettingsContent`, compact).** A − button, the number and a + button, each at least 48 dp.
  Holding − or + repeats, starting after 400 ms and then every 120 ms. Tapping the number turns it into a field with the
  **numeric keyboard** (`KeyboardType.Number`) that takes two digits at most. Done or tapping away takes the value. An
  empty field or 0 puts the number back.
- **Mouse: the Mac (`DesktopSettingsPanel`) and Linux (`GnomePreferences`).** The Mac has a two-digit field with a
  stepper's ▲/▼ beside it, the macOS `NSStepper` pattern: typing, the arrows, and ↑/↓ while the field has focus all
  change it. Linux has an Adwaita spin row (`AdwSpinRow`'s shape): title, line, the number, − and +, and the number takes
  typing. The switch is `ToggleRow` on the Mac and `AdwRow` + `DeskSwitch` on Linux, as Autoplay's. Ravilo Web draws
  whichever of these layouts it draws today.

### FR-6a — The admin's Ravilo page
Both scopes' `<select>` (`#beh-still-watching`, `#beh-u-still-watching`) becomes `<input type="number" min="0" max="99"
step="1">` followed by *episodes · 0 = never*. An empty or non-number field saves nothing for that field, so the stored
value stays. The server clamps whatever arrives. FR-6's state chip, the disabled field under *✱ Set by viewer*, and the
reset all stay. Existing `.input` / `.beh-row` classes; no new CSS. The admin page renders server state only.

### FR-7a — Viewer text
New keys, with Danish and Faroese in the same commit, each noted *"DEB-8928 — draft, review before release"*:

| Key | English | Danish (draft) | Faroese (draft) |
|---|---|---|---|
| `settings.still_watching_count` | Episodes before asking | Episoder før der spørges | Partar áðrenn spurt verður |
| `settings.still_watching_fewer` | Fewer | Færre | Færri |
| `settings.still_watching_more` | More | Flere | Fleiri |

`_fewer` and `_more` are the − and + buttons' accessible labels (TalkBack, VoiceOver, Orca). They are never drawn.
`settings.still_watching` now titles the switch, and `settings.still_watching_sub` sits under the count. The number is
not a string. *Off* (`off`) is no longer used by this row.

### Acceptance (5 and 7 replaced; 1–4 and 6 stand, with *Off* meaning the switch)
5. `PUT /api/tv/settings {"still_watching_episodes": 7}` stores 7, `150` stores 99, and `-1` stores 0. The global save
   and the admin's per-viewer PUT clamp the same way.
7. TV D-pad: Down from *Autoplay next episode* → the switch → the count → the row below. Up walks back, and Up from the
   row below lands on the count. Left and Right step. With the switch off, the count is gone and Down from the switch
   reaches the row below. No other hop in Settings changes.
8. Seven taps on + on the phone from 10 send one PUT, `{"still_watching_episodes": 17}`. Without anyone touching the TV,
   its Settings reads 17, and it asks after the 17th untouched episode once 90 minutes have passed.
9. On the Samsung, turning the switch off is one gesture and one PUT of 0. Turning it on shows the household default.
   Typing 1 then 5 on the remote's number keys sets 15.
10. With a stored 7, a DEB-8666-era build on each surface opens Settings without a crash (no pill lit; Linux reads 7),
    and its player asks after the 7th.
11. A new app against a DEB-8666 server: picking 7 reads back as 5 after the push.

### Build order
One engineer; each slice is `blocked` by the one before it. Slice 2 also waits for DEB-8930's pictures.
1. **DEB-8931 — FR-1a, FR-2a, FR-6a: the range, the default field, the admin.** `shared/.../tv/StillWatching.kt`,
   `shared/.../tv/Models.kt`, `src/linuxX64Main/.../tv/RaviloConfigService.kt`, `src/wasmJsMain/.../ui/RaviloConfig.kt`.
   Proof: `:shared:desktopTest --tests '*StillWatching*'` (−1→0, 0, 1, 7, 99, 150→99), `linuxX64Test --tests
   '*StillWatchingConfig*'` (7 stored and resolved as 7 on all three paths; follow-default on equal;
   `still_watching_default` follows the household default), the wire contract test (an absent `still_watching_default`
   decodes as 10), and the wasm compile with the page opened in both scopes. It can ship alone: the table above is what
   every installed client does with it.
2. **DEB-8932 — FR-5a, FR-7a on `ravilo-ui`** (TV, phone, Mac, Linux). `ravilo-ui/.../screens/SettingsScreen.kt`,
   `i18n/*.json`. Proof: `:ravilo-ui:desktopTest` (seven steps send one PUT of 17; a push during the wait does not move
   the number; a failed write puts back the number from before the run; the switch writes 0, then the default), the TV
   walk in `SettingsFocusTest` (`:ravilo-ui:testDebugUnitTest`), `scripts/check-ravilo-strings.sh`.
3. **DEB-8933 — FR-5a on the Samsung.** `ravilo-screen/.../ScreenSettings.kt`, `ScreenFocus.kt` (a target that takes
   Left/Right instead of moving focus), `TizenPlatform.kt` (the digit keys). Proof:
   `tests/e2e/ravilo-screen-settings.spec.ts` (the walk, Right ×7 → one PUT of 17, typing 1 5 → 15, the switch),
   `:ravilo-screen:compileKotlinJs`.

The players and the receiver need no change.

**Device QA after slice 3**, in DEB-8728's shape: the Android TV D-pad walk (7), the phone by touch including the
numeric keyboard (8), the Mac and Linux with the mouse, the Samsung lab TV with the number keys (9), a failed write
putting the old number back, and **a typed 17 on one device reading back as 17 on a second**.
