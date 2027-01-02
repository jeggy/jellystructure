# A play that ends on an error says so

Task: DEB-9201

> Owner on DEB-9150, 2026-12-18: a viewer's new Samsung TV "crashed once" on one film, and the server could not say
> why it stopped.

## Why

On 2026-12-18 a Samsung TV (Tizen 6.0, Ravilo 1.82) direct-played a film, showed its first picture at 1.6 s and sent a
stop at 2.9 s. The viewer started it again 6 s later and it played to the end. The app did not restart: its events
socket stayed open throughout. Everything the server holds about that play reads exactly like a viewer pressing Back.

The cause never reaches the server. On an AVPlay error after the first picture, `Screen.kt`'s `onError` tries FR-63's
`recoverStream` (our encoder's stream only), then ends the play with `failPlay` and an ordinary stop. The error text goes
to `console.error` on the set and nowhere else. `playback_qoe.start_failure_status` (R237, FR-R237-6) is written only
for a start that never reached a picture. The stop request carries no reason.

It is the second "it crashed" this week that prod could not explain (the phone on DEB-9131 was the first). The fix is a
class fix: **every final report says how the play ended, and an error says which one**. The wire fields are generic,
so a phone, a Mac or the receiver can send the same fields later. The Samsung TV is the only sender in this spec.

## Requirements

**FR-1 — The wire.** `PlaybackQoeReport` (`shared/…/tv/Models.kt`) gains four optional fields, all defaulting to null:

| Field | Type | Meaning |
|---|---|---|
| `ended_by` | `String?` | How the item ended, on its final report only (FR-3). |
| `play_error` | `String?` | The player's error code, when the item ended on a player error (FR-4). |
| `play_error_recovery_tried` | `Boolean?` | Whether the app tried to recover from this error before it ended the play. |
| `play_error_position_ms` | `Long?` | The position the error ended the play at. |

- They are additive. Nothing is removed or retyped. `WireBaseline` gains the four fields.
- An older app omits them, and the server stores nulls, as it does today.
- A newer app's report to an older server is accepted. That server decodes with unknown keys ignored
  (`Server.kt`, ContentNegotiation), so the TV's report and its stop do not fail.
- `start_failure_status` is unchanged. It still means a start that never reached a picture. A start that fails before
  its first picture also carries `ended_by = error` and its `play_error` (FR-4). An HTTP refusal of the start carries
  no `play_error`, because no player error was raised.

**FR-2 — Nothing from the library goes on the wire.** An AVPlay message can carry a stream URL, and a URL can carry a
path or a filename. Only a code is ever sent or stored, never the raw message:

- The client sends `play_error` only as a token matching `^[A-Za-z0-9_]{1,64}$`. Anything else is sent as `unknown`.
- The server checks the same pattern again before it stores the value, and stores `unknown` for anything that fails
  it. No `/`, `.`, `:`, space or `%` can reach the column, so it cannot hold a URL, a path or a title.
- The server stores `ended_by` only when it is one of FR-3's values, and `other` otherwise.
- The server clamps `play_error_position_ms` to ≥ 0.

**FR-3 — How the item ended (`ended_by`).** The TV's final report for an item (`ScreenQoe.end`) always carries one of
these values:

| Value | The TV's path |
|---|---|
| `viewer` | Back or Stop on the remote, or the player's stop, before the item reached its end (`stopAndIdle` from a key). |
| `end` | The stream reached its end (`onStreamCompleted`, `endHere`), including when FR-48's countdown then starts the next episode. |
| `next` | The viewer moved to another item before the end: the next key, *Next Episode* on the chrome, a pick in the rail. |
| `remote` | A `playstate_command` `stop` (a phone, a session remote, the Jellyfin dashboard or Home Assistant), or a `navigate` to `home`. |
| `error` | A player error ended the item: `onError` after FR-33 and FR-63 gave up, FR-63's restream that never answered, the stream's `open` that failed, or FR-44's reopen that failed. |
| `hidden` | The app was hidden (`onVisibility(true)` with a stream loaded). |
| `replaced` | A new play arrived over the open one (DEB-4874's start over an open stream). |
| `still_watching` | DEB-5843's *Are you still watching?* card went unanswered and the player left. |
| `other` | Anything else, such as a `signed_out` push. |

The reason is decided where the TV decides to end the item and is passed down to `idle()`/`qoe.end`. No end path
guesses it afterwards from the screen's state. `ended_by` is not sent on interval, first-frame or switch reports.

**FR-4 — The error itself.** When the TV ends an item on a player error (`ended_by = error`), its final report also
carries:

- `play_error`: the error's code, taken from the detail `MediaBackend` hands to `onError`, or from the failed `open`'s
  or reopen's exception text. FR-63's restream that never answered keeps the code of the error that began it. Use the first match of
  `PLAYER_ERROR_[A-Z_]+` (AVPlay's `onerror` event types, such as `PLAYER_ERROR_CONNECTION_FAILED`). If there is none,
  use the first match of a WebAPIException name, `[A-Z][A-Za-z]{2,40}Error` (such as `NotSupportedError`). If neither
  matches, send `unknown`. The browser backend's `<video>`/hls.js errors fall through to `unknown`. That is acceptable,
  because no viewer plays on it.
- `play_error_recovery_tried`: true when FR-63's `recoverStream` began for this play (`recoveredAt != null`), else
  false. A direct play and a stream that is not our encoder's are always false.
- `play_error_position_ms`: the position `onError` already computes (`pos`, which accounts for `recoveredAt`), or
  `currentPos()` on the paths that do not pass through `onError`.

The error that ends the play is the one reported. An error FR-63 recovered from does not end the play. It is already
counted as a `recovery` wait (R381) and carries no `play_error`.

**FR-5 — An error report is not lost with the network.** The TV's QoE post is fire-and-forget today, and an error that
ends a play is often the network going. A final report that carries `play_error` is posted with the stop's own retry,
`STOP_RETRY_WAITS_MS` (now, then 1 s, then 2 s). It goes before the stop, as the final report does today. Every other
report stays fire-and-forget. The server's upsert makes a repeated post harmless.

**FR-6 — The server keeps it.** `playback_qoe` gains four nullable columns, `ended_by TEXT`, `play_error TEXT`,
`play_error_recovery_tried INTEGER` and `play_error_position_ms INTEGER`, added by the next migration.

- `PlaybackQoeStore.record` writes them, validated as in FR-2.
- **Once written, they stay.** On the play's row, the upsert keeps an existing non-null value when a later report
  carries null (`COALESCE(excluded.x, x)`). A late interval report therefore cannot erase how the play ended.
- When a report first writes a non-null `play_error` to a row, the server logs one WARN line in the `tv` log:
  `Playback QoE: device=<device id> item=<jellyfin id> ended on a player error code=<play_error>
  recovery_tried=<bool> position_ms=<n> direct_play=<bool> encoder=<encoder>`. The line uses ids only, never a title.
- Retention (90 days) is unchanged.

**FR-7 — The admin shows it.** The Activity page's *Playback quality* card (`Activity.kt`) and a device's *recent
quality* (`RaviloUsers.kt`) add one more item to the existing warning badge when a row has a `play_error`:
*ended on a player error (`<play_error>`)*.

- `QoeActivityRow` (backend `TvRoutes.kt` and admin `RaviloApi.kt`) gains `play_error: String? = null`, additively.
- It uses the existing `badge warn` class, so the step needs no CSS.
- `ended_by` is not shown. Most of its values are ordinary, and they are read from the table when a report needs them.

## Not in this spec

- **The other clients.** Android TV, the phone, the Mac, Linux and the Cast receiver send none of these fields yet.
  Each one adopting FR-1's fields for its own player is its own row, ordered by Tróndur. The field names and FR-2's
  rule are the contract they follow.
- **The stop request and the session timeline.** `PlaybackStopRequest` and `playback_session_event` are unchanged. The
  stop stays a position. The reason lives on the play's QoE row.
- **What the viewer sees.** The failure screen (`failPlay`, R237's copy) and FR-63's recovery do not change.

## Acceptance

1. `linuxX64Test --tests '*PlaybackQoe*'`:
   - a report with the four fields stores them;
   - `play_error` values `http://x/y.mkv`, `a b`, `%2F` and a 65-character token each store `unknown`;
   - an `ended_by` outside FR-3's set stores `other`;
   - a later report without the fields leaves them on the row;
   - a report without them, as from an older app, stores nulls and still writes its other columns;
   - the first `play_error` write logs the WARN once, and a repeat of the same report does not log again.
2. `linuxX64Test --tests '*WireBaseline*'` is green with the four new optional fields. `/api/tv/playback/qoe` answers
   200 to a JSON body that carries an unknown extra key, as a future client would send.
3. Playwright `ravilo-screen-qoe.spec.ts` (with `ravilo-screen-player.spec.ts` where it already drives FR-63):
   - after the first frame of a direct play, `PLAYER_ERROR_NOT_SUPPORTED_FILE` posts a final report with
     `ended_by: "error"`, `play_error: "PLAYER_ERROR_NOT_SUPPORTED_FILE"`, `play_error_recovery_tried: false` and
     `play_error_position_ms` > 0, followed by `/api/tv/playback/stop`;
   - the same error answered 500 on its first post is posted again;
   - on our encoder's stream, FR-63's four failed restreams end with `play_error_recovery_tried: true`;
   - an error detail that carries a URL and no `PLAYER_ERROR_…` or `…Error` token posts `play_error: "unknown"`;
   - Back mid-play posts `ended_by: "viewer"` and no `play_error`;
   - a `playstate_command` `stop` posts `remote`;
   - the stream's end posts `end`;
   - hiding the app posts `hidden`.
4. An admin check (the existing Activity-card test, or a new one): a row with `play_error` shows the badge text.
5. `scripts/check-deanonymization.sh` and `scripts/check-phases.sh` are green.
6. **On a set (QA, the lab Tizen):** start a direct play, then kill the stream's network after the first picture. The
   play's `playback_qoe` row reads `ended_by = error` with a `PLAYER_ERROR_…` code. Back on another play reads
   `ended_by = viewer`.

## Scope

One build piece across `shared`, the backend (store, migration, admin route), `wasmJsMain` (the badge) and
`ravilo-screen`. It changes the wire, adds a migration and touches the TV's end paths, so it is not a junior piece. The
wire change needs Sjúrður's OK on the task before the build starts (Tróndur, DEB-9201). Nothing a viewer sees or hears
changes. The film and the viewer behind the report stay out of the repository.

## Amendment 2026-12-22 (DEB-10001) — a play that dies while its stream is being opened again

QA on the lab Tizen (DEB-9991) cut the stream while the app was opening a new one for a frozen picture (FR-32 of
`ravilo-on-a-samsung-tv-is-a-full-app.md`). The play's row then said two things that were not so:

- **Our encoder's stream read `play_error_recovery_tried = 0`**, although the app had asked for the stream twice more
  before it ended the play. The second ask was FR-44's: the new stream did not open, so the app asked once more as
  `hls_only`. FR-4 counted FR-63's restream and nothing else.
- **A direct play read `play_error_position_ms = 40`** after freezing more than 15 s into the play, **and the TV sent
  no stop.** The new stream had begun to play and had shown no picture when the error came. AVPlay had not landed its
  seek, so its position was the new stream's first 40 ms. The app also took *this stream has shown no picture* for
  *this play has shown no picture*, so it treated the error as a failed start, which sends no stop. On our encoder's
  stream that same reading makes FR-33 start the title a second time from where it began.

**FR-4, amended — `play_error_recovery_tried`.** It is true when the app asked for the stream again because of this
failure before it ended the play:

- FR-63's `recoverStream` began for this play (as before), or
- FR-44's second ask was made, because a stream the app had asked for again did not open.

This replaces *true when FR-63's `recoverStream` began … else false*. The sentence *A direct play and a stream that is
not our encoder's are always false* is withdrawn: FR-44's second ask is made for any stream. A restream made earlier
for another reason (a track change, FR-32's freeze) does not make the field true by itself. A direct play whose
reopened stream played and then errored reports false, because nothing was tried for that error.

**FR-4, amended — the position.** A stream opened again that has shown no picture yet is at the position it was asked
for. While that holds, and AVPlay's own position is not past it, the play's position is the one the restream asked
for. This is the position in:

- `play_error_position_ms`;
- every stop (FR-63: *every end sends its stop with the position*), whether the error, Back, a remote stop or the next
  item ends the play;
- the 10 s progress report, so a set switched off in that moment does not leave the title resuming from its start.

**FR-33 and FR-63, restored — the first picture is the play's.** Both already say *after the first picture* of the
play. A stream opened again starts the QoE count of its own first frame over (FR-25), and the app read that count.
It now reads the item's. An error on a reopened stream that has shown no picture yet therefore:

- sends its stop at the position, like any error after the first picture;
- on our encoder's stream is FR-63's, asked again at the position, and never FR-33's second start.

Nothing on the wire changes: the same four fields, with truer values. Nothing a viewer sees changes, except that our
encoder's stream is asked for again in that moment instead of starting over.

**Acceptance, added.**

1. Playwright `ravilo-screen-player.spec.ts`, with the fake AVPlay able to open a stream that plays, shows no picture
   and reads 40 ms:
   - our encoder's stream freezes, and both the stream asked for and FR-44's second one fail to prepare: the final
     report carries `play_error_recovery_tried: true` and the position the restream asked for, and the stop follows at
     that position;
   - a direct play freezes, the stream asked for plays without a picture and then errors: the final report carries
     the position the restream asked for and `play_error_recovery_tried: false`, the stop follows the report at that
     position, and there is no second `/playback/start`;
   - the same moment on our encoder's stream makes no second `/playback/start` and no report: FR-63 asks again at the
     same position and the play goes on;
   - Back in that moment stops at the position the restream asked for, and a progress report in that moment carries it.
2. **On a set (QA, the lab Tizen).** What AVPlay answers before a seek lands, and a real stream dying while it opens,
   cannot be had in CI. Our encoder's stream, cut after the first picture: the row reads
   `play_error_recovery_tried = 1` when the app asked for the stream again before the play ended. A direct play, cut
   while the app opens a new stream for a frozen picture: `play_error_position_ms` is within a few seconds of where it
   froze, and the TV's stop follows the report.

## Amendment 2027-01-01 (DEB-11766) — the Compose clients say it too, with Android's error code

A MediaTek Android TV failed a film twice on 2026-12-30 (DEB-11732). Its `playback_qoe` rows read like a viewer
pressing Back at 0 ms, and the cause, a DTS passthrough the TV refused, took a log read and a QA row to find. The
Compose clients (Android TV, the phone, the Mac, Linux, Ravilo Web) end every play through one `PlayerStore`, so this
amendment adopts FR-1's fields there. Only Android's engine names its error. The other engines send `unknown` until
their own rows. This replaces the *Not in this spec* line's *Android TV, the phone, the Mac, Linux … send none of these
fields yet* for the fields and paths below. FR-2's rule and the server (FR-6, FR-7) are unchanged.

**FR-8 — When a Compose play ends on an error.** `PlayerStore` ends a play on an error in one place, `endOnError`.
Every call to it makes the play's final report (the one `stopSession` posts) carry:

- `ended_by = "error"`;
- `play_error`, the token from FR-9;
- `play_error_recovery_tried`, from FR-10;
- `play_error_position_ms`, the position `endOnError` is given, or 0 when it is given none.

When there is no player snapshot to post (DEB-3630's `endStart` before the player reported anything, which posts R237's
row through `reportStartFailure`), that row carries the four fields instead.

Every other end leaves the four fields null, as today: Back, the end of the item, the next item, a remote stop, and a
start refused over HTTP (R237's `start_failure_status` row, unchanged). A null `ended_by` on a Compose row therefore
means *not an error*. FR-3's other values on these clients are a later row. Interval, hand-over and ladder reports
carry none of the fields.

**FR-9 — The token.**

| Why the play ended | `play_error` |
|---|---|
| The engine raised a fatal error (the player's `playbackFailed`, after R379's one rebuild was spent or did not apply), on any path that ends in `endOnError` | Android: Media3's `PlaybackException.errorCodeName`, then `_`, then the simple class name of the exception's `cause` when there is one. Example: `ERROR_CODE_AUDIO_TRACK_INIT_FAILED_InitializationException`. Desktop and web: `unknown`. |
| DEB-3630's bound: no first frame on the last route (`endStart`) | `RAVILO_NO_FIRST_FRAME` |
| 313's stuck stream, when no engine error was raised (`StreamRecovery.FAILED` or `NOT_STARTED` with `failedNow` false) | `RAVILO_STREAM_STUCK` |
| DEB-2205's third freeze (`FreezeAction.Fail`) | `RAVILO_FROZEN` |

- Never the exception's message. A message can carry a URL, which is FR-2's reason.
- The token is cut to 64 characters, then FR-2's pattern `^[A-Za-z0-9_]{1,64}$` is checked. Anything that fails it is
  sent as `unknown`.
- The engine gives its code to the store through `PlayerQoeSnapshot`: a new `playError: String? = null`, set when the
  engine sets `playbackFailed` and cleared on `load`. A data-class field with a default, so the desktop and web
  engines need no change to compile.
- The token is built by one pure function in `commonMain`, so it is tested without a device.

*Clarification 2027-01-01 (DEB-11766).* FR-9's *cut to 64, then the pattern* and Acceptance 1's *a 70-character result gives
`unknown`* disagree: a cut prefix of a valid token would pass. The build follows the acceptance: the pattern is the whole
check, and a token over 64 characters is `unknown`.

**FR-10 — `play_error_recovery_tried`.** It is true when, for this item and before `endOnError`, the app did any of
these because of a failure:

- R379 rebuilt the engine once with FFmpeg preferred (FR-R379-2, FR-R379-2b). The engine reports it through
  `PlayerQoeSnapshot` as `engineRebuiltForError: Boolean = false`, reset for a new item as R381's counters are.
- It asked for the stream again for a failed or stuck stream (DEB-3103's *asking for it again*, 313's *restreaming
  once from Jellyfin*).
- It moved the start (DEB-3630's `moveStart`).
- It restreamed for a freeze (DEB-2205's `FreezeAction`).

A restream for a track change, a ladder hand-over or a quality step does not make it true. Nothing tried: false.

**FR-11 — The report is not lost with the network.** The final report that carries `play_error` is posted with the
stop's own bounded retry (now, then 1 s, then 2 s), before the stop, as FR-5 says for the TV. Every other QoE post
stays fire-and-forget. The server's upsert makes a repeat harmless.

**What does not change.** The failure screen and its words (R237, R306), R379's rebuild, the stop and its position,
the server, the admin badge (FR-7 shows `play_error` from any client already), and the wire: the four fields exist
since FR-1, so nothing is added, removed or retyped.

**Acceptance, added.**

1. `:ravilo-ui:desktopTest`:
   - the token function: `ERROR_CODE_DECODING_FAILED` with a `MediaCodecDecoderException` cause gives
     `ERROR_CODE_DECODING_FAILED_MediaCodecDecoderException`; no cause gives the code alone; a 70-character result and
     a code holding `.` or `/` give `unknown`;
   - `PlayerStore` against a fake player and API, one case per FR-9 row: the final report carries `ended_by: "error"`,
     the token, the position and `play_error_recovery_tried` (true after a DEB-3103 ask-again, false with nothing
     tried). Back mid-play posts none of the four fields;
   - the error report answered 500 on its first post is posted again, and the stop follows it.
2. **On a device (QA).** Any Android TV or phone. Play a film through our encoder, then cut the device's network after
   the first picture, until the failure screen shows. The play's `playback_qoe` row reads `ended_by = error` with a
   non-`unknown` `play_error`. The Activity card shows *ended on a player error*. Back on a second play leaves
   `ended_by` null. On the bedroom TV, when its QA window comes, a refused DTS passthrough that R379 could not save reads
   `play_error_recovery_tried = 1`. No library name goes in the row or the verdict.

One build piece in `ravilo-ui`: `PlayerStore.kt` (the end, the token, the retry), `RaviloPlayer.kt`
(`PlayerQoeSnapshot`'s two fields) and `RaviloPlayerAndroid.kt` (`onPlayerError`, `qoeSnapshot`). It changes no wire,
no schema and nothing a viewer sees. It does not touch `PlayerScreen.kt` or `PlayerScreenState.kt`.

## Amendment 2027-01-02 (DEB-12093) — an error report the network could not carry is posted when it is back

QA on a lab Android TV (DEB-12042) cut the network after the first picture. The player reached its error state about
2.5 minutes later, and the network came back after the failure screen had been up for some minutes. The play's row read
`ended_by`, `play_error`, `play_error_recovery_tried` and `play_error_position_ms` all null. FR-5 and FR-11's three posts
(now, 1 s, 2 s) had all run while the network was still gone, and nothing posted the report again. A play that fails
because the network went away is the common case of FR-4's error, and it was the one that said nothing.

**FR-11, amended.** The final report that carries `play_error` is posted with the stop's bounded retry, as before. When
all three posts fail, the app keeps the report and posts the same report again at 15 s, 30 s, 1 min and then every
2 min, six times (about 15 min in all), for as long as the app is running, until one is answered 2xx.

- The late posts are their own job. The stop does not wait for them, so the stop's position and timing do not change.
- One report is kept at a time, the latest error's. A new error replaces it.
- It is dropped when the same item is played again (a *Retry*, or a new play of the title): the server files a report
  under the item's newest play, and a late report must not write over the row of a play that did not fail.
- The app being closed or killed ends the retry. A report lost that way is not kept on disk. Nothing in the report is
  new: the server's upsert (FR-6) keeps the four fields once written and a repeat of the same report is harmless.
- It applies to the error report of a start that never reached a picture (`reportStartFailure`) as well.
- The other QoE posts stay fire-and-forget. Nothing else on the wire changes.

**Acceptance, added.** `:ravilo-ui:desktopTest` `PlayerStoreErrorEndTest`:

1. Three refused error posts, then the network back: the stop is sent, and a later post carries `ended_by: "error"`,
   the token and the position.
2. The same item played again before the late post is due: no late post is made.

**On a device (QA, DEB-12042's retest).** The variant that was missing: cut the network after the first picture, wait
for the failure screen, restore the network, and within 15 s of the restore the row reads `ended_by = error`.

## Amendment 2027-01-02 (DEB-12116) — a stream the app could not ask for again ends the play on an error too

QA on a lab Android TV release build (DEB-12095, 1.89-92-g106bf9194) cut the network per app on a play from our
encoder. ExoPlayer raised `UnknownHostException`, the app asked for the stream again (DEB-3103), the asks timed out, and
the *Couldn't reach the server* screen came up with Retry. The play's row still read `ended_by`, `play_error`,
`play_error_recovery_tried` and `play_error_position_ms` null 3.5 min after the network was back, and the server had no
*ended on a player error* line. DEB-12093's late posts were never armed: FR-8 said *every call to `endOnError`*, and the
screen was not reached through `endOnError`.

Two places put the error screen up without ending the play: `replaceBehindPicture` when the buffer is empty and every
retry of an ask-again has run (DEB-3103 FR-4's last bullet), and `restreamWithSub` when the restream the viewer or a
recovery asked for is refused or unreachable. The session stayed open under the error screen (R372's defect, in another
place) and no final report carrying the error was ever made.

**FR-8, restored and extended.** Both places end the play through `endOnError`, so FR-8's four fields, FR-11's bounded
posts and DEB-12093's late posts all apply:

- `play_error` is the engine's own token when the engine raised a fatal error (FR-9's first row, e.g.
  `ERROR_CODE_IO_NETWORK_CONNECTION_FAILED_UnknownHostException`), and `RAVILO_RESTREAM_FAILED` when it did not (a restream
  that failed with the engine running: a refused ask, an unreachable server, a track or version change that did not
  open). FR-9's token table gains that row; the rule *never the exception's message* stands.
- `play_error_recovery_tried` and `play_error_position_ms` are FR-10's and the position the player reports when the
  screen goes up (0 when it reports none).
- The screen, its words and Retry do not change. Retry is a new play (FR-11's late post is dropped for it).

**Acceptance, added.** `:ravilo-ui:desktopTest` `PlayerStoreErrorEndTest`, a play on our encoder whose restream is
refused:

1. The engine's error is set and the stream fails: after the ask-again's retries run out the state is `Error`, and the
   final report carries `ended_by: "error"`, the engine's token, `play_error_recovery_tried: true` and the position.
2. The same with the network gone for the error posts: the report is posted again when it is back (FR-11's late post).
3. A restream the viewer asked for (a track change) that fails with no engine error carries `RAVILO_RESTREAM_FAILED`.

**On a device (QA, DEB-12095 legs 3 and 5).** As before: the row carries `ended_by = error`, a `play_error` token,
`play_error_recovery_tried` and `play_error_position_ms > 0` within 15 s of the network's return.
