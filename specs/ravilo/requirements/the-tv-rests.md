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
| **B · the resting face** | FR-8, FR-9 | after the owner's pick on the design round, DEB-10064, and after piece A | filed with the amendment for the picked direction |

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
