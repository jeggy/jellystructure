# The backend's log survives a restart

Task: DEB-7042

> Owner, 2026-12-02 (DEB-7015): *"Please check jellystructure logs for the past few days and see if you find
> anything suspicious that would be nice to fix. […] We want our system to be as robust as possible."*

## Scope

Backend only: `log/Logger.kt`, a new log-file writer beside it, `media/ActivityLog.kt`, the auto-fetch activity port,
and the `println` call sites that bypass the logger. No wire change, no schema change, no admin page, no new
dependency. `README.md` gains where the file is and how to move it.

The log review this came from could read one day of the "past few days" it was asked for. That is the defect: the
backend keeps no log of its own, so what it did before the last deploy is gone.

## What happens today (prod, 2026-12-02)

- **stdout is the only complete log, and a deploy deletes it.** `Logger.emit` writes one line to stdout and one entry
  to the Activity ring. Docker keeps stdout per container; a deploy makes a new container. Prod's container was
  recreated about 16 times in the four days to 2026-12-02, and at 12:30Z that day the oldest stdout line was 23
  minutes old.
- **The Activity ring is the only thing that survives, and it is short.** `activity-log.json` holds 10,000 entries.
  On 2026-12-02 that was 26 hours. 3,836 of the 10,000 were two once-a-minute summaries (`Playstate refresh: …`,
  `Continue Watching refresh: …`), and 3,802 of those reported no failure at all.
- **Some lines are in neither place properly.** 23 `println` calls in 11 files write to stdout with no level and
  never reach the ring; the Dashboard's per-step build line (FR-285-19) is one. Auto-fetch does the reverse: it
  writes to the ring directly and never reaches stdout, with lower-case levels (`info`, `warn`) that the Activity
  page's level filter does not match.
- **A restart is not marked.** Nothing in the ring says when the server stopped or started, so a gap in it reads the
  same as a quiet hour.

At prod's rate on 2026-12-02 stdout is about 2.6 MB a day.

## Requirements

- **FR-1 — The backend writes its own log file.** Every line the logger emits is also appended to
  `jellystructure.log` in a `logs` directory beside the database (the directory rule `ACTIVITY_LOG_FILE` already
  follows); a `LOG_DIR` environment variable moves it. One line per call: the UTC time to the second in ISO 8601,
  the level, the category, then the message exactly as stdout prints it, worker prefix included —
  `2026-12-02T12:07:38Z WARN tv Playstate refresh for … timed out …`. A message that spans lines is written with its line breaks as `\n`, so one call is always one line. stdout keeps today's format, so
  `docker logs` and everything that reads it is unchanged.

- **FR-2 — The file is bounded.** At 10 MB the file is renamed `jellystructure.log.1`, older files shift up, and
  the tenth is deleted: at most 10 files, about 100 MB, which is over a month at prod's rate. Rotation loses no
  line and splits no line. The sizes are constants, not settings.

- **FR-3 — Logging to the file can never fail or slow the caller.** One background writer owns the file; a logger
  call hands it the line and returns. Lines reach the disk within 2 seconds, and on a clean shutdown everything
  handed over is written before the process exits. If the directory cannot be created or a write fails (a
  read-only volume, a full disk), the backend prints one line to stdout saying so, stops writing the file until
  the next start, and carries on: no exception reaches a caller and no request waits on the disk.

- **FR-4 — A start and a stop are lines in it.** The first line after the file opens names the version the server
  reports on `/api/health`. A shutdown the process sees (SIGTERM, which is what a deploy sends) writes a last line
  before FR-3's flush. A deploy then reads as a stop followed by a start, and a crash as a start with no stop
  before it.

- **FR-5 — Every line goes through the logger.** After the log file is open, the backend calls `println` nowhere:
  each of today's call sites becomes a logger call with a level and a category. The only prints left are those in
  `main()` that run before the file opens. Auto-fetch's activity lines take the same path as every other line, so
  they reach stdout and the file, and their levels are `INFO` / `WARN` / `ERROR` like everyone else's.

- **FR-6 — A summary that says nothing happened stays out of the Activity ring.** The once-a-minute
  `Playstate refresh:` and `Continue Watching refresh:` summaries go to stdout and the file as today. They enter
  the ring, and are pushed to the Activity page, only when the cycle had something to report: a refresh that
  timed out or failed, or a row that was never built. The ring then holds about 40 hours where it held 26, and a
  failed cycle is not one line among sixty clean ones.

## Privacy

The file holds what stdout already holds: titles, paths and account names. It stays in the data directory on the
server. No route serves it and nothing sends it anywhere.

## Out of scope

- An admin page that reads the file, and shipping the log to another system.
- Docker's log driver, Caddy's access log and Jellyfin's own log. Those are host settings, not this repository's.
- Making the Activity ring larger. FR-6 buys the room, and the file is now the long record.
- What any line says. `a-log-line-is-as-loud-as-what-happened.md` (DEB-7047) covers four lines whose level or
  content is wrong.

## Acceptance

Unit tests (`LogFileTest`, `linuxX64Test`):

1. **(FR-1)** A logged line appears in the file with a UTC timestamp, its level and its category, and the same
   message text stdout got.
2. **(FR-2)** Writing past the size limit rotates: the newest lines are in `jellystructure.log`, the previous file
   is `.1`, no line is lost or split, and an eleventh file is never kept.
3. **(FR-3)** With the log directory made unwritable, a logger call returns normally, exactly one notice is
   printed, and later calls write nothing and throw nothing.
4. **(FR-5)** An auto-fetch activity line reaches the file with an upper-case level.
5. **(FR-6)** A clean playstate summary reaches the file and not the ring; a summary with one timed-out refresh
   reaches both.

On the household server:

6. **(FR-1, FR-4)** After two deploys the file still holds lines from before the first, and each deploy shows as a
   stop line followed by a start line with the new version.
7. **(FR-5)** `grep -rn 'println(' src/linuxX64Main` finds only lines in `main()` that run before the file opens.
8. **(FR-6)** A day after the deploy the Activity ring reaches back further than it did on 2026-12-02 (26 hours).
