# Ravilo Android TV — performance baseline

**Date:** 2026-12-22
**Task:** DEB-9820 (the baseline for the TV push, DEB-9818). The working copy with later corrections is the `baseline` document on that task.

**Build under test:** `main` at `524ca1b423a76306bc05e9da989b8a4815e7b96b` (`524ca1b42`, the HEAD of `main` when this task started on 2026-12-21).
**Protocol version:** v1 (2026-12-21). A re-measure at H10–14 runs this same text against the then-HEAD, with the positions in §1.2 and the lab rule in §1.3.
**Numbers:** the Stue TV leg is in (Høgni, 2026-12-21 22:46–23:05Z, on DEB-9832, raw dumps attached there as `deb9832-stue-tv-raw.tar.gz`). **The Stue TV column is the baseline.** The lab TV leg was closed without numbers on 2026-12-22 00:36Z: the host was at load 66–73, the lab refuses to start a device at 24, and this protocol discards a run above 16 (§1.3). This seat holds no device reach, so every run went through a QA seat. I checked the table below against the raw dumps.

## 1. Results

Each cell is **median / worst** over the recorded runs. `cold` is run 0 (the first pass after install, images not yet cached) and is reported on its own; `warm` is runs 1–3.

| # | Measure | lab-tv (emulated, demo backend) | stue-tv (real, prod backend) | Earlier number, same kind |
|---|---|---|---|---|
| 1a | Cold start, `am start -W` TotalTime (TTID), ms, ×5 | not measured (§1.3) | **575 / 682** | none measured (DEB-5839 says so) |
| 1b | Cold start, launch → `home-loaded` on screen, s, ×5 | not measured (§1.3) | **3.2 / 3.5** | none |
| 1c | Fully drawn | not reported by the app (no `reportFullyDrawn` call) | same | — |
| 2a | Home vertical, Down ×8: frames · p50 / p95 ms · % missed deadline — cold | not measured (§1.3) | 135 · 17 / 65 · **9.6 %** (13 frames; legacy 34.8 %) | Jun 27, stue, cold with profile: 0.57 % missed (53.5 % legacy), p50 30 ms |
| 2b | Home vertical, Down ×8 — warm | not measured (§1.3) | 149–155 · 17 / 34 (worst 17 / 36) · **7.1 % / 8.1 %** (11 / 12 frames; legacy 18.8 % / 23.2 %) | Jun 27, stue, warm, full AOT, mixed scroll: 0.12 % missed (0.23 % legacy), p50/p90/p99 19–20/22/23 ms. AOT report, bedroom TV, `speed-profile`: 7–9 misses per six row moves |
| 2c | Home horizontal, Right ×20 — cold | not measured (§1.3) | 241 · 18 / 32 · **1.2 %** (3 frames; legacy 10.0 %) | none |
| 2d | Home horizontal, Right ×20 — warm | not measured (§1.3) | 234–251 · 10 / 13 (worst 10 / 13) · **0 % / 0 %** (13 of the 20 presses moved focus) | R240, stue, Right ×25 at 0.25 s: 0.35 % missed, p50/p90/p99 7/10/15 ms |
| 3a | Film page open/close ×5: missed deadlines · frames | not measured (§1.3) | **27 / 33** · 354–361 (7.5 % / 9.1 %; p50 29, p95 69 ms; legacy 64 % / 75 %) | Jun 27 AOT report: 17 per ×5 under `speed-profile` (bedroom TV); under full AOT 6 (stue) and 13–15 (bedroom) |
| 3b | Series page open/close ×5: missed deadlines · frames | not measured (§1.3) | **28 / 29** · 360–362 (7.8 % / 8.0 %; p50 29, p95 69 ms; legacy 65 % / 83 %) | none (the series page was not measured apart) |
| 4a | Play → first frame, stopwatch from the key press, s, ×3 | not measured (§1.3) | **2.7 / 2.7** (2.2, 2.7, 2.7; direct play) | none |
| 4b | Play → first frame, the app's `startupMs` as the server stores it, s, ×3 | not measured (§1.3) | **3 / 3** (3, 2, 3) | none |
| 5 | PSS after the Home scroll, MB (total · Java · native · graphics), ×3 | not measured (§1.3) | **75.0 / 77.0** · 21.8 · 20.6 · not reported by this TV (run 0: 81.2) | none |
| — | `dexopt` status line at measure time | not measured (§1.3) | `arm: [status=speed-profile] [reason=cmdline]`, profile broadcast `result=1` | Play installs read `speed-profile` / `install-dm` (DEB-2455) |
| — | Display refresh rate · host load (lab only) | not measured (§1.3) | 3840 × 2160 at 60 Hz (budget 16.7 ms per frame) | — |

How to read the two rigs: **compare each rig with itself, before and after.** They are not comparable with each other. The lab TV is an emulator, CPU-capped and software-rendered, signed in to the demo backend with a small library. The Stue TV is the real set on the production library. The two also show a different Home (§1.3).

### 1.1 What the Stue TV numbers say

- **Sideways on Home is clean.** Warm, a row sweep misses no frame: p50 10 ms, p95 13 ms, GPU 4–5 ms. This is as good as R240's sweep (0.35 %). There is nothing to win here, and audit finding P7 does not show on this row.
- **Up and down on Home is where frames are lost.** Warm, Down ×8 misses 10–12 frames (7.1 %), so more than one per row move, with p95 at 34 ms. GPU time rises to 9–11 ms at p50 and 13–14 ms at p90. June's AOT report read 7–9 misses per six row moves under `speed-profile` on the bedroom TV, so the rate per move is about what it was in June. June's 0.12 % was a mixed scroll under full AOT and is not the same measure. This is the number for P1, P5 and P12.
- **The title page draws at about half rate.** On both the film and the series page the median frame takes 29 ms against a 16.7 ms budget, and 49–83 % of frames miss a vsync by the older count. A pass of five opens and closes misses 24–33 deadlines. June read 17 under `speed-profile` on the bedroom TV, and 6 under full AOT on the Stue TV. GPU time alone is 14 ms at p50 and 20 ms at p90, so the GPU is over budget by itself.
- **Film and series pages read the same** (27 against 28 misses). P3, the series page missing from the start-up profile, shows no gap between the two here. The cost is common to both pages, and much of it is GPU time, which a profile fix does not touch.
- **Cold start: the first frame is fast, Home content is not.** The first frame is up after 0.58 s and Home's content after 3.2 s. P2, P4 and P11 are judged on row 1b, because row 1a will not move.
- **Play start is 2.7 s** from the key press on a directly played film. The app's own number agrees within its one-second resolution, so almost no time passes before the app asks for the stream.
- **A cold image cache costs most on the vertical pass:** p95 65 ms against 34 ms, and 13 missed frames against 11. Sideways it costs 3 frames (P6).
- **Memory is 75 MB PSS.** This TV reports no graphics memory, so P8 cannot be judged from this figure.

**How big a change must be to count.** The spread between runs of the same build in one session: vertical pass ±1 missed frame; title page ±5 missed frames; cold start to Home content ±0.2 s; play start ±0.25 s. §1.4 adds a second session on the same TV, and from the two together:

| Row | A change counts when the median moves by more than |
|---|---|
| 2b, vertical warm | 2 missed frames (three builds read 10, 11 and 11) |
| 2d, horizontal warm | 2 missed frames (runs read 0, 1 and 2 with no change in between that explains it) |
| 3a, 3b, title page | 5 missed frames |
| 1b, cold start to Home content | 0.2 s |
| 4a, play start | 0.25 s |
| 5, PSS | 10 MB (eleven runs read 70–87 MB) |

A fix that moves a number by less than this has not been shown to do anything.

### 1.2 Positions and conditions of the Stue TV leg (repeat these at the re-measure)

- Focus starts on the top bar. Down ×8 ends on the first tile of the 8th row. The second session (§1.4), eight commits later, found focus starting on the hero instead. Write down where focus starts before the first pass; the frame counts of the two sessions agree, so the pass itself was the same.
- The sideways row is row 2 (Continue Watching), reached by Down ×2. It held 13 tiles and a "See all" tile, so 13 of the 20 presses moved focus. The row belongs to the shared QA viewer and can change; write down its length again.
- Film tile: row 3, column 1. Series tile: row 4, column 1. The play-start film is the same film tile; its name is on DEB-9832.
- Home scroll run 0 was taken before the cold starts, after one earlier launch for sign-in and the profile broadcast.
- `am start` output went to `/dev/null`, and no screenshot was taken between a `reset` and its dump (a screenshot inside the window spoils the pass).
- The `media_session` pattern works on this TV as written. The loop was capped at 400 polls.
- The helper script that ran these passes is `lib.sh` in the attachment on DEB-9832. Use it for the re-measure.

### 1.3 The lab TV: not measured, and how to use it at the re-measure

- **Why there is no lab column.** From 2026-12-22 00:00Z to 02:40Z the host never went under load 19. Two QA seats tried: the baseline row was closed at load 66–73 with nothing started, and the DEB-9853 row ran its two builds at load 22–36. Those runs missed 55–67 of about 75 frames on the vertical pass on both builds, with a median frame of 77–121 ms. They are void and separate nothing.
- **An absolute lab number is not worth taking.** The emulator renders in software on a shared host, so its frame times follow the host's load more than the app. A lab figure taken now cannot be set against one taken ten hours later.
- **The lab is still the right rig for one thing: two builds back to back.** At the re-measure, install the baseline build and the new build in the same session, run §4.2 and §4.3 on each (run 0 and three warm runs), and write `/proc/loadavg` beside every run. Use the pair only if every run was under load 16. Build the baseline APK again from the SHA above if the staged copy is gone; `/tmp` does not survive a restart.
- **The lab shows a different Home from the Stue TV.** On the lab's demo backend a focused tile opens a panel in its row: a larger poster with the title, year, ratings, genres and a synopsis. On the Stue TV's backend a focused tile gets only the focus ring and a page backdrop. A fix to what a focus move redraws in that panel can only show on the lab. The Stue TV column cannot judge it, in either direction.

### 1.4 A second session on the same TV (DEB-9853, 2026-12-22 00:08–00:45Z)

The QA row for DEB-9822 ran §3 and §4.2 on the Stue TV on two later builds: `4dcbc8419` (eight commits after the baseline, with the lazy-list change of DEB-9827 in it) and `c47069bdc` (DEB-9822 on top). Same compile state, same row 2 with 13 tiles.

| Pass | Baseline `524ca1b42` | `4dcbc8419` | `c47069bdc` |
|---|---|---|---|
| Vertical, cold: missed · frames | 13 · 135 | 17 · 133 | 14 · 138 |
| Vertical, warm: missed, three runs | 12, 11, 10 | 11, 11, 10 | 10, 9, 10 |
| Vertical, warm: p50 / p95 ms | 17 / 32–36 | 17 / 34–36 | 17 / 32–36 |
| Horizontal, cold: missed · frames | 3 · 241 | 1 · 255 | 1 · 253 |
| Horizontal, warm: missed, three runs | 0, 0, 0 | 1, 0, 2 | 1, 1, 2 |
| PSS after the scroll, MB, runs 0–3 | 81, 74, 75, 77 | 78, 75, 68, 71 | 75, 74, 85, 78 |

- The vertical pass has not moved: 11, 11 and 10 at the median. Neither DEB-9827 nor DEB-9822 touched what dominates it on this TV.
- This TV's Home has no panel and no line of facts under the page (§1.3), so it does not show the case DEB-9822 was written for.

## 2. What the comparison report says (`specs/research-reports/ravilo-tv-jank-measurement-2026-06-27.md`)

- The June numbers were taken on the Stue TV with a release build forced to full AOT (`-m speed`), which is better than what an installed app gets (`speed-profile`). Expect this baseline to read somewhat worse for that reason alone.
- June measured one mixed Home scroll (about 865 frames). It did not split vertical from horizontal, did not measure cold start, play start or memory. Rows 1, 2c, 3b, 4 and 5 are therefore first numbers.
- The June report's own rule still holds: ignore "High input latency" (an artefact of injected keys), read the modern `Janky frames` line (missed deadline), and trust the trend over three runs, never one run. A single cold run varied from 6 % to 64 %.
- DEB-2455 (October, Stue TV) is the size of the trap in §3: the same build read 22–34 % janky under `verify` and 4–5 % under `speed-profile`.

## 3. Preparation (both rigs)

```bash
# 3.1 Build the measured APK once, in a side worktree. Never from the shared checkout, never assembleDebug.
git -C ~/IdeaProjects/jellystructure worktree add --detach /tmp/deb9820-base 524ca1b423a76306bc05e9da989b8a4815e7b96b
cd /tmp/deb9820-base
JAVA_HOME=~/.jdks/jbr-21.0.11 ./gradlew :ravilo-android:assembleRelease -Pravilo.releaseAsDebugId --console=plain
APK=$(ls ravilo-android/build/outputs/apk/release/ravilo-android-*-rel.apk)   # versionName ends g524ca1b42-rel

# 3.2 Names used below
P=dev.jellystructure.ravilo.debug
ACT=$P/dev.jellystructure.ravilo.android.MainActivity
# A is one of the two:
A="adb -s <tv-ip>:5555"                # stue-tv
A="lab.sh adb tv"                      # lab-tv, the lab's own helper (install with: lab.sh install tv "$APK")
OUT=/tmp/deb9820-out/<rig>; mkdir -p $OUT
```

- This is a release build (R8, baseline profile inside) under the `.debug` id. A debuggable build never gets compiled on the lab TV (Android 16), and its frame numbers are 5–7 times too bad.
- On the Stue TV the Play Store app `dev.jellystructure.ravilo` is the household's. Never install over it, never drive it. Before every key batch: `$A shell dumpsys window | grep mCurrentFocus` must name `$P`.
- Sign in as the QA viewer of that rig (lab: the demo backend's lab viewer; Stue TV: the standing QA viewer). Pick the same profile every time.

```bash
# 3.3 Install, then compile the way an installed app is compiled
$A install -r "$APK"
$A shell am start -n $ACT ; sleep 20            # sign in first if this is a fresh install, then relaunch
$A shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE $P/androidx.profileinstaller.ProfileInstallReceiver   # expect result=1
$A shell am force-stop $P
$A shell cmd package compile -f -m speed-profile $P
$A shell dumpsys package dexopt | grep -A3 "\[$P\]" | tee $OUT/dexopt.txt   # RECORD this line. status=verify => stop, numbers are void
$A shell dumpsys display | grep -m1 -i "fps\|refreshRate" | tee $OUT/refresh.txt
$A shell dumpsys package $P | grep versionName | tee $OUT/version.txt
```

## 4. The runs

Run 0 is the first journey after install (cold image cache). Runs 1–3 follow. **Every run starts from a stopped app**, so each one pays the same start-up costs. On the lab rig write `cat /proc/loadavg` into the run's file before each run.

```bash
focus() { $A shell dumpsys window | grep mCurrentFocus | grep -q "$P" || { echo "NOT IN FOREGROUND"; return 1; }; }
gfx()   { $A shell dumpsys gfxinfo $P > "$OUT/$1.txt"; grep -E "Total frames|Janky frames|percentile|Missed Vsync|Slow UI|deadline missed" "$OUT/$1.txt"; }
```

### 4.1 Cold start (×5)

```bash
for n in 1 2 3 4 5; do
  $A shell am force-stop $P; sleep 5
  $A shell logcat -c
  t0=$(date +%s%3N)
  $A shell am start -W -n $ACT | tee $OUT/start-$n.txt           # TotalTime = TTID (1a)
  until $A shell "uiautomator dump /sdcard/u.xml >/dev/null 2>&1; grep -c home-loaded /sdcard/u.xml" | grep -q '^[1-9]'; do :; done
  echo "home-loaded after $(( $(date +%s%3N) - t0 )) ms" | tee -a $OUT/start-$n.txt   # 1b, coarse: one dump is about 1–2 s
  $A shell logcat -d -s ActivityTaskManager:I | grep -E "Displayed|Fully drawn" | tee -a $OUT/start-$n.txt
done
```

Never press Home before a pass: it can leave gfxinfo with 0 frames.

### 4.2 Home scroll (runs 0, 1, 2, 3)

```bash
n=<run>
$A shell am force-stop $P; sleep 5; $A shell am start -n $ACT; sleep 15; focus      # Home settled, focus where the app puts it
$A shell dumpsys gfxinfo $P reset
$A shell 'for i in 1 2 3 4 5 6 7 8; do input keyevent 20; sleep 0.4; done'; sleep 1
gfx home-v-$n                                                                        # 2a / 2b
$A shell 'for i in 1 2 3 4 5 6 7 8; do input keyevent 19; sleep 0.4; done'; sleep 2  # back up, not recorded
$A shell 'input keyevent 20; sleep 0.6; input keyevent 20'; sleep 2; focus           # onto the measured row: write down which
$A shell dumpsys gfxinfo $P reset
$A shell 'for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do input keyevent 22; sleep 0.25; done'; sleep 1
gfx home-h-$n                                                                        # 2c / 2d
$A shell dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:|Java Heap|Native Heap|Graphics" | tee $OUT/pss-$n.txt   # 5
```

- If Home has fewer than 8 rows below the start, or the measured row has fewer than 20 tiles, say how many were reached. The same row and the same count are used at the re-measure.
- p50 and p95 are gfxinfo's `50th percentile` and `95th percentile` lines. "% missed deadlines" is the `Janky frames:` line; note `Janky frames (legacy)` beside it.

### 4.3 Film page and series page, open and close ×5 (runs 1, 2, 3 each)

```bash
$A shell am force-stop $P; sleep 5; $A shell am start -n $ACT; sleep 15; focus
# move focus onto one FILM tile; write down row and column, not the title
$A shell dumpsys gfxinfo $P reset
$A shell 'for i in 1 2 3 4 5; do input keyevent 23; sleep 3; input keyevent 4; sleep 2; done'; sleep 1
gfx film-$n                                                                          # 3a
# the same from a stopped app with focus on one SERIES tile -> gfx series-$n         # 3b
```

Starting from a stopped app is deliberate: the first open of a page after launch is the slow one, and it is inside every run.

### 4.4 Play to first frame (×3, one film, from the beginning)

Pick one film that plays directly (no transcode) and keep it for the re-measure. Its name stays on the QA row and never goes into the repository. Open its page, focus on Play.

```bash
focus; t0=$(date +%s%3N); $A shell input keyevent 23
$A shell 'until dumpsys media_session | grep -Eq "state=(PLAYING\(3\)|3),"; do :; done'
echo "playing after $(( $(date +%s%3N) - t0 )) ms" | tee $OUT/play-$n.txt            # 4a
sleep 15; $A shell input keyevent 4                                                  # Back sends the stop, which carries startupMs
```

- 4b is the newest row of `playback_start_sample` for that device on the rig's backend, column `seconds`. The server rounds the app's `startupMs` to whole seconds; the milliseconds exist only in the stop request. The app logs nothing at first frame.
- If the app offers Resume, choose the start from the beginning and say so. A resume adds a seek.
- The `media_session` pattern is written from the code, not from a device. If it does not match on the first run, use what the dump shows, and write the pattern used on the QA row so the re-measure uses the same one.

## 5. Known limits

- **Lab TV is not a frame-timing instrument.** It shares 12 host threads at low priority with a lab that several seats use. Its numbers are only good as two builds back to back in one session with the load written down (§1.3). Discard a run taken at host load above 16.
- **Fully drawn is not available.** The app never calls `reportFullyDrawn`, so row 1b stands in for it at about one-second resolution.
- **`startupMs` is stored in whole seconds.** A fix to play start that gains less than a second shows only on the stopwatch (4a).
- **`startupMs` starts at the play request, not at the key press.** 4a minus 4b is the time the app spends before it asks for the stream.
- Home changes with the library and with what was watched, so a re-measure sees slightly different tiles. The row and tile positions are fixed; the pictures are not.

## 6. What each row is for (the audit's findings)

| Audit finding | Row |
|---|---|
| P1, P5, P12: Home recomposes too much on a D-pad move | 2b, 2d |
| P2, P4, P11: cold start to the first Home frame | 1a, 1b |
| P3: series page is not in the start-up profile | 3b against 3a |
| P6: slow first scroll | 2a, 2c against 2b, 2d |
| P7: GPU time on a sweep | 2d (GPU percentiles are in the raw dump) |
| P8: memory | 5 |
| P10: play start | 4a, 4b |
| P13: misses on open and close | 3a, 3b |
