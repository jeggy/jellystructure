# Phase R303 — The player says what is playing, top right

## Scope

Written 2026-09-25 from the owner's ask and the mockups (`design/ravilo/ravilo-player.js/.css`, `ravilo-app.js`,
`Ravilo Mobile.html` + `mobile/ravilo-mobile-player.css`, `Ravilo Receiver App.html`), drawn the same day. Built from
the dev review below (all six items). Uses **232**'s `logo_ink` and **R214**'s versioned `logoUrl`.

### Build (2026-09-25)

- **TV, phone, web (one commonMain):** three fields on `Dest.Player` / `PlayerScreen` (`logoUrl`, `logoInk`,
  `seriesName`), threaded from both detail push sites, the binge's `replaceTop` and the `play_item` push
  (item 1). `PlayerIdent.kt` (new): `playerIdent()` — the one decision (logo · plate when ink is `dark` ·
  series name in text · nothing), tested in `PlayerIdentTest` — and `PlayerIdentSlot`, its own composable
  outside `PlayerScreen`'s body (item 5), holding the failed-load state (item 6). TV: top-right of the top
  bar, 200 × 42 dp (= 400 × 84 px on the 1920 frame); phone: 112 × 36 dp between the title column and the
  cast glyph. FR-R303-5 confirmed a no-op (item 3); OQ2 closed, the TV's top right was empty (item 4).
  FR-R303-6: no AirPlay chip exists in this build (no iOS target), so nothing hides the slot yet.
- **The play push (item 2):** `PlayItemEnvelope` gains `kicker`, `series_name`, `logo_url`, `logo_ink`
  (additive, never removed). `PlayPushResolver` (new) resolves them where `RemoteRoutes` and the Phase 110
  bridge already resolved the item — `MediaStore.resolvePlayPush` now also answers an **episode's own title**
  (it was `null`: a phone-driven TV play showed no title) and the `S2 · E7` kicker in the detail screens'
  own shape. A logo URL is sent only when the clearlogo is on disk, so a receiver's `<img>` never flashes a
  404. `PlayPushResolverTest` (4) in `linuxX64Test`.
- **Receiver-only TV app (`ravilo-screen`):** `#ov-ident` top right inside `#overlay` (rides its show/hide),
  logo / plate / name / nothing per the same rule, the `<img>` `onerror` as the fallback; the loading screen
  shows the kicker. `ravilo-screen-tracks.spec.ts` step 8b asserts a film never shows a name there.
- **Verified on the stue TV (release build `1.38-10-g87867b01`, 2026-09-25 02:45):** a film with a logo
  shows it top right *and* its title bottom left (intended — the review's small correction); a series episode
  shows the SERIES' logo top right with the kicker still `S1 · E1` and the episode's title below; nothing
  with the chrome down; Back out of the player, the detail, the grid and into Home all sound; no
  `VerifyError` in logcat (dex guard 241/250). The name fallback and the plate are covered by
  `PlayerIdentTest`; the play push by `PlayPushResolverTest` and, once deployed, a `POST /api/remote/play`.

> *"When in the media player and the item has a logo artwork available, it should be shown when the media
> controls are shown (maybe top right). Especially for series, which currently do not show the title of the
> thing you are watching, only season and episode numbers + episode name."*

## Functional requirements

**FR-R303-1 — where.** Top right of the player chrome, inside the chrome, so it appears and fades with it.
Never shown while the chrome is hidden, never on the picture alone. TV: max 400 × 84 px (1920 frame).
Phone: max 112 × 36 dp, immediately left of the cast glyph.

**FR-R303-2 — what.** A film shows its own `logoUrl`. An episode shows the **series'** `logoUrl`, never a
season's or an episode's. The play payload carries it (`logoUrl`, `logoInk`, and for episodes
`seriesName`) — the player fetches nothing.

**FR-R303-3 — no logo.** A series shows its **name in text** in that slot (Space Grotesk bold, right-aligned,
two lines max, ellipsis). A film shows **nothing** — its title is already in the bottom block. A logo that
fails to load falls back the same way.

**FR-R303-4 — a dark-ink logo sits on a light plate.** Owner decision. When `logo_ink` is `dark`, the logo
is drawn on a rounded light plate (`rgba(244,246,250,.92)`), not recoloured. This differs from the detail
hero, which tints a dark logo (R259 FR-R259-6); the player's top edge sits over moving video, where a
tint can still vanish.

**FR-R303-5 — the bottom block stops repeating the series.** For an episode the kicker above the episode
title is `S2 · E7` only; the series name is now top right. A film's kicker is unchanged.

**FR-R303-6 — gives way.** On the phone, when an AirPlay chip names the TV in the top row, the logo slot is
hidden. Nothing else hides it.

**FR-R303-7 — everywhere the player is.** The TV app, the phone, the web app, and the receiver-only TV app
(R264). The Chromecast receiver (`/cast/`) follows R245's rule for its own chrome and is not in scope.

**No new strings.** The series name is data.

## Open questions

1. Live TV: show the channel's logo there too? Lean no — the channel row already carries it.
2. Does the TV's Compose player chrome have room top right on a 16:9 title with R218's stream badge
   (`pl-stream`) beside it? The mockup draws both; confirm on the stue TV.
   **Closed — dev review item 4:** the TV chrome has nothing top right today (seen on the stue TV
   2026-09-25: Back top left, the block bottom left, transport bottom); `pl-stream` is the phone's.

## Acceptance

A series episode with a logo shows it top right with the chrome up and nothing with the chrome down; the
same episode with no logo shows the series name; a film with no logo shows nothing; a `dark` logo sits on
the plate; the kicker reads `S2 · E7`.

## Dev review (2026-09-25, against `main` `e7991df3`)

Six items, one of which changes the size of the phase.

1. **The TV, phone and web halves need no backend change.** The detail payloads already carry
   `logo_url` and `logo_ink` (`Models.kt:361/363` movie, `:586/588` series), and both detail screens
   already hand them to their hero (`MovieDetailScreen.kt:216`, `SeriesDetailScreen.kt:394`). `Dest.Player`
   (`RaviloApp.kt:257-277`) carries neither — nor a series name — so the phase is: three fields on
   `Dest.Player`, threaded at the detail's push sites (`:1248-1256` and the episode path above it) and
   through the binge's `replaceTop`, plus one composable in each chrome. The web app is the same
   commonMain `PlayerScreen`, so it comes for free.
2. **Two entry points do not come from a detail, and both need the fields on their message.** The
   phone-driven TV play (`play_item`, `RaviloApp.kt:604-620`) builds `Dest.Player` from `PlayItemEnvelope`,
   which carries `type, jellyfin_id, kind, title, start_position_ms, session_user_id` (`Models.kt:699-706`)
   — no logo, no ink, no series name. The receiver-only Tizen app is worse off: `Screen.kt:253-254` sets
   `title = env.title; kicker = null` from the same kind of push, so today it shows a bare title. FR-R303-7
   ("everywhere the player is") therefore needs `logo_url`, `logo_ink` and `series_name` added to the play
   push, resolved server-side where `RemoteRoutes` already resolves the item (`resolvePlayTarget`) — additive
   fields, never removed once shipped. "The player fetches nothing" then holds on every road.
3. **FR-R303-5 describes a repetition that does not exist.** On both the TV and the phone the kicker is
   already `S3 · E3` and the title is the episode's (seen on both devices 2026-09-24/25); the series name
   appears nowhere in the player, which is precisely the owner's complaint. The FR is a no-op — keep it as
   the invariant it is ("the bottom block stays S · E and the episode title"), not as a change.
4. **Open question 2 closes: the TV's top right is empty.** The TV chrome draws Back top left and nothing
   top right; the `TopEnd` in `PlayerScreen.kt:3497` is the *now playing* badge on the episode-rail tiles,
   not the chrome. On the phone the top row is `[Back] [kicker · title, weight 1] [castSlot]`
   (`PlayerHandsetChrome.kt:180-190`), so the slot sits between the title and the cast glyph as FR-R303-1
   says — and the title's `weight(1f)` is what yields to it.
5. **The TV slot must be its own `@Composable`, not lines in `PlayerScreen`'s body.** The TV chrome lives
   inside `PlayerScreen.kt` (4,175 lines; the release dex guard last measured its widest method at 239 of
   a 250 limit), and the two release-only `VerifyError`s this project has shipped both came from inlining
   new chrome there. Write it as an invariant, as R290 does.
6. **Where the fallback decides.** A failed logo load is the image loader's error callback — Coil on
   Android, the `<img>` `onerror` on the web — flipping one state to the text fallback; keep that state
   in the slot composable, not in `PlayerBookkeeping`, since nothing else reads it.

**Small correction.** "A film shows nothing" when there is no logo is right, but a film *with* a logo
now shows it top right *and* its title bottom left — say that this is intended (the mockup draws both),
so nobody "fixes" the duplication.

**Net effect.** Three `Dest.Player` fields, one composable per chrome, three additive fields on the play
push resolved server-side, and the receiver reading them. No strings.

## Amendment 2026-12-27: the new video player is the default from v1.88 (DEB-11088)

From v1.88, films and episodes on Android TV, the phone held sideways, Ravilo Web, the Mac and Linux play in the new
video player (`a-calmer-video-player-behind-an-experimental-setting.md`, FR-17).

- **FR-R303-1** (where): the new player draws what is playing bottom left, above the bar, with the episode line under
  it (FR-2 there on the TV, FR-9 on the phone, FR-10 on the desktop and the web). Top right holds the clock, by the
  same FRs. In v1.88 this FR holds only for the old player behind the *Old video player* switch (FR-18 there). From
  v1.89, which removes the old player (FR-19), it governs only the phone held upright (FR-19's upright player) and the
  Samsung app's `#ov-ident` (FR-R303-7).
- **FR-R303-3 and FR-R303-4** (no logo; a dark-ink logo): the new player does not draw a top-right slot, so it follows
  FR-2 there. A film with no logo shows its title in text, because the new player has no other line that names it.
  A series whose logo ink is dark, or that has no logo, shows its name on a plate. The same releases apply as for
  FR-R303-1.
