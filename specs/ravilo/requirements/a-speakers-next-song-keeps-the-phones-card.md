# A speaker's next song keeps the phone's media card

Task: DEB-8090

> Owner, 2026-12-10: *"When using casting from my macbook to gæsteværelse speaker. I can see the cast and media
> controls on my phone. Which is great. But whenever the song is finished and moves on to the next song in the queue I
> can see the media controls notification on my android phone disapear for 1-2 seconds and then re-appearing for the
> new song. I would like this to be more smooth. I've seen Spotify and probably all other casting do it better, where
> it doesn't get removed and then re-added but just smoothly changes to the next song on the phone notification"*

## Scope

Music queues on a Cast receiver running `ravilo-cast` (a speaker, a speaker group, a TV), started from any sender: the
Mac (R330), the phone (R353/R324), Play on… (R370), an Android TV relay (R378). It changes how the receiver moves from
one song to the next. It does not change *which* song comes next (286 FR-286-4, repeat and shuffle, R359's windows and
parts), the songs' streams, the server's playback reporting, radio (DEB-2660) or films and episodes (R384's
countdown). No route, DTO, string, screen or migration. The receiver ships with the backend, so a deploy delivers it.
No design surface: the card is the platform's.

## What happens today

The card the owner sees, on a phone that did not start the cast, is **Google Play services' Cast remote-control card**
(`com.google.android.gms/cast_rcn_media_session`, notification tag `CastRCN`), which every Android phone on the network
posts for a Cast session it sees (R356, *Amendment 2026-10-02 evening*, finding 1). It follows the receiver's CAF media
session. On a phone that is itself the sender, Ravilo's own card mirrors the cast and holds through a gap with a 5 s
grace (`CastSessionRemote.CARD_GRACE_MS`); Play services' card has no grace.

At a song's natural end the receiver does this (`ravilo-cast` `Receiver.kt`):

1. CAF's player reaches the end and fires `MEDIA_FINISHED(END_OF_STREAM)`. CAF **ends the media session**: every
   controller is sent a `MEDIA_STATUS` with `playerState: IDLE`, `idleReason: FINISHED`.
2. `onFinished` → `musicNext(byViewer = false)` → `loadTrack(i)`, which issues a **new `LOAD`** to the player.
   `interceptMusic` asks the server for the song's ticket (`POST /api/tv/music/play`), sets the stream and the
   metadata, and CAF opens a **new media session** with a new `mediaSessionId`.
3. The new session reports `BUFFERING`, then `PLAYING`, once the first audio arrives.

Play services removes its card at step 1 and posts a new one at step 3. The gap is the ticket round trip plus the
first buffer, about the 1–2 s the owner saw. A viewer's *next*, *previous* or a song picked from the queue goes through
the same `loadTrack`, so it blinks the same way.

## Prior art

CAF's own queue moves to the next item **inside the same media session**: the status goes `PLAYING` → `BUFFERING` →
`PLAYING` with a new `currentItemId` and new `media`, and `IDLE` is sent only when the queue is over. Media3's
`CastPlayer`, Google's CAF reference receiver and YouTube Music all use it; Spotify runs one long session on its own
receiver. A controller that shows a card (Play services, Google Home, the lock screen, Wear) then rewrites the card in
place. CAF can also fetch the next item before the current one ends, which shortens the silence as well.

## Options

- **A — the song change stays inside one media session (recommended).** The receiver keeps its own queue as the
  truth and hands CAF the next song ahead of time, so CAF advances to it and never goes `IDLE` between songs. It is the
  documented contract that every card relies on, and it fixes the blink for every controller at once. It costs a real
  change in the receiver's song-change path, which has broken before (289, R297, R299). The build must keep those
  rules.
- **B — hide the `IDLE` between songs.** A `MEDIA_STATUS` interceptor rewrites the step-1 status to `BUFFERING` while
  the next `LOAD` is already decided. It is cheaper, but the new `LOAD` still opens a new `mediaSessionId`, and whether
  Play services keeps its card across a new session id is not documented. It also hides the end signal that both of
  our senders read (`CastStatusMerge` `idleFinished`). Rejected: it may not fix the blink, and it misreports the
  player's state to every sender.
- **C — leave it.** The phone's own setting (*Media controls for Cast devices*) removes Play services' card entirely,
  which is not what the owner asked for.

## Requirements

**FR-1 — A song change inside the queue keeps the media session.** When the next song in the receiver's queue is
known, moving to it happens without ending CAF's media session. This covers a song's natural end, the viewer's next
and previous, and a song picked from the queue. Between the two songs, no `MEDIA_STATUS` with `playerState: IDLE`
leaves the receiver, and the `mediaSessionId` stays the same. The status's `media` changes to the new song: its title,
artist, album, album artist, cover (FR-R356-13) and duration. `IDLE` with `idleReason: FINISHED` is sent once, when the
queue is over (`musicEnded`, 286 FR-286-4).

**FR-2 — The receiver's queue stays the truth.** The next song is the one `nextStep(byViewer = false)` names today:
repeat, shuffle, edits from the Queue tab, and R359's parts arriving. Whenever that answer changes, what CAF holds as
"next" is changed to match. A next song that is not known yet (R359's `CastNext.Wait`, a queue still arriving) keeps
today's path: the song ends, the queue waits, and the next song loads when it comes. That one case may still blink.
A new queue from a sender's `LOAD` still replaces the session as it does today (289).

**FR-3 — The per-song work moves with the song, and the server sees one song at a time.** Everything
`interceptMusic` does for a song happens for a song reached through FR-1 as well. That covers the server's ticket and
its rendition choice (R379, R382), `current`, the receiver's own screen, the `status` on our channel (FR-R330-7a (a)
and (b)), the server's playback stop for the old song and start for the new one, and the QoE notes. The admin's
*Playing now* never shows the speaker playing two songs at once. If the next song's ticket is asked for before the
current song ends, so that CAF can preload it, that request must not start a server playback session ahead of the
song. Otherwise it is asked for at the change, while the session reads `BUFFERING`.

**FR-4 — The senders follow a song change inside the session.** The phone (`CastSenderAndroid`, `CastSessionRemote`
and `CastRemotePlayer`) and the Mac (`OwnCastSender`) take the new song from the same media session. Title, cover,
length and place switch to it, the bar does not read *ended*, and Ravilo's own card on the phone is updated in place.
It is never dropped and posted again, and its 5 s grace is not used. The end signal (`CastStatusMerge`:
`event == "ended" || idleFinished`) still fires at the queue's real end. Installed senders from before this change
follow too: they take each song from our channel's `status`, which FR-3 keeps sending at every change.

**FR-5 — The log says which road a change took.** The receiver notes each change once, as `next: in session <old
item> → <new item>` or `next: new load (<why>)`, where *why* is one of `wait`, `sender load` or `error`. A device
report can then tell a blink that FR-2 allows from a regression.

**Unchanged.** The 289 rule (a `LOAD` that replaces what plays is not a failure), R297 (only a real end moves on; an
error does not walk the queue), R299 (a song that could not start says so), DEB-3105's recovery, FR-R356-14's Stop,
radio, films, and the receiver's messages on our channel.

## Acceptance

1. **Receiver, in the R356/DEB-2314 harness against the real bundle:** a three-song queue of short songs plays to its
   end. The `MEDIA_STATUS` frames carry one `mediaSessionId` throughout, no `IDLE` before the last song ends, and
   exactly one `IDLE`/`FINISHED` after it. The same holds for a *next* pressed mid-song and for repeat-one. A queue
   whose next song is still arriving (R359) logs `next: new load (wait)`.
2. **Senders, unit tests:** a `MEDIA_STATUS` sequence with one `mediaSessionId` and a changing item makes
   `CastStatusMerge` report the new song playing, not ended, for the phone and for the Mac, and
   `CastRemotePlayerTest` shows the card's metadata change without the card being released.
3. **Server:** across an in-session change, the speaker's playback rows show the old song stopped and the new one
   started, with no overlap.
4. **On device (QA, Mac → a speaker, the Pixel nearby with Ravilo not casting):** over two natural song changes, Play
   services' card stays on the shade and changes to the next song in place. In `dumpsys media_session`, the
   `cast_rcn_media_session` never goes to `NONE` or `STOPPED` between songs. Repeat with the phone as the sender, where
   Ravilo's card does the same, and with one *next* pressed on the card.

## Road taken (DEB-8099)

The spec left the road to CAF open ("pick what works on the real bundle"). The build, so a reader knows what it assumes:

- **One armed item.** When a song plays, the receiver puts the song `nextStep(byViewer = false)` names into CAF's own queue as the
  item after it (`QueueManager.insertItems`), as a *placeholder*: `contentId = ravilo-next:<place>:<song id>`, the song's
  metadata and length, `preloadTime = 0`. It is replaced whenever the answer changes (FR-2: a song began, repeat, shuffle, an
  edit, a part arriving) and removed when there is none.
- **The change is a LOAD through our interceptor.** When CAF enters the item, its LOAD reaches `intercept`, which sees the prefix
  and runs the song's own work (the old song's stop, then `interceptMusic`: ticket, rendition, metadata, `current`, status, QoE)
  while the session reads `BUFFERING` (FR-1, FR-3). A PRELOAD of the placeholder is refused (a `PRELOAD` interceptor and the
  same check in `intercept`), so no ticket is asked for, and no server session opened, before the change.
- **A press is a jump to the armed item.** Next, previous and a pick arm the target and send `QUEUE_UPDATE {currentItemId}` as a
  local media request; the receiver's own `QUEUE_UPDATE` interceptor lets that one through.
- **Any failure falls back to today's road, once, for the rest of the cast.** CAF without a queue manager; an armed item that
  plays as it stands (an ERROR with no LOAD); no LOAD within 4 s of the song's end or of a jump; a stale item. The receiver loads
  the song itself (`next: new load (error)`) and every later change is a new load. Nothing is worse than before except one
  blink, once.
- **Log (FR-5):** `next: in session <old id> → <new id>`; `next: new load (wait | sender load | error)`; `next: in session gave up: …`.
- **Not changed:** a queue still arriving (`CastNext.Wait`), a sender's LOAD, radio, films; the senders' code (the phone's and the
  Mac's merge already read `ended` only from `IDLE`/`FINISHED`; FR-4 is pinned by tests only).
- **Proof here is a model.** `helpers/cast-receiver.ts`'s `__castSim*` models CAF's session and queue as this spec asks CAF to
  behave; it does not record a Chromecast. That CAF keeps one `mediaSessionId` and sends no `IDLE` across a queue item, and runs
  the LOAD interceptor for an item it enters, is **acceptance 4** (on device) — the docs are silent on both.
- The queue's end stops its last song twice (`onFinished` and `musicEnded` each stop), as it did before this change.
