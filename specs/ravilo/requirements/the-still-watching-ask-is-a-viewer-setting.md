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
In the Behaviour section (R162), one row: **Ask "Are you still watching?" after**, a `<select>` of *Never*, *3
episodes*, *5 episodes*, *10 episodes*.
- **Global scope** sets the household default (`#beh-still-watching`), saved with the rest of the global config.
- **User scope** (`#beh-u-still-watching`) shows R162's state chip for the field (*Following global* / *Overridden for
  ‹user›* / *✱ Set by viewer*), and a reset (`beh-reset-still_watching_episodes`). A viewer-set value is reset-only in
  the editor, as for every viewer-written field (R162 addendum 3).
- Existing `.beh-row` / `.beh-state` classes in `wf.css`; no new CSS. The admin page renders server state only.

### FR-7 — Viewer text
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
