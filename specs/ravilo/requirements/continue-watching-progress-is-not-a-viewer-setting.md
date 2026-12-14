# Continue Watching progress is not a viewer setting

Task: DEB-6479

> Owner, 2026-11-30 (DEB-6479): *"Currently, users are allowed to disable the "Show progress on Continue Watching",
> let's remove this setting from ravilo. We only want to remove the setting, so users can change this themselves.
> Everything in Jellystructure stays the same and after this removal, nothing actually changes in the Ravilo user
> experience, except that this setting is gone."*

Read as *so users can **not** change this themselves*: the switch goes, and nothing else moves.

## Scope

Client-only, every Ravilo client that draws the switch: the three Compose Settings layouts in `ravilo-ui` (TV, desktop,
phone and Ravilo Web) and the Samsung's Settings page in `ravilo-screen`. The backend, the admin and the wire are not
touched. Supersedes, for the switch only: the Playback toggle Compose Settings has carried since R15 (that spec was
pruned; R350 FR-16 only cites the toggle as where focus used to land) and the Samsung spec's FR-11 *Playback* amendment
of 2026-11-25 (DEB-5621), which carries a dated amendment pointing here. No design round: a row is
taken away and no new surface is drawn.

## What the apps do today (read against `main` `6d885dada`)

- **Compose (`SettingsScreen.kt`).** The Playback section has two switches, *Show progress on Continue Watching*
  (`settings.show_progress`) and *Autoplay next episode*. The switch writes `putViewerSettings(showContinueProgress = …)`
  through `SettingsStore.saveShowContinueProgress`. It is drawn three times: the TV layout (`ToggleRow` with
  `progressFR`, D-pad chain Language → Show progress → Autoplay), the desktop's `AdwRow`, and the handset/web
  `playback()` block.
- **Compose Home never reads the value.** `HomeScreen.kt` passes `card.progressPct` to every Continue Watching `Tile`
  whatever `show_continue_progress` says. On these clients the switch has never changed what the viewer sees: its only
  visible effect was on the Samsung.
- **Samsung (`ScreenSettings.kt`).** The Playback section has `#set-show-progress` and `#set-autoplay-next`
  (`ScreenPlaybackSwitches.flipShowProgress`). Home and See all draw a Continue Watching tile's bar only while
  `show_continue_progress` is true (FR-5 as amended by DEB-5621), and `Screen.kt` redraws Home when a fresh config
  changes the value.
- **Server and admin.** `show_continue_progress` is a field of the resolved config with a global default (`true`), a
  per-viewer admin override, and a viewer-written overlay (R162). The admin's Ravilo page sets the global value and each
  viewer's override, and can reset a viewer's value to the global one (`beh-reset-show_continue_progress`).

## Requirements

**FR-1 — Settings has no Show progress switch, on any Ravilo client.** The Playback section holds *Autoplay next
episode* alone, with its heading, in the TV, desktop and phone/web layouts and on the Samsung. Nothing else in the
section, or in Settings, moves.

**FR-2 — The TV's D-pad chain closes the gap.** On the Compose TV layout, Down from the last Language pill goes to
*Autoplay next episode*, and Up from *Autoplay next episode* goes back to the first Language pill (today both hops go
through the removed switch). The rest of the chain, including R350 FR-16 (Settings opens on *‹ Back*), is unchanged. On
the Samsung, Down from Language lands on `#set-autoplay-next`, then on `#set-change-server`.

**FR-3 — No client writes `show_continue_progress` any more.** `SettingsStore.saveShowContinueProgress` and
`ScreenPlaybackSwitches.flipShowProgress` go with the switch. `TvApiClient.putViewerSettings` keeps its
`showContinueProgress` parameter (shared with the backend's tests, and harmless when null).

**FR-4 — What a tile draws does not change.** Compose clients keep drawing the bar on every Continue Watching tile, as
today. The Samsung keeps drawing it only while the resolved `show_continue_progress` is true, and keeps redrawing Home
when that value changes (DEB-5621's FR-5 stands). The value is now the admin's to set, per viewer or for everyone, from
the admin's Ravilo page as today.

A viewer who switched it off before this release keeps it off on the Samsung, and can no longer switch it back. The
admin can, with the per-viewer reset. That is what *nothing changes except the setting is gone* means. It is a
consequence, not a defect.

**FR-5 — The string goes.** `settings.show_progress` is removed from `i18n/en.json`, `da.json` and `fo.json` once no
client reads it. `settings.playback` and `settings.autoplay_next` stay.

**No wire change.** `RaviloConfig.show_continue_progress`, `ViewerSettingsRequest.show_continue_progress`,
`PUT /api/tv/settings` and every admin route keep their shape and behaviour. An installed APK or `.wgt` from before
this release still shows the switch, and its write still works. That is the backwards-compatible wire, and it is
expected.

## Proof (CI)

- `SettingsFocusTest` (`:ravilo-ui:testDebugUnitTest`): the TV walk reads Back → theme → Language → Autoplay → Change
  password and back up, with no *Show progress* node anywhere on the page. `PasswordManagedElsewhereTest`'s walk drops
  the same hop.
- A new `SettingsPlaybackTest` (`:ravilo-ui:desktopTest`, beside `DesktopSettingsSignInTvTest`): the desktop and the
  handset layouts show *Autoplay next episode* under Playback and no node with the text *Show progress on Continue
  Watching*. `SettingsWriteRollbackTest` already covers the remaining switch's write and stays green.
- `tests/e2e/ravilo-screen-settings.spec.ts`: headings stay `Language · Playback · Server · About`; `#set-show-progress`
  is absent; Down from Language focuses `#set-autoplay-next`, then `#set-change-server`; OK on Autoplay sends one PUT
  carrying only `autoplay_next`; a refused write puts it back.
- `tests/e2e/ravilo-screen-home.spec.ts` (DEB-5632) stays green unchanged: the Samsung tile still follows
  `show_continue_progress`.
- `scripts/check-i18n-spelling.sh` green after FR-5.

A look on a device is not needed: no tile, colour or timing changes. A QA row is only wanted if Tróndur asks for one.

## Amendment 2026-12-14 (DEB-8666) — Playback gains a second row

FR-1's *"The Playback section holds Autoplay next episode alone"* no longer holds: directly under it comes *Ask if I'm
still watching* (Off · 3 · 5 · 10), on every client, from
[`the-still-watching-ask-is-a-viewer-setting.md`](the-still-watching-ask-is-a-viewer-setting.md) FR-5. FR-2's TV
chain gains that row between *Autoplay next episode* and what follows it. Show progress stays gone; FR-3 and FR-4 are
unchanged.
