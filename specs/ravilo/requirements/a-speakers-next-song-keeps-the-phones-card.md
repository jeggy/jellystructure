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

## Amendment 2026-12-17 — the device leg failed: CAF never took the armed song

**What the speaker did** (QA on DEB-8104, 12-17: the Mac → the Gæsteværelse speaker, prod at a backend with
`9d7da3b50`, a fresh receiver page). At the first song's natural end the receiver logged `finished END_OF_STREAM
loading=0 state=IDLE`, then, 4 s later, `next: in session gave up: no LOAD came for the armed song` and `next: new load
(error)`. No `next: in session` line. On the Pixel, `cast_rcn_media_session` went `NONE` and dropped off for about 5 s,
then came back as a new post. So on a real speaker the road of FR-1 never ran, and **the first change of every cast now
blinks for about 5 s instead of 1–2 s** (the 4 s wait plus today's load); every later change is today's 1–2 s blink,
because the fallback switches the road off for the rest of the cast. That breaks the build's own promise that nothing
gets worse.

**The likely cause, not yet proven.** The CAF queueing guide says a default queue exists when the LOAD that starts the
media carries `queueData`, or when the receiver loads with a local `PlayerManager#load`. A cast's first song comes from
a sender's LOAD (the Mac's `OwnCastSender`, the phone, Play on…), and none of ours carries `queueData`. If that LOAD
opens no queue, `QueueManager.insertItems` has nothing to insert into, and the song ends `IDLE` as seen. The CI model
(`helpers/cast-receiver.ts`) accepts `insertItems` unconditionally, so it could not catch this. The receiver's own
fallback load *is* a local load, but the road was already off by then, so the device leg never tried the case that may
work. A second possible cause, that CAF's move into a queue item does not go through the LOAD interceptor, is not ruled
out either: the device leg captured no `MEDIA_STATUS` frames and no receiver-side log.

**Requirements added** (FR-1..FR-5 stand):

**FR-6 — CAF holds a queue from the cast's first song.** A sender's music LOAD that the receiver takes (`interceptMusic`)
leaves CAF with a queue whose current item is that song, by giving the request `queueData` with that one item, or by
an equivalent the framework accepts. The receiver checks it when it arms: if `getQueueManager().getItems()` does not
hold the armed item after the current one, the arm has failed.

**FR-7 — A change the framework does not take costs no more than today's blink.** At a song's natural end with a song
armed, the receiver checks CAF's queue at once. If the armed item is not the item after the current one, it loads the
next song without waiting (`next: new load (error)`). If the item is there, it waits **at most 1 s** for CAF's LOAD,
not 4 s. A jump (next, previous, a pick) waits at most 1 s too. The road is switched off for the rest of the cast only
when CAF held the item and still did not move to it. An arm that never reached CAF's queue is tried again on the next
song, since that song came from the receiver's own local load.

**FR-8 — The log can tell the causes apart.** At each arm and at each natural end with a song armed, the receiver notes
CAF's queue once: the number of items, the current item's id, and whether the armed id is in it. For example: `next:
queue items=2 current=7 armed=8 held=true`. At a change it also notes the `mediaSessionId` before and after.

**FR-9 — The CI model fails the way the device did.** `helpers/cast-receiver.ts` refuses `insertItems` (no queue) after a
sender LOAD without `queueData`, and accepts it after a LOAD with `queueData` or a local load. The in-session e2e spec
covers both paths. It also covers the FR-7 bound: a refused arm falls back at the song's end with no wait.

**Acceptance 4, amended.** The device leg also captures the speaker's own side: the receiver's log channel (the FR-8 and
FR-5 lines) and `MEDIA_STATUS` frames carrying `mediaSessionId` and `currentItemId`. It runs **two** natural changes in
one cast. A leg with no phone and no Mac (a host-side Cast sender plus the log-channel observer, as on DEB-5017) can
prove the receiver half. The Pixel's card is the owner's symptom, so a phone leg still closes the task.

## Amendment 2026-12-18 — the second device leg: CAF has a queue, but refuses our item

**What the speaker did** (QA on DEB-8893, 12-17, Óluva; prod `v1.80-64`, which carries `270b50d77`; a host-side sender
with the log-channel observer; four natural changes in two casts, plus two Next presses). At every arm, after a sender
LOAD and after the receiver's own local load alike: `next: queue items=1 current=1 armed=1000002 held=false`, then `next:
CAF's queue did not take the armed song`. Each change then fell back with no wait, which is FR-7 working: the next song
was `PLAYING` 0.38–0.52 s after the old one ended. `mediaSessionId` went up by one at every change, with an
`IDLE`/`FINISHED` between the songs. The Pixel's `cast_rcn_media_session` kept its id and stayed in the list, but read
`NONE` for one poll (about 0.4–0.8 s) at each change. The admin overview never showed two songs at once. The Mac leg did
not run because the Mac was locked.

**So the 12-17 cause was wrong.** CAF *does* hold a queue (`items=1`) after either kind of load. The item the receiver
inserts is what it refuses. The receiver sets `itemId` on the `QueueItem` it inserts, and on the item it hands back as
`queueData` (`itemSeq`, from 1 000 001). CAF's reference says an item for `insertItems` or a queue load must carry
**no `itemId`**, because the receiver framework assigns it (a sender's insert that has one fails `INVALID_PARAMS`).
`current=1` while our own item said `1000001` matches that: CAF used its own numbering. This is the likely cause; the
next device leg proves it or not.

**What changes.** Nothing in FR-1..FR-9. The code is to do what FR-6 and FR-1 already ask:
- An item handed to CAF (inserted or in `queueData`) carries no `itemId`. After the insert, the receiver reads the
  armed item's id back from `getItems()` (the item after the current one), and uses that id for `held`, a jump's
  `QUEUE_UPDATE {currentItemId}`, and `removeItems`.
- FR-9's model also refuses an item that carries an `itemId`, as CAF does, so CI fails the way the speaker did.

## Amendment 2026-12-18 (evening) — CAF takes the item, but the receiver reads its queue too early

**What the speaker did** (QA on DEB-9112, 12-18, Óluva; prod `v1.81-13`, which carries `1a5bc112a`; a host-side sender
with the log-channel observer; six arms and four natural changes in four casts, plus one Next). At every arm the
receiver logged `next: queue items=1 current=1 armed=none held=false`. A `QUEUE_CHANGE INSERT itemIds=[2]` frame
followed 20–40 ms later (`[4]`, `[6]` on later arms), and then `next: the preload of the armed song was refused`. So
**CAF now accepts the item and numbers it**, which is what the earlier `itemId` fix was for. But the receiver reads
`getItems()` straight after `insertItems`, before the insert has landed. It finds nothing, keeps no armed song, and at the
song's end takes the fallback at once. That probably pre-empts the move CAF would have made, since CAF was already
preloading the item. Song end to next song `PLAYING` was 0.40–0.54 s, with a new `mediaSessionId` and an `IDLE` between
the songs. Nothing was cut early and nothing overlapped on the server. Two side findings:
- One change logged both `next: new load (error)` and `next: in session <a> → <b>`, which breaks FR-5's one line per change.
- A sender's `QUEUE_NEXT` got no reply frame, so pychromecast timed out after 10 s, although the receiver acted on it.

**What changes.** Nothing in FR-1..FR-9. The code is to do what FR-1, FR-6 and FR-7 already ask:
- **The armed song is found by its `contentId`, when it is needed.** An arm records which song it armed (`ravilo-next:<place>:<song id>`),
  not a CAF id read at once. At a natural end, at a jump and at a re-arm, the receiver reads CAF's queue *then*. "Held"
  means an item after the current one carries that `contentId`, and its CAF id is the one used for `QUEUE_UPDATE
  {currentItemId}` and `removeItems`. The arm line in FR-8 may say `held=pending`. The line at the end is the one that
  decides.
- An arm is not treated as refused because of what the queue held in the same tick as the insert. It is refused only if
  `insertItems` throws, or if the item is still absent at the song's end. In that case FR-7's no-wait fallback applies,
  as now.
- **FR-5:** a change logs exactly one of `next: in session …` or `next: new load (…)`.
- A `QUEUE_NEXT` / `QUEUE_PREV` from a sender gets the media status reply CAF owes it (with its `requestId`), whichever
  road the change takes. If a sender saw no reply before this change either, that is noted on the build task, not here.
- **FR-9's model** applies an insert asynchronously, as CAF does: `getItems()` in the same tick does not show it. The
  in-session e2e spec must still pass against that model.

## Amendment 2026-12-19 — at the song's end, CAF has already moved to the armed song

**What the speaker did** (QA on DEB-9132, 12-18, Óluva; prod `v1.82-9`, which carries `b65d16c98`; host sender; fix row
DEB-9231). Arm: `armed=pending`, then `QUEUE_CHANGE INSERT itemIds=[3]`. At the natural end: `next: queue items=2
current=3 armed=none held=false (natural end)`, then `next: new load (error)`, then `the armed song was reached after a
new load began; ignored`. **`current=3` is the armed item.** By the time the receiver sees `MEDIA_FINISHED`, CAF has
already made the armed song its current item, and its LOAD for it is on the way. The receiver looked only *after* the
current item, found nothing, and loaded the song itself. CAF's own move then arrived second and was thrown away.
A Next mid-song found the armed item (`held=true (jump)`, `armed=2`), but CAF then logged `REMOVE [2]` and `INSERT [3]`.
The receiver re-armed the target under a new CAF id, and the jump asked for id 2, which was gone. After 1 s it gave up
and loaded the song.

**The 2026-12-18 (evening) wording is corrected.** "Held" at a natural end means: CAF's queue holds an item with the
armed `contentId` that is **either the current item or the one after it**. If it is the current item, CAF has already
moved, and the receiver waits (FR-7's 1 s at most) for that LOAD instead of loading the song itself. "Held" after the
current item keeps the same meaning for a jump and a re-arm.

**And for a jump:**
- If the target is the song that is already armed, the jump uses the existing item, found by `contentId` when the
  `QUEUE_UPDATE` is sent. It does not insert it again.
- If the target is a different song (previous, a pick), the receiver inserts it and sends `QUEUE_UPDATE
  {currentItemId}` with the id CAF gives it. It takes that id from the queue once the insert has landed (the
  `QUEUE_CHANGE`/`INSERT` event, or a read at the next tick), never from before the insert.
- No re-arm or unarm runs between a jump's start and CAF's LOAD for it.

**The CI model** (FR-9) also makes the entered item the current item *before* it fires the old song's `MEDIA_FINISHED`
(as the speaker did), and renumbers an item that is removed and inserted again. The in-session e2e spec must pass
against that model.

**Acceptance 4, the phone.** Reading Play services' card needs only `adb shell dumpsys media_session` on a phone near
the speaker. The phone does not have to be the sender, be signed in, or be touched. A phone with a dead touchscreen
qualifies.

## Amendment 2026-12-19 (b) — a sender's Next is CAF's to carry out

**What the speaker did** (QA on DEB-9234, 12-19, host sender; prod `v1.83-39-g296be553b`, which carries `7c7de4aad`; finding
DEB-9351). The natural end now passes: two changes, one `mediaSessionId`. A mid-song **Next** for the armed song still
failed, twice (`next2`, `next3`): `next: queue items=2 current=1 armed=2 held=true (jump)`, then 1 s of nothing, then
`next: in session gave up: CAF did not move to the song asked for`, `next: new load (error)`, and `mediaSessionId 1 → 2`.
No `REMOVE`/`INSERT` followed the press (the 12-19 fix holds). The sender's `queue_next` got no reply with its `requestId`
(`RequestTimeout` after 10 s). The receiver had swallowed the sender's `QUEUE_NEXT` and asked CAF for the same move itself with
`sendLocalMediaRequest(QUEUE_UPDATE {currentItemId})`; no LOAD for the armed item ever came. Not measured: whether that local
request reaches CAF's queue at all. The natural end, where CAF itself moves, is the one road seen to work.

**FR-10 (new).** A sender's Next (`QUEUE_NEXT`, or `QUEUE_UPDATE {jump: 1}` with no `currentItemId`) that names the song
already armed and held after CAF's current item is handed back to CAF **unchanged**: the interceptor returns the request. CAF
moves to the item as it does at a natural end (a LOAD for the armed item through the interceptor, the same media session, no
IDLE) and answers the sender with its own `requestId`. The receiver notes `next: sender next to <id> handed to CAF`, marks the
jump pending, and waits for that LOAD for at most 1 s (FR-7). If it does not come: `next: in session gave up: …`, the new
load of today's road, and the sender gets the status reply it was owed.
- A Next for another song than the armed one (repeat, shuffle changed since), with nothing held, or with the road off, is the
  receiver's own jump as before.
- The receiver's own jumps (the phone's and the Mac's remote commands, previous, a pick) still send `QUEUE_UPDATE
  {currentItemId}`; the local request carries the current `mediaSessionId`.

**FR-11 (new) — what the next retest needs.** `next: in session gave up` names what CAF said at that moment: its current item
and the player state, and whether the receiver's own interceptor saw the jump (`next: the jump to item <id> reached the
interceptor`). A retest then says whether the local request ever arrived, instead of guessing.

**Proof.** The in-session e2e spec gains the sender's Next through CAF (one session, no new load, the reply is CAF's) and the
stalled CAF (gave up after 1 s, one new load, the sender replied to). Whether a real CAF moves on a sender's `QUEUE_NEXT` for
an inserted placeholder is the on-device leg: DEB-9234 step 2, on a speaker.

## Amendment 2026-12-19 (c) — the receiver's own jump goes out as a QUEUE_NEXT

**What the speaker did** (QA on DEB-9355 step 2, 12-19, Gæsteværelse speaker, host sender; prod `v1.83-60-g23fdfac77`; finding
DEB-9422). A sender's `QUEUE_NEXT` for the armed song now stays in one session (FR-10 holds). A Next pressed from the Ravilo
remote still reloaded: `next: queue items=4 current=3 armed=4 held=true (jump)`, 1 s of nothing, `next: in session gave up: CAF
did not move to the song asked for (current=3 state=PLAYING)`, `next: new load (error)`, `mediaSessionId 1 → 2`. There was no
`next: the jump to item <id> reached the interceptor` line, so by FR-11 the receiver's local `QUEUE_UPDATE {currentItemId}` never
reached its own interceptor and CAF did not act on it. The request a sender sends — `QUEUE_NEXT` — is the road seen to work.
Not measured: whether the receiver's own local `QUEUE_NEXT` reaches CAF the way a sender's does.

**FR-12 (new) — which request the receiver's own jump sends.** FR-10 bullet 2 ("the receiver's own jumps … still send
`QUEUE_UPDATE {currentItemId}`") is replaced. After the armed item is found, the receiver reads CAF's queue:
- the armed item is the one **right after CAF's current item** (always, after an arm): the jump goes out as a local
  `sendLocalMediaRequest({type: "QUEUE_NEXT", mediaSessionId})`. The interceptor hands a local `QUEUE_NEXT` back to CAF while a jump
  is pending, and says `next: the jump to item <id> reached the interceptor (QUEUE_NEXT)`;
- otherwise it goes out as the `QUEUE_UPDATE {currentItemId, mediaSessionId}` of FR-10.
- If the interceptor has seen nothing within **350 ms** and CAF's current item has not changed, the receiver sends the **other**
  request and says `next: the jump to item <id> did not reach the interceptor in 350 ms; sent as <type>`. The 1 s limit of FR-7
  still counts from the first request.
- The previous, the pick from the queue and the Mac and phone remotes use the same road (they all arm the item and jump to it).

**FR-11 (amended).** The gave-up line reads `next: in session gave up: CAF did not move to the song asked for (current=<id>
state=<state>, interceptor saw the jump | interceptor did not see the jump)` for the receiver's own jump. A sender's Next keeps
its line.

**Proof.** The in-session e2e spec gains: a speaker whose model loses a local `QUEUE_UPDATE` (the Next stays in one session through
the `QUEUE_NEXT`, the line above is logged); one that loses the local `QUEUE_NEXT` (the `QUEUE_UPDATE` follows after 350 ms, one
session); one that loses both (gave up after 1 s naming the interceptor, one new load). Whether the real speaker's CAF carries out
a receiver-sent local `QUEUE_NEXT` is the on-device leg: DEB-9355 step 2 again (`cast4.py next`).

## Amendment 2026-12-19 (d) — the receiver's own jump ends the song itself

**What the speaker did** (QA on DEB-9425, 12-19, Gæsteværelse speaker, host sender; prod `v1.83-63-g4e5cc617a`, which carries
`a40f39a13`; finding DEB-9449). Neither local request of FR-12 did anything: `next: queue items=4 current=3 armed=4 held=true
(jump)`, `next: the jump to item 4 did not reach the interceptor in 350 ms; sent as QUEUE_UPDATE`, then `next: in session gave up:
CAF did not move to the song asked for (current=3 state=PLAYING, interceptor did not see the jump)`, `next: new load (error)`,
`mediaSessionId 1 → 2`. No `reached the interceptor` line, for the `QUEUE_NEXT` or for the `QUEUE_UPDATE`; a second run (a pick
from the queue) failed the same way. So on a real speaker `sendLocalMediaRequest` neither reaches the receiver's own interceptor
nor makes CAF move. The two roads that have been seen to work are a **sender's** `QUEUE_NEXT` (FR-10) and **a song's natural end**
(the 2026-12-19 amendment): in both CAF itself enters the armed item, as the same media session, through the LOAD interceptor.

**FR-13 (new) — the third road: end the song.** When FR-12's first request (350 ms) and its retry (a further 350 ms) have both
passed with the interceptor having seen nothing and CAF's current item unchanged, the receiver ends the song it is playing the
way a natural end does: `playerManager.seek(<the song's duration in seconds>)`, once. CAF then finishes the item and enters the
armed one itself (the road of the natural end, FR-1). It says `next: the jump to item <id> did not reach the interceptor; the
song is ended to move CAF on`.
- It is sent only while the jump is still pending, the interceptor has not seen the jump, CAF is still on the item the jump began
  at, and the player knows the song's duration (> 0). Otherwise the receiver waits out the limit and gives up as before.
- The song's end is the receiver's own, not a person's: a real CAF hands the receiver's own `seek()` to its SEEK interceptor, so
  a seek inside **2 s** of this one is not counted as input for still-watching and does not end a QA hold (the same shape as the
  receiver's own pause, DEB-8758).
- The limit of FR-7 now counts **1 s from the third request** (the song's end) — a receiver whose CAF carries out nothing gives
  up after about 1.7 s instead of 1 s. FR-11's gave-up line is unchanged.
- The previous, the pick from the queue and the Mac and phone remotes use the same road (they all arm the item and jump to it).

**What changes.** Nothing in FR-1..FR-12 for a CAF that carries out a local request. No route, DTO, string or screen.

**Proof.** The in-session e2e spec: a speaker that loses both local requests but ends a song when asked to (one session, no new
load, the line above, `seek` once with the song's duration); one that loses all three (gave up after about 1.7 s, one new load);
and the receiver's own seek is not counted as input. Whether the real speaker's CAF enters the armed item after a receiver-sent
`seek()` to the song's end is the on-device leg: DEB-9355 step 2 again (`cast4.py next`, the remote's Next on the third song:
`next: in session <a> → <b>`, `mediaSessionId` 1 → 1).

## Amendment 2026-12-20 — acceptance 4: Play services' card never names a speaker's song (DEB-9495, DEB-9497)

DEB-9493 read the phone's card at two natural song changes and found `cast_rcn_media_session` stuck at `size=4,
description=Ravilo, null, null` through every song. DEB-9497 measured whether that was ours: on the **stock Default Media
Receiver** (`CC1AD845`) on the same speaker, with a MusicTrack LOAD (`title`, `artist`) that the receiver itself reported in its
own `MEDIA_STATUS`, the same card read `Default Media Receiver, null, null`. Ravilo's receiver with no cover, with a cover
(`images` in the status) and with generic sender metadata read `Ravilo, null, null` each time. So Play services' Cast
remote-control card on a phone that did not start the cast shows the receiver app's name and the device's name for a speaker,
whatever the receiver sends. It is not ours to fix, and nothing in the receiver's metadata (FR-286-3, DEB-9371's read-back) can
change it. Leg 5 of DEB-9497 (a Play services rejoin) did not run; the control answers the question without it.

**Acceptance 4 is read that way from now on.** What the on-device leg checks on a phone that is not the sender is that the card
stays on the shade and that `cast_rcn_media_session` never goes to `NONE` or `STOPPED` between songs (the part DEB-9493 passed). It
does **not** check that the card's metadata names the next song: the text "changes to the next song in place" holds for the
sender phone's own Ravilo card (R356, acceptance 2), whose lines come from the receiver's `status`, and not for Play services'
card. Nothing in FR-1..FR-13 changes; no code, route, DTO or string.
