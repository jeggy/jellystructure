# Sign-in can be single sign-on only

Task: DEB-6523

> Owner, 2026-11-30: *"I would like to have a switch somewhere in jellystructure to say this is the only way to login.
> So for mobile apps and web etc, it should not show any username / password form … it should just sign in with
> ‹the provider› right away. I have experienced users being confused by this, so they enter their credentials in the
> wrong form."*

## Scope

One server setting. While it is on, nobody signs in with a password: not a Ravilo client and not the admin. Every
place that drew a password form draws only the server's single sign-on instead. The phone, Ravilo Web, the desktop
app and the admin also start that sign-on by themselves when they can do so without surprising anyone.

- **In:**
  - the backend (one setting, two additive wire fields, three refusals);
  - the admin (the setting, and its own sign-in page);
  - the Compose sign-in screen (phone, Ravilo Web, macOS, Linux);
  - the Android TV code screen;
  - the Samsung app's code screen.
- **Out:**
  - the Chromecast receiver (it never signs in);
  - the identity provider and the plugin's configuration;
  - moving accounts to single sign-on (the operator does that by hand);
  - a sign-in-method column on `ravilo_device`.
- **The investigation**, with every file:line this text relies on, is the `investigation` document on DEB-6523.

**Decided by the owner, decision bundle `eb2877ae`, 2026-11-30:**
1. **Approve** the switch and the constitution amendments it needs (comment `0c27724e`).
2. **Keep devices already signed in.** An account still on a local password is refused at its *next* sign-in. No
   session is ended by turning the switch on (comment `ba8c34ca`).
3. **The switch covers the admin too.** Its sign-in page loses the password form as well (comment `bf981796`). The way
   back in when single sign-on is down is the config file (FR-1). The recommendation was to keep the admin's form; the
   owner chose otherwise.

**Taken as readings, flagged to the owner on DEB-6523:**
- *"Mobile apps and web etc."* covers every surface that draws a password form, TVs included.
- Nothing starts by itself after a sign-out, a Cancel or a failure (FR-5). Otherwise a viewer whose identity-provider
  session is still alive is signed straight back in, and *Sign out* stops working. Immich, Grafana and Nextcloud
  draw the same line.
- Approving a TV code (DEB-2233 FR-3) stays open to any signed-in viewer. Decision 2 keeps their sessions, and
  refusing their approval would be a per-account gate of jellystructure's own (Ravilo constitution, *Authentication*
  item 9), which nobody asked for.

**Supersedes and amends:**
- The Ravilo constitution, *Authentication & device sign-in*, items 2 and 7.
- jellystructure's constitution, *Authentication*, item 1.
- DEB-2233 FR-5 (*Sign in with a password instead* on the TV) and FR-12 (the button sits above a password form).
- DEB-1854 FR-2 and FR-8, while the switch is on.
- The Samsung spec's FR-2 password place.

Each of these carries a dated amendment in its own file.

## Functional requirements

### The setting

**FR-1 — `sign_in_sso_only`, a root-level boolean in `AppConfig`.**
- Default `false`. It sits in the backend's `AppConfig` and the admin's DTO in the same change, as DEB-2233 FR-1's
  fields did: a hand-built `PUT /api/config` drops fields the admin DTO does not carry.
- **The admin's Settings ▸ Server** shows it as a `.toggle` row after *Jellyfin internal address*:
  - label: *Sign in with single sign-on only*;
  - hint: *Ravilo and this admin show only the single sign-on button and never ask for a password. Devices already
    signed in stay signed in. If single sign-on stops working, set `sign_in_sso_only = false` in the config file and
    restart jellystructure.*
  - The admin is exempt from the Ravilo constitution's rule on naming Jellyfin, so its copy may name the config key.
- **A save that turns it on is refused while FR-2's provider list is empty**, beside the toggle: *No single sign-on is
  set up on this server, so nobody could sign in.* Turning it off is never refused.
- **A load never refuses it** (Phase 227's rule: a load that refuses one value is an outage).
- **A change pushes `config_changed`** to every signed-in device, as DEB-1854 FR-3 does for a policy change, so FR-6's
  password place follows without a new sign-in.

### The wire (additive)

**FR-2 — Clients learn the setting where they already learn the providers.**
- `SsoProviders` gains `passwordSignIn: Boolean = true`. It is `false` while FR-1 is on. Both
  `GET /api/tv/login/providers` and the admin's `GET /api/auth/providers` answer it.
- `TvSignInCodeResponse` (`POST /api/tv/signin/code`) gains the same field, with the same meaning. It is sent on an
  `available: false` answer too.
- The provider list keeps its 60 s cache. `passwordSignIn` is read from the live config on every answer.
- An installed client ignores the new field (DEB-2233 FR-17).

### The server refuses a password

**FR-3 — While FR-1 is on, no password is relayed to Jellyfin.**
- **`POST /api/tv/login`** answers **403 `{"reason":"sso_only"}`** after the body is read and before the rate
  limiter. It makes no Jellyfin call and takes no slot in the login bucket.
- **`POST /api/auth/login`** (the admin's) answers the same.
- **`POST /api/tv/account/password`** answers DEB-1854 FR-8's `200 {ok: false, managed_elsewhere: true}` without
  reading the account, so every client that already handles FR-8 shows the managed-elsewhere line.
- **No error body names Jellyfin**, and none names the plugin or a status (DEB-2233 FR-15).
- **No session is ended (decision 2).** Device tokens and admin sessions made before the switch went on keep working.
  `OtherDevicesResign` cannot run, because it runs only after a password change, which is refused.
- **Unchanged:**
  - single sign-on (DEB-2233 FR-9 to FR-11);
  - a TV code and its approval (FR-2 to FR-6);
  - the Cast hand-off;
  - Phase 236's screen pairing, which borrows an existing session.

**FR-4 — Every account reads as managed elsewhere while FR-1 is on.** `RaviloConfig.password_managed_elsewhere` is
`true` for every viewer, and `password_change_url` follows DEB-1854 FR-5's rule. So the phone, web and desktop draw
DEB-1854 FR-6a or FR-6b, and the TV draws nothing (FR-7). This needs no client change. When the switch goes off,
each account's own answer (DEB-1854 FR-2) returns with the next `config_changed`.

### The phone, Ravilo Web and the desktop app

**FR-5 — The sign-in screen with `passwordSignIn: false`.**
- **No username field, no password field and no *OR* divider.** *Change server* stays.
- **One provider: it can start by itself.** On a *fresh arrival* the screen starts that provider at once, exactly as a
  tap on its button does today:
  - Android: a Custom Tab;
  - Ravilo Web: the same tab;
  - desktop: the default browser and the loopback listener.

  It shows the shipped *Finish signing in in your browser* state with **Cancel**.
- **A fresh arrival** is the sign-in screen reached with no profile on the device, from one of these:
  - app start;
  - the server setup screen's *Connect*;
  - an invite link (DEB-5850);
  - a held *Sign in a TV* code (DEB-2233 FR-6).

  It happens **at most once per app process**. On Ravilo Web that means once per page load, and never on a load that
  carries a sign-in return (`?signin=`).
- **Not a fresh arrival:** the screen reached
  - after any sign-out, whether the viewer's own, *Everyone on this TV*, or a server-initiated one (`SignedOut.kt`);
  - after **Cancel**, a failed start, a failed claim or the 10-minute timeout;
  - from *Add profile*, where a second person needs the chance to pick another account at the identity provider.

  In all of these it draws the provider's button alone, as the screen's primary action, and waits for a tap.
- **Several providers** draw their buttons only, and nothing starts by itself.
- **No provider** (the list is empty, or every start answers 503) draws the line
  *Sign-in isn't available right now — try again in a moment*, with **Retry** (fetches the list again) and *Change
  server*. Never the form.
- **A failed read of the provider list** keeps today's behaviour: the form is drawn, because the setting is unknown.
  If a submit then answers 403 `sso_only`, the screen reads the list again and redraws by this FR. It never shows that
  answer as a wrong password or as *Couldn't reach the server*.
- **A held TV code survives the round trip.** On Ravilo Web the sign-on is a same-tab redirect. A code held for
  *Sign in a TV* is kept in `sessionStorage` beside the attempt (DEB-2233 FR-11) and comes back after the claim. If
  the shipped code already does this, the slice adds only the test.

- **2026-11-30, while building it (DEB-6546):** with `passwordSignIn: false` the sign-in screen's subtitle (*Use your
  username and password to sign in on this device.*) is not drawn, because it tells the viewer to type the very thing
  the screen no longer has. The provider button, alone, is the screen's primary action: filled, not outlined. Until the
  provider list has been read the form is drawn as today, so a viewer on a slow link sees it for the length of one
  request.

### TVs

**FR-6 — The Android TV code screen with `passwordSignIn: false`.**
- *Sign in with a password instead* is not drawn: not under the code, and not beside **Retry** in the
  could-not-reach-the-server state.
- With nothing else focusable on the screen, Back leaves it as today.
- **When `available` is false**, the screen does not open the password form (DEB-2233 FR-5's last rule). It draws
  *Signing in with a code is turned off on this server. Ask whoever runs it to turn it on.* with **Try again**, which
  asks for a code again.
- *Add user* opens the same screen under the same rules.

- **2026-12-03, found on DEB-6597 (DEB-7283):**
  - **The first rule needs an answer.** It holds once an answer in the same process has said `passwordSignIn: false`.
    A cold start that cannot read the server has no answer, so the setting is unknown and *Sign in with a password
    instead* is drawn beside **Retry**, as FR-5 draws the form after a failed read. The answer is never stored, as
    FR-7 says for Samsung: a remembered setting would be wrong as soon as the switch changes while the TV is off. Once
    a read succeeds, the screen draws by its answer.
  - **A 403 `sso_only` from the password form returns the TV to the code screen**, which asks for a fresh code and
    draws by its answer, as FR-7 does on Samsung. It is not shown as a wrong password or as *Couldn't reach the
    server*. The TV does not take FR-5's redraw: a TV starts no provider itself (DEB-2233 FR-12), so that redraw would
    show provider buttons that start nothing, or the *not available* line while the code works.
  - FR-11's Android TV line gains both: a cold start that cannot reach the server draws the button beside **Retry**,
    and a 403 `sso_only` from the form lands on the code screen with no password button.

**FR-7 — The Samsung code screen with `passwordSignIn: false`.**
- It draws as DEB-4719's code-only install does: no *Sign in with a password instead*, with the code first.
- This holds for **this answer only** and is never stored. The server's setting can change; DEB-4719's stored fact is
  about the TV itself and is unchanged.
- **When `available` is false**, it draws FR-6's line and **Try again**.
- A `/api/tv/login` answer of 403 with the body `{"reason":"sso_only"}` returns it to the code screen. It is not
  DEB-4719's empty-body 403 and not *Couldn't reach the server*.

### The admin

**FR-8 — The admin's sign-in page with `passwordSignIn: false`.**
- It draws the provider buttons only, with no username field, no password field and no divider.
- **One provider: it starts by itself** on a fresh load, in the same tab. It does not start by itself:
  - after the admin's own sign-out;
  - on a load that shows a refusal (for example the non-administrator sentence, DEB-2233 FR-13);
  - after a failed or cancelled attempt.

  The page tells these apart by a marker it keeps in `sessionStorage`.
- **No provider:** *Single sign-on isn't answering, and password sign-in is turned off. To sign in with a password, set
  `sign_in_sso_only = false` in the config file and restart jellystructure.*

### Across all of it

**FR-9 — Strings.**
- Every new viewer string ships in en, da and fo: FR-5's *not available* line and FR-6's *code turned off* line.
  Samsung uses the keys it already carries where they fit, and new ones where they do not.
- They follow DEB-2233 FR-15: no viewer string names Jellyfin, the plugin, Quick Connect or a status.
- The admin's strings (FR-1, FR-8) are exempt.

**FR-10 — Installed apps that predate this.** Nothing they read is retyped or removed (DEB-2233 FR-17).
- They still draw the form. A submit gets FR-3's 403, which a Compose app shows as *Couldn't reach the server* and the
  Samsung app as `login.error_unreachable`.
- That is wrong, but it ends at their next update. A 401 is not used instead: it would read as a wrong password, which
  is the confusion this spec exists to remove.

**FR-11 — Proof in CI.**
- **Backend (`linuxX64Test`):**
  - FR-3's three answers, with a fake Jellyfin that fails the test if it is called;
  - the 403 takes no login-bucket slot;
  - a device token from before the switch still answers 200;
  - FR-4's field for a local account, both on and off;
  - FR-1's refused save with an empty provider list, and its accepted save turning it off;
  - FR-2's fields at their defaults and when on.
- **Compose (`commonTest`/`desktopTest`), FR-5's rules:**
  - it starts once on a fresh arrival;
  - it never starts after each listed non-fresh path;
  - several providers start nothing;
  - the empty list's line;
  - a 403 `sso_only` redraws.
- **Android TV:** FR-6's missing button and its *code turned off* state.
- **Samsung (Playwright):** FR-7, and the body-carrying 403.
- **Admin:** FR-8's three states.

## Acceptance

1. With the switch on, a fresh Ravilo Web load and a fresh install of the phone app go straight to the identity
   provider. With a live provider session they come back signed in, and no password field was ever on screen.
2. *Sign out* on each of them lands on the single button, and nothing starts by itself.
3. Android TV and Samsung show the code and QR and no password button.
4. A password POST from an old app is refused, and no Jellyfin sign-in is attempted (Jellyfin's activity log shows
   none).
5. A device signed in with a password before the switch went on keeps working.
6. The admin sign-in page starts the sign-on by itself, and its password form is gone. Turning the switch off in the
   config file and restarting brings the form back.
7. With the switch off, every surface is exactly as before.

## Amendment 2026-12-22 (DEB-9889)

**FR-7.** On the TV code screen with no screen beneath it (first run, no `onBack`), one Back must not leave the screen
without a highlight: the system clears focus on Back, so the screen puts focus back on the password button (or Retry /
Try again) when the key is up, and the arrows stay alive. Real-set behaviour (the system's own clear) goes to QA.

## Amendment 2026-12-22 (DEB-9965)

Found by QA on DEB-9917: with FR-7 as built, Back on that screen never left the app. Every press was taken, however
many came. The cause is the same one DEB-9889 reported, read wrongly there: it is not the system that clears focus.
The screen itself was a focus target, and a Back nobody takes is answered by moving focus from the button to the
nearest focusable parent, which keeps the key. Putting the highlight back on key-up made every Back a first Back.

**FR-7, replaced.** On the TV code screen with no screen beneath it (first run, no `onBack`), **Back leaves the app on
the first press**, from whichever button holds the highlight: *Sign in with a password instead*, **Retry**, **Try
again** or **Apps**. That is one press for one level, and it is what the same screen already does on a server with
single sign-on only, where nothing holds the highlight (FR-6). The highlight never goes missing, because nothing on
the screen takes it from the button. With a screen beneath it (*Add user*), Back returns to the profiles as before,
once, and the app stays open.

- **Covered in CI** (`:ravilo-ui:testDebugUnitTest`, `TvSignInScreenTest`): a Back sent through the Activity closes it
  on the first press from the password button and from **Retry**; from *Add user* it calls back once and the Activity
  stays.
- **Not covered:** that the set's launcher comes to the front. That is the Activity's own finish on a real Android TV,
  and it goes to QA.
