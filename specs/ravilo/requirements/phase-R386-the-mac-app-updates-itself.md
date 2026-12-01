# Phase R386 — The Mac app updates itself from GitHub Releases

> Owner, 2026-10-15 (DEB-1230): *"We want to introduce a update functionality, like other apps have for mac client.
> This update should somehow just work by getting updates from github releases."*

## Scope

Written 2026-10-15 (Bárður) from the investigation note and the owner's four answers on DEB-1230, and from design round 4
(`mac-update`), which the owner drew himself the same day and decided in the studio. The round is in quarantine at
`design/incoming/2026-10-15-mac-update/` (`02a8ab87`). Its directions doc, `ravilo/Mac Update - Directions.html`, and
its 58 PNGs are the reference for every pixel here. `ravilo/mac-update-report.md` holds the drawn state list and the
string table. Number allocated from the board on 2026-10-15: the highest Ravilo phase task was R385, and no task or spec
claimed R386.

Touches the Mac app (`ravilo-desktop`, its Swift library, `ravilo-ui`'s desktop Settings and chrome), `shared`'s
version logic, `deploy-macos.yml` and the string table. **No wire change and no backend change:** `/api/health` is
already public and already carries the version.

**Supersedes** R328 D6 and FR-R328-8 (*"a line, not an updater"*): see R328's 2026-10-15 amendment. **Amends** R331,
whose out-of-scope list named an auto-updater, and R385, whose FR-R385-6 sentence lived under the line this phase
removes: both carry a dated amendment of the same day. **Builds on** R252 (a client names its version), R331 (the
self-signed `.dmg` on every release), R337 (the desktop and mobile families) and R385 (the install-place states).

## Decisions

Owner, 2026-10-15, card `1a12e934` on DEB-1230:

| # | Question | Decision |
|---|---|---|
| D1 | What does the updating | **Sparkle 2**, the standard Mac updater, called through the Swift library the app already loads |
| D2 | Which version a Mac moves to | **The newest release, never newer than the server it is signed in to.** The files always come from GitHub Releases |
| D3 | How automatic | **Check daily, download in the background, then ask once: *Restart to update*.** It never restarts by itself and never interrupts playback |
| D4 | What is designed | **Sparkle's own macOS windows** do download and install; Ravilo designs the Settings block, the quiet notice and their states |

Owner, 2026-10-15, in the design studio (round 4):

| # | Question | Decision |
|---|---|---|
| D5 | Where the block lives | **Block A: its own *Software update* block at the top of Settings ▸ About.** It leaves Settings ▸ Account |
| D6 | The ready notice | **Notice 1: a dot on Settings and one row at the sidebar's foot.** In the mobile family, a dot on Profile and a row at the top of the Profile page |
| D7 | Release notes | **Notes A: a *What's new* link.** Sparkle's window shows the notes at install time |
| D8 | *Check for Updates…* | **Yes**, in the *Ravilo* app menu directly under *About Ravilo* |

Settled at adoption (Bárður, 2026-10-15). Round 4 drew these one way and left them open:

| # | Question | Settled |
|---|---|---|
| D9 | A manual download, with the toggle off | **Hands over to Sparkle's window** — a second handover point. D4 gives download and install to Sparkle's windows. The round drew every download inside Ravilo's block, but that only holds for a background download, which has no window at all |
| D10 | What × (*Hide*) on the notice row hides | **The row until the next launch; the dot until the update is installed**, as drawn |
| D11 | The Profile dot in the mobile family | **One dot means "your Profile page has something"; the page's first row says what.** Round 3's support lane draws the same dot for unread replies. That Ravilo screen is not adopted yet (phase 320 is backend-only), so this phase sets the rule and the support screen's phase follows it |
| D12 | What "never newer than the server" means for a build between releases | **The release the server's build is based on.** Prod normally runs a build between releases, reported as `v1.51-238-g…`. That build contains everything in 1.51, so 1.51 is not newer than it. Read strictly, D2 would offer nothing to any Mac most of the time |

## Requirements

**FR-R386-1 — Sparkle in the bundle.** Sparkle 2 (the current 2.x, pinned) ships as `Sparkle.framework` in
`Ravilo.app/Contents/Frameworks`, linked by the Swift library (FR-R328-4).

- `Info.plist` gains `SUPublicEDKey` (FR-R386-2's public key) and `SUEnableAutomaticChecks = NO`: Ravilo, not Sparkle,
  decides when to check (FR-R386-3). There is no `SUFeedURL`; the feed is set per check.
- `deploy-macos.yml` signs Sparkle's nested helpers with the Ravilo identity, inside-out, before the bundle's own
  signature. Its `codesign --verify --deep --strict` must still pass.
- Hardened runtime stays off (R331), so Library Validation never stops Sparkle loading.

**FR-R386-2 — Every release carries a one-item appcast.** `deploy-macos.yml` gains two steps after the `.dmg` exists:

1. It signs the `.dmg` with Sparkle's `sign_update` and the EdDSA private key from a new repository secret,
   **`SPARKLE_ED_PRIVATE_KEY`**.
2. It writes `appcast.xml` with exactly one item:
   - `sparkle:version` = the bundle's `CFBundleVersion` (`MAJOR.MINOR.0`)
   - `sparkle:shortVersionString` = `MAJOR.MINOR`
   - the enclosure is the release's own `ravilo-mac-<N>.dmg` URL, with its length and `sparkle:edSignature`
   - `sparkle:minimumSystemVersion` = `14.0`
   - `sparkle:releaseNotesLink` = the tag's release page

`appcast.xml` is uploaded beside the `.dmg` with `gh release upload --clobber`. On a `workflow_dispatch` run that
uploads no release, it goes to the run's artifacts instead.

**The key pair is made once.** The public key goes in the bundle configuration. The private key is set with
`gh secret set`, the way R331's two signing secrets were. A backup of the private key is kept wherever R331's
certificate backup is kept. The private key never appears in the repository, a comment or a log.

**A missing secret fails the job and names the secret. Nothing is uploaded**, as in R331's acceptance 5.

**FR-R386-3 — What the app offers (D2, D12).** `UpdateCheck` keeps its schedule: once it knows the server, every 24
hours after, and a quarter of an hour after a failure. On each check, three versions are read:

- **A** — the app's own release. A development build of the app (anything that is not a plain release) has no update
  block at all (FR-R386-6, state 10).
- **S** — the server's release floor, from `/api/health`:
  - `v1.51` or `1.51` is 1.51;
  - `v1.51-238-g188154f2` is also **1.51** (D12);
  - blank, `dev` or anything unparseable is unknown.

  This is a new function in `shared` beside `raviloNewerRelease`, with tests. `raviloNewerRelease`'s own behaviour for
  its other callers is unchanged.
- **L** — the newest release, read from `https://github.com/jeggy/jellystructure/releases/latest/download/appcast.xml`.

Then:

| When | The app |
|---|---|
| S > A | Points Sparkle at `…/releases/download/v<S>/appcast.xml` and runs a **background** check (FR-R386-4) |
| S ≤ A and L > A | Shows **Held back** (state 6) with L and S; Sparkle is not asked |
| otherwise | Shows **Up to date** |
| GitHub cannot be reached, or the server is unknown | Shows **Offline** (state 12), keeping the last check's time |

A release from before this phase has no `appcast.xml`. A 404 on `v<S>/appcast.xml` therefore means *nothing to
offer*, never an error. The first release that carries this phase is installed by hand, through the old line that
already-installed apps still show.

**FR-R386-4 — Driving Sparkle (D3, D4, D9).** One `SPUUpdater` with Sparkle's standard user driver, created by the
Swift library and reached over the existing JNI bridge.

- **Ravilo shows the scheduled reminder.** It opts into Sparkle's *gentle scheduled update reminders*: for a
  background check, Sparkle shows no window, and Ravilo shows its block and notice instead.
- **`automaticallyDownloadsUpdates` follows the toggle** (state 9), which defaults to **on**.
- **Toggle on:** an update downloads silently and the block goes to **Ready** (state 4).
  - *Restart to update* asks Sparkle to install and relaunch. The block shows the handover line for the moment before
    Ravilo closes, and from there the windows are Sparkle's (D4).
  - **A ready update also installs when the viewer quits Ravilo.** That is Sparkle's standard behaviour for a
    downloaded update, and the notice has already told the viewer. Ravilo never quits or restarts on its own.
- **Toggle off:** the block offers **Download** (state 3's offer form). Pressing it hands over to Sparkle's own window,
  which shows the release notes and the download progress and ends at *Install and Relaunch* (D9).
- **While anything plays or casts** (a film, music, a cast session this Mac controls), *Restart to update* is
  withheld everywhere (state 5). Nothing modal appears, and nothing takes focus.
- **When `/Applications` is not writable** for this user, Sparkle asks for an administrator's password in its own
  window. Ravilo draws nothing for it.
- **Background progress (state 3):** shows *{a} of {b} MB* only if Sparkle reports the bytes of a background download
  through a supported API. Otherwise the row shows its sentence without the figures. FR-R386-10's first task records
  which is true.

**FR-R386-5 — The app cannot update from where it runs.** When R385's install state (FR-R385-1) is `TRANSLOCATED` or
the app is running from the disk image, Sparkle is never asked. The block shows state 8 in **R385's shipped strings**:
`mac.install_place.title` and `mac.install_place.body_translocated` or `mac.install_place.body_volume`. Its only
action is **Quit Ravilo** (the shipped `mac.menu_quit`). There is no toggle and no *Try again*, because nothing the
viewer presses changes it.

**FR-R386-6 — Settings ▸ About (D5).** The desktop target's Settings gains an **About** section, after Account. In the
desktop family it is a fourth sidebar entry; in the mobile family it is a section of the Settings page. Top to bottom:

1. the **Software update** block (FR-R386-7) — on a Mac release build only;
2. **Version** — the app's version;
3. **Server** — the host it is signed in to.

On the Linux desktop target and on a development build, the block is **absent**: not greyed and not empty (state 10).
The section still shows Version and Server.

**FR-R386-7 — The block's states**, as drawn (`about-<family>-<state>.png`), in both families:

| # | State | What it says and offers |
|---|---|---|
| 1 | Up to date | *Ravilo 1.52 · Up to date · Checked today at 09:14* · **Check now** |
| 2 | Checking | *Checking for updates…* |
| 3 | Downloading | *Ravilo 1.53 is downloading* · progress if known (FR-R386-4) · *It downloads in the background. Ravilo asks before it restarts.* With the toggle off, the offer form instead: *Ravilo 1.53 for Mac is available* · **Download** |
| 4 | Ready | *Ravilo 1.53 is ready* · *Restart Ravilo to finish. It takes a few seconds.* · **Restart to update** · *What's new* (D7, FR-R386-9) |
| 5 | Ready while playing | as 4, without the button: *Something is playing, so the update waits. Restart to update appears here when it stops.* |
| 6 | Held back | *Ravilo 1.53 is out* · *Your server runs 1.52, so this Mac waits for the server. It updates once the server has 1.53.* |
| 7 | Failed | download: *The update didn't download* · *Check that this Mac is online, then try again.* — signature: *The update couldn't be confirmed* · *Ravilo installs only an update it can confirm is genuine. Try again to download it fresh.* · **Try again** on both |
| 8 | Cannot update from here | FR-R386-5 |
| 9 | Toggle | **Download updates automatically** · on: *Ravilo still asks before it restarts.* · off: *Ravilo tells you when an update is out and downloads it when you say so.* |
| 10 | Development build | the block is absent |
| 11 | Longest string | the Danish and Faroese frames hold without clipping |
| 12 | Offline | *Can't check while offline* · *Last checked today at 09:14. Ravilo checks again when this Mac is back online.* No **Check now** |

The handover line (`about-<family>-handover.png`) is *Closing Ravilo to install 1.53…* · *macOS takes it from here and
opens Ravilo again.*

Every state is server state or Sparkle state. Ravilo derives nothing optimistically: the block shows what the last
check or Sparkle's last callback said.

**FR-R386-8 — The ready notice (D6, D10, D11).** Shown in states 4 and 5 only.

- **Desktop family:**
  - a dot on the Settings entry of the main sidebar (on the rail when the sidebar is collapsed);
  - one row at the sidebar's foot: *Update ready* · **Restart** · × (**Hide**).
  - In state 5 the row's **Restart** becomes the dashed, inert *After playback*. Nothing moves, and nothing can stop
    playback.
- **Mobile family:** a dot on Profile in the bottom bar, and the same row at the top of the Profile page.
- **Hide** removes the row until the next launch. The dot stays until the update is installed.
- **Restart** does exactly what the block's *Restart to update* does.

**FR-R386-9 — *What's new* and *Check for Updates…* (D7, D8).**

- *What's new* opens the tag's GitHub release page in the browser.
- The *Ravilo* app menu gains **Check for Updates…** directly under *About Ravilo*, above the separator before
  *Settings…*. It opens Settings ▸ About and runs *Check now* there. A finished check is shown in the block, never
  in a Sparkle "you're up to date" alert.

**FR-R386-10 — Strings** × en · da · fo, from the round's string table (`mac-update-report.md`). The keys go in the
`mac.update.*` namespace, named at build time. The shipped table wins wherever a string already exists:

- **Reuse:** `mac.update_available` (state 3's offer), `mac.download`, the three `mac.install_place.*` strings,
  `mac.menu_quit`, `settings.account` and the version strings. Reuse, never a copy.
- **New:**
  - the block: title, the version line, *Up to date*, *Checked today at {t}*, *Check now*, *Checking for updates…*
  - downloading: the downloading line, the progress line, the background sentence
  - ready: the ready line, its sentence, *Restart to update*, *What's new*, the playing sentence
  - held back: both lines
  - failed: both failures with their sentences, *Try again*
  - offline: both lines
  - the toggle: its label and both sentences
  - the handover: both lines
  - the notice: *Update ready*, *Restart*, *After playback*, *Hide*
  - About: *About*, *Version*, *Server*
  - the menu item
- **Not taken:** the round's `su_move_*` (the shipped install-place strings serve), `su_ship_install`, `su_notes_title`
  and `su_n1`–`su_n3`. Notes B was not chosen, and those are stand-ins.
- `su_try_again` has the same words as the support lane's `sup_try_again`. Whether one key serves both is the
  builder's call.

Danish and Faroese are the round's drafts. Faroese keeps macOS's own labels (*Applications*) in English.

**FR-R386-11 — The old line goes.** FR-R328-8's line leaves Settings ▸ Account on the Mac. `AppUpdateLine`, the
`AppUpdateOffer` download URL and `mac.open_anyway` are removed once nothing uses them. Already-installed apps keep
their own line: it is compiled into them and reads only `/api/health`, which does not change.

## Out of scope

- The Linux Flatpak (Flathub updates it).
- The Android APK side-load.
- Notarisation or anything with an Apple bill (R331).
- Delta updates.
- Release notes inside the block (Notes B).
- A louder notice (Notice 3).
- Any update offer on the TV, phone, web, cast or Tizen.
- Installing an update while something plays.

## Acceptance

1. **Shared tests:** the server floor reads `v1.51`, `1.51` and `v1.51-238-g188154f2` as 1.51, and blank or `dev` as
   unknown. FR-R386-3's table holds for S > A, S = A with L > A, S < A, and a 404 appcast.
2. **CI:** a `workflow_dispatch` run of `deploy-macos.yml` produces a `.dmg` whose bundle carries `Sparkle.framework`
   and passes `codesign --verify --deep --strict`, plus an `appcast.xml` whose `sparkle:edSignature` verifies against
   `SUPublicEDKey`. With `SPARKLE_ED_PRIVATE_KEY` removed, the job fails naming it and uploads nothing.
3. **The spike, on a Mac** (QA queue; no release involved): a build of version A, installed to `/Applications` by a
   Finder drag, is pointed by a debug-only feed override at a local appcast for a build of version B signed with the
   same identity and key.
   - It downloads in the background, shows **Ready**, and on *Restart to update* relaunches as B, with **no
     Gatekeeper prompt and no translocation**. Record `xattr -l` on the installed copy.
   - The sign-in and the Local Network grant survive.
   - Record whether Sparkle reports background byte progress (FR-R386-4).
4. **With something playing**, state 5 shows and nothing modal appears. Stopping playback brings *Restart to update*
   back.
5. **With the toggle off**, *Download* opens Sparkle's window and the update installs from there.
6. **Held back:** the app on 1.52 against a server reporting 1.52, with a 1.53 appcast at `latest`, shows state 6
   and asks Sparkle nothing.
7. **Translocated, and from the disk image:** state 8 in R385's strings; *Quit Ravilo* only; Sparkle never asked.
8. **Development build and Linux:** About shows Version and Server, and there is no block.
9. **Every state in both families**, light and dark, en · da · fo, matches its round-4 frame. *Check for Updates…*
   sits under *About Ravilo* and opens About with a check running.
10. **The first real update** — the release after the first one carrying this phase — installs on the household Mac
    from the notice, with no prompt and nothing dragged. Release timing is the owner's, so this item waits on him.

## Amendment (2026-10-16): the spike found no silent download, and the engine is unreadable (DEB-1513)

Bárður, from the spike's verdict on DEB-1292 (Høgni's run on a Gatekeeper-on Mac and Óluva's of 10-15, consolidated
by Turið). Two Macs and two install paths gave the same result. A background check read `appcast.xml` (200) and then
never fetched the `.dmg`. The spike's question was whether Sparkle updates a quarantined, self-signed Ravilo with no
Gatekeeper prompt. It is **unanswered**: nothing was installed. Build 1's state could not be read from outside the
app either, because it had no screen and no log line for it. A fix slice, DEB-1513, now sits between the engine and
the screens. The screens (DEB-1280) wait for the re-run.

**FR-R386-1, the `Info.plist` bullet, amended.** What has to hold is that **Ravilo decides when Sparkle checks and
against which feed**. `SUEnableAutomaticChecks = NO` was only the means. If Sparkle 2 downloads silently only with
its automatic checks on, the builder may turn them on, provided Sparkle's own scheduler never starts a check Ravilo
did not ask for. A delegate that refuses every check Ravilo did not start satisfies that. The plist key and
`deploy-macos.yml`'s guard follow the choice. The commit cites Sparkle's source for the reason.

*Built (Sjúrður, 2026-10-16):* Sparkle 2.10.0's source confirms the hypothesis. `allowsAutomaticUpdates` is the plist's
`SUAllowsAutomaticUpdates` when present, else `automaticallyChecksForUpdates`, and `automaticallyDownloadsUpdates` is
silently ignored while it is false. The bundle therefore keeps `SUEnableAutomaticChecks = NO` and gains
`SUAllowsAutomaticUpdates = YES`: Sparkle's scheduler stays off, and the delegate still refuses any check Ravilo did not
start. `deploy-macos.yml` guards both keys.

**FR-R386-4, toggle on, restated as testable.** A background check that finds an update downloads it with no window.
The engine's state then goes *checking* → *downloading* → *ready*. If it stays at *checking* or *available*, or
returns to *idle*, without fetching the update, FR-R386-4 is broken.

**FR-R386-12 (new): the engine logs its state.** Every change of the engine's state writes one line to `ravilo.log`:

- the old state, the new state and the version;
- with *failed*, the kind of failure; with *unavailable*, the reason.

Each check writes one line naming the feed it was pointed at. A poll that finds no change writes nothing. The lines
carry no account, no token and nothing from the library. QA reads the engine from outside through them, and the
block on screen still comes only from the engine's report (FR-R386-7).

**Acceptance 3, amended for the re-run.** The re-run happens before the screens exist, so it has no *Restart to
update*. Quitting Ravilo stands in for it, because that is the same Sparkle install (FR-R386-4). The FR-R386-12 lines
are how the spike sees *downloading* and *ready*. The toggle-off path that the spike plan carried as its step 5 is
acceptance 5, and the screens' QA ticket takes it.

## Amendment (2026-10-16): the screens, as built (DEB-1280)

Sjúrður, from the spike's pass (DEB-1292) and the frames. Nothing the spike found contradicts the spec above. These are the
places the build had to choose, written down so a reader of the frames and a reader of this file agree.

**FR-R386-6.** On the desktop target the About section is the Settings window's fourth tab on the Mac (`General ·
Playback · Account · About`) and one group of Version and Server on GNOME. In the phone family it is a section at the end
of the Settings page. **A computer's window under 600 dp is the phone family (R337 FR-R337-1), and there Settings is the
phone's page, as the `about-mobile-*` frames draw it** — not the desktop family's window. Until now every way to Settings
opened the window whatever the width, so the frames' page was unreachable. The window stays the answer at 600 dp and wider.
The Version row reads `mac.about_version` (the build's own version, `1.52-57-g…` on a build between releases); the Server
row is the host the app is signed in to.

**FR-R386-7.** The block is a function of two things only: the last check's decision and Sparkle's last report
(`UpdateView`). Where the app runs from (FR-R386-5) comes first, then Sparkle's report, then the check. *Checking* is shown
while a check is under way — Ravilo's own read of the server and GitHub, or Sparkle's — and before the first one has
finished; it is a fact about the engine, not a prediction. A check that asked Sparkle and found it not yet begun is
*Checking*, never *Up to date*. With Sparkle absent from the bundle there is no updater to show, so there is no block.
- *Up to date* and *Offline* name the check's time: **today's as *Checked today at {t}***, an earlier day's as *Checked {d}
  at {t}* (`mac.update.checked_on`, `…offline_sub_on`), and a check that never reached the server leaves the time out
  (`…offline_sub_never`). Round 4 drew only *today*; a Mac that has been offline since yesterday needs the others.
- *Failed*'s **Try again** asks for a new check, which downloads the update fresh.
- *Download* with the toggle off, and **Check now**, are Ravilo's own calls: *Download* hands over to Sparkle's window (D9).
- State 3 shows no figures: Sparkle reports none for a background download (FR-R386-4), so `Downloading` carries -1 and the
  block draws its sentence alone. If a later Sparkle reports bytes, `UpdateBlockState.Downloading` already carries them.
- **The toggle** answers at once from the stored value; the value is the state, so nothing is guessed.

**FR-R386-8.** Besides the row at the sidebar's foot and the dot on Settings, the frame `about-desktop-ready-notice-rail`
draws a **tile** on the collapsed rail (*Restart* under the mark; dashed *After playback* while something plays) and puts the
dot on the viewer's photo, since the rail has no Settings entry of its own. The phone family's Settings row on the Profile
page carries the dot too (`about-mobile-ready-notice-profile`). *Hide* hides the sidebar's row and the rail's tile together,
until the next launch.
- **While anything plays or casts** is a film on this Mac or on a TV or speaker it casts to, a song, or a cast this app has
  linked (`Dest.Player`, `Dest.LiveTv`, `Dest.CastRemote`, the music engine, `MusicCast.linked`). *Restart to update* is also
  refused in code (`SoftwareUpdate.restart`), not only left out of the drawing.

**FR-R386-9.** *Check for Updates…* is an item `Update.swift` inserts into the application menu directly under *About
Ravilo*, titled in the viewer's language. AWT owns that menu and may rebuild it, so Kotlin asks for the item every other
second and the call is idempotent; a choice is counted in the engine's report (`menu=`) and Kotlin turns it into
`AppCommand.UPDATE_CHECK`, which runs *Check now* and opens About (the window's tab, or the page scrolled to its end). With
no Swift library or an older one the item is absent. The item exists only where the block does.

**FR-R386-10.** New keys beyond the round's list: `mac.update.checked_on`, `offline_sub_on`, `offline_sub_never` (above),
and `mac.update.try_again`, a key of its own — it has the support lane's words today and the two screens may now drift
apart. `mac.about_version` is the Version row's string. Danish `før` appears in two of the round's drafts, so those keys are
excluded from `check-i18n-spelling` by name, with the reason.

**FR-R386-11.** Done: R328's line is gone from Settings ▸ Account on the Mac and from GNOME's Account group; `AppUpdate`,
`AppUpdateOffer`, `AppUpdateLine`, `UpdateCheck.offerFor`/`downloadUrl` and `mac.open_anyway` are removed, with R385's test of
that sentence (FR-R385-6's sentence went with the line it sat under).

**Seen without a Mac.** A development build shows no block, so the twelve states cannot be reached by running it. The test
driver's `update <state>` puts one on screen (`UpdatePreview`, `update off` removes it): it changes what is drawn and
checks or installs nothing, and it exists only when the test driver is on. On GNOME the About group draws the block while
a state is set, which in production it never is. This is how the screens were compared with the frames on Linux.

**What CI covers and what does not.** `UpdateViewTest` (the state each report maps to), `SoftwareUpdateStringsTest` (every
key in en · da · fo, none naming the mechanism), `SoftwareUpdateScreensTest` (what each state says and offers, in both
families, that no key or `{placeholder}` is left on screen in any language, the notice and its dot) all run in CI. Not
coverable there, and so on the QA ticket: the Ravilo menu item and its click, *Restart to update* relaunching as the new
version, Sparkle's own window for the toggle-off *Download*, a real background download's state 3, and Danish and Faroese
clipping against the frames on the Mac's own fonts.

## Amendment (2026-11-05): a cast does not hold the update back (DEB-3718)

Owner, 2026-11-05, on DEB-3718, with a screenshot of the notice reading *After playback* while a song played on one of
the household's speakers: *"Pretty annoying I can't upgrade here… So should without issues be able to restart Ravilo
and just keep playing."* Written by Bárður.

**Why the old rule was too wide.** D3 says the update never interrupts playback. A restart of the Mac does not interrupt
a cast. The receiver owns the queue and moves to the next song itself (R286). Quitting Ravilo sends the receiver
nothing, because only an explicit stop does. On start, the Mac rejoins a device that still plays (FR-R330-5). The Mac
re-test of 2026-10-09 recorded exactly this: the app was quit while a speaker played, the speaker played on, and the
relaunch rejoined it with the song in its place and no hand-back. So FR-R386-4's *"plays or casts"* withheld a restart
that costs the viewer nothing.

**FR-R386-4, *While anything plays or casts*, replaced.** *Restart to update* is withheld only **while something plays
on this Mac**. That means:
- a film or a live channel in this Mac's own player (`Dest.Player`, `Dest.LiveTv`);
- music or a book from this Mac's own music engine, while it is not handed to a device.

The following **do not** withhold it:
- music on a speaker or a group (`MusicCast.linked`);
- a film cast to a TV or the hub;
- the remote for any device this Mac controls (`Dest.Remote`).

While music is linked, the music state is the receiver's report, not this Mac's playback. So "music plays on this Mac"
is the music engine playing **and** `MusicCast.linked` false, never the music state alone. The 2026-10-16 amendment's
list under FR-R386-8 (`Dest.CastRemote`, `MusicCast.linked`) is superseded by this one. `SoftwareUpdate.restart`
still refuses in code while something plays on this Mac.

**The restart keeps the cast.** The install-and-relaunch goes through the same quit as *Quit Ravilo*. Neither path may
end a cast:
- no stop or `CLOSE` is sent to a receiver;
- the queue is not handed back to the Mac (R353);
- the device the Mac last cast to is kept, so FR-R330-5 finds it on start.

If the build finds that Sparkle's terminate skips Ravilo's quit handler, the cast still survives, since the receiver
needs nothing from the sender. The build records which path Sparkle takes.

**FR-R386-7 state 5 and FR-R386-8.** *Ready while playing*, its sentence, and the dashed *After playback* now mean
"plays on this Mac". The strings are unchanged. With only a cast running, the block is state 4 and the notice shows
**Restart**.

**Out of scope, amended.** *"Installing an update while something plays"* now reads *"…while something plays on this
Mac"*. Whether local playback should also be offered the restart, and resume after it, is a separate question for the
owner on DEB-3718. Until it is answered, this amendment leaves local playback as it was.

**Acceptance, added:**

4a. **Unit (CI):** the "plays on this Mac" decision is one function with a test. Each of `Dest.Player` and
`Dest.LiveTv` on top, and the local music engine playing unlinked, is *playing*. Music playing while `MusicCast.linked`,
and `Dest.Remote` on top, are *not playing*. Nothing at all is *not playing*.

4b. **On the Mac (QA queue):** hand music to a speaker, then let an update reach *Ready*. The notice shows **Restart**,
not *After playback*. Press it. The speaker plays on through the install with no gap and moves on to the next song by
itself. The relaunched app logs `cast: rejoin … → joined`, and the bar comes back on the speaker's current song. No
hand-back line appears. Repeat with a film cast to a TV. Then play music on the Mac's own output: *After playback* is
back, as before.

## Amendment (2026-11-05): nothing holds the update back, and what played picks up after it (DEB-3718)

The owner answered the open question on DEB-3718's card (`0949ce43`) the same day: **"Everything, films too."** The
options were *music too*, *speakers and TVs only* and *everything*. Written by Bárður. This amendment replaces the
previous amendment's local-playback paragraph and its last sentence of acceptance 4b. The cast rules in that amendment
stand.

**D3, read with this answer.** The update still never restarts by itself (D3). But when the viewer presses *Restart*,
it is offered whatever plays, and what played picks up again after the relaunch. A restart the viewer chose costs a few
seconds, not the place they were at.

**FR-R386-4, *While anything plays*, replaced.** *Restart to update* is never withheld because something plays,
whether on this Mac or on a device it casts to. `SoftwareUpdate.restart` loses its playing refusal, and
`SoftwareUpdate.setPlaying` goes with it once nothing else reads it. The previous amendment's "plays on this Mac"
function stays: FR-R386-13 uses it to decide what to resume.

**FR-R386-7 state 5 and FR-R386-8's *After playback* are retired.** A ready update is always state 4, and the notice
always shows **Restart**. No new frame and no new string are needed, since state 4 is already drawn. The keys
`mac.update.wait_sub` and `mac.update.notice_wait` are removed from en · da · fo once nothing uses them (FR-R386-11's
rule). `SoftwareUpdateScreensTest`'s state-5 cases go with them.

**FR-R386-13 (new) — What played picks up after an update restart.**

*Before the handover.* When *Restart* (or the notice's *Restart*) asks Sparkle to install, Ravilo first writes one
**resume record** to its local preferences. It records what plays on this Mac (the previous amendment's function) and
whether it was playing or paused:
- **music or a book** from the music engine: the engine saves its queue and place at once, rather than waiting for its
  10-second save. The record says *music* or *book*.
- **a film or an episode** in this Mac's player: the item's id, its position, and the audio and subtitle choice in use.
  The stop the player already sends on quit (`TeardownWork`) still goes to the server as it does today.
- **a live channel:** its channel id. A live channel resumes live, not at a position.
- **a cast:** nothing new. FR-R330-5 already rejoins it, and the previous amendment keeps it alive.
- **nothing playing:** no record.

The record holds ids and numbers only, never a title. The handover line (state *handover*) shows as before.

*On the next start*, after sign-in is restored, Ravilo reads the record and deletes it in the same step, so it is
used **once**:
- **music or a book:** the engine restores the saved queue at its place (FR-R322-3) and **plays** if it was playing.
  Today that restore always lands paused; this restart is the one case that plays.
- **a film or an episode:** the player opens on that item at the recorded position, with the recorded audio and
  subtitle choice. It plays if it was playing and stays paused if it was paused. The viewer's Back from the player
  lands on Home.
- **a live channel:** the player tunes the same channel.
- A record **older than 15 minutes** is deleted unused. Sparkle's install takes seconds; an older record means the
  relaunch did not follow the install, and the viewer may have moved on.
- If the item can no longer play — signed out, gone from the library, or a channel off air — Ravilo starts as it
  normally does, with no message. The resume is a convenience and never an error the viewer has to dismiss.

*Only the update restart writes the record.* *Quit Ravilo* and closing the window behave as they do today: music
restores paused (FR-R322-3), and a film is reached from Continue Watching.

*Logging (FR-R386-12's rules).* One `ravilo.log` line when the record is written (`update: resume saved <kind>
playing|paused`). One line on start (`update: resume <kind> → started | skipped (<reason>)`). Neither line carries a
title, an account or a token.

**Out of scope, amended again.** *"Installing an update while something plays"* is removed from the list: it is now
in scope. Resuming after an ordinary quit stays out of scope.

**Acceptance, replacing 4 and the last sentence of 4b:**

4. **Unit (CI):**
   - The resume record round-trips for each kind and is gone after one read.
   - A record older than 15 minutes is skipped.
   - With a ready update, the notice shows **Restart** whatever plays.
   - `restart()` installs whatever plays.

4c. **On the Mac (QA queue)**, each from the notice's **Restart** with an update *Ready*:
   - **music** playing on the Mac's own output: after the relaunch the same song plays on within a few seconds of
     where it was, and the queue is intact;
   - the same song **paused**: it comes back paused at its place;
   - **a film** mid-way: the player reopens on it, playing, within a few seconds of its place, with the same audio and
     subtitle track;
   - **a live channel:** the same channel plays live;
   - **an ordinary *Quit Ravilo*** during music: music comes back **paused**, as before;
   - for each, the two `update: resume` lines in `ravilo.log`.


## Amendment (2026-11-22): a missing appcast is *not yet*, and the app asks again in a quarter of an hour (DEB-5277)

Written by Bárður, on Tróndur's ask off DEB-3660. This amendment replaces FR-R386-3's paragraph *"A release from before
this phase has no `appcast.xml`. A 404 on `v<S>/appcast.xml` therefore means nothing to offer, never an error."* and the
*"a 404 appcast"* case of acceptance 1. The rest of FR-R386-3's table is unchanged.

**Why the old rule is wrong now.** It was written for the releases before this phase, which have no appcast. No Mac can
reach those any more: an app that has the update block is 1.52 or later, so S > A never names one, and L is always the
newest release. The 404s that do happen are all *not yet*:

- **The hour after a tag.** GitHub's *latest* moves to the new release when it is tagged, and `publish.yml` attaches
  `appcast.xml` only when its `mac` job finishes. On v1.63 that took about 57 minutes. On v1.65 it took until a failed
  `mac / build` was re-run (DEB-4362). During that time L is a 404 for every Mac. If prod's floor moves first, `v<S>` is
  a 404 too.
- **A release whose publish run failed and was never re-run.** v1.54, v1.55 and v1.68 carry no assets at all; each was
  superseded by the next tag. While such a release is the newest one, L is a 404 (after v1.68 that lasted about 15 hours,
  until v1.69). While the server runs a build that floors to one of them (`v1.68-N-g…`), `v<S>` is a 404.

The old rule read each of these as **Up to date** and waited 24 hours. That is wrong twice: the block says a thing that
is not known, and the release that lands an hour later is not seen until the next day.

**FR-R386-3, the 404 paragraph, replaced.** An appcast that answers **404**, or that answers 200 but names no plain
release, is **not yet published**. It is not a decision:

- **The app asks again a quarter of an hour later**, as it does after a failure. It keeps asking at that interval until
  the appcast reads as a release, GitHub is unreachable (which is *Offline*, as before), or the server's floor changes.
- **The block keeps the last decision**, and *Checked …* keeps that decision's time. A check that came to *not yet*
  did not finish, so it does not move the time. Where there is no earlier decision, or the earlier one was *Offline*,
  the block shows **Up to date** with the last finished check's time, or with no time line when there has never been
  one.
- **No new state and no new string.** *Offline*'s wording (*"Ravilo checks again when this Mac is back online"*) would
  be false here, because the Mac is online, so it is not used. Nothing drawn changes, and no design round is needed.
- Sparkle is not asked on a *not yet*. It is asked only when `v<S>/appcast.xml` reads as a release, as before.

The quarter-hour retry costs one `/api/health` and one appcast request per Mac per 15 minutes while it lasts. It ends by
itself when the next release is published or prod's floor moves, which the release gate does on release day
(DEB-3648).

**Acceptance 1, the 404 case, replaced.** `UpdatePlanTest`: a 404, and a 200 that names no plain release, on either
appcast, plan as *not yet*, and never as *Up to date*. `UpdateCheckTest`, or a pure function that `UpdateCheck` calls: a
*not yet* schedules the next check 15 minutes later, keeps the last decision and its time, and shows *Up to date*
without a time when there is no earlier decision.

**Out of scope, decided on DEB-3660:** moving the server floor automatically, and reordering `publish.yml` so that
*latest* moves only after the assets land.

**This pays off one release after it ships.** An installed Mac keeps the old reading until it has updated to the build
that carries this.

## Amendment (2026-11-27): Linux About gains a quiet update line (DEB-5687/DEB-5851)

FR-R386-6 and *Out of scope* said Flathub updates the Linux Flatpak, so About there had no update block. R334
withdrew Flathub, and nothing updates the `.flatpak`. [`an-old-app-quietly-says-an-update-exists.md`](an-old-app-quietly-says-an-update-exists.md)
FR-7 adds one line to the Linux About, between Version and Server: *Ravilo {version} is available*, a link to the
releases page, and the nav's existing dot. It is not the Software update block, which stays Mac-only (state 10 on
Linux is otherwise unchanged). The out-of-scope line *The Linux Flatpak (Flathub updates it)* no longer holds. The
Android APK side-load gets a notice from the same spec (FR-5, FR-6), not an updater. Nothing on the Mac changes.

## Amendment (2026-11-30): what the build found about the restart and a cast (DEB-3721)

Written with the first piece of DEB-3718 (the gate, the *plays on this Mac* function and the music and book resume).
Facts, not new requirements.

- **A quit never ends a cast.** Read from the code: the only things that send a stop or `CLOSE` to a receiver, hand
  the queue back or clear `cast.last_device` are `OwnCastSender.stop()` and `leave()`, and both run only from an
  explicit *Stop casting* or *Leave*. The quit path (`MacAppHooks`' quit handler, `DesktopShutdown`) registers only the
  music engine's server-side stop report and a radio tune's close. So *Quit Ravilo* and the install's terminate leave
  a cast as it is, on either path.
- **Which path Sparkle's terminate takes is not known from the code**, so the build records it where it can be read:
  when the quit handler runs after the install was asked for, `ravilo.log` gets `update: install terminate arrived
  through the quit handler`. The Mac legs of acceptance 4b and 4c read that line; its absence on a relaunched app means
  Sparkle ended the process without it, which the cast does not need.
- **The engine's save is `MusicEngine.saveNow()`** (queue and place at once; a book's place is reported to the server
  and awaited for up to two seconds). The record is `{kind, playing, savedAtMs}` under `update_resume` in the device's
  music store; `kind` is an open string, `music` and `book` today, and a kind this build does not know is skipped.
- **The test driver's `update ready-playing` is gone** with state 5. `update ready` is the one ready frame.
- **Film and live channel** (the record's other two kinds) are DEB-3718's second piece (DEB-3722), built as follows.
  The record gains nullable fields (`itemId`, `seriesId`, `positionMs`, `audioIndex`, `subIndex`, `burnedSubIndex`,
  `sessionAudioIndex`, `channelId`); a record without them still decodes. A film's place is read from the composed
  player at the press (nothing is written while its engine is still on another item, nor for a play from a download).
  On start a film or episode is looked up on the server just now (its title is never saved) and opens through the R292
  restore record, so position, audio, subtitle and burn-in come back exactly as after a background; a channel is looked
  up in the live list and tuned live. Skip reasons in the log line: `no item`, `no channel`, `gone`, `off air`,
  `not on Home` (the viewer had already moved on), `failed`.

## Amendment (2026-12-01): *Restart to Update* in the Ravilo menu, so the update can restart over a film or a live channel (DEB-6741)

Written by Bárður on Tróndur's decision on DEB-6741, from QA's finding on DEB-6563. **The promise stands:** a film, an
episode and a live channel resume after an update restart. What was missing is a place to press *Restart* while one is on
screen. The read side works (DEB-6563's verdict). The press could not be reached: the only *Restart* controls are the
sidebar's notice and the block in Settings ▸ About. The player and the live screen hide the sidebar (FR-R337-9), and
*Settings…* is refused over them (FR-R328-5).

**Where the press goes: the Ravilo app menu, and nowhere in the player's chrome.** Settled at this amendment, with no
design round:

- **The menu reaches every screen.** That includes full screen, where moving the pointer to the top shows the menu bar.
  D8 already put *Check for Updates…* there. Background-updating Mac apps put *Restart to Update* in the same item
  (Visual Studio Code does).
- **A notice in the player or live chrome is a louder notice.** D6 chose the quiet one, and *Notice 3* is out of scope. A
  notice there would also need a new drawn surface and the owner's pick. The menu item is drawn by macOS and needs one
  string.

**FR-R386-9, the menu item, extended.**

- **While the block is in state 4 (*Ready*), the item under *About Ravilo* reads *Restart to Update*.** Otherwise it reads
  *Check for Updates…*, as before. It stays one item in the same place, retitled, never two items.
- **Choosing *Restart to Update* does exactly what the notice's *Restart* does** (`SoftwareUpdate.restart`). FR-R386-13's
  record is written first, and then Sparkle installs. It works on every screen, the player and the live screen included.
- **It opens nothing and draws nothing over the player.** The handover line is the block's and the notice's, so it is not
  shown there. Ravilo closes within seconds, and Sparkle opens it again.
- **A choice acts on the title Ravilo last set on the item.** Kotlin retitles the item every other second, so a click can
  land on *Check for Updates…* in the second the update became ready. That click runs a check, never a restart.
- **The item exists only where the block does** (a Mac release build), as before. It has no keyboard shortcut.

**FR-R386-10, one new key:** `mac.update.menu_restart`. It is a key of its own, because a macOS menu item is in title case
in English and has no ellipsis when it acts at once:

| Language | String |
|---|---|
| en | *Restart to Update* |
| da | *Genstart for at opdatere* |
| fo | *Byrja umaftur og dagfør* |

The da and fo strings have the same words as `mac.update.restart`.

**FR-R386-13, the film and channel record: from the screen on top only, as built.**

- **A page over the player ends its film.** The screen stack composes only its top, so a player lower in the stack plays
  nothing, and its place (`UpdateResume.filmPlace`) goes with it. That is why *Settings…* and *Check for Updates…*'s
  About are refused over the player (FR-R328-5).
- **`resumeRecordFor` keeps reading `stack.lastOrNull()`.** A viewer who leaves a film or a channel and then presses
  *Restart* has stopped it, so no film or live record is written. The film is in Continue Watching, as after any quit.
- **QA's *Restart from Home right after leaving the player* is this case.** No `update: resume saved` line there is
  correct.
- **With the menu item, the press happens with the player or the live screen on top.** That is the case the record was
  built for.

**Acceptance, added and amended:**

4. **Unit (CI), added:**
   - the item's title is a function of the block state: *Ready* gives `mac.update.menu_restart`, and every other state,
     or none, gives `mac.update.menu_check`;
   - a click while the last title set was *Restart to Update* calls `SoftwareUpdate.restart`, and otherwise it sends
     `AppCommand.UPDATE_CHECK`;
   - `mac.update.menu_restart` exists in en · da · fo, as in the table above.

4c. **On the Mac, amended.** The **film** and **live channel** legs are pressed from the Ravilo menu's *Restart to Update*,
   with the player or the live screen on top, and at least one leg is pressed in full screen. Added:
   - with an update *Ready*, the item reads *Restart to Update* in each of en · da · fo; with none, *Check for Updates…*;
   - pressing the notice's *Restart* from Home just after leaving a film writes no film record and reopens no film.

## Amendment (2026-12-02): the test driver reads and presses the Ravilo menu's item (DEB-6741)

Written by Bárður from QA's partial verdict on DEB-6746 (Høgni, 2026-12-01). Leg 5 of the amended acceptance 4c passed:
after a film was left, a press of *Restart* from Home wrote no film record and reopened nothing. The legs that read or
press the menu item could not run:
- the test driver cannot reach the macOS menu bar;
- `osascript` hangs over SSH;
- the owner's Screen Sharing session (decision `2be62224`) passed pointer moves through but no clicks or keys.

Those legs prove the press of FR-R386-9's item with a film or a live channel on top, and the record that press writes.
Nothing has proven that part on a Mac yet.

**The test driver gains two commands.** They exist only when the test driver is on, like `update <state>`:
- **`appmenu`** answers with the current title of the item FR-R386-9 put under *About Ravilo*, as the menu shows it.
  It answers `absent` when the item is not there.
- **`appmenu press`** performs that item through AppKit: `performActionForItem(at:)` on the application menu, on the
  main thread. This runs the item's own target and action, the same ones a click runs. So the choice reaches Kotlin by
  the same `menu=` count and the same routing as a real press. It answers `absent` when there is no item.

The Swift library gains the call behind them. A library without it reports `absent` and nothing else changes. It needs
no ABI bump: the library is loaded the same way as R386's other calls (`UnsatisfiedLinkError` means absent).

**Acceptance 4c, the menu legs.** These are 1–4 and 6 of the QA plan on DEB-6746:
- the item's title is read with `appmenu`;
- the item is pressed with `appmenu press`.

That counts as a pass for those legs. A press of the real pointer adds only AppKit's own click handling, which Ravilo
does not change, so the owner is not asked to press it.

Leg 6 (the click that lands as the item is retitled) stays a best-effort leg, as written.
