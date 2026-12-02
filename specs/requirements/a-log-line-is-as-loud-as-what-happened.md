# A log line is as loud as what happened

Task: DEB-7047

> Owner, 2026-12-02 (DEB-7015): *"Please check jellystructure logs for the past few days and see if you find
> anything suspicious that would be nice to fix. […] We want our system to be as robust as possible."*

## Scope

Backend only: one exception handler in `server/Server.kt`, the chunked play-state read
(`tv/PlaystateHydrator.kt`, `auth/JellyfinClient.kt`), the three places a play session ends as failed
(`tv/PlaybackSessions.kt`, `tv/SessionPublisher.kt`) and one line in `tv/PlaybackService.kt`. No wire change: the
session end reason a client reads stays `failed`. No schema change.

Each requirement is a line that was louder or quieter than the event behind it in the 26 hours of prod log the
DEB-7015 review read (to 2026-12-02 12:50Z). A level that is wrong in either direction costs the same thing: the
reader stops trusting the level.

## What happens today (prod, 2026-12-02)

- **A viewer who leaves a screen is an ERROR.** A picture request whose client hung up mid-response is logged as
  `Unhandled route exception on /api/tv/image/…: ClosedWriteChannelException: Response writer has stopped`. It
  was the only ERROR line of any kind in the window.
- **One refused read is fifteen lines here and hundreds in Jellyfin.** A device whose Jellyfin account has been
  deleted has its play-state read refused. The read is cut into chunks of ids, the chunks are sent together, and
  every one is sent and logged whatever the first one answered: `Jellyfin getUserDataBulk failed: 401` fifteen
  times in one minute, on six occasions. Jellyfin's own log shows bursts of up to 228 request errors in 44 seconds
  right after an account was deleted. All of these were test accounts, which is why it has cost nothing yet.
- **A play that ends as failed does not say why.** A session is ended `failed` in three places — it never
  reported, its start timed out, or its client said so — and none of them writes a line. Telling the seven failed
  sessions of the window apart took their timestamps and three other tables.
- **A start that got no segment is INFO.** `playback: start failed … segments=0` is the one line that says a
  viewer pressed play and nothing came, and it is logged at the level of a routine event.

## Requirements

- **FR-1 — A client that hangs up is not an error.** When a response cannot be written because the client closed
  the connection (`ClosedWriteChannelException` and the other closed-channel throws Ktor raises for it), the
  handler writes nothing at ERROR and nothing to the Activity ring's error count. At most one INFO line names the
  redacted route. Every other unhandled exception is logged at ERROR exactly as today.

- **FR-2 — A refused read stops, and says so once.** When Jellyfin refuses one chunk of a chunked per-user read
  with 401, 403 or 404, the chunks not yet sent are not sent, and the whole read logs **one** WARN: the call, the
  status, how many chunks there were and how many were not sent. The read's result is what it is today (failed,
  or not found), so the existing handling of a gone account is unchanged. A timeout or a 5xx is not a refusal:
  the other chunks still run, and the read still logs one line for the call rather than one per chunk.

- **FR-3 — A play that ends as failed names its cause.** Each of the three places that end a session as `failed`
  writes one WARN line with the device id, the item id and which of the three it was: `never reported`,
  `start timed out`, or `client reported failure`. The same cause is recorded on the session's own event trail.
  The end reason on the wire stays `failed`.

- **FR-4 — A start that got no segment is a warning.** `playback: start failed …` is logged at WARN. Its text is
  unchanged.

## Out of scope

- Where the log is kept — `the-backend-log-survives-a-restart.md` (DEB-7042).
- What a client shows for a failed play, and any retry of one.
- The stop report's own retries when an account is gone (six lines per stop, bounded, and already backed off).
- Jellyfin's log levels.

## Acceptance

Unit tests (`linuxX64Test`), one per requirement:

1. **(FR-1)** A handler that throws the closed-channel exception produces no ERROR line; a handler that throws
   `IllegalStateException` produces today's ERROR line.
2. **(FR-2)** A fifteen-chunk read whose first chunk answers 401 sends no more than the chunks already in flight,
   logs exactly one WARN carrying `401` and the two chunk counts, and returns a failed read. The same read with
   one chunk timing out sends all fifteen and logs one line.
3. **(FR-3)** Ending a session by each of the three paths logs one WARN naming that path, and the session's wire
   reason is `failed` in all three.
4. **(FR-4)** A QoE report with a start-failure status logs at WARN.

On the household server, a week after the deploy: the Activity page's ERROR filter shows no client hang-up, and
no minute of the log holds more than one `getUserDataBulk` line for one account.
