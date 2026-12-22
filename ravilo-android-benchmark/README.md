# ravilo-android-benchmark (R213)

Generates the baseline profile from a real cold-start/scroll/title-page/play/search journey, replacing the hand-authored wildcard file (`HSPLdev/jellystructure/**`,
`HSPLcoil3/**`) that R103 wrote without ever measuring whether a `speed-profile`-only install
(what a real, non-adb-assisted user gets) was actually smooth.

## Regenerating

```
JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew :ravilo-android:generateBaselineProfile -Pravilo.releaseAsDebugId \
  -Pandroid.testInstrumentationRunnerArguments.ravilo.server=<server address> \
  -Pandroid.testInstrumentationRunnerArguments.ravilo.user=<user name> \
  -Pandroid.testInstrumentationRunnerArguments.ravilo.password=<password>
```

The command writes `baseline-prof.txt` and `startup-prof.txt` to `ravilo-android/src/main/generated/baselineProfiles/`
(`mergeIntoMain`, DEB-9825): the committed, guarded files, so `git diff` after a run is the new profile. Nothing is copied
by hand, and `scripts/check-baseline-profile.sh` fails on a profile anywhere else under `ravilo-android/src`.

The three arguments are used only if server setup or sign-in is on screen, and are **never committed** — not in
this file, not in code, not as a default. Supply them at run time; once the build is signed in on the device
they are not read.

### The device

- A **`TV`-type device on API 33 or later**, claimed exclusively on the device board
  before anything runs. Read `getprop ro.build.version.sdk` first. In practice this is
  the lab's emulated TV (`Emulated TV` on the board; the Stue TV is API 31).
- The build installs as **`dev.jellystructure.ravilo.debug`** (`-Pravilo.releaseAsDebugId` — every variant derived
  from `release`, `nonMinifiedRelease` and `benchmarkRelease`, inherits the suffix), beside the Play build. It is
  **never installed over the Play build**, and the generator's target package is read from the build
  (`androidx.benchmark.targetPackageName`), not hard-coded.
- The Pixel is not a generation device: it runs the phone activity, which is not the journey profiled here.

### What the run does

It launches the **TV** activity (`dev.jellystructure.ravilo.android.MainActivity`) by explicit component, signs in
if server setup, the TV's sign-in code screen (it presses *Sign in with a password instead*), the password form or the
profile picker is in the way (first profile), then asserts Home is drawn. If Home is not there after 90 s the test
**fails**, names the screen it is on, and no profile is written; until then a screen that is not ready for its step
(the code screen before its button is drawn, the form while it opens) is read again, not failed on. From Home it goes down five rows (Right ×8 then Left ×8
in the first two), back up to the hero, then walks down the rows pressing OK until one opens a **film or series page**
(found by its `movie-play` / `series-play` tag; a channel or collection is left with Back). It runs focus over the page,
presses OK on Play, waits for the title page to leave and the player to run for 10 s, and goes back to Home.

Then one page of each kind from its own tab (DEB-9825), so the profile holds both whatever Home's rows held. It goes up
to the top bar, along it to **Movies** (`app-bar-tab-1`), OK, and opens the grid's first film; then the same for
**Series** (`app-bar-tab-2`), where up to four tiles along the first row are opened and the first series with more than
one season is kept. On the series page it goes down to the season pills,
**changes season** if the page draws a second pill (never OK on Shuffle), goes down to the **episode rail**, along it
(Right ×6, Left ×6), down to an episode's Watched toggle and back up to Play. A kind that has not been played yet in
the run is played for 10 s. Last it goes along the bar to **Search** (`app-bar-search`), OK, OK on the field, sets
the one-letter query `a`, presses the keyboard's Search, runs focus along the results and opens one.

The test **fails**, and no profile is written, if: no Home row opens a title page; Back from a title page does not
leave it; a tab or Search never takes focus on the bar, or OK on a tab does not put focus in its grid; the Movies
tab's first tile opens no film page; none of the four series has an episode or a second season; the series page draws no episode rail;
Play never takes focus or the page does not leave on OK; the Search page does not open or its field does not take the
letter. A season change needs a library with a series of
more than one season among the Series tab's first four, and without one the test **fails** and names the library
(DEB-10091): the guard refuses a profile with no `SeasonPicker` line, so the run does not go on to write one.

A second, short test launches to a drawn Home and stops: its rules are the **start-up profile**
(`includeInStartupProfile`), which R8 uses to put the classes a cold start loads at the front of the DEX. Each test's
journey runs at least three times (the library repeats it until the profile is stable), so the command takes a good
while longer than the old one did.

### How it steers, and what a failed run leaves (DEB-9879)

The library resets the app's compiled code before every pass, so on the emulated TV a page takes seconds to come up
and a key is answered long after `waitForIdle()` has returned. The journey is therefore paced by the app:

- Every look at the screen is a fresh read of the window. UiAutomator's own searches go through a node cache that
  lags the app; on the lab TV it showed the first tab focused through eight Rights, and a sign-in screen the app had
  already left.
- A key waits for focus to move (up to 0.8 s, 2 s along the bar) before the next key is chosen, and the next key is
  chosen from where focus is, never counted out in advance.
- A page that has just come back — Home, a grid after a title page — is left until focus has been in one place for a
  second before it is steered, and two Backs are never sent within 1.6 s of each other (the TV pairs a Back's two
  entrances for 1.5 s and would take the second for an echo).

A failure's message names what was asked for, the foreground package, **what held focus**, **every tag on screen**
and the first texts on it. The same read is in logcat under the **`RaviloProfile`** tag, node by node (`*` marks
focus), after one line per stage of the journey (`launch: on …`, `a film from the Movies tab`, …) — so the tag says how
far a run got even when it passed. A screenshot and a window dump, `generator-failure-<time>.png` and `.xml`, are
written to the run's additional test output, which Gradle pulls to
`ravilo-android-benchmark/build/outputs/connected_android_test_additional_output/` when it pulls anything from a failed
run; the logcat lines are there either way. The texts and the picture are the library's: they go on the board row's
attachment, never into this repository.

The TV activity exposes its test tags as UiAutomator resource ids (`setup-address`, `login-username`,
`profile-picker`, `home-loaded`, `app-bar-tab-2`, `season-pill-1`, `search-field`, …), so the screens are found without
depending on the device language.

### Who runs it

A QA seat runs it (the engineer seat has no device reach) and attaches the command's output and the two generated
files from `ravilo-android/src/main/generated/baselineProfiles/` to its board row; the engineer commits them at the
same path. Before committing, count the classes with `scripts/check-baseline-profile.sh <file>`: the file must name
classes from `HomeScreen`, `ContentRow`, `Tile`, `MovieDetailScreen`, `SeriesDetailScreen`, `EpisodeCard`,
`SeasonPicker`, `SearchScreen` and `PlayerScreen`. Regenerate whenever a critical-path composable (`HomeScreen.kt`,
`HeroCarousel.kt`, `Tile.kt`, the detail screens, `SearchScreen.kt`) changes meaningfully. There is no CI gate for
the generation itself — CI has no TV or emulator; CI compiles this module, and that is all it can say about it.

## Why this exists instead of hand-writing rules

The constitution (`specs/ravilo/constitution.md`, "Technology Mandates") already documents that
hand-written `androidx.compose.**` rules don't survive R8 minification (source-name rules miss the
renamed classes in the minified release DEX) — this module is AGP's own supported mechanism
(`androidx.baselineprofile` + a `com.android.test` instrumentation module), which applies the R8
mapping file when producing the final ART profile, so it stays correct under minification by
construction rather than by luck.

## What this does NOT replace

Full AOT (`adb shell cmd package compile -m speed -f dev.jellystructure.ravilo`) is still the
documented deploy step for every sideloaded TV — see the constitution and
[[feedback-ravilo-deploy-release-only]]. A generated Baseline Profile raises the *speed-profile*
floor (what an install gets *without* that manual step); it does not match full AOT's measured 0-1
frame-deadline misses (see [[ravilo-tv-aot-speed]]).
