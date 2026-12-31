# The Cast sheet's icon opens Ravilo, and the phone joins the cast

Task: DEB-11727

> Owner, 2026-12-30, with a screenshot of a phone's *Afspiller nu* sheet for the Køkken hub playing music:
> *"Why cant i open the app from the top right corner logo here?"* The tap answered *Appen kunne ikke åbnes* (*The app
> couldn't be opened*). Owner decision 2026-12-31 (Decisions tab, `884e1ae1`): **make it open Ravilo and join the
> cast**, over leaving it as it is.

## Scope

The Android phone app (`ravilo-android`, the phone activity) and the admin's Cast setup card (phase 237, step 3). The
sheet and its icon are Google's: no design surface. No route, migration, DTO or Ravilo string. The receiver, the TV
app, Tizen, the web app and the desktop apps are unchanged. A phone without Play services (`OwnCastSender`,
`a-phone-without-google-play-services-casts.md`) never sees the sheet and is unchanged.

Supersedes R266's non-goal *Intent to Join* and phase 237 FR-237-1's *Intent to Join URI … may stay empty* (both
carry a dated amendment pointing here).

## What happens today

The sheet is Play services' Cast remote control (`com.google.android.gms` `cast_rcn_media_session`, notification tag
`CastRCN`). Play services posts it on every Android phone on the network for any Cast session it sees, whether or not
that phone started it (R356 *Amendment 2026-10-02 evening*; `a-casts-card-names-what-plays.md` *Amendment 2026-12-22*).
Its top-right icon is the Cast app's listing icon (`cast-receiver/icon-512.png`, FR-237-5).

Play services opens a sender app from that icon through the console's **Intent to Join** URI, registered with the
Android package name under the Cast app's sender details. Google's page
(`developers.google.com/cast/docs/android_sender/intent_to_join`, read 2026-12-31): the app declares a `VIEW` intent
filter for that URI, unique on the device; when the notification is tapped, *"Cast SDK creates the intent to launch your
app to join the Cast session"*; the app calls `SessionManager.startSession(intent)`, from `onResume` because a running
app gets the intent without a new `onCreate`; `onSessionStarted` or `onSessionStartFailed` follows. *"Your receiver must
also be listed and published for Intent to Join to work properly."*

The field was left empty on purpose (R266 non-goals, owner 2026-09-18), and the phone activity declares no such filter,
so the icon has nothing to open. R245's re-connect still rejoins a cast this phone started when Ravilo is opened from the
launcher; it never helped this icon.

Read in the code (`MainActivity.kt`, `CastSenderAndroid.kt`, `PlaybackSessions.kt`):
- The phone activity is `singleTask`. `onCreate` (fresh start only) and `onNewIntent` hand a `VIEW` intent to three
  inboxes: the sign-in return (`/signin`), the TV link (`tvCodeFromLocation`) and the invite (`path == "/join"`, any
  scheme or host).
- A session the SDK starts that this phone did not load (`onSessionStarted` with no `pendingLoad`) is already handled:
  `ask("joined")` asks the receiver for its status, and `attach` starts R356's card (`CastSessionRemote`) and mirrors
  the receiver's media, music queue and film tracks alike. Nothing checks who started the cast.
- The Cast link sends play, pause and seek straight to the receiver. The household rule *controlling each other's
  playback is off* (one-remote FR-8) lives only in the server's answer: `SessionView.controllable`, worked out by
  `PlaybackSessions` from the owner, the minting device and the household switch. A cast session in that list carries
  the Cast device's id (`SessionTarget.cast_device_id`).
- The SDK's receiver id is the one stored from the last config (`RaviloCastOptionsProvider.lastAppId`), else a
  placeholder on a first install until the config loads.

## Requirements

### FR-1 — The Intent to Join URI

The URI is **`dev.jellystructure.ravilo://cast/intent-to-join`**. It is one constant in `shared`, so the admin card
(FR-5) and the phone's check (FR-2) cannot drift; the manifest filter carries the same literal, and a test reads the
merged manifest against the constant.

- It is the app's own reverse-domain scheme (DEB-2233), so it works for every server the app signs in to, with no App
  Link to verify. A web address cannot: the filter is fixed at build time, and every deployment has its own
  `public_url`. R266's `public_url + /cast/join` is therefore not used.
- Its path is not `/join`, so the invite inbox's `path == "/join"` check (DEB-5850) never takes it, and it is not a TV
  link. A test proves the URI reaches none of the three existing inboxes and that their URIs never reach FR-2.
- It sits in its **own** `<intent-filter>` on the phone activity (`ACTION_VIEW`, `DEFAULT`, `BROWSABLE`, scheme, host
  `cast`, path `/intent-to-join`), never merged into the sign-in filter: a host in a shared filter would change what
  `/signin` and `/join` match. The TV activity does not get it.

### FR-2 — Tapping the icon opens Ravilo

A `VIEW` intent whose data is exactly the FR-1 URI brings the phone activity forward, or starts it. It is read in
`onResume`, as Google directs, and consumed once: the activity clears it after acting, so a rotation, a return from
another app or a process recreation never acts on it twice.

- **Not signed in**, or signed out: Ravilo opens where it would from the launcher (setup or sign-in). Nothing is
  joined, and the intent is not kept for after sign-in.
- **Signed in, no Play services Cast sender** (`OwnCastSender`): Ravilo opens where it was. Nothing else happens.
- **Signed in with Play services**: FR-3.

### FR-3 — Joining the cast

The phone calls `SessionManager.startSession(intent)` with the intent as received.

- **It starts:** `onSessionStarted` runs the existing no-`pendingLoad` road (`ask("joined")`, `attach`). FR-4 then
  decides whether the phone keeps the link.
- **It fails** (`onSessionStartFailed`, for example a receiver id the SDK does not yet hold): the cast is untouched and
  keeps playing. Ravilo stays open where it was. No error toast: the viewer asked to open Ravilo, and it opened.
- **This phone already holds a Cast link** (it started the cast, or R245 already rejoined): `startSession` is not
  called, and Ravilo opens the remote of the cast it holds (one-remote FR-1). Google's intent does not document which
  device it names, so the phone cannot tell the same device from another one before joining. The SDK holds one session,
  and ending a cast the phone holds is never a side effect of tapping an icon. Another place's cast stays reachable from
  *Playing everywhere*.

### FR-4 — The server decides whether the viewer may control it

Once joined, the phone matches the Cast session's device (`CastSession.castDevice.deviceId`) to the server's session
whose `target.cast_device_id` is the same. One rule, the server's (one-remote FR-8, R369 FR-R369-3):

- **`controllable`:** the phone keeps the link. The one remote opens on that session, with every control, and R356's
  card follows it (lock screen, media keys), as when this phone started the cast.
- **Not `controllable`** (someone else's cast, household switch off): the phone ends the Cast link **without stopping
  the receiver** (`endCurrentSession(false)`), and the one remote opens view-only (FR-8: *{person} is listening*, the
  `session.view_only` line). No control on any surface, R356's card included, reaches that receiver from this phone,
  not even for the moment before the match.
- **No matching session** within 5 s of joining (the server does not know the cast, or the session list has not come):
  the link is ended the same way, and Ravilo stays open where it was. A cast the server cannot attribute is never given
  this phone's controls. (Play services' own sheet keeps its controls; that is Google's, as before.)

### FR-5 — The admin card names the URI

Phase 237's step 3 gains a third row after *Package Name*, in the 226 Copy-row idiom (`cc-field-…` / `cc-copy-…`):

- label **Intent to Join URI**, qualifier *· lets the Ravilo icon on Android's Cast controls open the app*;
- value: the FR-1 constant, with Copy.

The step's clause that Intent to Join *may stay empty* goes. In its place, one `.cc-note` sentence: *Works once the
receiver is published and listed (steps 7–8).* The row shows whatever the `public_url` state is: it does not depend on
it. No config key, no new card state.

## Non-goals

- **The sheet itself, its title, picture and controls.** Google's (`a-casts-card-names-what-plays.md`, amendment
  2026-12-22).
- **Desktop, web, Tizen and the TV.** Only Android phones get Play services' sheet.
- **Joining after sign-in.** The intent is dropped, not queued.
- **Taking a cast over.** Joining never reloads, moves or stops what plays.

## Open questions — settled in the build or on the device, not by the owner

1. Google's page gives `https://…/cast/join` as its only example and does not say whether the console accepts a custom
   scheme. If it refuses `dev.jellystructure.ravilo://cast/intent-to-join`, the row comes back to Bárður before anything
   else is built on it. A web address per deployment would need a filter per host, which one APK cannot ship.
2. Whether Play services' intent is `ACTION_VIEW` with the URI as its data exactly (Google's own example compares
   `intent.data` to the URI) or with extra query parts. FR-2 matches scheme, host and path, and ignores a query.
3. Whether a debug build (`.debug`, which declares the same scheme) and a release build installed side by side give a
   chooser. The sign-in return already shares this; not a release concern.

## Acceptance

1. **Unit (desktop/JVM or Robolectric-free logic):** the URI routing of FR-1/FR-2 — the join URI reaches only the join
   handler; `/signin`, `/join?s=…` and a TV-link URI never reach it; a query on the join URI still matches.
2. **Unit:** FR-4's decision as a pure function of (joined device id, session list, elapsed) → keep / drop-and-view-only
   / drop-and-stay, covering `controllable` true, false, no match, and a match arriving at 4.9 s and 5.1 s.
3. **Manifest test:** the merged phone manifest has the FR-1 filter on the phone activity only, in its own
   `<intent-filter>`, equal to the constant.
4. **Admin e2e:** `#cc-steps` step 3 has three rows; the third's value equals the constant and Copy copies it; the
   *may stay empty* clause is gone (phase 237 acceptance 2, amended).
5. **On a device (QA), with the URI saved in the console:** a cast to a speaker started from another device of the same
   viewer → tap the icon on a phone signed in as that viewer → Ravilo opens on that cast's remote with controls, the
   phone's card follows the song, and the music never pauses. The same with Ravilo already open on another screen
   (`onNewIntent`). A cast started by another household member with the household switch off → Ravilo opens the
   view-only remote and the phone's card never appears. Ravilo signed out → the sign-in screen, nothing joined.
   Before the console field is saved, the icon still says Google's *couldn't be opened* (nothing Ravilo can change).
