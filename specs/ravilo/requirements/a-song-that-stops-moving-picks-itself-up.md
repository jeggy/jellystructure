# A song that stops moving picks itself up

Task: DEB-3400

> Owner, 2026-11-02 (DEB-3400), listening on the Mac from the office: *"it stopped playing right now 13.42. Please
> take a look and help make sure this wont happen again"*

DEB-3093 (*trouble never reaches the viewer*) is the same wish for films on Android. This is its music half, on the
desktop.

## What happened

Read off the server the same day (times CET):

- **13:39:50** a 2:43 FLAC song starts on the Mac (direct play, `Static=true`). The Mac had every byte of the file,
  acknowledged, within seconds.
- **≈13:42:30** the song stops at 2:40.4, 2.7 s before its end, and nothing moves on. The app keeps reporting progress
  every 10 s with the same position and `paused = false`: the session got no `paused` event and was never reaped
  `offline` (that takes 90 s without a heartbeat). The bar showed R218's three-dot pulse (owner, DEB-3400's card).
- **13:44:37** the owner presses *Next* and the next song plays.
- **13:47:04** a second stop is a `paused` event sent by the Mac. The owner had Bluetooth headphones on (DEB-3400's
  card), so this is macOS pausing because they moved to another device. It is not this bug.

Ruled out: the server (no Jellyfin or Caddy error in the window, nothing in flight on the stream's connection), the
home uplink (DEB-3022's probe clean from 13:38 to 13:46), the file (it decodes cleanly to its full length) and the path
between them (the heartbeats kept arriving).

## Why the Mac never noticed

- `MusicEngineDesktop.startMonitor` (4 Hz) acts on *ended*, *failed* and a change of *playing* or *buffering*. A song
  that wants to play, has not failed and has not ended, but whose position stops, is none of these. Nothing happens.
- `Player.swift` sets `ended` only from `AVPlayerItemDidPlayToEndTime`. `AVPlayerItemPlaybackStalled` bumps a counter
  that music never reads. With `automaticallyWaitsToMinimizeStalling`, AVPlayer waits for as long as it takes.
- A real failure shows R322's sheet (*Couldn't play this · Try again · Skip*, FR-R322-5) and waits for a click.
  `retry()`, which starts the song again at its position, already exists. Only a click calls it.
- The music engine posts no QoE: the Mac's `playback_qoe` rows are all films. A freeze leaves no trace on the server.
- The same engine drives mpv on Linux (R335), so the gap is the desktop's, not only the Mac's. Android's ExoPlayer
  retries a broken load by itself and has shown nothing like this. This spec does not touch it.

Why AVPlayer froze is not known. The whole file had been delivered, so the cause lies on the Mac. The pulse narrows it:
on the Mac the bar pulses when AVPlayer reports it is *waiting to play* (`timeControlStatus`), so AVPlayer was waiting
for data it already had, near the end of a FLAC. It was not playing into a dead audio output. The requirements below do
not depend on the cause. FR-6 records AVPlayer's reason for waiting next time.

## Requirements

Scope: songs and audiobook parts in `MusicEngineDesktop`, on the Mac and on Linux. Radio keeps its own tuner
(DEB-2659). Films keep R220 and R329.

**FR-1 — A song that stops moving is frozen.** A song is *frozen* when, for 8 s in a row, the viewer wants it to play
(nobody has paused it), it is not seeking, has not ended and has not failed, and its position has moved less than 1 s.
Buffering counts: a pulse that lasts 8 s without the position moving is a freeze too. The 8 s count only time the
engine's monitor actually ran. A gap of more than 2 s between two monitor ticks (the Mac asleep, the process suspended)
starts the count again, so waking the Mac is never a freeze.

**FR-2 — Near its end, a frozen song has ended.** A song that freezes within 5 s of its end (position ≥ duration − 5 s)
is treated as ended. R322's next-song rule runs: the next song, or the queue end of FR-R322-5. For a book part, the next
part.

**FR-3 — Otherwise it starts again where it froze, once, without a word.** The engine loads the song afresh at the
frozen position (what `retry()` does today). No sheet and no toast. The bar shows R218's pulse while it loads. Each
freeze point gets one restart.

**FR-4 — When the restart does not help.** The restart has failed when the song freezes again before it has played
30 s past the point where it first froze. Then the engine skips to the next song, exactly as FR-2 does (owner,
2026-11-02, DEB-3400's card: *skip*, not R322's sheet). The frozen song stays in the queue. Music keeps going.

A book part always gets R322's sheet (*Try again · Skip*), because skipping a part loses some of the book.

**FR-5 — A network failure gets the same one restart.** When the player fails a song with a network error, FR-3's
restart runs before R322's sheet. On the Mac a network error is an error in `NSURLErrorDomain`. On Linux it is mpv's
load or network failure. Any other failure, such as a decode error or an HTTP 4xx, goes straight to the sheet, as R237
requires: never retry what cannot succeed. The native library reports the error's domain and code next to its text.

**FR-6 — Every freeze leaves a trace.**

- **The client log** (`DesktopLog`, `~/Library/Logs/Ravilo/ravilo.log`) gets one line when a freeze is found and one
  line for its outcome: *ended*, *restarted*, *skipped* or *sheet*. The first line carries the position, the duration
  and the player's own `debug()` line: on the Mac that is the item status, the time control and its reason for waiting,
  and the last error-log and access-log events.
- **The server** gets the song's QoE on the films' existing `PlaybackQoeReport` (`frozen_count`, `frozen_ms`,
  `audio_decoder`, `direct_play`), posted when a song that froze closes. **No new field and no new route.** If the
  existing fields cannot carry the outcome, the outcome stays in the log. If a music item's report would move
  `device_stream_record` and lower the device's film quality (DEB-3093), the server trace waits and only the log ships.

## Out of scope

- Android, TV, phone and web music players.
- Radio (DEB-2659's tuner).
- A pause sent by macOS, for example when headphones move to another device. Ravilo obeys it, as it should.
- Finding out why AVPlayer froze. FR-6 is how the next freeze tells us.

## Acceptance

Unit tests carry FR-1 to FR-5: a pure watch over (tick time, position, wants-play, seeking, ended, failed) samples, and
the engine's response to each verdict. On the Mac (QA), and on Linux for items 2 and 3:

1. A whole album plays through on the office or home network. No freeze lines in `ravilo.log`, and every song advances
   on its own.
2. Pause a song for 30 s, then play. It resumes and logs no freeze.
3. Sleep the Mac in the middle of a song for 1 min, then wake it. It logs no restart.
4. Start a song while the server is blocked on the Mac (a `pf` rule), and lift the block after 15 s. The song starts
   without a click, and the log shows one *restarted* outcome.

On Linux, item 3 suspends the Ravilo process for 1 min (`kill -STOP`, then `kill -CONT`) instead of sleeping the
machine. Item 4 is the Mac's only: the Linux test desktop is a container on the server's own network, so a block there
would cut the server off from everyone. On Linux, FR-5's rule is proved by the unit tests alone.

## Dev notes

- Files: `MusicEngineDesktop.kt` (`startMonitor`, `retry`, `onSongEnded`, `skip`). `MacPlayer.kt`, `MacNative.kt` and
  `ravilo-desktop/native/Player.swift` for FR-5's error domain and code, which is an ABI addition.
  `MpvPlayer.kt` for its failure class. `DesktopLog.kt`.
- The watch is best kept as a small pure class beside the engine, so FR-1's timing is tested without a player:
  `:ravilo-ui:desktopTest --tests '*FreezeWatch*'`.
- FR-3 and FR-4 count per freeze point, not per song. A long song may freeze, recover and, minutes later, freeze once
  more somewhere else. That second freeze gets its own restart.

## Amendment 2026-11-25 — a song that has not started is not frozen (DEB-5538)

Task: DEB-5538. Found by the DEB-5531 log review. The owner, asked whether he was skipping, answered: *"No, songs would
not start. Investigate."*

**What happened.** On 2026-11-23 at 23:32–23:45Z, the Mac (1.70) played hi-res FLAC directly from Jellyfin, over a line
from the office that AVPlayer measured at about 1.42 Mbps. The files ran at 1.34–1.80 Mbps. Every song followed the same
pattern:
- Its first 8 s went to loading, so FR-1 called it frozen.
- FR-3 restarted it at position 0. A fresh load of a static file asks for `bytes=0-` again and throws away everything
  already downloaded.
- 8 s later FR-4 skipped it.

14 songs in a row were skipped this way, about 18.5 s apart, and only 3 of the evening's songs played. Every request was
answered 200 or 206 within 0.05 s, so nothing failed on the server. Each restart also sent Jellyfin a second start and a
stop at 0 ms. Each skipped song posted a `playback_qoe` row (FR-6), 16 in all, which is 16 of the device's 20 newest rows.
That contradicts `a-song-that-waits-says-so.md` (*"That table has no row for any song, and it must stay that way"*).

- **FR-7 — A start is not a freeze.** Until a song's position has first moved 1 s past where it was loaded, FR-1's count
  is 30 s, not 8 s. If those 30 s run out, FR-3's restart is not used, because a reload at the same place starts the
  download again. FR-4's skip runs at once, and the log line says *skipped (never started)*. Once the song has moved
  1 s, FR-1 to FR-4 apply unchanged, and a later freeze restarts at the frozen position as before.
- **FR-8 — A song's trace is its `waiting` report, not a QoE row.** This replaces FR-6's second bullet. A song posts no
  `PlaybackQoeReport`. The freeze, its outcome and AVPlayer's reason stay in `ravilo.log` (FR-6's first bullet). The
  server already learns of a song that waits through `a-song-that-waits-says-so.md`. The rows already written for
  songs are left alone: they count as no measurement, and they age out of the newest-20 window.

**Acceptance (added).**
- A unit test on `FreezeWatch` covers both cases:
  - a song that loads for 25 s and then moves gets no verdict;
  - one that has not moved after 30 s gets *skip* with no restart.
- `closeSong` for a frozen song posts no QoE (`:ravilo-ui:desktopTest --tests '*FreezeWatch*'`, plus the engine's test).
- On the Mac (QA), cap the Mac's line below the album's bitrate (`cap.sh` on the server side, with an uncapped control
  leg). The first song may take up to 30 s to start, but no song is skipped before it has played, and the log shows no
  *restarted* at 0.

## Amendment 2026-11-28 — a song that cannot start asks once for the lighter copy (DEB-5531)

Task: DEB-5531. FR-7 stops a song that has not started from being restarted at 0 or skipped too soon. On a line too thin
for the file, though, the song can still take up to 30 s, or never start at all. The owner chose a smaller copy for a
slow line, and the original everywhere else (2026-11-25, DEB-5531's card). The server side is
`specs/requirements/phase-279-api-tv-music.md`, *Amendment 2026-11-28*, FR-279-12. It reads:

> At a song's start, the server looks up the device's line figure: the `observed=<bps>` of that device's latest song
> `waiting` report that carried one, under 30 minutes old and from the same client address. A song fits the line when
> its file's bitrate is at most 0.8 × the line figure. A song that does not fit gets the stereo AAC 256 kbps HLS copy
> instead of direct play.

That rule alone only helps from the **second** song: the first one on a slow line has already been started direct. This
amendment covers that first song.

- **FR-9 — Ask once, at 6 s.** When a song has not started (FR-7: its position has not yet moved 1 s past its load
  point) after 6 s, and this load has already sent a `waiting` report that carried an `observed` figure, the engine asks
  the server for the song again, once, with the same `playMusic` call and the same start position.
  - If the answer is the lighter copy (`direct_play = false` where the current load is direct), the engine loads it.
    FR-7's count starts again for the new load.
  - If the answer is the same direct copy, the engine leaves the current load alone. It does not reload it, which would
    throw the download away (FR-7), and it does not ask again for this song.
  - A load that sent no `observed` figure does not ask: the server would have nothing to decide with.
- **FR-10 — Only songs, only a direct start.** FR-9 applies to songs on the local desktop engine, at a song's start
  only. A freeze in the middle keeps FR-1 to FR-4. A book part, the lighter copy itself, and a song that is already a
  transcode (a WMA) never ask.
- **FR-11 — It leaves a trace.** `ravilo.log` gets one line when the engine asks, and one for its outcome:
  `music: start wait 6 s, asked again: lighter copy`, or `...: same copy, kept loading`. Nothing new goes to the server.
  The re-ask is an ordinary start, and the timeline already shows the wait.

**Acceptance (added).**
- A `FreezeWatch` or engine unit test (`:ravilo-ui:desktopTest --tests '*FreezeWatch*'`, plus the engine's test) covers
  three cases. A song not started at 6 s, with an `observed` figure sent, asks once and loads a `direct_play = false`
  answer. The same song given a direct answer keeps its load and does not ask again. A song with no `observed` figure
  sent never asks.
- On the Mac (QA): cap the Mac's line below the album's bitrate (`cap.sh`), with an uncapped control leg.
  - On the capped leg, the first song starts within about 10 s, every following song starts in a few seconds, and no
    song is skipped. `ravilo.log` shows one *asked again: lighter copy*.
  - On the control leg, every song direct-plays and no line shows *asked again*.
  - In Jellyfin's activity, each song counts as one play.

## Amendment 2026-11-30 — a song that waits asks, started or not, and a reload is one play (DEB-6454)

Task: DEB-6454. From QA on DEB-6062 (2026-11-30). The rig was a Mac on v1.76 against prod `v1.76-10-g10d396285`, with
`cap.sh` at 1 Mbps and 24-bit FLAC at 2.7–5.4 Mbps.

**What QA saw.**
- **The control leg passed.** Every song direct-played, there were no log lines, and Jellyfin logged one play per song.
- **On the capped leg FR-9 never fired.** Song 1 played a few seconds first: to 8.7 s on one album, 2.3 s on the
  other. A drop policer with a burst does that, because the first seconds get through. By FR-7 the song had started, so
  FR-9 could not apply, and FR-1's 8 s freeze restart recovered it. That restart asks the server again, and FR-279-12
  answered with the lighter copy 22 s after the click on one album and 26 s on the other.
- **The songs after it were fine.** Each started as the lighter copy within about 1 s.
- **The restart counted a second Jellyfin play** for song 1 on both albums (phase-279, *Amendment 2026-11-30*).
- **On the second album the stall began about 18 s after the click, at 2.3 s.** Either the song sat near its start for
  more than 6 s before an `observed` figure was sent, or it crawled forward a second at a time, which starts FR-1's
  count again on every step. The log cannot say which, because FR-11 writes a line only when the engine asks.

**What changes.** The server answers FR-9's question from the line figure. Whether the song has started does not enter
into it, and a song that waits is the evidence. So FR-9 now counts time spent waiting instead of time not started.
That covers a song that waits at its start, one that stalls after a burst, and one that crawls. A direct answer
changes nothing, so asking is harmless on a good line.

- **FR-9 (amended) — Ask once, after 6 s of waiting.** A song on a direct load asks the server for the song again,
  once, when this load has waited for data for **6 s in all** and has sent an `observed` figure (FR-12).
  - *Waiting for data* is the buffering state that `a-song-that-waits-says-so.md` FR-1 reports. It counts while the
    viewer wants the song playing and it is not seeking, and only while the monitor ran: a tick more than 2 s after the
    one before adds nothing. Waits add up across the load, so 2 s at the start and 4 s after a burst make 6 s.
  - The ask is the same `playMusic` call at the song's **current position**. For a song that has not started, that is
    its load point.
  - If the answer is the lighter copy (`direct_play = false` where the current load is direct), the engine loads it at
    that position. FR-7's count starts again for the new load.
  - If the answer is the same direct copy, the engine leaves the load alone and does not ask again for this song. FR-1
    to FR-4 and FR-7 go on as before.
  - A load that has sent no `observed` figure does not ask.
  - FR-9 reaches 6 s before FR-1 reaches 8 s, so on a thin line the lighter copy arrives before FR-3's restart would.
- **FR-10 (amended) — Only songs, anywhere in the song.** FR-9 applies to songs on the local desktop engine, at any
  point in the song, once per song. A book part, the lighter copy itself, and a song that is already a transcode (a
  WMA) never ask. This replaces "at a song's start only. A freeze in the middle keeps FR-1 to FR-4".
- **FR-11 (amended) — The trace.** `ravilo.log` gets one line when the engine asks and one for the outcome:
  `music: waited 6 s at <ms> ms, asking again`, then `...asked again: lighter copy`, `...: same copy, kept loading` or
  `...: no answer, kept loading`. A load that reaches 6 s of waiting with no figure sent logs
  `music: waited 6 s at <ms> ms, not asked: no line figure`, once per load. Nothing new goes to the server.
- **FR-12 — The line figure goes out as soon as there is one.** Suppose a wait's reports carried no `observed` figure,
  and then the player has one. The engine sends one more progress report at once, with `waiting = true` and the detail
  shaped by `a-song-that-waits-says-so.md` FR-2. For FR-9, the figure counts as sent only once the server has answered
  that report. The re-ask therefore never reaches the server ahead of the figure that decides it. No wire change.
- **FR-13 — A reload by the engine is not a second play.** The engine reloads a song or book part on its own in three
  cases: FR-3's restart, FR-5's restart, and FR-9's lighter copy. None of them sends a stop for the load it replaces.
  The song's one stop goes when it ends, when it is skipped (FR-2, FR-4), or when the viewer leaves it. The server's
  half is phase-279's FR-279-13: a start that joins the live session posts no second Jellyfin start. A viewer's own Play,
  Previous or repeat-one still sends a stop first, and counts as a new play.

**Acceptance (added).**
- `:ravilo-ui:desktopTest --tests '*FreezeWatch*'`, plus the engine's test, covers six cases:
  - A direct load plays 8 s, then waits 6 s with a figure sent. It asks once, at its current position, and loads a
    `direct_play = false` answer.
  - Waits of 2 s and 4 s, with 3 s of play between them, add up to an ask.
  - A load that waits 6 s with no figure sent does not ask, and logs `not asked: no line figure` once.
  - A same-copy answer keeps the load, and more waiting brings no second ask for that song.
  - A figure that first appears in the middle of a wait sends one report at once, and the ask waits for its answer.
  - FR-3's restart and FR-9's lighter copy send no stop for the load they replace. FR-4's skip sends the frozen song's
    stop.
- On the Mac (QA), DEB-6062's plan again: `cap.sh` at 1 Mbps, with an uncapped control leg. This replaces the
  capped-leg line of the 2026-11-28 acceptance.
  - **Capped leg.** First sound comes within about 10 s. Once song 1 goes silent, the silence lasts no more than about
    8 s. `ravilo.log` shows one `asked again: lighter copy` for song 1, and no `freeze ... restarted`. Every later song
    starts as the lighter copy within a few seconds, and no song is skipped.
  - **Control leg.** Every song direct-plays, and no line says `asked again` or `not asked`.
  - **Both legs.** Jellyfin's activity has one `AudioPlayback` row per song (FR-13, FR-279-13).
  - The unit tests prove FR-9 for a song that sits silent at its start. QA's policer cannot hold a song at 0
    (DEB-6062), and on a real line such a song meets the same 6 s rule.

**Dev notes (added).**
- `StartReask` now counts time not started. Instead, it sums the time spent waiting, taken from the same
  `SongWaitSample.buffering` that the wait report reads. It asks at `player.state.positionMs`, not at `loadStartMs`.
- `observedSent` is set when the report is built (`reportProgress`). FR-12 wants it set when the report's call
  returns.
- `restartAt` goes through `startSong`, then `closeSong`, which posts `stopPlayback`. FR-13 needs a restart that
  replaces the load without closing the song, as `reaskStart` already does.
- **One build piece for the engineer, together with FR-279-13.** Either half is safe without the other. An old app
  sends a stop before it restarts, so the server rule never sees it. A new app on an old server counts one play per
  reload, as it does today.

## Amendment 2026-12-07 — the silence that FR-9 can promise (DEB-7949)

Task: DEB-7949. From QA on DEB-6459 (2026-12-07). The rig was a Mac on v1.77, with the 1 Mbit/s cap on the Mac itself
(`dnctl`) and prod on the v1.77 line. FR-9 to FR-13 passed: one `asked again: lighter copy` for song 1, no `freeze ...
restarted`, and one `AudioPlayback` row per song. One number failed. Song 1 was silent for about 13 s, and the 2026-11-30
acceptance says "no more than about 8 s".

**The 8 s was wrong when it was written.** It was set beside FR-1's 8 s freeze count, not worked out from FR-9. FR-9
does not ask until the song has waited 6 s. After the ask, the server answers and the lighter copy has to start. On a
line that the song has already filled, both of those queue behind the song's own bytes:

| On the 6 s mark (QA's timings) | album C | album E |
|---|---|---|
| until the ask goes out (FR-12: the figure only appeared at the 6 s mark) | 1.6 s | 1.4 s |
| the server's answer | 0.6 s | 0.5 s |
| from the answer to the lighter copy's sound | 4.4 s | 4.7 s |
| **from the 6 s mark to sound** | **6.6 s** | **6.6 s** |

The last 4–5 s is how long the lighter copy takes to start on that line. On the same rig, later songs started as the
lighter copy 4–7 s after the click, so it is not a cost of the reload. FR-12 is built as written: the report goes out
on the first tick that the player has a figure. On this rig AVPlayer only had one near the 6 s mark.

**What changes.** Only the acceptance. No requirement and no code changes. This replaces the capped leg's "the silence
lasts no more than about 8 s" in the 2026-11-30 acceptance.

**Acceptance (amended), capped leg.**
- From the `waited 6 s` line to the lighter copy's first sound is no more than about 8 s. The 6 s of waiting comes
  before that, so song 1 is silent for about 13–14 s. That is still far less than the 22–26 s that FR-1's restart took
  before FR-9 (DEB-6062).
- The rest of the 2026-11-30 capped leg stands: first sound within about 10 s, one `asked again: lighter copy` for
  song 1, no `freeze ... restarted`, no song skipped, one `AudioPlayback` row per song.
- The interval is timed from the log line to the client's own report that the wait ended. It is not timed by ear or
  from a screenshot, because the screen bar lags the audio. QA's DEB-6459 run already passes it (6.6 s on both albums).

**Not taken.**
- *A shorter wait than 6 s.* Every second cut saves about a second, but the ask would also go out on ordinary stalls on
  a good line, and FR-9 was set to land before FR-1's 8 s.
- *Getting song 1 under 8 s.* The only lever big enough is the lighter copy's own start on a thin line, which is
  4–7 s for every song, not only for a reload. That is new work with its own task. It is not a fix to this spec.
