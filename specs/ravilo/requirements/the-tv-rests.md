# The TV rests: an idle TV shows artwork and the clock, then lets the TV sleep

Task: DEB-10060

> The owner, on DEB-9818 (2026-12-22 07:43Z), picking from the eight TV pitches on DEB-9821: *"Lets pick 'night sound'
> and 'The TV rests'"*. This is pitch 4.

## Scope

A TV left on Ravilo, with nothing playing, drifts after a few minutes into a slow slideshow of the library's artwork
with the clock. Later the app lets go of the screen, so the TV's own screensaver and sleep take over. Any key brings the
viewer back to the exact page and focus they left.

- **In:** the Android TV app (`ravilo-android`), every page outside the player.
- **Out of this slice:** the phone, Ravilo Web, the Mac and Linux apps, the Chromecast receiver and the Samsung app. The
  phone already holds the screen only while it plays (R261 FR-R261-4). A computer has no hold to give up. The Samsung
  app is checked first (FR-10), and any Samsung work is a later slice.
- **No server change.** No route, no schema, no config field, nothing on the wire. The artwork is what Home already
  holds.
- **Supersedes:**
  - The adjacent finding in R292: *"`MainActivity` sets `FLAG_KEEP_SCREEN_ON` for the whole activity, so a TV left on
    Ravilo's Home never sleeps or starts its screensaver. It belongs on the player only, and is worth its own small
    phase."* This spec is that piece.
  - On the TV only, R261's *"The TV Activity's global flag is unchanged"* (FR-R261-4) and the keep-screen-on half of
    FR-R261-6. R261 carries a dated note that points here. Everything R261 says about the phone stands.
- **Two build pieces** (see *Build pieces*). Piece A is behaviour only and can be built at once. Piece B, the resting
  face, waits on Rannvá's design round, DEB-10064.

## Why

- `ravilo-android/.../MainActivity.kt:49` adds `FLAG_KEEP_SCREEN_ON` in `onCreate` and never clears it. A TV left on
  Home shows the same still page all night and never reaches its own screensaver or its own sleep. On an OLED set that is
  hours of a static bright header in one place.
- Where Ravilo is the TV's home screen (DEB-4909, `ravilo-can-be-the-tvs-home-screen.md`), Ravilo is what the TV shows
  whenever nobody is watching. That is exactly the case the flag makes worst.

## What a TV does today

- **The whole activity holds the screen**, from `onCreate` to the end of the process, on every page: Home, a title page,
  Settings, sign-in, the guide.
- **The player has no hold of its own on the TV.** `seams/PlayerImmersiveEffect.kt` sets `view.keepScreenOn` on the
  phone only (`!isTvPlatform`), and `LiveTvPlayerScreen.kt` composes that effect only on a handset. On the TV, a playing
  or paused film stays lit only because of the activity-wide flag.
- **Music the server starts on this TV** (R354, R380) plays through the app's music engine with no page of its own on
  the TV. `MainActivity.onStop` ends it (`TvCastChannel.appLeftScreen()`), so a screensaver that stops the activity
  would also stop that music.
- **The home hook** (DEB-4909 FR-3) brings Ravilo up after the TV wakes from standby and sends a Home press inside
  Ravilo to the top of Home. Android's screensaver is another package, which the hook leaves alone (FR-6 there).

## Defaults the owner picked

The two timings are **5 minutes** to the resting face and **30 minutes** to letting go of the screen. These are the
defaults the owner picked with pitch 4 on DEB-9818. The pitch flagged them as his to confirm on a TV that uses Ravilo as
its home screen. A change to either one is a dated amendment to this file, not a setting. There is no switch in Settings
in this slice.

## Requirements

### Idle

**FR-1 · What counts as idle.** The TV app is *idle* while all of these hold:

- the activity is in the foreground (started, not stopped);
- neither the video player nor Live TV is on screen (`Dest.Player`, `Dest.LiveTv`). This holds whatever the player is
  doing: starting, playing, paused, buffering, on its failed-start card, or on its countdown to the next episode;
- the app's music engine is not playing on this device.

The *idle time* is the time since the last of these:

- a key event reached the app's window, any key, down or up, including volume and the keys a page ignores;
- the activity came to the foreground (`onStart`);
- the app stopped being busy: the player or Live TV left the screen, or music on this device stopped or paused.

A play started from elsewhere (a Cast load, R370's play-on, a phone remote, the Jellyfin dashboard through R354) opens
the player, so it ends idle by FR-1's second bullet and needs no rule of its own.

**FR-2 · Three states.** The app keeps one idle state, readable from common code:

- **Awake:** idle time under 5 minutes, or not idle at all.
- **Resting:** idle time from 5 minutes to under 30.
- **Released:** idle time 30 minutes or more.

The state is a pure function of the idle time and the two thresholds, so it can be tested with a fake clock. Leaving
idle (FR-1) returns the state to Awake at once.

### Piece A — the screen

**FR-3 · The TV holds the screen only while it should.** On the TV, `FLAG_KEEP_SCREEN_ON` is held whenever the state is
Awake or Resting, or the app is not idle, and only then. In practice:

- The player and Live TV always hold it, so a paused film is left alone for as long as it is paused. This is the same
  promise R261 makes for the phone.
- Music playing on this TV holds it.
- On every other page, the flag is cleared when the state reaches Released.

The activity no longer adds the flag in `onCreate` for its whole life. The phone app (`ravilo-phone`) is unchanged.

**FR-4 · After the release, the TV decides.** Once the flag is cleared, Ravilo does nothing more to the screen. Android's
own screensaver and its own sleep follow the TV's settings. With those settings shorter than 30 minutes, which is
Android TV's usual case, the TV's screensaver or sleep comes on at once after the release, because nobody has pressed a
key for 30 minutes. With longer settings it comes on when they say. Ravilo never turns the screen off itself, never
starts a screensaver, and never asks for a permission to do either.

**FR-5 · A key keeps the page and the focus.** Any key that reaches the app resets the idle time and returns the state to
Awake, which holds the screen again (FR-3).

- **With no resting face drawn** (piece A on its own, or the state Released after the TV's screensaver has been
  dismissed), the key also does what it always does on that page. The page and focus are the ones the viewer left.
- **With the resting face drawn** (piece B), FR-8 decides what the key does.

**FR-6 · Coming back from the TV's own sleep.** When the TV's screensaver is dismissed and Ravilo is still the
foreground app, Ravilo shows the page and focus it had, and its idle time starts again from FR-1's `onStart`. The key
that dismissed Android's screensaver is Android's, and Ravilo never sees it. When the TV wakes from standby and the
home hook brings Ravilo up, the hook's own rule applies: the wake lands on the top of Home (DEB-4909 FR-3). This spec
does not change that.

**FR-7 · A hook for piece B, no visuals.** Piece A draws nothing new. It exposes the FR-2 state to the composition (for
example a `StateFlow<IdleState>` or a `CompositionLocal`) so piece B can draw on Resting without touching the timer, the
flag or the key path.

### Piece B — the resting face

The look of the face is Rannvá's round, DEB-10064, and the owner's pick there. These FRs are the behaviour any
direction must keep. When the owner picks, the picked direction's frames go into this file as a dated amendment, and
piece B's build row is filed after that.

**FR-8 · The face comes and goes.** In the Resting state the face is drawn over the whole screen, above the page, the top
bar and any overlay. The page stays composed underneath and keeps its scroll position and focus. The face never takes
focus from the page.

- **The first key while the face is up only takes the face down.** That key does nothing else: OK does not open the
  focused tile, Back does not pop a page, a direction does not move focus, Play does not start anything. The viewer sees
  the page and focus they left, and the next key acts on that page.
- **Volume and mute keys** take the face down and still change the volume, because Android handles them.
- **Home** goes to Android, as today. With the hook on, it lands on the top of Home (DEB-4909 FR-3), which takes the
  face down because the page changed.
- **A play that starts from elsewhere** (FR-1) opens the player, which takes the face down.
- **At Released, the face stays up** until the TV's own screensaver or sleep covers it (FR-4). Ravilo has no third look.

**FR-9 · What the face shows.**

- **Artwork the app already holds**, taken from Home's current feed: the heroes' backdrops, with the title logo where
  the hero has one, then the backdrops of the cards in Home's rows. It makes no new request to the server. The feed is
  already the signed-in viewer's own, so the face shows nothing their Home does not.
- **A slow change between pictures.** The interval and the transition are the round's.
- **The time of day,** in the TV's own 12-hour or 24-hour setting.
- **Kind to an OLED set.** No bright element stays in one place for the whole rest. The clock and any title move or
  drift. The round decides how.
- **When there is no artwork,** for example on the sign-in page, a Home that has not loaded, or every image failing,
  the face shows the clock alone on a dark ground and still drifts. It never shows a broken image or a placeholder
  tile.
- **No sound,** no video and no trailer.

## Build pieces

| Piece | FRs | Can start | Row |
|---|---|---|---|
| **A · behaviour** | FR-1 to FR-7 | at once | DEB-10063 |
| **B · the resting face** | FR-8, FR-9 | after the owner's pick on the design round, DEB-10064 (*B · Caption*, see the amendment below), and after piece A | DEB-10079 |

**Where piece A probably lands:**

- `ravilo-android/src/main/kotlin/dev/jellystructure/ravilo/android/MainActivity.kt`: drop the `onCreate` flag, see
  every key in `dispatchKeyEvent`, and add and clear the flag from the state.
- A common idle clock, a pure function from the last-activity instant, the busy flag and the two thresholds to
  `IdleState`. `ravilo-ui/src/commonMain/.../ui/`, next to `TvTabStack.kt`, is a fair place.
- The busy signal: the `Dest` on top (`Dest.Player`, `Dest.LiveTv`) in `RaviloApp.kt`, and the music engine's playing
  state (`RemoteControl.kt` already reads both for R354's `remoteTargetFor`).
- **Tests:** a common or desktop test walks the state with a fake clock. Cases: 4:59 is Awake, 5:00 is Resting, 30:00 is
  Released. A key at 29:59 returns to Awake. The player on screen at 31:00 stays Awake, paused or not. Music playing
  stays Awake. The player leaving starts the idle time again from zero.

## Acceptance

On the TV (`lab-tv`, or the Stue TV when it is the free one), Android TV build with piece A:

1. Home, untouched. `adb shell dumpsys window windows | grep -i KEEP_SCREEN_ON` shows the flag on Ravilo's window at
   29 minutes and not at 31 (FR-3). With the TV's own screensaver set to 5 minutes, the screensaver comes on within a
   minute of the release (FR-4).
2. A D-pad press at 29 minutes keeps the flag, and the press moves focus as usual (FR-5).
3. A film paused for 35 minutes keeps the flag and stays lit (FR-3).
4. Live TV playing for 35 minutes keeps the flag.
5. After the TV's screensaver, a key brings back Ravilo on the same page with the same tile focused (FR-6).
6. The phone app is unchanged: it holds the screen while it plays and not otherwise (R261 FR-R261-4).

With piece B added:

7. Home, untouched for 5 minutes: the face comes up. One OK press takes it down, and the same tile is focused and not
   opened. The next OK opens it (FR-8).
8. Back while the face is up takes the face down and stays on the page (FR-8).
9. A signed-out TV on the sign-in page shows the clock alone after 5 minutes (FR-9).
10. Over ten minutes of the face, no bright element stays in one place (FR-9).

## Samsung (later slice)

**FR-10 · Check before building.** A Samsung set has its own screensaver and auto power-off. The Samsung app
(`ravilo-screen`) never asks the set to keep the screen on: it has no `tizen.power` or `setScreenSaver` call. So the set
probably already rests on its own outside playback. QA checks this on `lab-tizen` (or `lab-tizen-3`, or
`tizen-emulator`):

- Does the set's screensaver come on over Ravilo's Home after its timeout?
- Does it stay off while a film plays and while a film is paused?

A result that only a physical set can give is closed as unverifiable (owner, DEB-6482). Either way, a Samsung resting
face is a later slice, proposed from that result.

## Non-goals

- **A setting for the timings,** or a switch to turn the face off. The defaults above stand until the owner amends
  them.
- **A paused film that rests.** The player keeps the screen as it does today. A film paused all night stays lit, which
  is R261's open-question-2 answer ("on screen" is the honest condition). If that matters on an OLED set, it is a new
  pitch, not this one.
- **"Playing in other rooms" on the face.** R372 left the TV side of that as round 2, and pitch 4 named it as a later
  slice.
- **Turning the TV off,** HDMI-CEC standby, or any power call. Ravilo gives up the screen and nothing more.
- **The phone, the computer apps, the Chromecast receiver.** The receiver's idle screen is its own (*"Not a carousel,
  not a screensaver"*, the Casting round).

## Open questions

None for the build. The two timings are the owner's defaults and are noted above. He may move either one after living
with it, by an amendment.

## Amendment 2026-12-22 (owner, DEB-10064): the resting face is *B · Caption*, with the date line

The owner answered Rannvá's round in the Decisions tab at 08:06Z. He picked **B · Caption** over the recommended
*A · Gallery*, and kept the date line. A fixed-corner clock was not offered, because it breaks FR-9's OLED rule, so the
round's `04-clock-corner` frame is drawn for comparison and is **not** built.

**The frames to build from** are in `design/incoming/2026-12-22-tv-rests/`: `TV Rests - Directions.html` and
`png/tv-rests-b-01-first.png`, `-b-02-mid`, `-b-03-fallback` and `-b-05-clock-drift`. Their measures are in
`tr-round.css` (`.dB`, `.clk`, `.hint`, `.sc-none`) and `frames.html` (`function B`). The stage is 1920 × 1080 at 1 dp =
2 px, so every measure below is the drawing's pixel value halved. Where this text and the drawing differ, this text wins.

**FR-9, made concrete.** Every bullet of FR-9 stands. This adds the look.

- **The picture.** The backdrop fills the screen at full brightness (`ContentScale.Crop`), in FR-9's order: the heroes,
  then the cards in Home's rows. Each holds for **20 s** with a slow push-in, scaling 1.00 → 1.08 over the hold, then
  **cross-fades over 3 s** to the next. The next picture is loaded before its fade starts. A title with no
  `backdrop_url`, or one whose backdrop fails to load, is skipped and never shown as a gap. A poster is never stretched
  to fill the screen. After the last picture the order starts again.
- **The floor.** A gradient over the bottom 46 % of the screen, from `#0A0C13` at 86 % alpha at the bottom edge, through
  50 % at 46 % of its height, to clear at its top. It is drawn on every picture and in the fallback.
- **The caption,** bottom-left, its bottom edge **64 dp** above the screen's and its left **72 dp** in from the screen's:
  - **The title:** the hero's logo where the hero has one, through `TitleLogoOrText` (R130), which already falls back to
    the name when the logo is missing or the proxy 404s. The logo is kept whole and is at most 52 dp tall. A row card
    carries no logo, so it shows the name. The name is `SpaceGrotesk` Bold, 48 sp, line height 52 sp, ink `#F3F4FB` at
    90 %, on one line, ellipsised. The caption is at most 560 dp wide, logo included, so it stays clear of the clock
    (the screen is 960 dp across).
  - **Under it, 6 dp lower:** the kind and the year, in `Sora` 14 sp, line height 18 sp, ink at 66 %. The kind is the
    existing `browse.type.movie` / `browse.type.series`, so en reads *Movie · 2021*. The round drew it as *Film*. With no
    year the line is the kind alone, and no new string is added.
  - The caption changes with its picture and cross-fades with it over the same 3 s.
- **The clock,** bottom-right on the caption's baseline, its right edge **72 dp** in, right-aligned:
  - The time is in `Sora` Light (300), 32 sp, line height 38 sp, ink at 84 %, with tabular figures, in the TV's own
    12-hour or 24-hour setting (FR-9).
  - **The date line, kept by the owner,** is under the time in `Sora` 13 sp, line height 18 sp, ink at 62 %. It is the
    weekday, the day and the month in the app's language (`rest.date` below), with no year.
- **No artwork** (FR-9's sign-in page, a Home that has not loaded, or every image failing): there is no caption. The
  clock block is centred across the screen at the same 64 dp from the bottom, with its text centred. The ground is the
  skin's own background (`--bg`), with two large soft colour pools moving slowly across it: violet `rgba(123,110,240,.20)`
  around 30 % / 35 % and blue `rgba(63,182,245,.14)` around 75 % / 70 %, as `.sc-none` draws them. The floor is still
  drawn. There is no error text.
- **The drift, for FR-9's OLED rule.** The caption and the clock move together as one band, on a smooth closed path
  over **20 minutes**, at most **±24 dp** across and **±16 dp** up and down from their rest positions. That keeps the
  band at least 48 dp from every edge, the TV's own gutter, and never into overscan. The speed never exceeds 1 px per
  2 s. The no-artwork clock drifts on the same path. Nothing else on the face stands still: the picture moves all the
  time.
- **The hint.** For the first **5 s** of a rest only, a pill reads `rest.hint` (*"Any button takes you back"*) and then
  fades out over 1 s. It is centred across the screen with its bottom edge 36 dp above the screen's, 28 dp tall with a
  14 dp radius, `#06080E` at 62 % behind ink at 86 %, 12 sp, with an outlined circle 15 dp across (1 dp, ink at 70 %)
  before the words, a 7 dp gap and 13 dp padding at the sides.
- **The face draws nothing else:** no focus ring, no buttons and no progress.

**New strings** (drafts from the round; the Faroese wants a native reader before it ships):

| Key | en | da | fo |
|---|---|---|---|
| `rest.hint` | Any button takes you back | Tryk på en knap for at komme tilbage | Trýst á ein knøtt fyri at koma aftur |
| `rest.date` | `EEEE d MMMM`, *Tuesday 22 December* | `EEEE d. MMMM`, *tirsdag 22. december* | `EEEE d. MMMM`, *týsdagur 22. desember* |

**Acceptance, added for piece B,** on the TV, after acceptance items 7 to 10:

11. A hero with a logo shows the logo as its caption. A row card's backdrop shows its name. Both show the kind and the
    year under them, and the clock with the date line sits on the right on the same baseline.
12. The hint shows at the start of a rest and is gone 6 s later.
13. A title longer than the caption's width is cut with an ellipsis and never touches the clock.
14. Compare two screenshots 10 minutes apart: the caption band has moved, and by no more than 24 dp across or 16 dp up
    and down from where it rests.

## Amendment 2026-12-22 (DEB-10172, found by DEB-10085): a volume or mute key does not take the face down on a TV

**Measured** on `lab-tv` (Android 16 Google TV emulator), build `c54742829` (v1.84-96, `.debug`), face up at 3:21 PM:
`adb shell input keyevent VOLUME_UP` and `VOLUME_DOWN` changed the volume and drew the system's volume bar (level 4), and
screenshots 2 s and 15 s later still showed the face. Mute was not tried.

**Why.** On a TV, Android's window policy routes the volume and mute keys straight to the audio service and never
dispatches them to the foreground app (AOSP `PhoneWindowManager.interceptKeyBeforeQueueing`: *"On TVs … volume keys never
go to the foreground app"*; read from source, not measured on a device here). `MainActivity.dispatchKeyEvent` therefore
never sees them, and FR-1's "including volume" and FR-8's "Volume and mute keys take the face down" describe a key that
does not arrive. On a real set whose remote sends volume to the TV's firmware or over HDMI-CEC, the app sees nothing
either. Ravilo has no other signal for it, and an audio-level observer would not see mute or a firmware-side change.

**Amended.**

- **FR-1**, the idle-time list: the first bullet reads *a key event reached the app's window, any key, down or up,
  including the keys a page ignores*. A volume or mute key counts only on a device that delivers it to the window; a TV
  does not, and it does not reset the idle time.
- **FR-8**, the *Volume and mute keys* bullet reads: **a volume or mute key changes the volume, and the face stays up.**
  The system's own volume bar is drawn over the face. A volume or mute key that does reach the window still takes the face
  down, and still changes the volume, because `RestKeyGate` never consumes it; nothing in the code changes.
- The viewer who wants the page back presses any other key (FR-8, first bullet), which takes the face down and does
  nothing else.

**Acceptance 15, on the TV** (after item 14): with the face up, `VOLUME_UP`, `VOLUME_DOWN` and `VOLUME_MUTE` each change
the volume (the system bar appears) and the face is still up 2 s later; the next D-pad key takes the face down and does
nothing else. On the Stue TV or Soveværelse the remote's volume keys give the same result, whichever way the set routes
them. A set that does deliver the key to the window may take the face down; that is not a failure.

## Amendment 2026-12-22 (DEB-10173): "no new request" means no call to the API — the pictures are fetched

QA of piece B (DEB-10085, `lab-tv`, build `c54742829`) measured the TV taking 0.2–0.5 MB about every 20 s during a rest,
all of it to the one gateway in front of the backend, in step with the picture changes, and read it against FR-9's
"makes no new request to the server". Those bytes are the pictures. The face draws the backdrop of every title in Home's
rows, and Home draws a portrait row as posters (a landscape row as backdrops), so the backdrops of the portrait rows'
titles are images Home never loaded. FR-9 and its
own look ("the next picture is loaded before its fade starts") cannot both mean *no bytes*, so this says which one the
requirement is. The code is unchanged.

**FR-9, read this way.** "No new request" is a rule about **data**, not about image bytes:

- The face makes **no API call of its own.** It never reads `/api/home`, a title's detail, a search, a "recommended" or
  any other list, and it never asks the server which titles to show. Its titles are the ones in the Home feed the app
  already holds, in the order FR-9 gives, and nothing outside that feed reaches the face.
- It **fetches the pictures of those titles** — each title's `backdropUrl`, and the hero's `logoUrl` when it has one —
  through the app's image loader, the same one Home uses, **one picture ahead** of the fade. A picture it has already
  fetched is served from the loader's memory or disk cache on the next pass; a repeat of a URL inside a rest is the
  cache failing, not the design.
- It fetches **only URLs that are in the feed**, with no `?w=` or other variant the feed does not carry, and it fetches
  **nothing** once a title has failed to load (it is skipped for the rest, FR-9) or when there is no artwork.

The cost is one backdrop per 23 s, which the owner's picks (a slow change, a full-bright backdrop, rows' backdrops after
the heroes) already imply. If the owner would rather the face drew only what Home had drawn, that is a new pitch: it
would drop most row cards from the loop and leave the heroes.

**Acceptance, added for this amendment,** on the TV, with a request log on the viewer or a capture at the gateway:

15. Over ten minutes of the face, the log holds **no API request** (no `/api/...` other than the image proxy's own
    paths) and no URL that is not a `backdropUrl` or `logoUrl` in the Home feed the app held when the rest began.
16. Each such picture URL is fetched **at most once** while the cache holds it: in a second pass over the same pictures
    inside the rest the log shows none of them again.
