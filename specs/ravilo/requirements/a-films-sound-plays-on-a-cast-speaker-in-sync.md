# A film's sound plays on a Cast speaker, in sync with the TV's picture

Task: DEB-8494

> Owner, DEB-8135, 2026-12-14 08:17Z: *"Let's get this going. We want single speaker support by default. But if some
> Android phone is available as a gateway, then the multi speaker will be supported as well."*
>
> Owner, DEB-8135, 2026-12-14 08:13Z, on groups: *"I do not want to create any groups. It should be like on the ravilo
> music mode, where you can select a speaker and then select an additional speaker. All the groups creation and so on,
> should happen automatically on the fly while selecting speakers."*

## Scope

Phase 1 of DEB-8134 ([feasibility](/DEB/issues/DEB-8134#document-feasibility)). Phase 0 is DEB-8135
([report](/DEB/issues/DEB-8135#document-report)).

**Clients and parts in:**
- **The Android TV app.** It plays the picture, sends the sound to a speaker, and follows the speaker's clock.
- **The Cast receiver** (`ravilo-cast`). It plays the sound and answers the sync channel.
- **The backend.** It serves a stereo, audio-only copy of the film's sound and carries the sound's place on the session.
- **An Android phone, 11 or later, as the gateway** for a second speaker (R371's road).

**Out:** the Samsung TV app, Ravilo Web, the Mac and Linux apps and a phone as the *picture* player. Also out: live
channels and radio (they need another start handshake), music (it already plays on speakers, R324/R371), surround
sound on the speakers, and any group made in Google Home. A phone-microphone sound check is built only if proof leg A
shows it is needed (FR-9, layer 3). *Withdrawn 2026-12-21 (DEB-9810): no microphone, see the amendment.*

**Wire:** additive only. There is one new stream route, one new optional session field, and one new server capability.
No enum gains a value (`RaviloWireJson` decodes enums strictly). An old TV app against a new server sees nothing new.
A new TV app against an old server offers no speaker, because the capability is absent (FR-12).

**Amends,** each with a dated note in its own file:
- R360's 2026-10-05 amendment and R378's *Non-goals*: the TV gets a sound-output choice. It is not a cast button.
- R371: *Add a speaker…* is no longer music-only.
- R372 FR-R372-6: the TV's *Speakers* button also shows for the TV's own film.

R355, R370 and R378's relay are unchanged.

## What happens today

- The TV app already finds Cast devices itself (R378: `NsdManager`, `_googlecast._tcp`) and talks CASTV2 to them
  (`:ravilo-castv2`). It uses that only to relay someone else's start, never in its own interface (R360's 2026-10-05
  amendment).
- The TV player's chrome has a **Speakers** button (`PlFocus.SPEAKERS`, `TvSpeakersPanel.kt`, R372). It shows only when
  the viewer's music plays on a group somewhere. The panel lists *Volume*, one row per room and *Add a speaker…*, and
  drives them through the server.
- *Add a speaker…* works by R371's road. The server sends `add_room` to an Android 11+ app on the network that declared
  `group_control`. That app joins the running receiver, then selects the second speaker with
  `MediaRouter2.RoutingController`. Cast builds a dynamic group (*Stue + 1*) on the first speaker, and the receiver moves
  onto it alive (R355). The server refuses this for anything but music (`SessionCommands.kt:247`).
- The receiver has an audio-only path for speakers (FR-286-3, `isHeadless()`), used only for music. It registers two
  custom namespaces (`…ravilo`, `…ravilo.log`), with no sync channel. `CastSession.sendCustom` sends only on `…ravilo`.
- The backend has per-track audio renditions on a playback stream (R291, R382:
  `/api/tv/stream/{id}/audio/{pos}/…`). They follow the video's audio codec (AC-3/E-AC-3 possible) and keep up to 6
  channels. Nothing serves a stereo AAC copy for a speaker.
- The TV's Media3 player has a renderer factory (`RaviloRenderers`). It has no outside clock, and nothing turns its audio
  off.
- Phase 0 measured Google's Default Media Receiver, not ours: jitter p95 10.1 ms (inside the ±4 ms Wi-Fi round-trip
  bound), drift +0.8 ppm, linear, and LOAD → PLAYING 0.5–1.2 s, sd 178 ms. Its sync namespace and debug harness
  (`deb-8135-harness.patch` on DEB-8135) were never merged and never ran on a speaker. The speaker's acoustic delay
  (leg 4) and a group (leg 5) were not measured.

## Requirements

### FR-1 — The TV offers its film's sound on a speaker, in Audio & Subs

*(Owner, 2026-12-14, Decisions tab: layout **B**, from DEB-8495's round, `19b50bd29`. Not the lean, A.)*

**Choosing where the sound plays is part of Audio & Subs.**
- **The row:** while a film or an episode plays on the Ravilo TV app, the audio list in the player's *Audio & Subs*
  picker ends with one more row, **Sound plays on** (`sound.plays_on`), with the current place on its right (*This
  TV*, *Stue*) and a chevron. Frame `tv-sound-b-02a-picker`.
- **When it shows:** whenever the TV sees at least one speaker it can use. That means a Cast device of kind `speaker`
  (R378), our receiver available on it (R330 D2), and the server capability present (FR-12).
- **OK on the row** opens a second level of the picker (frame `tv-sound-b-02-choice`), headed by the row's name with
  `sound.speakers_found` (*{n} speakers found*) as its secondary line. It lists *This TV*, then each such speaker by
  its name. The row in use is marked. OK chooses; Back returns to the audio list. Its hint is `sound.keys_pick`.
- **Not listed:** displays (a Nest Hub, another TV) and groups made in Google Home.
- **Busy:** a busy speaker is listed but can't be chosen, with the shipped busy reason (`cast.busy_with`,
  *Busy · {app}*). A Cast device reports the app that holds it, not the person who started it.
- **While the TV is still looking:** the row shows once the first usable speaker is found. Speakers found while the
  second level is open are added at the end of the list; focus stays on the row it is on.
- **Code:** this is a new row in the audio column and a new picker level. `TrackPicker`'s `extraRow` sits under
  *Subtitles* and is passed `null` on a TV (`PlayerScreen.kt:1021`), so it isn't reused as it stands.

**The Speakers button is for a speaker that is playing.**
- **When it shows:** only while the sound is on a speaker. Its label keeps its name and adds the place (*Speakers ·
  Stue*, *Speakers · Stue + 1*). The button appearing and disappearing is how the viewer sees where the sound is
  (frame `tv-sound-b-11-indicator-room`).
- **Its panel** (frame `tv-sound-b-04-on-stue-delay`) holds *Volume*, the rooms, *Audio delay* and *Add a speaker…*.
  There is no *This TV* row in it: putting the sound back on the TV is done in Audio & Subs.
- **Hint line:** its hint is the shipped `tv.speakers_keys`, and `sound.keys_delay` on the delay row.
- **Music:** the button keeps its R372 meaning for a music group.

### FR-2 — The speaker is chosen for each film

*(Owner, 2026-12-14, Decisions tab: choose each film. Not the lean, which was to remember the speaker.)*
- **Every new title starts on *This TV*.** A film or an episode opened from anywhere starts with the TV's own sound,
  and the viewer picks a speaker under Audio & Subs → *Sound plays on* if they want one. Nothing is remembered between titles.
- **Within one sitting, the speaker stays.** The next episode that plays on from the end of the last one (the
  countdown, or *Next episode*) keeps its sound on the same speaker, as FR-6 says. That is the same viewing, not a
  new title. Leaving the player ends it.
- **A failed choice:** if a chosen speaker doesn't reach PLAYING within 8 s, the film plays on with *This TV* from
  where it was, and `sound.speaker_unavailable` shows for 5 s.
- Nothing is stored and nothing goes on the wire.

### FR-3 — A stereo copy of the film's sound, on the film's own timeline

The server serves an audio-only HLS stream of the playing title's **picked** audio track, for any playback the TV
holds. That covers direct play, Jellyfin's transcode and our own encoder.
- **Format:** AAC-LC, 2 channels (a proper downmix of 5.1/7.1, centre kept), 48 kHz, about 160–192 kb/s.
- **Timeline:** its time 0 is the film's time 0, and segment times are the film's own presentation times. A position
  the speaker reports is therefore a position in the film with no offset to guess. An encoder start offset is
  corrected on the server, never in the TV.
- **Route:** a new route beside R291's on the same playback stream id. The id is the capability, so the speaker fetches
  it with no sign-in. The engineer names the route. It lives exactly as long as the stream id does.
- **The route, as built (2026-12-14, DEB-8496).** A direct play holds no playback stream id (its ticket has no `hls_url`), so the route cannot
  hang off one for every playback. The id is therefore minted: `POST /api/tv/sound` (device token, the same visibility gate as a start) takes
  `{item_id, audio_stream_index?}` (Jellyfin's number for the picked track; null = the file's default) and answers
  `{url, duration_ms, audio_stream_index}`. `url` is `/api/tv/stream/{id}/sound/main.m3u8`, public like R291's (the id is the capability), with
  its segments at `/api/tv/stream/{id}/sound/{n}.ts`, 3 s each, MPEG-TS. The id lives as long as the ticket does (every read renews it) and ends with
  the film's play. The picked track is placed in the file by R382's rule; a sidecar track or a mismatch answers 422, and the TV then plays on
  *This TV* (FR-2's fallback). An unknown id answers 404.
  **Timeline, measured (2026-12-14, ffmpeg 5.1.9):** R291's `-copyts … -max_delay 5000000` puts a job's first packet 10 s past the film's time (the TS
  muxer adds twice `max_delay`) and keeps a container's own start. The sound's command therefore uses `-output_ts_offset <job start>` with
  `-max_delay 0 -muxdelay 0` and no `-copyts`: a job at segment k lands within one AAC frame of 3k s whatever the container starts at, and one at
  segment 0 at most 21 ms late (the muxer cannot write the AAC priming before 0). QA's ffprobe check of a real file is the proof.
- **Track change:** when the viewer picks another audio track on the TV, the speaker gets that track's stream. That is
  a re-start under FR-6.
- **Seek:** the stream starts near the seek point within about a second, as R291's renditions do, not from the
  beginning.

### FR-4 — The receiver plays the sound and answers a sync channel

**The LOAD.** The TV launches our receiver on the speaker with `:ravilo-castv2` (R378's road) and LOADs FR-3's stream.
The LOAD's `customData` marks it as **sound for a TV** and names the TV's session id. The receiver then:
- plays it on its audio-only path (FR-286-3), even on a device with a display;
- starts no session of its own, reports no progress to Jellyfin or the server (the TV owns playback state and the
  watched mark), and does not do any music behaviour (queue, hand-back, R353);
- answers the sync namespace `urn:x-cast:dev.jellystructure.ravilo.sync` (from the Phase 0 harness, made production).

**The sync namespace.** The receiver clock is `performance.now()` (ms) everywhere on this channel.
- `ping {seq, t1}` → `pong {seq, t1, t2, t3}`.
- `pos {seq, pos, rx, state}`: the media element's own `currentTime` (the clock that is heard) at receiver time `rx`.
  Sent every 200 ms while PLAYING, and once per state change (`PLAYING`, `PAUSED`, `BUFFERING`, `SEEKED`, `FINISHED`).
- **Commands from the TV:** `play`, `pause`, `seek {pos}` and `stop`. The media namespace's own commands keep working.

**Inert unless asked.** The channel does nothing for any LOAD without the sound-for-a-TV mark. Every existing sender
behaves exactly as today. The receiver ships with the backend (`/cast/`), so it reaches prod only through a normal
release.

**Sharing.** The message shapes and their parsing live in common code (`:ravilo-castv2` or `shared`), used by both
sides. The receiver's JS is only glue. `CastSession` gains sending and receiving on this namespace.

### FR-5 — The TV's picture follows the speaker's clock

The TV is the follower; the speaker is never steered.
- **What the TV does:** plays the video with its own audio off, and times every video frame against the speaker's
  position. The feasibility design is a remote `MediaClock` in the Media3 player: video frames are dropped or held
  against it, as ExoPlayer does today against the TV's own `AudioTrack`.
- **The clock estimate:** kept from the pings. The lowest-round-trip samples in a sliding window give the clock
  offset; a linear fit of `pos` against TV time gives rate and drift. Pings run at least every 200 ms until locked,
  then at least once a second.
- **Calibrated delay:** the remote position is shifted by FR-9's delay. That covers the speaker's own output delay and
  the panel's picture processing.
- **Targets after FR-9's calibration**, for 95 % of one-second windows in steady play:
  - the picture–sound error stays within ±20 ms of the calibrated point;
  - it never leaves the ITU-R BT.1359 window (sound no more than 45 ms early or 125 ms late).
- **Drift:** corrected continuously. After 2 hours the error is still within ±20 ms.
- **If pings stop:** the TV keeps the last lock for up to 30 s (at +0.8 ppm that is far under a millisecond) before
  FR-7 applies.

### FR-6 — Start, pause, seek and track change are one action

- **Start, seek and track change:** the TV shows its normal buffering state on the first frame while the speaker loads.
  The lock is taken only **after** the speaker reports PLAYING and enough `pos` samples have arrived for a fit, never
  from the LOAD moment (Phase 0: start time sd 178 ms). Then the picture releases at the matched position. This takes
  about 1–3 s after each start or seek, and it is the one visible cost.
- **Pause** pauses both, and **play** re-locks as a start does, from the paused position.
- **Hard limits:**
  - the sound never plays ahead of the picture by more than FR-5's window;
  - the picture never runs on with no sound for more than a frame.
- **Captions, skip intro and next episode** run off the TV's position as today. The next episode starts with its sound
  on the same speaker, as a start.
- **The end:** when the film ends, the player closes, or the TV app leaves the screen, the TV stops the receiver on the
  speaker (`stop`, then the receiver closes). Nothing lingers on the speaker.

### FR-7 — When the speaker stalls or drops

*(Owner, 2026-12-14, Decisions tab: pause and ask.)*
- **A stall:** the speaker reports BUFFERING. The picture holds with it, like the TV's own buffering. Sound and picture
  resume together.
- **A drop:** the stall passes 10 s, or the speaker is lost (the connection closes, the receiver stops, or another
  app takes the speaker). The film **pauses** at the place the speaker reached, and the TV asks:
  - the title `sound.speaker_dropped`, with two choices:
    - `sound.play_on_tv` (focused) plays on at that place with the TV's own sound;
    - `sound.try_again` re-starts the sound on that speaker (FR-6). If that fails too (FR-2's 8 s), the same question
      comes back.
  - Back closes the question and leaves the film paused with its sound on *This TV*. The paused chrome comes up with
    focus on **Audio & Subs**. The Speakers button has gone (FR-1), which is how the viewer sees where the sound
    went, with no extra line. Going back to the speaker is through Audio & Subs → *Sound plays on* (frame
    `tv-sound-b-08b-after-drop`). Play plays on with the TV's sound.

  Nothing plays until the viewer chooses.
- **A room of a group** that leaves on its own is R371's *{room} left* (FR-10). The sound goes on in the others.

### FR-8 — The remote controls the speaker's sound

> Owner, DEB-8494, 2026-12-14 10:57Z: *"let's make sure that controlling the audio still works by using the dpad on
> the remote, even though it will controlling the audio on the speaker"*.

While the sound is on a speaker, **every sound control on the TV remote acts on the speaker** (or the group), never on
the TV's own output, which is silent anyway. This is a must. Falling back to the TV's own volume is a defect, not an
outcome.

**The volume and mute keys.**
- They set the speaker's volume, and mute and unmute it.
- **The way:** the player's media session switches to **remote playback with a volume provider** (Android's own road
  for a remote device's volume). The system then hands the volume keys to the app whatever has focus. The provider
  applies them over CASTV2 (`SET_VOLUME` on the platform receiver, as R330 does), one step per press. A held key
  repeats.
- **The level shows once.** If the TV's system draws its own overlay for a remote session, that is the readout and
  the app draws none. If it doesn't, the app draws its own (the round's state 7). Two bars is a defect.
- If the BRAVIA does not route the keys to a remote session, the engine catches them in the player (`onKeyEvent`,
  consumed while the sound is on a speaker) as well. QA leg C must pass on the BRAVIA with the keys moving the
  speaker. A pass with only the panel working is not a pass.

**The D-pad, always.**
- **Two presses from the playing film:** the **Speakers** button (FR-1) opens on its *Volume* row. ◀▶ moves it by 5 %,
  and OK mutes (R372's panel keys).
- **Remotes without volume keys:** this road works on remotes that send their volume keys straight to the TV over IR
  or CEC, where no app can see them.

**Play, pause and seek** — the D-pad, the remote's media keys, and the transport's −10/+30 — act on the picture and
the speaker together, as FR-6 says. Nothing on the remote controls only one of them.

**Other cases.**
- **Rooms:** each room's level in a group follows R371 FR-4, through the panel. The volume keys move the group's
  master *Volume*.
- **On *This TV*:** the keys are the TV's, as today.

This amends R372's panel note that the TV's volume keys stay the TV's, for this case only.

**Amended 2026-12-22 (DEB-10089, QA DEB-10092): the keys are read from the TV's own stream.** On both BRAVIAs (4K VH21 and VH2, Android 12,
`.debug` `7868daddb`) the volume keys never reach the media session or the app: `ravilo-player` read *remote, absolute, 0–100*, the TV logged no
key routed to it, and the TV's own `STREAM_MUSIC` moved on every key and mute. The window manager of a television gives the keys to the audio
service, so neither road above can work there. The road is now the stream itself:
- **Parked.** While the sound is on a speaker the app holds the TV's `STREAM_MUSIC` at the middle of its range, unmuted. The TV is silent then,
  so the level carries no sound. Where the platform reports the volume fixed (the TV hands it to a soundbar over HDMI-CEC) nothing is parked and
  the keys are whatever that route does.
- **A change is a key.** The platform's volume-changed broadcast says the stream left the middle: above is a *volume up*, below a *volume down*
  (one step per index it moved, at most four at once), a muted stream is a *mute*. Each is the speaker's, as a key the app received would be:
  `volumeKey` (5 % a step, mute the speaker's own flag). The app puts the stream back in the middle (and unmutes it) at once, so the next key
  has room both ways.
- **Put back.** When the sound is on the TV again, the sitting ends or the app goes off screen, the stream's level and mute are what they were
  before the park. While parked the TV's volume is not reported to the remotes (R357, *—*): a guessed level is never sent.
- The system's own overlay can not be turned off: it draws for a key's one step, with the TV's level, and the in-app readout is the speaker's.
  That is a known cost of this road, not a second bar the app draws.
- The media session stays remote with a volume provider, for a set whose window manager does ask it. A key that is routed there moves the speaker
  and leaves the stream where it is, so nothing is counted twice.
- A crash while parked leaves the stream in the middle; the next start of the sound parks it again.

**Amended 2026-12-27 (DEB-11123, from DEB-10973; owner 15:43Z: *"I still don't want it to just default to 50% as that's very loud on a TV speaker"*): the park is low, and a park that was never released is put right on the next start.** This replaces *the middle of its range* and the crash bullet above:
- **Low.** The stream is parked at 5 % of its range (5 of 100), never above the level the TV had before the park, and never below 2 (so a *down* from the park still lands above 0, which a TV may read as mute). Up, down and mute are read from it exactly as before. A TV that was at 0 or 1 is parked at 2.
- **Kept on disk.** Before the stream is moved the app writes the level and mute from before the park, and the park level, to its own preferences; the release deletes them.
- **Put right on the next start.** When the app starts and finds that record, it is a park an earlier run never released (killed, crashed, power lost). If the TV's stream is still at the recorded park level and not muted, the level and mute are put back as recorded. A level the viewer has set since is theirs and stays. The record goes either way. The start of the sound does the same before it parks, so the level it keeps is never the previous park.
- **What a kill leaves.** Until the next start the TV is at the park (at most 5 of 100, and never above what it was), not at 50.
- Not measured: whether the BRAVIAs tell a one-step *down* from a mute at 2 to 5 of 100. QA reads it on the TV (`dumpsys audio` before and after, and up, down and mute on the remote while parked).

**Amended 2026-12-23 (DEB-10281, QA DEB-8501): the in-app readout is drawn.** Slice 4 left the readout of frame `shared-07` out and nothing drew it,
so the only number on screen was the system overlay's, the parked stream's **50**. The player now draws the readout the round specified, on every
key the engine takes as the speaker's (whichever road it came by), with the chrome up or down: top right inside the 64 px gutter, the speaker's name
(the group's place name for a group), a bar and the speaker's percent, or *Muted* while the speaker's own flag is on. Each key shows it again and
restarts a 2.5 s timer; it goes with the sound back on the TV. On *This TV* it draws nothing. The system's overlay may still draw for a key's one step,
so the viewer can see two bars for an instant; the speaker's is the one that reads true.

**Amended 2026-12-24 (DEB-10446, QA DEB-10325): a key steps from the level the speaker is at.** The engine kept the level it had last asked for and
stepped every later key from that. A level set anywhere else (another app, the speaker's own buttons, a voice command) was lost at the next key: on
the Stue speaker, stepped to 35 % by the TV and then set to 5 % from a second sender, one volume up put it at **40 %** and the readout said 40 %.
Nothing above said which level a key steps from, so this is new text, and it holds for both roads into `volumeKey` and for the panel's *Volume* row:
- **The level is the speaker's own.** A volume key, and ◀▶ on the panel's *Volume* row, step 5 % from the level the speaker last reported
  (its `RECEIVER_STATUS`, which a speaker sends to every sender on each change). From 5 %, one volume up is 10 %.
- **The mute is the speaker's own flag.** The mute key, and OK on the *Volume* row, flip the flag the speaker last reported. A speaker muted
  elsewhere is unmuted by one press, and by a level key, as before.
- **A held key still counts every step.** A level or a mute this TV asked for stands in for the speaker's until the speaker reports it, for 2 s
  at most. The speaker's answer to one step is on its way while the next key lands; without this a held key would lose steps. After the 2 s the
  speaker's report is the level, whatever it says.
- **What the TV shows follows.** The readout shows the level the key left the speaker at. The panel's *Volume* row and the level the media
  session reports follow a change made elsewhere within a second of the speaker reporting it, once the sound is locked. A change made elsewhere
  does not raise the readout: that is a key's.
- **Logging (FR-13).** The key's line names the level it stepped from when that was not the TV's own last one: `SOUND: volume 10% on Stue (the
  speaker was at 5%)`. A change seen with no key is `SOUND: Stue is at 5% (changed elsewhere)`.
- A link that reports no level (none has been seen) keeps the old rule: the TV's own last level, 50 % before any.

**Amended 2026-12-24 (DEB-10445, QA DEB-10325): a re-start of the sound keeps the film's pause, and a key during a re-start is the speaker's.**
On the Stue TV (`.debug` `9bc41ea4a`) the viewer paused at 120 385 ms while the film's stream was being replaced under it
(`trouble-never-reaches-the-viewer.md` FR-6, amended the same day: the film now stays paused). The player's load re-started the sound **as
playing** (`SOUND: launch on Stue, 120385 ms into the film`), and a volume key 1.9 s after the pause fell in the re-start's gap, where the
engine of the old stream was gone and the new one not yet made: no `SOUND: volume` line, no readout, and the speaker stayed at 15 %. FR-6
said a load is *a start*, and FR-8 said nothing of a re-start, so this is new text:
- **A re-start follows the film (FR-6).** When the sound is re-started on the sitting's speaker (a stream loaded into the same player, a
  picked track, another speaker chosen), it starts in the film's play state **as it is when the sound starts**: for a paused film the
  speaker loads paused at the film's place, and play starts both. A play or a pause made while the re-start is on its way is not lost.
  The next episode still starts playing: its film does.
- **A key during a re-start is the speaker's (FR-8).** From a load to the new stream's LOAD the speaker is still the sitting's and its
  connection is open. A volume or mute key in that time sets the speaker, writes its `SOUND: volume|mute|unmute` line and draws the
  readout, as at any other time. This does not reach past the sound's end: after the film ended, the speaker dropped or the sound went back
  to the TV, the keys are whatever they were before.
- **The readout's timer hides only its own key's readout.** Each key restarts the 2.5 s. A key that lands as the previous key's timer runs
  out keeps its own 2.5 s: the old timer no longer hides it. (Found by reading the code, not measured on a set.)
- **Logging (FR-13).** When the player draws a key's readout it writes `SOUND: readout drawn for Stue: 35%` (or `muted`), so a test can
  time the key's line against the picture.
- **Not explained here.** In the same sitting a mute and an unmute, 13 s after the previous key, both reached the speaker (`SOUND: mute on
  Stue`, `SOUND: unmute on Stue`, the speaker's flag followed) and no readout was in the shots taken 0.8 s after each; the same pair ten
  seconds later drew at once. The key's line and the readout's state are set in one step, and no stream was replaced near those keys.
  Whether the readout was late or never drawn is not known; the line above is there to tell the next time.

**Amended 2026-12-24 (DEB-10541, QA DEB-10515): a sound that waits under a pause has its 8 s from the play.** On the Soveværelse TV
(`.debug` `b87900277`, sound on the Stue speaker) a sound re-started under a pause was given up on at the viewer's play whenever the
pause had lasted longer than the limit: launch 13:26:00.343, play 13:26:25.364, `PLAYING on Stue` 35 ms later, `Stue is not available: not
PLAYING within 8 s` 86 ms after the play, and the sound was on the TV. A play 5.5 s and 8.6 s after the launch kept the speaker. FR-2's 8 s
(and the 4 s more to the lock) were counted from the launch, and FR-2 was written when every launch played; under a pause nothing asks the
speaker to play, so the time of the pause is not the speaker's:
- **The 8 s count from the moment the speaker is asked to play (FR-2).** For a sound that starts playing that is its launch, as before.
  For a sound with no lock yet that waits under a pause (it started paused, or the viewer paused before its first lock) it is the
  viewer's play, however long the pause was. From that play the speaker has 8 s to report PLAYING and 4 s more to lock, and a speaker
  that does neither is *unavailable* as before. A PLAYING the speaker reported before the pause does not count for the play.
- **What a pause does not excuse.** A receiver that never answered `ping` (FR-12's 3 s) is still found at the play, and a launch that
  cannot connect is still bounded at its 8 s, paused or not.
- **Logging (FR-13).** The `SOUND: PLAYING on Stue at … ms` line ends `… ms after launch` or, when the 8 s were counted from a play,
  `… ms after play`.

**Amended 2026-12-24 (DEB-10544, QA DEB-10507): the panel's *Volume* follows the speaker from its first report, locked or not.** On the Stue TV
(`.debug` `1.85-24-gb87900277`, sound on the Gæsteværelse speaker) a sound re-started under a pause (`SOUND: launch … 52157 ms into the film`,
film paused) never wrote `SOUND: <speaker> is at N% (changed elsewhere)` for five levels set from a second sender in the next 5 min, and the
panel's *Volume* row read 10 % while the speaker was at 30 % and 40 %. Keys still stepped from the right level. A sound that was locked before
its pause (the same speaker, a second engine) logged each change and moved the row within 1.5 s. The engine looked at the speaker's level only
once it had locked, and a sound that starts paused, or is paused before its first lock, has none until the viewer plays. The amendment of
DEB-10446 above said "once the sound is locked"; that was written for a sound that plays, and this replaces it:
- **The speaker's level is followed from its first report (FR-8).** From the moment the speaker has reported a level, and for as long as the
  sound is on it (playing, paused, or waiting for its lock), a change of that level or of the mute flag that no key of this TV's made is told to
  the panel's *Volume* row and the media session within a second, and written as `SOUND: Stue is at 5% (changed elsewhere)` (FR-13), once per
  change. A change is never raised as a readout. A link that has reported no level is not looked at: there is nothing to compare with, and 0 %
  is not a level.

**Amended 2026-12-24 (DEB-10516, found on DEB-10445): the decode watch's line names the counts it judged.** On the Stue TV (`.debug`
`9bc41ea4a`, sound on the Stue speaker, the generated 2 h 15 min A/V-sync clip as a direct play) the server recorded `h264 decode failed at 18k`
and the play went to the ladder 2 min in, with 121 frames dropped of 11 086 rendered over the whole play (1.1 %). While the sound is on a
speaker the picture is released against the speaker's clock (FR-5), so a step in that clock drops the frames it leaves behind, and
`onDroppedVideoFrames` counts those like a decoder's drops. The watch's rule (`specs/requirements/a-play-stops-at-most-once-at-its-start.md`, DEB-2205 FR-3:
dropped above 2 % of rendered over 10 s) is about 5 frames in a 24 fps window. Whether that play's signal was the decoder or the clock's
step was not kept: the client's line named only the signal. This is a logging change and nothing else; **the rule's thresholds and what the
server records are unchanged**.
- **Logging (FR-13).** The player's `[player] DEB-2205 FR-3: the direct play's decode failed (dropped_frames) at <position>ms` line now also
  names the last judged window (`[last window: <dropped> dropped of <rendered> rendered over <ms> ms]`, left out for the frozen-picture
  signal when no window has been judged yet) and the play's totals (`<n> dropped of <m> rendered in all`).
- **Still to read, on a device (DEB-10516).** The same clip on the BRAVIA twice, sound on the TV and sound on the speaker, 10 min each:
  the totals from `playback_qoe`, and on the speaker the `dropped` of each minute's `SOUND: sync` line (FR-18). If the speaker's play
  drops frames in bursts at its locks and the TV's does not, the watch must not count them as the decoder's, and this note gets its
  fix; if the two drop alike, the decoder's signal was real and the row closes.

**Amended 2026-12-27 (DEB-10947, found on DEB-10551): the frames the picture drops to reach the speaker's clock are not the decoder's.**
This is the reading the note above asked for, and its fix. On the Stue TV (`.debug` `1.85-36-g9e546d9e4`, sound on the Stue speaker, the
generated 2 h 15 min clip as a direct play) pausing 5 s and playing 14 s moved the film to the 720p ladder at the third pause, and on a
second play at the fourth: `decode failed (dropped_frames) … [last window: 32 dropped of 250 rendered over 10028 ms]`, with nothing
stalled. Every `SOUND: sync … (re-lock)` line named about 30 dropped frames and the one-minute lines none. The same clip with the sound on
the TV, ten pauses: `dropped_frames` 0 of 4 942.
- **What happens.** The speaker's clock does not wait for the picture. Whenever the picture waits while its sound is on a speaker — for the
  lock at a start of the sound, after a play, a seek or a re-lock (FR-6, FR-7), or for its own buffer — the clock is ahead of it by the
  wait's length when it starts again, and the renderer drops the frames in between: about 30 after a play, which is a 1.3 s lock at
  24 fps. Those frames say nothing about the decoder.
- **Why it fired at a pause, and not at every one.** Media3 tells the app of dropped frames in one piece: when 50 have gathered, or when
  the renderer stops (a pause, a wait). So the frames one lock dropped reached the count at the *next* pause, 32 at once, and the watch
  judged them whenever its look fell between that and the pause reaching it. That is the position in the line, 17 ms before the pause.
- **The rule.** While the sound is on a speaker, the frames dropped from the moment the picture starts again after a wait until **3 s**
  later are the clock's. They are read live from the decoder's own counters around those 3 s and counted apart (DEB-10953: the decode
  watch's count is the decoder's live counter less them, so there is no notification to take them off). They are not in the decode watch's count (DEB-2205 FR-3 a), not in the QoE report's
  `dropped_frames`, and so not in the server's lift rule (under 0.1 % dropped). The watch's 10 s window starts again when the 3 s are
  over. A decoder that still drops after them is judged as before, and so is a frozen picture (FR-3 b). With the sound on the TV nothing
  changes: no frame is ever the clock's there.
- **Logging (FR-13).** `SOUND: the picture dropped <n> frames reaching the speaker's clock` once for each start of the picture that
  dropped any. The decode watch's line adds `(<n> more reaching the speaker's clock, not counted)` when there were any. FR-18's
  `SOUND: sync` lines go on counting every dropped frame, the clock's too.
- **CI.** `SpeakerClockDropsTest` (`:ravilo-ui:testDebugUnitTest`): the pause-and-play pattern above replayed against the real watch,
  with the frames arriving at the pause as Media3 sends them, signals without the rule and does not with it; a lock's frames and a
  decoder's later ones are told apart; a wait inside the 3 s; a decoder that goes on dropping after them is still caught; the sound on
  the TV counts everything; a new decoder starts the count again. DEB-10953 (DEB-2205 FR-3 a): the same tests read the live counter —
  a frame every 10 s for 10 minutes and five frames then a pause do not signal (they did on Media3's notified sum), a burst of six
  inside 10 s signals within the window (it was never seen before the pause). `DirectPlayHandoverTest`
  (`:ravilo-ui:desktopTest`): the window does not run while the picture is reaching the clock.
- **What CI cannot prove.** That a real TV's drops after a lock all fall inside the 3 s, and that Media3 on the device sends them as
  read in its source (1.8.0). QA reads both from the log: DEB-10551's steps 1 and 2 again, and a film that is not the generated clip.

**Amended 2026-12-24 (DEB-10543, QA DEB-10515): a hold for the speaker's clock is never the path's stall.** On the Soveværelse TV
(`.debug` `1.85-24-gb87900277`, sound on the Stue speaker, a direct play) every pause and play wrote a `stalls_json` entry
`cause: buffer_empty` of 1.2–1.4 s at the paused position with about 50 s buffered ahead, 19 in a row. The second one within a minute moved
the play to the ladder (`recovery: direct play stalled (2 counting) with 72 s buffered → the ladder 720p@219k hevc (DEB-2205 FR-4)
[stall_to_ladder]`) and `playback_qoe` read `encoder=ours` from there. The hold itself is FR-6's: play re-locks as a start does, and the TV
shows its buffering state until the lock. The player's stall counter took that state for a buffer run dry, and the rule of
`specs/requirements/a-play-stops-at-most-once-at-its-start.md` (DEB-2205 FR-1: two stalls within 60 s count) read the entries as the path's.
FR-6 and FR-7 say that the picture holds; neither said what the hold is counted as:
- **The wait for a lock the viewer asked for is that action's start, not a stop (FR-6).** A play after a pause, and a start or re-start of
  the sound on a speaker (the choice, another speaker, a track pick, *Try again*, a room leaving), hold the picture until the lock. That
  wait writes no `stalls_json` entry and counts in neither `rebuffer_count` nor `rebuffer_ms`. The report's `waits` counts it under
  `speaker_lock`; a wait that already has a name (`start`, `seek`, `track_switch`, `recovery`) keeps it.
- **A hold nobody asked for is a stop, and it is the speaker's (FR-7).** The speaker reported BUFFERING, or the lock was lost while the film
  played (the speaker's position jumped, or its answers stopped). The viewer saw the picture stand, so it leaves a `stalls_json` entry with
  the position, the length and the buffer ahead like any other, under a cause of its own, **`speaker`**. It counts in `rebuffer_count` /
  `rebuffer_ms`, so the admin's badge fires and the report is posted at once.
- **Neither is ever the path's.** A wait that begins while the picture waits for the speaker's clock never moves a direct play to the ladder
  (DEB-2205 FR-4), never lowers what the device's stream record says the path can carry, and never arms the in-place cap (DEB-2205 FR-5.1).
  A buffer that does run dry while the sound is on a speaker (the lock held, the speaker playing) is `buffer_empty` as before, with
  everything that follows from it.
- **What QA reads.** After three pauses and plays on a direct play: `waits` holds `speaker_lock: 3`, `stalls_json` has no entry at the
  paused positions, there is no `recovery: direct play stalled` line and `playback_qoe` still reads `encoder=direct`.

**Amended 2026-12-24 (DEB-10590, QA DEB-10547): a speaker does not play under the film's pause.** On the Soveværelse TV (`.debug`
`1.85-31-gc8efedc66`, sound on the Stue speaker, the generated 2 h 15 min A/V-sync clip) a sound started under a pause played by itself in
5 of 11 starts: `SOUND: PLAYING on Stue … 825–3157 ms after launch` with the film paused, and nothing paused it again. The speaker played on
for the length of the pause, and at the viewer's play the picture locked onto it: in one start the film went from 13:06 to 13:50 in one step
(`dropped 1101`). The amendment of DEB-10445 above already says that the speaker loads paused at the film's place. Two things were missing
under it:
- **What the TV asks of the speaker leaves in the order it was asked (FR-4, FR-6).** The TV sends the LOAD and then its `pause`. The LOAD
  was queued from a job of its own and the `pause` by the call itself, so the `pause` could leave first and be lost to the LOAD, which then
  played, as a LOAD does. Every frame of a session (the LOAD, the media and volume requests, the sync messages) is now queued by the call
  that asks for it. This restores the text above and changes no promise.
- **A speaker that plays under the pause is paused again and put back (FR-6, new).** While the film is paused, a speaker that has reported
  PLAYING for 500 ms is sent `pause` and a `seek` to the film's place (the held position plus the delay, FR-5), and again every 500 ms for as
  long as it says PLAYING. The 500 ms are counted on the TV's clock from the speaker's first PLAYING report, and never from before the TV's
  last `pause` to it; a report's time is its `rx` once the clocks are matched (FR-5) and its arrival until then. A shorter PLAYING is left
  alone: reports made before the pause reached the speaker are still on their way, and a LOAD may play for a moment before its pause takes.
  The picture does not move, and it does not matter what started the speaker: the LOAD, another sender or a hand on the speaker. Play starts
  both, as before.
- **Logging (FR-13).** `SOUND: Stue plays under the pause, at <position> ms; paused again and put back at <place> ms`, once per ask. The
  `PLAYING on Stue … after launch` line is still written when a paused start plays.
- **Not measured.** The order of the two frames was read in the code, not captured on the wire. The 6 starts that stayed paused say that a
  `pause` that follows the LOAD is kept by the receiver. If a retest shows the `plays under the pause` line after a start, the LOAD's own
  play is the cause, and the next step is a LOAD that does not play (the receiver starts every sound-for-a-TV LOAD playing, FR-4). That is a
  receiver change and is not made here.
- **What QA reads.** Eight starts under a pause, with waits of 15–60 s: no `PLAYING on Stue … after launch` before the play, no `plays under
  the pause` line, and a second after the play the film's time is within 1 s of its time at the pause.

### FR-9 — The delay sets itself; the viewer can still fine-tune it

Not an owner question. The owner, 2026-12-14 08:41Z, on DEB-8494: *"You should just pick the one that works the best
and gives the best experience. Welcome to mix…"*

The pick is a mix, in layers. Each layer ships only if proof leg A shows it is needed and that it works.
- **Layer 1, a measured default per speaker model.** Each model (the TXT `md`) gets a default delay.
  - QA measures it once on device (leg A), against the TV's **own** speakers, which the TV already lip-syncs to its
    picture.
  - The values ship in a table in the app. A model not in the table uses the table's median.
  - Nobody at home calibrates anything.
- **Layer 2, the TV's picture processing, followed automatically.** At each start the TV reads the output latency of
  its own sound path: the figure Media3 already uses to lip-sync the TV's built-in speakers (`AudioTrack` timestamps).
  It applies the change from the value recorded beside layer 1's measurement.
  - Leg A tests whether that figure follows the picture mode on the BRAVIA (Standard against Game).
  - **If it does, it ships**, and a picture-mode change needs no fine-tune.
  - **If it doesn't**, it is left out, and Game/Cinema is the fine-tune's job.
- **Layer 3, a one-time sound check with the phone, only if layers 1 and 2 aren't enough.** It is built in this
  phase, as its own slice, if leg A shows either of these:
  - a model whose delay doesn't repeat within ±15 ms between plays;
  - a picture-mode difference over 20 ms that layer 2 doesn't follow.

  The check plays a click on the TV and on the speaker; Ravilo on a phone in the room hears both, and the TV stores
  the gap per speaker. Its spec and its design come then. Otherwise it is not built.
  *Withdrawn 2026-12-21 (DEB-9810): no microphone. FR-16 and FR-17 replace layers 1 and 3.*
- **Always: Audio delay.** The Speakers panel has an **Audio delay** row, from −300 to +300 ms in 10 ms steps, ◀▶ on
  the D-pad. It is kept on this TV per speaker (Cast device id), or per set of rooms for a group. It sits on top of
  the automatic value, and shows *+0 ms* when untouched. On this row, **OK does nothing**: the panel's standing OK
  is mute, and a mute fired from the delay row would surprise. Its hint is `sound.keys_delay`.
- **Who decides:** Bárður decides which layers ship, from leg A's numbers. The decision is written here, dated.

### FR-10 — A second speaker, only through an Android phone gateway

*(Owner, 2026-12-14, Decisions tab: any household Android phone with Ravilo open, as music mode.)* When the sound plays on a speaker, the panel's last row is R371's *Add a speaker…*. It
works as music mode does: one press adds one room, with no confirm, and the panel stays open.
- **Through the gateway:** the TV sends `add_room` on **its own session**. The server relays it to a `group_control`
  Android app on the household network (R371 owner decision 1's road), naming the speaker as `place_cast_device_id`.
  That app joins the running receiver without mirroring it (`MusicCast.relaying`) and selects the room. Cast builds the
  dynamic group and the receiver moves onto it alive (R355).
- **The server's music-only guard** (`SessionCommands.kt:247`, `roomOps`) also admits a film or episode session whose
  sound is on a speaker (FR-11).
- **The TV follows the move.** It finds where the receiver now runs (the group's `_googlecast._tcp` record on the
  leader; the TV's discovery reads groups for this purpose only) and reconnects the sync channel. It keeps the last
  lock meanwhile (FR-5), then re-locks without a pause. The sound must not stop on the speaker that was already playing.
- **No gateway:** with no gateway online, the row is shown disabled with the shipped `group.needs_phone`, and one speaker stays the
  whole feature.
- **Removing and naming:** removing a room, *{room} left*, and the place line (*Stue + Gæsteværelse*, *Stue + 2*) are
  R371's. Removing the **first** room is R371's move: here a re-start of the sound on the remaining speaker (FR-6).
- **A group's delay:** stored per set of rooms (FR-9). The default is the leader model's plus a group offset that the
  on-device proof (leg D) measures.

### FR-11 — The session says where its sound is

The TV's session report gains an optional `sound` object: `{cast_device_id, name}` of the speaker (or the group's
leader), absent on *This TV*. The server keeps it on the session and shows it in `SessionView` as an optional field.
- A group's rooms come from the gateway's members report, as R371's do.
- Other apps' session lists may show *{TV} · sound on {speaker}*. An old app ignores the field.
- A speaker named in a live session's `sound` is **busy** for R370's *Play on…* lists (another person's music doesn't
  silently take it), and its busy reason is the TV's session.
- `target.kind` stays `app` for the TV, and `kind` stays `film`/`episode`. No enum value is added.

### FR-12 — Only where both ends can

The server announces a capability, `speaker_sound`, in the place where apps already read server features. It does so
only when it serves FR-3's route and its bundled receiver has FR-4. The TV shows no speaker rows without it.

A receiver that does not answer `ping` within 3 s of the LOAD is treated as old. The TV then uses *This TV* (FR-2's
fallback) and logs why.

### FR-13 — Logging

Every step is logged under `RaviloSessions` with the prefix `SOUND:`:
- launch, LOAD, PLAYING, lock (offset, rate, RTT p50/p95);
- re-lock, stall, drop and the reason, delay used, group move.

These are the lines QA reads. Nothing user-identifying beyond the device names is logged.

### FR-14 — Strings × en · da · fo (drafts; the design round may reword)

| Key | en | da | fo |
|---|---|---|---|
| `sound.this_tv` | This TV | Dette TV | Hetta sjónvarpið |
| `sound.on_speaker` | Sound on {speaker} | Lyd på {speaker} | Ljóð á {speaker} |
| `sound.speaker_unavailable` | {speaker} isn't available — sound is on the TV | {speaker} er ikke tilgængelig — lyden er på TV'et | {speaker} er ikki tøkur — ljóðið er á sjónvarpinum |
| `sound.speaker_dropped` | {speaker} stopped playing | {speaker} stoppede med at spille | {speaker} steðgaði at spæla |
| `sound.play_on_tv` | Play on the TV | Afspil på TV'et | Spæl á sjónvarpinum |
| `sound.try_again` | Try {speaker} again | Prøv {speaker} igen | Royn {speaker} aftur |
| `sound.delay` | Audio delay | Lydforsinkelse | Ljóðseinking |
| `sound.plays_on` | Sound plays on | Lyden spiller på | Ljóðið spælir á |
| `sound.speakers_found` | {n} speakers found | {n} højttalere fundet | {n} hátalarar funnir |
| `sound.keys_pick` | Up and down: speakers · OK: choose · Back: close | Op og ned: højttalere · OK: vælg · Tilbage: luk | Upp og niður: hátalarar · OK: vel · Aftur: lat aftur |
| `sound.keys_delay` | Left and right: 10 ms at a time · Up and down: rows · Back: close | Venstre og højre: 10 ms ad gangen · Op og ned: rækker · Tilbage: luk | Vinstru og høgru: 10 ms í senn · Upp og niður: rað · Aftur: lat aftur |

**Reused, never minted again** (the round found them shipped, translated):
- `cast.connecting` (*Connecting to {device}…*);
- `group.needs_phone` (*Adding a speaker needs Ravilo open on an Android phone nearby*);
- `cast.busy_with`, `group.add_speaker`, `group.left`, `cast.volume`, `tv.speakers`, `tv.speakers_keys`.

## Non-goals

- A cast button, a *Play on…* sheet or moving the **picture** anywhere from the TV (R360's amendment stands).
- Surround sound on speakers, and live channels or radio.
- Speaker groups made in Google Home, and adding a room from the TV without a phone.
- A phone-microphone sound check (withdrawn 2026-12-21, DEB-9810).
- The Samsung TV app (no Cast discovery in its player).

## Open questions for the owner (on the Decisions tab)

1. **How long (FR-2):** answered 2026-12-14: **choose each film**, not the lean (remember it on this TV). Written into
   FR-2. *Where* is the design round's pick (DEB-8495).
2. **The gateway (FR-10):** answered 2026-12-14: **any household member's Android 11+ phone with Ravilo open** while
   the room is added (the lean).
3. **A drop (FR-7):** answered 2026-12-14 — **pause and ask** (*Play on the TV* or *Try {speaker} again*), not the lean
   (go on without pausing). Written into FR-7.
4. **Calibration (FR-9):** withdrawn 2026-12-14. The owner said it is ours to pick; FR-9 has the pick.

All four are settled. The layout, picked on DEB-8495's pictures on 2026-12-14, is **B** (FR-1).

## Tests (CI)

- **The clock estimator** (`:ravilo-castv2:jvmTest` or `:shared:desktopTest`, common code), on synthetic
  ping/pos series:
  - the min-RTT offset filter recovers a known offset within 1 ms under ±4 ms RTT noise;
  - the fit recovers a known 40 ppm drift;
  - a lock is never taken from LOAD, only after PLAYING plus N samples;
  - a 30 s ping gap holds the last lock;
  - a position jump (seek, move to a group) re-locks.
- **The sync messages** (same job): every shape round-trips. A `pos` with no `rx` is refused. A LOAD without the
  sound-for-a-TV mark leaves the channel inert.
- **The TV player** (`:ravilo-player:testDebugUnitTest`):
  - the remote clock drives video frame release (a fake clock moves, frames follow);
  - audio is off while the sound is on a speaker and back on at a drop, at the same position.
- **The volume keys** (`:ravilo-ui:testDebugUnitTest`): with the sound on a speaker, volume up/down/mute reach the
  speaker's volume command and are consumed. On *This TV* they pass through untouched.
  - *2026-12-24 (DEB-10446):* a key steps from the level the speaker reports now, not from the one the TV last asked for (35 %, then 5 % set
    elsewhere, one up is 10 %); a held key counts every step while the answers are on their way; the mute key flips the speaker's own flag; a
    change made elsewhere reaches the panel's *Volume* row and raises no readout.
- **The 8 s under a pause** (`:ravilo-ui:testDebugUnitTest`, *2026-12-24, DEB-10541*): a sound started paused and played 15 s, 30 s and
  60 s later locks and is not given up on; a pause made before the first lock is the same; after the play a speaker with no PLAYING in
  8 s, or PLAYING and no lock in 12 s, is unavailable, and a PLAYING from before the pause does not stand in for one.
- **The speaker's level before the lock** (`:ravilo-ui:testDebugUnitTest`, *2026-12-24, DEB-10544*): a sound started paused, with no lock, and a level
  set elsewhere 30 s into the pause is logged once as `changed elsewhere` and reaches the host once; the same for a sound paused after its lock; a
  link with no level reports nothing.
- **The speaker under a pause** (*2026-12-24, DEB-10590*):
  - `:ravilo-castv2:jvmTest`: a sync frame asked for after a LOAD leaves after it, and requests leave in the order they were asked for;
  - `:ravilo-ui:testDebugUnitTest`: a speaker that plays on under a paused start is paused again and put back at the film's place plus the
    delay, and the play locks there; a moment of PLAYING, and reports made before the pause, are left alone; a speaker started elsewhere 30 s
    into a pause is held at the pause's place, again for as long as it plays.
- **The panel model** (`:ravilo-ui:desktopTest`, pure functions as `tvSpeakersKey` is):
  - the *Sound plays on* row shows in the audio list when a usable speaker exists and the capability is present,
    and not otherwise; the Speakers button shows only while the sound is on a speaker;
  - the rows and the busy rule;
  - *Add a speaker…* is disabled with `group.needs_phone`;
  - OK on the delay row does nothing, and the hint follows the focused row;
  - the delay row's steps and limits;
  - FR-2: a new title starts on *This TV*, the next episode in a sitting keeps the speaker, and the 8 s fallback.
- **The backend** (`:linuxX64Test`):
  - FR-3's route answers for a held stream id and refuses an unknown one;
  - its ffmpeg plan is AAC stereo 48 kHz with the R382 track mapping;
  - its playlist's times start at the film's 0;
  - `add_room` is offered and relayed for a film session with `sound`, and still refused for one without;
  - `sound` round-trips;
  - the capability is announced;
  - `WireCompatTest` stays green.
- **Not automatable (constitution: Chromecast on hardware, real-device playback):** real sync, real delay, the group
  move, the volume keys on the BRAVIA. These are the on-device proof below.

## On-device proof (QA)

**Devices:** `stue-tv` and `stue-speaker`, plus `gaestevaerelse-speaker` and an Android 11+ phone (`pixel-7` or
`pixel-9`) for legs D–E. All are claimed together on the device board.
- The QA lab can't stand in: it has no real speaker, and Play-services casting is refused there.
- **Prerequisite:** a prod backend that carries FR-3, FR-4 and FR-12. The receiver ships with it.
- **Test material:** a generated A/V-sync clip (a flash and a click on the same frame, every 2 s). It is never a
  library title. Where it lives is Turið's call with Munin (media-safety rules).

*Legs A–C are replaced by* On-device proof, without hands *(amendment 2026-12-21, DEB-9810).*

- **A. Delay per model:** 10 starts on each speaker model in the house, measured with the phone's microphone against the
  TV's own speakers (the harness's click/xcorr method). Each model's delay must **repeat within ±15 ms**. The median
  becomes FR-9's layer 1 default.
  - Repeat 5 of the starts in the BRAVIA's Game picture mode, and log the TV's own reported audio output latency in
    both modes. This tells whether FR-9's layer 2 follows the picture mode.
  - The numbers decide whether layer 3 is built (FR-9).
- **B. One speaker, in sync:** after A's defaults, the clip plays with sound on Stue for 10 min and is filmed at 240 fps.
  - the error is within ±20 ms for 95 % of the flashes;
  - pause/resume ×3, seek ×3 and an audio-track change ×1 each re-lock within 3 s;
  - nothing is heard out of sync during a re-lock.
- **C. Long play and failure:** 2 hours of play. The error at the end is within ±20 ms. Then the speaker is unplugged:
  within 10 s the film pauses and asks (FR-7). *Play on the TV* plays on from that place with the TV's sound, and
  *Try Stue again* re-starts on the speaker once it is back.
  - **FR-8, a must-pass:**
    - with the chrome hidden and then shown, the remote's volume up, down and mute move and mute **the speaker**,
      with one level readout on screen, never two;
    - the TV's own volume is where it was before the sound went to the speaker once the sound is back on the TV (parked in the middle meanwhile, 2026-12-22 amendment);
    - the D-pad road (Speakers → *Volume*, ◀▶, OK) does the same;
    - *2026-12-24 (DEB-10446):* with the speaker set to 5 % from a second sender, one volume up leaves the speaker at 10 % and the readout
      says 10 %, not the TV's earlier level plus 5;
    - play/pause and seek from the remote act on both.
- **D. Gateway:** with the phone's Ravilo open, *Add a speaker…* adds Gæsteværelse from the TV.
  - the sound on Stue does not stop;
  - the TV re-locks;
  - Gæsteværelse plays in sync with Stue as Cast keeps it;
  - the group offset is measured (FR-10).
  Then the phone is locked and put away for 10 min, and the group keeps playing. Finally Gæsteværelse is removed, and
  then Stue.
- **E. No gateway:** with no phone open, *Add a speaker…* is disabled with its reason, and one speaker still works.

## Slice 3 as built (2026-12-14, DEB-8498)

What the TV engine settled where the spec left it to the engineer. Nothing here changes what a requirement promises.

- **The remote clock (FR-5).** `:ravilo-player`'s `RemoteClockRenderer` is a track-less renderer that is the player's media clock only while the
  sound is on a speaker (`RemoteClockPort.active`, read when the renderers are enabled, so a change of place is a `stop()` + `prepare()` — a
  start, as FR-6 has it). It is **not ready** until the speaker has a position, which is how the player stays in its normal buffering state
  until the lock, and it reports **ended** once the speaker has finished, so the film's own clock plays out the last frames the sound is
  shorter than. The speaker's position is the film's; ExoPlayer's is the period's, so the window's offset into its first period is added.
- **Held, not buffering, while paused or asked (FR-6, FR-7).** A pause, and the drop question, hold the position the picture is at, so the
  player is ready behind them; a play, a seek and a start take the lock again (`CastSyncClock.relock()`, offset kept).
- **The delay (FR-5, FR-9).** The picture is shown at *the speaker's reported position − the delay*: a speaker that outputs late makes the picture
  wait. The debug switch sets it; slice 4's row and slice 6's table feed the same value.
- **Drop and fallback (FR-2, FR-7, FR-12).** A stall is BUFFERING from the receiver; over 10 s it is a drop. Also a drop: the connection
  closing, the app ending or being replaced, and no pong for 30 s. A receiver with no pong 3 s after the LOAD, no PLAYING 8 s after the start (11 s
  to the lock) or no launch is *unavailable*: the film plays on with the TV's own sound, logged (FR-13). Slice 4 draws the 5 s notice. *Try again* that fails
  asks the question again.
- **The question (FR-7).** A plain dialog (`SpeakerDropDialog`) with the shipped-to-be strings `sound.speaker_dropped`, `sound.play_on_tv`
  (focused) and `sound.try_again` (the first three of FR-14, in `i18n/*.json`); slice 4 replaces the picture, not the choices.
- **The sound keys (FR-8).** Two roads, both on: the player's media session wraps the player in a **remote playback** (volume 0–100, set,
  adjust and mute commands) while the sound is on a speaker, so Android hands the volume keys to the app; and the player screen consumes
  `VolumeUp/Down/Mute` itself while it holds the sound (`TvSpeakerSound.Controls.volumeKey`). One key press is 5 %, a held key repeats, mute is
  the speaker's own flag. On *This TV* neither road exists: the session is the player's own and the keys pass through. **No readout is drawn
  here**: whether the BRAVIA draws its own overlay for a remote session is QA leg C's to find out, and the app's own readout (the round's
  state 7) is slice 4's.
  **Amended 2026-12-21 (DEB-9805, QA DEB-8501 leg C):** on a TV the window manager takes the volume keys before any app (a TV's keys
  never reach the foreground window), so the player's own key handler is a second road only where the keys do arrive; on the BRAVIA the
  media session is the only road, and it did not work: media3 hands the OS a volume provider only when the session's player *reports* a
  change of device info, and a session built already remote never does. The session's player is now always built local and told the change
  once the session listens (`SpeakerVolumePlayer.sync`), so a session rebuilt mid-sitting (engine rebuild, activation toggle) routes the
  keys to the speaker too, and the level the OS shows follows the speaker's (`onDeviceVolumeChanged`). FR-8's promise is unchanged.
- **The sitting (FR-2, FR-6).** The speaker is the sitting's: the film ending stops the receiver, the next episode in the same player is a start on
  the same speaker, and leaving the player or the app going off screen ends the sitting.
- **The debug switch.** Debug builds only: `adb shell am broadcast -a dev.jellystructure.ravilo.DEBUG_SOUND_SPEAKER --es speaker "<name>" --ei delay_ms 0`
  (no `speaker`, or `tv`, puts the sound back on the TV). The name is matched against the speakers the TV's own discovery has found.

## Slice 4 as built (2026-12-15, DEB-8499)

What the TV's panel settled where the spec left it to the engineer. Nothing here changes what a requirement promises.

- **The row and the level (FR-1).** `TrackPicker` takes a `SoundPickerUi`; the *Sound plays on* row is one past the audio list's last language
  (`pickerIdx == pickerGroups.size`), and OK opens a second level of *This TV* and the speakers. Choosing closes the picker, as an audio track does:
  the Speakers button appearing (or going) is the answer. The keys are `soundChoiceKey`, and the rows, the busy rule and the focus after a speaker
  is found are `TvSoundChoice.kt`'s pure functions.
- **Where the speakers come from.** The TV's own discovery (`AndroidCastDiscovery.reachable`: our receiver can run there, never a group), kind
  `speaker`. A speaker is *busy* with the app another sender left running on it (the record's `rs`); our receiver's name and Ravilo are not busy.
  The capability is `/api/health`'s `features` (`TvApiClient.serverFeatures()`), read once the config has answered; without `speaker_sound` the TV
  shows no row.
- **The Speakers button and its panel (FR-1, FR-9).** The button shows while the sound is on a speaker (or for R372's music group) and reads
  *Speakers · {place}*. For a film's sound the panel is its own (`FilmSoundPanel`): *Volume* goes through the engine (the road the remote's volume
  keys use, FR-8), *Audio delay* is `soundDelayStep`'s ±300 ms in 10 ms (OK does nothing there), and *Add a speaker…* is disabled with
  `group.needs_phone` until slice 5 supplies a gateway. The delay is kept per speaker, in this TV's own preferences (`ravilo_sound`, the Cast device
  id), and goes to the picture's clock at once.
- **FR-2.** Nothing is stored for the speaker: the host belongs to one player screen, so a new title opens on *This TV*, and the next episode that
  loads into the same player keeps it. A speaker that cannot start (the engine's 8 s, no receiver, no sound stream) puts the film on the TV and shows
  `sound.speaker_unavailable` for 5 s (`SpeakerSoundLine`, frame `shared-09`, whose *5 s* is drawn as the design draws it).
- **FR-7.** `SpeakerDropDialog` is frame `shared-08-drop`. Back lands on the paused chrome with focus on *Audio & Subs* (`b-08b`).
- **FR-11.** The report loop adds `sound` (`SessionSound`) to the tracks report; null is *This TV*, and the server's snapshot rule clears it.
- **FR-12.** `BUNDLED_RECEIVER_ANSWERS_SOUND_SYNC` is now `true`: slice 2 shipped the receiver's half, and this slice is the first thing that reads
  the capability. A prod backend carrying this commit announces `speaker_sound`, and a TV carrying it offers speakers.
- **Not in this slice.** The volume readout of frame `shared-07` (whether the BRAVIA draws its own overlay is QA leg C's to find), the group's place
  line and *Add a speaker…* working (slice 5), and the measured delay table (slice 6).

## Slice 5 as built (2026-12-15, DEB-8500)

What the gateway slice settled where FR-10 left it to the engineer. One wire addition, all of it optional; nothing a shipped client reads is removed or retyped.

- **The wire (FR-10, R371).** `SessionMembersReport` gains an optional `session_id`. A film's sound has no item a phone can name (the receiver's status carries the
  sound stream, not the film), so a gateway answers a room op **by session** — `item_id` is sent as `""` — and the server takes the report only from the app it
  relayed that session's last room op to (`PlaybackSessions.noteRoomRelay`), or the session's own target. A report that names a session by id from any other app is
  ignored. An older app sends no `session_id` and is matched by item as before. The relay is **any** app on the network that declared `group_control` and sees the
  speaker (the owner's answer to question 2), whoever's phone it is: the match never looks at the phone's person.
- **The TV's panel (FR-10, FR-1).** `FilmSoundPanel` opens the TV's own session (`filmSoundSession`: `here`, a film or an episode, `sound` set) as a remote does and
  reads its detail: *Add a speaker…* is enabled exactly when `add_room` is among the session's ops (the server offers it only with a gateway, FR-10), else it is
  disabled with `group.needs_phone`. OK on it opens the speakers the TV found that are not in the group already (narrowed to `addable`, the speakers the gateway can
  group); OK on one sends `add_room` on **the TV's own session** — one press, one room, no confirm, the panel stays open. With two rooms or more the panel shows one
  row per room between *Volume* and *Audio delay*: ◀▶ move a room's level by 5, OK mutes it, both through the server to the gateway (R371's `set_volume`/`set_mute`
  with the room's `cast_device_id`). *Volume* stays the engine's and moves the group (the group's transport takes `SET_VOLUME`). The header is R371's place line
  (*Stue + Gæsteværelse*, *Stue + 2*) and *{room} left* shows for 5 s.
- **Other remotes (R371).** A phone's or the web's remote of the TV's film shows the same rooms and *Add a speaker…* (`isFilmSoundSession`). Removing a room there is
  always `remove_room`: for a film's sound the first room is **not** *Move to…* (that would move the film) and the last is not *stop* (a group of one has no rows).
- **The phone as a gateway (FR-10).** It joins the receiver without mirroring (`MusicCast.relaying`), selects the room through `MediaRouter2`, and reports the
  members. It sets `gatewaySessionId` while it does, which (1) keeps R371's *rejoin after a drop* off — that path puts the phone's own music on the speaker again
  when nothing plays after the join, and a film's sound is not music — and (2) lets the 3 s members poll run for it, so a room that leaves on its own is reported.
  The link releases with the receiver (`gatewaySessionId` clears when the link goes). No music bar, no hand-back: `MusicCast.linked` stays false while `relaying`.
- **The TV follows (FR-10, FR-5, FR-6).** Rooms come from the session (`TvSpeakerSound.rooms`). A change of the set, or the panel's own `add_room`/`remove_room`
  (`Chooser.roomOpSent`), opens a 30 s window (`SoundTiming.moveWindowMs`): a link that closes inside it is **not a drop** but `SoundEvent.Moved`. The host finds where the
  receiver runs — with a group of two or more, the group's `_googlecast._tcp` record **on the leader's address** (`AndroidCastDiscovery.groupOn`, the one reader of
  groups; `castReachableOf` still drops them), up to 12 s; with the group gone, the speaker's own record — and the engine **joins** the receiver there (`follow`: launch-or-join,
  never a LOAD) with its clock kept: the lock is held up to FR-5's 30 s and the next reports re-lock it, with no pause of the picture. No record in time, or a
  receiver that does not answer the join in 15 s, is FR-7's drop and question. A link that closes with no move expected is a drop, as before.
- **Removing the first room (FR-6).** When the speaker the sound was on is no longer among the rooms, the receiver went with it: the sound is **re-started** (a LOAD, FR-6)
  on the first room that remains. Choosing another speaker in Audio & Subs now also stops the first one and no longer reuses its link (found while building this).
- **The group's delay (FR-9, FR-10).** Kept under the set of rooms (`delayKeyFor`: the Cast ids sorted, so the same rooms in any order are one set) in the TV's
  preferences, and the speaker's own key again once the group is gone. The default for a new set is 0 until slice 6's table; the leader-model-plus-group-offset
  default is that slice's, from leg D.
- **Where CI stops.** The group move itself — the receiver staying alive across Cast's regrouping, the leader's link closing (or not), the group's record appearing on the
  leader and its port, and the lock surviving — can only be seen on the speakers and a phone. It is QA legs D and E; the TV logs every step under `SOUND:`.
  An add made from **another** remote that closes the receiver's link before the members report lands falls to FR-7's question, whose *Try again* re-starts the sound
  on the group's leader; whether that ever happens is leg E's to find.

## Amendment 2026-12-21 (DEB-9810): in sync without a microphone

> Owner, DEB-9810, 2026-12-21: *"Instead of using a microphone. Let's try to invent some good algorithm/setup that will
> make this feature perfect."*

This replaces the phone microphone in FR-9 (layer 3 and leg A's measurement) and the hands in legs A–C. Nothing else
in FR-1 to FR-14 changes. Slices 7 (DEB-9813) and 8 (DEB-9814) build it. Slice 6 (DEB-8504) keeps the table and the
layer 2 decision.

**Where the error comes from.** For a frame and its sound, the sound's lateness at the viewer is
`R − delay − P`, where:
- **R** is how long after the speaker's reported `pos` the sound leaves the speaker.
- **delay** is FR-9's value. The picture is shown at *the speaker's reported position − delay* (slice 3).
- **P** is how long the TV's own picture processing (motion, scaling, the panel) holds a frame after ExoPlayer
  releases it. With the sound on the TV, the TV's own lip-sync hides P. With the sound on a speaker nothing does.
  P depends on the TV model and the picture mode: typically 15–25 ms in Game mode and 50–120 ms outside it.

Everything else is already measured in software: the clock offset and rate (FR-5) and the frame release times.
- **Assumption A: R is about 0 on a Cast speaker.** A Cast receiver's `currentTime` is the sample being played out,
  with the platform's mixer and post-processing delay already counted. Cast's own speaker groups play in sync across
  models only because of this. Slice 7 confirms it in Chromium's `chromecast/media` source and records the file
  under its *as built*.
  **Slice 7, 2026-12-21: the source does not confirm it.** The reported time is the last buffer handed to the mixer,
  with the delay kept beside it. See *Slice 7 as built*; FR-16's formula is not built until that is answered.
- **So the delay that matters is −P.** At today's default of 0, the sound runs **ahead** of the picture by P. Sound
  that comes early is the direction a viewer notices.
  *Withdrawn 2026-12-22 (DEB-9865): it rested on assumption A. See that amendment.*

### FR-15 — The speaker's rate is steady

- The rate in FR-5's fit is exactly 1.0 until there has been 30 s of unbroken PLAYING.
- After that it is fitted over up to 5 min of `pos` reports and clamped to ±200 ppm.
- A report from the first 500 ms after PLAYING, the end of a stall, or a seek is never used for the rate.
- The position offset is still fitted from every report.

Why: DEB-8501's lock on 2026-12-21 logged `rate 1.006587` (6,587 ppm). It was fitted from 1.6 s of reports just
after a stall. Phase 0 measured +0.8 ppm.

### FR-16 — The automatic delay is the TV's picture time, aimed a little late

*Amended 2026-12-22 (DEB-9865): R is measured, never assumed, and the automatic delay is 0 for a speaker whose R
is not known. The table below (−90 ms against 0) no longer holds. See that amendment.*

The automatic delay is `R(model) − P − 20 ms`. The viewer's Audio delay (FR-9) is added on top, unchanged.
- **R(model)** is 0 for every speaker, by assumption A. *Withdrawn 2026-12-22: R(model) comes from FR-19.*
- **P**, in this order:
  1. **Layer 2:** the TV's own output latency for its built-in speakers, read once at each start from a silent
     `AudioTrack`'s `getTimestamp()`. It is used only if leg A′ shows that it follows the picture mode. If it does, P
     is the table's value plus the change from the latency recorded beside that value.
  2. **The table:** one P per TV model (`Build.MODEL`). It is seeded by slice 6 from that model's published
     picture-latency measurements, outside Game mode.
  3. **Otherwise, 70 ms.**
- **20 ms late on purpose.** Viewers notice early sound from about 45 ms, and late sound only from about 125 ms
  (ITU-R BT.1359). Late is also how sound arrives in a room anyway. Aiming 20 ms late keeps the error inside the
  stricter broadcast limit (EBU R37: 40 ms early, 60 ms late) even if P is 40 ms too high or 60 ms too low.
- **Why −90 ms beats 0 when nothing is known** (a TV with P = 70 ms):

  | Default | If assumption A holds | If assumption A is 50 ms off |
  |---|---|---|
  | −90 ms | sound 20 ms late | sound 70 ms late (unnoticed) |
  | 0 ms | sound 70 ms early (noticed) | sound 20 ms early |

  The worst case of −90 ms is one a viewer does not notice. The worst case of 0 is one they do.
- FR-9's layer 1 (*a measured default per speaker model*) is now R(model). It is 0 unless a speaker proves
  otherwise.
- FR-9's layer 3 (*a sound check with the phone*) is withdrawn.

### FR-17 — Viewers' settled fine-tunes teach the default

- A viewer's Audio delay counts after 20 min of play on that speaker with no further change.
- The TV reports it on its session, in one optional field: TV model, speaker model (TXT `md`), the automatic delay
  used, and the fine-tune. No title, room name or device id.
- The server keeps one vote per TV device for each pair of models. Once 3 or more TVs have voted, it serves the
  median as a correction, clamped to ±150 ms, beside `speaker_sound`. The TV adds it to FR-16's value at the next
  start.
- The wire change is additive. An old TV neither sends nor reads it.

*Amended 2026-12-24 (DEB-9814), what the words leave open:*
- **The fine-tune is counted from FR-16's value alone.** A vote's `fine_tune_ms` is the viewer's whole distance from FR-16's
  automatic delay, the correction that start used included (correction + the viewer's Audio delay), and `auto_ms` is FR-16's
  value without it. So the median is where viewers settle from the table's value, and a correction that is already applied is
  never counted twice.
- **"No further change" includes none at all.** A viewer who never touched the row and watched 20 min votes 0: that is the
  vote "R and P were right" (FR-18's last paragraph) is waiting for.
- **Only one speaker votes.** A group's delay is its own (FR-16, leg D); a speaker whose record names no model cannot be
  keyed. Neither sends a vote or asks for a correction.
- **"Beside `speaker_sound`" is the sound stream's answer.** The correction rides `POST /api/tv/sound`, which the TV asks at
  every start of the sound, so *the next start* is the next ask. The request names `tv_model` and `speaker_model`; the answer
  carries `delay_correction_ms`, absent below 3 votes.
- **Votes against another automatic delay are not counted.** If a later build changes FR-16's table, a vote measured from the
  old value no longer applies: only the votes made against the newest vote's `auto_ms` are in the median.

### FR-18 — The TV checks its own sync and says so

FR-13 gains these lines:
- `SOUND: tv audio latency <n> ms` at each start.
- `SOUND: delay auto <n> ms (P <p> ms from <layer 2|table|default>, bias 20, fine-tune <f>)` at each start.
- `SOUND: sync` once a minute and at every lock:
  - the offset, rate and RTT;
  - for the frames released in that minute, the release time against the speaker clock: p50, p95 and max of the
    error, and the frames dropped;
  - the hindsight error: the estimate used at each release, against a fit of the whole minute's reports.

Debug builds also take `DEBUG_SOUND_LINK_DROP --ei seconds N`. It ignores the speaker's sync messages for N s, which
is a silent speaker loss with no hands and no network change.

### On-device proof, without hands

These replace legs A–C. Legs D–E keep their text, except that D's group offset is read in software: the lock's
offset across the move to the group.
- **Nobody is in the room.**
  - Keys go in with `adb shell input keyevent`, which takes the remote's Android input path.
  - The picture mode is changed through the TV's settings the same way.
  - The speaker's level is read over CASTV2 `GET_STATUS` from this host.
- **The clip** is the generated A/V-sync clip, in a 2 h 15 min version kept where DEB-9478 put the clips.
- **A′. Repeatability and the picture mode.**
  - 10 starts on each speaker model in the house. Each lock's hindsight error is within ±5 ms.
  - On the BRAVIA, Standard, Cinema and Game, 3 starts each, logging `tv audio latency`. Bárður decides from these
    numbers whether layer 2 ships, and dates the decision here.
- **B′. In sync.**
  - 10 min of play: 95 % of each minute's released frames are within ±5 ms of the speaker clock, from FR-18's lines.
  - Pause/resume ×3, seek ×3 and an audio-track change ×1 each re-lock within 3 s.
  - No frame is released while unlocked.
- **C′. Long play and loss.**
  - 2 h: the hindsight error is still within ±5 ms, and the rate within ±50 ppm.
  - Loss, two ways. Each brings FR-7's question within its time. *Play on the TV* and *Try again* then work.
    - `DEBUG_SOUND_LINK_DROP` for 40 s (silent loss);
    - this host launching the Default Media Receiver on the speaker (another app takes it).
  - FR-8 as written: before and after each key, the speaker's level from `GET_STATUS` and the TV's own from
    `dumpsys audio`, with one screenshot per readout.
- **What software cannot prove:** P itself, the number of ms the panel adds. FR-16's 20 ms aim and its 100 ms
  margin cover it, the viewer's Audio delay corrects it, and FR-17 learns from those corrections. A one-off
  acoustic recording would settle P exactly. It is not part of this plan.

## Slice 7 as built (2026-12-21, DEB-9813)

What slice 7 found and settled. FR-15 and FR-18 are built. **FR-16's formula is not**: assumption A does not hold in
the source it was to be confirmed in, so the automatic delay is still 0 and the viewer's Audio delay is all there is,
as slices 4 and 5 left it. Neither `SOUND: delay auto` nor a debug switch for it exists yet.

- **Assumption A, as Chromium's source has it.** Read at tag `120.0.6099.0`; the same lines are in `90.0.4430.0`.
  The `chromecast/media/cma` mixer backend has since left Chromium's `main`.
  - A Cast receiver's `currentTime` is the timestamp of the **last buffer handed to the mixer**, not of the sample
    being heard. `chromecast/media/cma/backend/audio_decoder_for_mixer.cc`: `GetCurrentPts()` returns `last_push_pts_`,
    which `OnBufferDecoded()` sets just before `WritePcm()`.
    `chromecast/media/cma/backend/media_pipeline_backend_for_mixer.cc` passes it on unchanged, and
    `chromecast/media/cma/pipeline/media_pipeline_impl.cc` (`UpdateMediaTime()`, every 250 ms) hands it to the
    renderer, where `media/mojo/clients/mojo_renderer.cc` interpolates between two of them. Nothing on that road
    subtracts a delay.
  - The delay assumption A took as counted is kept **beside** the time and never applied to it: `GetRenderingDelay()`
    and `GetTimestampedPts()` in the same file. `chromecast/public/media/media_pipeline_backend.h` calls it *the
    amount of data in the pipeline that have not been rendered yet*.
  - It is not small: the decoder keeps the mixer's input queue filled to `kDefaultInputQueueMs = 200` (playback starts
    at `kDefaultStartThresholdMs = 70`), and the mixer's own output comes after that.
  - **So in this source R is 200 ms or more, not 0.** With a TV whose P is 70 ms and a delay of 0, the sound would
    be about 130 ms *late*, not 70 ms early, and FR-16's −90 ms would make it about 220 ms late: past what a viewer
    lets through. The sign of the default depends on R.
  - What the source cannot say: a speaker's firmware is not this code. The queue's length is a build setting, and
    a vendor backend can report the heard sample instead. One hint agrees with the source: the reports' ±10 ms of
    noise looks like a position that moves one pushed audio buffer at a time. Only a measurement of R settles it.
- **FR-15, the rate (`CastSyncClock`).**
  - The position is the mean of the newest 150 reports (30 s), every one of them, carried at the rate.
  - The rate is exactly 1.0 until a run of PLAYING is 30 s long. After that it is the slope of up to 1,500 reports
    (5 min), without the first 500 ms of the run, clamped to ±200 ppm. A pause, a stall, a seek and a jump each start
    a new run.
  - **The slope is pulled toward 1.0**, with the weight the first minute of reports has. Reports carry ±10 ms of
    noise, and 30 s of them alone give a slope that is ±54 ppm of noise. With the pull it is ±6 ppm then, and by
    3 min the pull is under 5 % of a real drift. A real 50 ppm drift reads 50 ± 5 ppm at 10 min.
  - **What ±10 ms of noise allows.** A lock is taken from 8 reports, so the position at the lock itself is good to
    about ±2 ms (one standard deviation), and it sharpens as reports come. From 30 s on, 99.9 % of the readings in
    the test are within 2 ms and none is beyond 2.5 ms, over 10 min. The slice's own target was ±2 ms throughout;
    no estimator reaches that from 8 noisy reports.
  - **For leg A′:** *each lock's hindsight error within ±5 ms* is 2.5 standard deviations of that. About one lock
    in a hundred misses it with nothing wrong.
- **FR-18, the line.** One line, the same numbers on every TV (never a Danish TV's `1,000012`):

  `SOUND: sync on <speaker> (<when>): offset <ms> ms, rate <r>, RTT p50 <ms> / p95 <ms> ms; frames <n>, error p50
  <±ms> / p95 <ms> / max <ms> ms, dropped <n>, unlocked <n>; hindsight p50 <±ms> / p95 <ms> / max <ms> ms; vsync <ms>
  ms, delay <ms> ms`

  - **When:** `lock` or `re-lock` at each lock, `lock + 10 s` ten seconds after it, then `minute` for each minute of
    locked playing, and `end` when the sound stops or drops with frames not yet told. Each line is of the frames
    since the line before it. The `lock + 10 s` line is what a lock was worth: it is the one leg A′ reads, so 10
    starts take 10 s each and not a minute.
  - **error:** how late a frame is shown against the speaker's clock, the delay taken off; + is a late picture.
    `p50` is the signed median, `p95` and `max` are sizes. A frame is on screen at its release time plus 80 % of a
    refresh period: Media3 snaps a frame to a refresh and hands it over that much before
    (`VideoFrameReleaseHelper.VSYNC_OFFSET_PERCENTAGE`). `vsync` is that period, read from the display each second.
  - **hindsight:** the clock's estimate at each frame, against a line through all of that stretch's reports of the
    same unbroken run; + is an estimate that ran ahead. `n/a` when the stretch has under 5 reports of the run.
  - **dropped:** the video decoder's dropped frames since the line before.
  - **unlocked:** frames released with no lock. ExoPlayer shows one still frame at a start and after a seek, so
    **one per start or seek is expected**; leg B′'s *no frame is released while unlocked* is read as *no more than
    that*. Frames after the speaker played to its end are not counted.
  - **For leg B′:** a frame can only be shown on a refresh. On a 60 Hz display a 24 fps film's frames land up to
    ±8.3 ms from their time whatever the clock does, so *95 % within ±5 ms* cannot be met there, and the error's
    spread is the display's. The clock's own part is the hindsight figure and the error's `p50`.
- **`SOUND: tv audio latency <n> ms`** (FR-16's start-time part, `SilentTrackLatency`). At each start of the sound, off
  the application thread: a silent 48 kHz stereo `AudioTrack` plays for up to 1.5 s, and the latency is how far the
  frames the mixer has taken (`playbackHeadPosition`) are ahead of the frame `getTimestamp()` says is being presented,
  the median of up to 21 readings. `unknown` when the output gives no timestamp. Nothing uses the number yet.
- **The debug switch.** Debug builds only:
  `adb shell am broadcast -a dev.jellystructure.ravilo.DEBUG_SOUND_LINK_DROP --ei seconds 40`. The TV ignores every
  sync message from the speaker for that long and logs `SOUND: debug link drop: …`. The lock is held for FR-5's 30 s,
  the picture playing on by it, and then it is FR-7's drop (*no answer for 30 s*). Under 30 s nothing drops and the
  speaker is heard again.
- **Where CI stops.** The frame times come from a real decoder and a real display, and the latency from a real audio
  output: the tests feed the engine frames and a fake latency. What the listener's times and the `AudioTrack` say on
  the BRAVIA is legs A′ and B′'s to read.

## Amendment 2026-12-22 (DEB-9865): the automatic delay waits for a measured R

The decision on slice 7's finding (Claude Top, DEB-9865). **The automatic delay stays 0 until a speaker's R is
measured, and R is measured in software, at the end of a stream.** There is still no microphone (DEB-9810). Slice 9
(DEB-9867) builds the measurement. Slice 6 (DEB-8504) then builds FR-16's delay from its numbers.

**What changes in FR-16**
- Assumption A is withdrawn. R is measured per speaker model and never assumed.
- The automatic delay is `R − P − 20 ms` **only for a speaker whose R is known**. For any other speaker it is 0, as
  today.
- `−(P + 20 ms)` on its own never ships. If a speaker behaves like the source, it moves the sound further from the
  picture: about 220 ms late instead of about 130 ms.
- P, the 20 ms aim and the viewer's Audio delay on top are unchanged.
- FR-18's start line names R: `SOUND: delay auto <n> ms (R <r> ms from <table|unknown>, P <p> ms from <layer
  2|table|default>, bias 20, fine-tune <f>)`. With R unknown it is `SOUND: delay auto 0 ms (R unknown)`.

**Why R can be read without a microphone.** Checked in the source slice 7 read, at the same tag
(`120.0.6099.0`), one file further on: `chromecast/media/cma/backend/mixer/mixer_input_connection.cc`.
- **R has two parts: R = Q + D.**
  - **Q, the queue.** The reported position is the last buffer pushed into the mixer's input queue. The decoder
    keeps that queue full: the mixer answers a push only once the queue is under its limit (`queued_frames_ >=
    max_queued_frames_` holds the next buffer back). So Q is the queue's length, 200 ms in the public build, give or
    take one buffer.
  - **D, the output.** What comes after the queue: the mixer's output buffer and the speaker's own processing. In
    the public build the output buffer alone is 1,024 frames, about 21 ms
    (`chromecast/media/cma/backend/alsa/mixer_output_stream_alsa.cc`).
- **The end of a stream shows Q.** The position stops moving at the last push. The end is told only when the queue
  has run empty (`state_ == State::kGotEos && queued_frames_ == 0`, then `PostEos()` and slice 7's `OnEosPlayed()`).
  That does not wait for D. So on the speaker's own clock, *the time the end is told, less the time the position
  reached the stream's last sample,* is Q.
- **The same number tells the two cases apart.** Near 200 ms, the speaker runs the public path. Near 0, its
  position is the heard sample, and assumption A was right for that speaker.
- The sync channel already carries both times: the `pos` reports and the `rx` of the FINISHED report. The receiver
  does not change, so nothing is deployed for this.

### FR-19 — The TV reads a speaker's queue at the end of a stream

- When a sound stream plays to its own end while locked, the TV logs one line:
  `SOUND: end gap <n> ms on <speaker> (<model>): end told at <rx> ms, position at its end at <t> ms, held at <pos> ms`.
  - **held at:** the position the speaker reports once it stops moving, before FINISHED.
  - **position at its end:** the receiver time at which that run's clock (FR-15) reaches the held position.
  - **end told:** the `rx` of the FINISHED report.
  - **end gap** is *end told − position at its end*.
  - *Amended 2026-12-22 (DEB-9924):* **end told** is the `rx` of the PAUSED report that comes with the end, and
    **held at** is that report's position. FINISHED's own position is 0 on a real speaker. See *Amendment 2026-12-22
    (DEB-9924)*.
- There is no line when the stream did not play out: a stop, a drop, a seek in the stream's last 2 s, or no lock.
- At the film's end the TV waits for the speaker's FINISHED, for up to 1 s, before it stops the sound. Without the
  wait there is no gap to read, and a speaker with a queue loses the film's last R ms of sound.
- Nothing uses the number yet. The automatic delay is still 0 after this slice.

**Leg F′, the end gap (QA, nobody in the room).**
- On each speaker model in the house, 10 plays of the generated clip, each started 30 s before the clip's end and
  left to finish. Give all 10 gaps for each model, and its median.
- **A model's gap is usable** when its 10 values are within ±15 ms of their median.
- A group of speakers is its own entry. Its gap is read in leg D, on the group.

**From the gap to R(model).** Slice 6 fills FR-16's table by this rule, with no further decision:

| A model's median end gap | R(model) |
|---|---|
| 100 ms or more, usable | the median + 10 ms |
| 30 ms or less, usable (it can be below 0) | 0 |
| anything else, or not usable | not known: the automatic delay stays 0, and the numbers go to a new row for Claude Top |

- **The 10 ms** stands for three things software cannot measure apart: D, less the time the end takes to reach the
  page, less the one buffer (about 21 ms) by which the held position stands before the stream's true end. D is
  somewhere from 20 to 70 ms, so the 10 ms can be off by about 35 ms either way.
  - *2026-12-22, DEB-9867:* the line slice 9 built measures to the stream's true end, so the buffer is not taken
    off and the same sum is **31 ms** for it. See *Slice 9 as built*.
- **A speaker model that was not measured** has no R, so its automatic delay is 0. Whether the TV measures such a
  speaker itself, with a 2 s silent stream before the first film on it, is decided from leg F′'s numbers.

**What software still cannot prove:** D and P.
- If the 10 ms is off by 35 ms and P by 30 ms, both the same way, the sound lands between 45 ms early and 85 ms
  late. Viewers notice from about 45 ms early and 125 ms late (FR-16). That is the edge of the early side, with
  nothing to spare.
- FR-17 is the check on the sum: settled fine-tunes near 0 say R and P were right, and anything else corrects them.

## Slice 9 as built (2026-12-22, DEB-9867)

What slice 9 found and settled. FR-19 is built on the TV. The receiver did not change. The automatic delay is still 0.

- **The reports near the end do not behave as the amendment assumes.** Read at the same tag (`120.0.6099.0`), on the
  road from the mixer to the page's `currentTime`.
  - The amendment has the position stop at the last push, which is the *start* of the stream's last buffer
    (`audio_decoder_for_mixer.cc`: `last_push_pts_` is the pushed buffer's timestamp, and an end-of-stream buffer
    does not move it).
  - The page's position does not stop there. `media/mojo/services/mojo_renderer_service.cc` hands each media time on
    with a `max_time` 100 ms ahead of it, and `media/mojo/clients/mojo_renderer.cc` carries the position on at the
    clock's rate up to that. So after the last push the reported position **runs on past it**, and stands only
    where the stream's duration stops it: at the stream's true end, one buffer (about 21 ms) further on.
  - When the end is told, `WebMediaPlayerImpl::CurrentTime()` is the duration. So the FINISHED report's own position
    is the stream's true end, in every play.
    *Not so on a speaker (leg F′, DEB-9881): FINISHED's position is 0 in every play, and a PAUSED report comes just
    before it. See Amendment 2026-12-22 (DEB-9924).*
  - **A report that stands still is not in every play.** Reports are 200 ms apart, and the position stands only
    from the stream's end until FINISHED: about one queue. With a 200 ms queue about one play in ten has no such
    report. A speaker whose position is the heard sample has none in any play, and that is the speaker the rule's
    second row is for.
  - What this reading cannot say: a speaker's firmware is not this code. Two things were not confirmed in the
    source: that the element holds the position at the duration while it plays (`html_media_element.cc`, read but
    not quoted), and which of the two media-time paths in `media_pipeline_impl.cc` a build takes
    (`CMA_USE_ACCURATE_MEDIA_TIME`). The reports' ±10 ms of noise fits the accurate one.
- **So the gap is measured to the stream's true end.** *held at* is the FINISHED report's own position whenever
  that is a place the stream can have ended: at or past where the reports got to, and no more than 100 ms ahead of
  the line. It is the same place in every play, with or without a report that stood still, and it is the sample
  that leaves the queue when the end is told.
  - If FINISHED's position is not such a place, *held at* is where the reports stood still, as FR-19 words it. If no
    report stood still either, there is no reading.
  - **The constant differs.** The rule's 10 ms takes off the one buffer by which the last push stands before the
    stream's end. A line measured to the stream's end has nothing to take off: for it **R = the median + 31 ms**. In
    general `R = gap + 31 ms − (the stream's end − held)`. The rule's two thresholds still tell the cases apart: the
    public path reads about 180 ms, the heard sample about 0 or less.
  - The 31 ms carries the same doubt as the 10 ms did: D less the time the end takes to reach the page, off by
    about 35 ms either way.
- **The line** (`EndGapReader` in `:shared`, logged by the TV's engine):

  `SOUND: end gap <n> ms on <speaker> (<model>): end told at <rx> ms, position at its end at <t> ms, held at <pos>
  ms; held is the stream's end from FINISHED; reports standing still: <k>, at <pos> ms`

  - The words after the first `;` say which place *held at* is, and what the reports themselves showed. `reports
    standing still: 0` is a play with no such report. When FINISHED's position was not usable the words are `held is
    where the reports stood, FINISHED said <pos> ms`.
  - **position at its end** is from the reader's own line: FR-15's mean of the newest 150 reports, carried at the
    clock's rate, of the reports that moved only. The clock itself takes a report that stands still for a jump and
    drops its fit, so it cannot be asked where the end was.
  - A report is *standing still* when it is more than 20 ms behind the line and not back behind the last report
    that moved. One such report with the next one on the line again is a late report and is counted as playing.
  - `<model>` is the speaker's own record's model name, `unknown model` when it has none. Times are the receiver's
    clock; the TV's clock and the offset between them are not in the number.
- **When there is no line.**
  - After a stop or a drop the engine no longer listens: nothing is logged.
  - The run of moving reports must have begun 2 s or more before the end was told. A seek, a pause, a stall and a
    jump the speaker made by itself (100 ms ahead of the line, or backwards) each begin a new run. So does a stall
    the speaker did not name, when the position moves on.
  - The clock must have been locked at the newest report that moved.
  - A stream that ended with nothing to read logs `SOUND: no end gap on <speaker> (<model>): <why>`, so a leg can
    tell a missing reading from a missing end. It does not begin with `SOUND: end gap`.
- **The wait, and what was found first.** Today's end-of-film stop **cannot come before FINISHED**.
  - The stop is sent when the player says the film ended. While the sound is on a speaker the player's clock is
    the speaker's (`RemoteClockRenderer`), and that renderer has not ended until the speaker's FINISHED. A player
    does not end before all its renderers have. `RemoteClockTest` holds this: with the speaker's position 3 s past
    the film's end the film has not ended, and it ends when the speaker has finished.
  - So no film's last sound was being cut by this stop, and every play that ran to its end already had a FINISHED
    to read.
  - The wait is built as FR-19 has it, as a guard. At the film's end, a speaker that has said FINISHED is stopped at
    once. Otherwise the stop waits for FINISHED, for 1 s at most (`SoundTiming.endWaitMs`). The next episode
    loading, another start of the sound and leaving the player each end the wait.
  - What does stop a stream before its end: leaving the player, and the next episode loading. Those are stops, and
    they have no line.
  - Not changed here: once a report has stood 100 ms behind the clock's line, the clock has no position until
    FINISHED, and the picture holds for that long (FR-5) before the player's own clock plays out the last frames.
    A FINISHED that never comes is not the wait's case either: the film's end is not told then at all.
- **Where CI stops.** The tests feed the reader synthetic reports: ±10 ms of noise, a position that stands, and a
  FINISHED 200 ms or 0 ms after the line reached it. The gap reads within 5 ms of that over 60 runs each. What a
  real speaker's reports do in the last 300 ms of a stream is leg F′'s to show. Its lines carry both places, so the
  leg also checks this section's reading of the source: by it the reports stand still at *held at* itself, and by
  the amendment's they stand one buffer (about 21 ms) before it.
- **For leg F′ and slice 6.** Copy each line whole. *Usable* is unchanged: 10 gaps within ±15 ms of their median.
  A model whose lines say `held is the stream's end from FINISHED` gets `R = the median + 31 ms` in the rule's first
  row. A model whose lines say anything else goes to the row for Claude Top with its lines.

## Amendment 2026-12-22 (DEB-9924): the end is told by the pause that comes with it

The decision on leg F′'s finding (Claude Top, DEB-9924). **The reader as built can never read a gap on a real
speaker. The end of a stream arrives as two reports, PAUSED and then FINISHED, and the reader throws its run away on
the first. The gap is read at the PAUSED report instead.** TV only: the receiver and the wire do not change.

**What leg F′ found** (DEB-9881, build `5e7b70239`, the Stue and Gæsteværelse speakers, both `Nest Wifi point`)
- 13 of 13 plays that ran locked to their end logged `SOUND: no end gap … no lock at the stream's end`. None logged
  a gap.
- Every one logged `SOUND: <speaker> finished at 0 ms`. The clock was locked to the end: `sync … (end)` reads
  dropped 0, unlocked 0.

**Why.** Two things *Slice 9 as built* read in the source do not hold on a speaker.
- **A PAUSED report comes with every end.** A media element that plays to its end pauses itself: the HTML standard
  has it fire `pause` and then `ended`. CAF passes `pause` on as its PAUSE event, and the receiver reports every
  PAUSE (`ReceiverSync`). The reader takes a PAUSED report for a viewer's pause and clears its run. FINISHED then
  finds nothing, and the words it logs are the ones for a clock that was not locked.
  - Measured, in this month's receiver captures (DEB-8658, 8893, 9112, 9132, 9234, 9451 and 9493, on the
    Gæsteværelse speaker and the Køkken hub): **39 of 39** streams that played to their end have a state event
    **17 to 56 ms before** CAF's `MEDIA_FINISHED`. None of the 14 stopped or replaced streams in the sync captures
    (DEB-9169, DEB-9285) has one.
  - Those captures log that an event came and not which of the three it was. It is PAUSE by what the TV logged in
    leg F′: a BUFFERING report would have logged `SOUND: stall`, and a second PLAYING is not reported at all.
- **FINISHED's own position is 0.** By the time CAF says `MEDIA_FINISHED` it has unloaded the media, and the
  element's position is 0. All 6 FINISHED reports in the sync captures and all 13 in leg F′ say 0. So FINISHED
  cannot say where the stream ended.
- **What that makes of the PAUSED report.** It is sent while the element still stands at its end, at the moment the
  page hears of the end. So it should carry what slice 9 wanted from FINISHED: the stream's true end as its
  position, and the time the end was told as its `rx`. FINISHED's `rx` is 17 to 56 ms later, and that spread alone
  is wider than the ±15 ms a usable model allows.
- **Not measured:** the PAUSED report itself. No capture holds a sync channel through a stream's own end. The
  `SOUND: end reports` line below is there so the next leg shows it.

**What changes in FR-19**
- **The end's pause.** A PAUSED report is the end's when FINISHED follows it within 500 ms with no other report
  between them. The reader keeps its run through a PAUSED report until the next report says which it was.
  - Followed by FINISHED within 500 ms: the gap is read as the run stood at the PAUSED report.
  - Followed by anything else, or by FINISHED later than that: it was a pause, and the run is broken as today.
- **end told** is the `rx` of the end's PAUSED report.
- **held at** is the PAUSED report's own position, when that is a place the stream can have ended: at or past where
  the reports got to, and no more than 100 ms ahead of the line. Otherwise it is where the reports stood still, as
  before. Neither: no reading.
- **FINISHED's position is never read.** A FINISHED with no PAUSED before it is a stop and has no gap. It logs
  `SOUND: no end gap … : <why>`.
- **The words after the first `;`** say which place *held at* is and how far behind FINISHED came:
  `held is the stream's end from the end's pause, FINISHED <d> ms later; reports standing still: <k>, at <pos> ms`.
  When the PAUSED position was not usable they are `held is where the reports stood, the end's pause said <pos>
  ms, FINISHED <d> ms later`.
- **A `no end gap` line says what happened.** `no lock at the stream's end` is for a clock that was not locked at
  the newest report that moved, and for nothing else. A run that was broken names the report that broke it and how
  long before FINISHED: a pause, a stall, a seek, a jump. A FINISHED with no pause before it says so.
- **`SOUND: end reports on <speaker>: …`**, one line at every FINISHED the engine hears, before the gap line: the
  last 8 reports up to and with FINISHED, each as `<STATE> <pos> ms at <rx − FINISHED's rx> ms`. It is how a leg
  sees what a speaker did at the end, and how this amendment's reading is checked on the next one.
- Unchanged: the lock, the 2 s unbroken run, the line the position is read from, a report standing still, the wait
  at the film's end, and `SOUND: <speaker> finished at 0 ms` (0 is expected there now).

**What it costs.** Someone else pausing the speaker and stopping it within 500 ms reads as an end with a gap near 0.
The TV cannot tell that from a real end, because the wire does not carry why a stream finished. It is accepted: a
leg has nobody at the speaker, and one stray value among 10 makes a model *not usable* instead of giving it a wrong
R. The TV's own pause and stop are not this case: after either the engine no longer reads.

**The rule from the gap to R(model)** is unchanged, and so is the constant. The 31 ms stands for D less the time
the end takes to reach the page, and the PAUSED report is the page hearing of the end.
- A model whose 10 lines say `held is the stream's end from the end's pause` gets `R = the median + 31 ms` in the
  rule's first row, or 0 in its second.
- A model whose lines say anything else goes to a row for Claude Top with its lines and its `end reports` lines.

**Tests (CI).** The reports of a real end, as measured and as assumed here: PLAYING reports with ±10 ms of noise, a
PAUSED report at the stream's end 200 ms and 0 ms after the line reached it, then FINISHED at position 0, 17 and 56
ms later.
- The gap reads within 5 ms of 200 and of 0, the same for both FINISHED delays.
- A PAUSED report followed by PLAYING, or by FINISHED after more than 500 ms, reads no gap.
- A FINISHED with no PAUSED before it reads no gap, and its words say so.
- A play that was locked never logs `no lock at the stream's end`.
- `SpeakerSoundEngineTest` holds the `end reports` line and the order: `finished`, `end reports`, the gap line.

**Leg F′ again (QA, nobody in the room).** As before: 10 plays of the generated clip on each speaker model, left to
finish. Copy each play's `SOUND: end reports` line with its gap line. The leg fails when a play that ran locked to
its end logs no `SOUND: end gap` line.

## Slice 9 as amended, as built (2026-12-22, DEB-9931)

The amendment above is built on the TV as written. The receiver and the wire did not change. *end told* is the
`rx` of the end's PAUSED report. What the amendment left open, and how the code settles it:

- **Two PAUSED reports and then FINISHED read no gap.** The second PAUSED is "another report" for the first, so the
  first was a pause and broke the run. The second then stands over an empty run. The receiver reports a state once
  (`ReceiverSync.transition`), so a speaker should not send this. If one does, its `end reports` line shows it.
- **The 2 s unbroken run is counted to the end told**, the PAUSED report's `rx`, not to FINISHED's.
- **The `no end gap` words**, in the order the reader checks them. `<d>` is always against FINISHED's `rx`.
  - `no pause before FINISHED, as a stop has it (the last report was <STATE>, <d> ms before)`, or `(no report before
    it)`.
  - `a pause <d> ms before FINISHED, more than 500: not the stream's end`.
  - `no report moved after <what> <d> ms before FINISHED`. Without a report that broke the run it ends `after the
    sound's start, or the TV's own seek or play`.
  - `the speaker's reports ran unbroken for <n> ms only: <what> <d> ms before FINISHED`. It ends `: they began there`
    when no report of the speaker's broke the run: the sound's start, or the TV's own seek or play.
  - `<k> reports only before the stream's end`.
  - `no lock at the stream's end`.
  - `no report stood still before the end's pause, and its position (<pos> ms) is not where the reports ended`.
- **`<what>` is one of** `a pause`, `a stall` (BUFFERING), `a seek` (SEEKED), `a jump` (the position ran 100 ms ahead
  of the line, or went backwards) and `a stall the speaker did not name` (the position stood and moved on). For the
  last two `<d>` is where the new run began.
- **A short run is said before a missing lock.** After a seek 1 s before the end the clock has not locked again,
  and the words name the seek. So `no lock at the stream's end` is left for a run of 2 s or more that the clock
  never locked on.
- **`SOUND: end reports`** holds every report the engine heard on this stream, also those from while the TV had the
  film paused. It starts empty at each start of the sound and at nothing else. The reports are separated by `, `.
  Positions and times have one decimal, and the times before FINISHED are negative:
  `… PLAYING 14100.0 ms at -80.0 ms, PAUSED 14100.0 ms at -30.0 ms, FINISHED 0.0 ms at 0.0 ms`.
- **Where CI stops.** `EndGapTest` feeds the reader an end as the amendment assumes it: a PAUSED report whose
  position is the stream's end and whose `rx` is the moment the end is told. Whether a speaker's PAUSED report is
  that is the leg's to show, from the `end reports` lines.

## Slice 6 as built (2026-12-23, DEB-8504)

FR-16's automatic delay is built on the TV for layer 1: `R − P − 20 ms` for a speaker whose R is in the table, 0 for any
other. The receiver and the wire did not change. Layer 2 is **not** built (see the last bullet).

- **Where.** `SpeakerSoundDelay` (`:ravilo-ui` common code) holds both tables, the formula and the start line;
  `SpeakerSoundHost` computes it at each start of the sound and hands the engine `automatic + the viewer's Audio delay`.
  The panel's Audio delay row still shows the viewer's own value alone.
- **R table.** `Nest Wifi point` = 277 ms: leg F′'s 10 gaps (DEB-9937, all `held is the stream's end from the end's
  pause`, median 245.5 ms, furthest 4.4 ms from it) + 31 ms = 276.5. Keys match without case or extra spaces. A speaker
  whose record names no model has no R.
- **P table.** Empty. No picture-latency figure outside Game mode was found for the two BRAVIA families in the house
  (`BRAVIA_4K_VH21`, `BRAVIA_4K_VH2`) that could be checked: published input-lag numbers are Game mode's, and one
  `Build.MODEL` covers several retail models. So every TV takes the 70 ms default and the start line says `from
  default`. A model goes in under `SpeakerSoundDelay.tvP` when a figure is found; `_` and space are the same in the key.
- **Groups.** A group's automatic delay is 0 until leg D (DEB-8502) gives it an R entry. A move onto or off a group
  logs the line again.
- **The line.** `SOUND: delay auto <n> ms (R <r> ms from table, P <p> ms from <table|default>, bias 20, fine-tune <f>)`,
  `SOUND: delay auto 0 ms (R unknown)` when R is not known. `<n>` is the automatic delay alone, without the fine-tune.
- **`rFromGaps`** is the amendment's median rule as code, for whoever fills the table from the next leg F′.
- **Layer 2 waits.** No dated decision on leg A′ is in this file, so `SOUND: tv audio latency` still feeds nothing.
- **CI.** `SpeakerSoundDelayTest` (`:ravilo-ui:desktopTest`): R 210 with P 70 gives +120; no R gives 0 for any P; a
  fine-tune adds on top of either. `SpeakerSoundHostTest` (`:ravilo-ui:testDebugUnitTest`): the engine's delay carries it.
  What a viewer hears is leg B′'s and the FR-17 votes' to show.

## Slice 8 as built (2026-12-24, DEB-9814)

FR-17 is built on the TV and on the backend. FR-16's value is unchanged; the correction goes on top of it.

- **The settle rule** (`SoundDelaySettle`, `:ravilo-ui` common code). It counts play only: a pause, a stall, the sound back
  on the TV and a gap of more than 15 s between two looks (the app was suspended) add nothing. A change of the delay, of the
  speaker, of the correction served at a start, or the end of the sitting on that speaker starts the 20 min again. The host
  looks every 5 s (`SpeakerSoundHost.settleTick`) and hands the vote to `TvSpeakerSound.delayVote`.
- **The vote.** `SoundDelayVote` (`tv_model`, `speaker_model`, `auto_ms`, `fine_tune_ms`) rides the film's
  `SessionQueueReport` as `sound_delay_vote`, and is held there until the viewer changes the delay. The server keeps the
  newest per device and pair, so the 30 s re-send is not a write. The report is read before the session is looked up, so a vote
  does not depend on the session's state.
- **The server.**
  - Table `sound_delay_vote` (migration 113, `SoundDelayVote.sq`): primary key (device, TV model, speaker model), the models
    normalised like the TV's tables key them (trimmed, lower case, `_` as a space).
  - `SoundDelayVotes.correction` is the median of the votes made against the newest vote's `auto_ms`, an even count taking the
    middle two's mean, clamped to ±150 ms and served only from 3 TVs.
  - A vote beyond ±450 ms (the panel's ±300 plus a full correction), or with no model, is not a vote.
  - The device id is kept for the one-vote-per-device rule and is on no wire message.
- **The TV.** `SoundStreamRequest` names `tv_model` and `speaker_model` (both or neither); the answer's
  `delay_correction_ms` is clamped to ±150 again on the TV and added to FR-16's value at that start. FR-18's start line gains
  `, correction <c>` when it is not 0; `<n>` stays FR-16's value alone. The Audio delay row still shows the viewer's own value.
- **The lines.** On the TV (FR-13's log): `SOUND: delay settled after 20 min — fine-tune <f> ms from auto <a> ms, reported as a vote
  for <tv> on <speaker>` when it settles and `SOUND: delay vote withdrawn …` when the viewer changes it. On the server:
  `SOUND: delay vote kept — <tv> on <speaker>, auto <a> ms, fine-tune <f> ms (new | replaces <o> ms); correction now <c|not served>`.
  Models and numbers only, never the device.
- **Wire.** Three optional fields (`tv_model`, `speaker_model` on the request; `delay_correction_ms` on the answer) and one on
  the report (`sound_delay_vote`). Nothing is removed or retyped; an old TV sends and reads none of them.
- **CI.** `SoundDelayVotesTest` (`:linuxX64Test`): the median, the 3-vote threshold, the clamp, one vote per device, the models'
  keys, the stale-`auto_ms` rule, the wire and the report door. `SoundDelaySettleTest` and `SpeakerSoundDelayTest`
  (`:ravilo-ui:desktopTest`): the 20 min rule and the sum. `SpeakerSoundHostTest` (`:ravilo-ui:testDebugUnitTest`): the request
  names the models, the correction reaches the engine, a settled delay becomes the vote and a change takes it back.
  `WireCompatTest` is unchanged: the fields are additive.
- **What only a viewer can show.** That the median of real viewers' votes lands inside the ±5 ms of leg B′: it needs 3 TVs of
  one model on one speaker model. The house has two BRAVIA families and two speaker models, so the QA row checks the road
  (a vote after 20 min of play, the correction at the next start once 3 votes are in) and not the number.

## Amendment 2026-12-27 (DEB-10906, owner DEB-10904): errors that say what happened, every failure on the server, starts that survive a list refresh

Task: DEB-10906. The owner, DEB-10904: *"The play audio on speaker works pretty bad. Almost always when trying to play something
from stue tv on the stue speaker it just doesn't work. Please investigate and both make it work better, but also provide better
errors."* The findings are [DEB-10904's report](/DEB/issues/DEB-10904#document-report). In short:
- One line (`sound.speaker_unavailable`) stood for eight causes, and a pick made while the TV's list had just lost the speaker showed
  **nothing** (the host only logged *the picker chose …, which the TV no longer sees*).
- None of the TV's `SOUND:` lines reached the server, so a failed try left no trace to read.
- The TV's discovery drops a speaker and finds it again constantly (110 times in 7 days, median gap 1.9 s), also mid-film. A pick in
  that gap died.

This amends FR-2, FR-7, FR-12 and FR-14. The wire change is additive only (FR-21).

### FR-20 — Each failed start says what happened

A start of the sound that does not reach a lock shows **one line, for 5 s,** and the film plays on with the TV's sound (FR-2). The
line names the speaker and the cause, grouped the way a viewer understands it. A pick that cannot be acted on **always** shows a line.

| Group (key) | Causes (log word, in FR-21's `cause`) |
|---|---|
| `sound.fail_unreachable` — the speaker can't be reached or launched | `launch_failed` (no connection, or our receiver would not launch, after the one retry of FR-22) |
| `sound.fail_no_answer` — the speaker didn't answer | `no_pong` (the LOAD went out, no `ping` was answered within 3 s: an old receiver, or one that is stuck) |
| `sound.fail_server` — the server couldn't make the speaker's sound for this film or track | `no_app_id` (the server named no receiver), `no_source` (no film is loaded), `stream_request_failed` (the request to the server failed), `no_stream` (the server has no stereo copy for this track) |
| `sound.fail_not_playing` — the speaker didn't start playing | `not_playing` (no PLAYING within 8 s), `no_lock` (PLAYING, but no lock within 4 s more) |
| `sound.fail_not_listed` — the speaker isn't in the list right now | `not_listed` (the pick names a speaker the TV has not seen in the last 30 s, FR-22), `room_not_seen` (the room that remains after a group change is not seen) |

- `sound.speaker_unavailable` stays in the shipped strings and is never retyped; an older app reads it. The new app draws the group's
  key instead. An unknown cause (a later build) draws `sound.speaker_unavailable`.
- A drop (FR-7, the speaker lost mid-film) keeps its own question (`sound.speaker_dropped`); it is not a start's failure. It is reported
  (FR-21) with its own causes: `stall`, `link_lost`, `receiver_stopped`, `speaker_taken`, `pings_stopped`, `follow_failed`.
- The speaker's name on a `not_listed` line is the one the TV last saw for that Cast id (kept for the process, not only for 30 s); a speaker
  never seen is called *the speaker*: `sound.the_speaker`.
- A start under a retry of *Try again* (FR-7) that fails comes back as the drop question, as before, and is reported like any other failure.

### FR-21 — Every failed start, drop and fall-back reaches the server

- The TV reports each `Unavailable`, each `Dropped` and each fall back to the TV (`failToTv`), and each lock that ends a start (one per start,
  the number FR-22's measuring reads): `POST /api/tv/sound/report`, body `SoundReport`:
  - `kind` — `unavailable`, `dropped`, `to_tv` or `locked` (a string, never an enum);
  - `cause` — FR-20's word, or a drop's;
  - `speaker` — the speaker's name, `speaker_model` — its TXT `md` (may be absent);
  - `step` — the last step the start reached: `pick`, `request`, `launch`, `load`, `pong`, `playing`, `lock`, `running`;
  - `launch_to_step_ms` — the ms from the launch to that step, absent before the launch;
  - the steps' ms as they were reached (`launch_ms` 0, `load_ms`, `pong_ms`, `playing_ms`, `lock_ms`, each absent when not reached), so a slow start
    that still locked is readable too;
  - `build` — the app's version string, `tv_model` — the TV's `Build.MODEL`, `detail` — one line of the cause's own text (an exception's class and message), at most 200 characters.
  - No item id, no title, no film position, no user.
- The server logs **one line per report**: `SOUND: failed <kind> on <speaker> [<model>]: <cause> at <step> after <ms> ms (launch 0, load <a>, pong <b>, playing <c>, lock <d>), TV <tv_model>, app <build>; <detail>`
  for the first three kinds, and `SOUND: locked on <speaker> [<model>] — load <a> ms, pong <b> ms, playing <c> ms, lock <d> ms, app <build>` for a lock. These are the lines QA reads in the prod log.
- The report is fire-and-forget on the TV: it never delays the film, and a failure to send is a `SOUND:` log line on the TV and nothing else.
- **Wire: additive only.** One new route and one new body. An older server answers 404 and the TV ignores it; an older TV never calls it. No enum gains
  a value, no field is retyped or removed. The body's fields are all optional on the server's side but `kind` and `cause`.

### FR-22 — Starts that survive a list refresh, and a retry

- **A speaker seen in the last 30 s stays choosable** from its last record while the TV's discovery rebuilds its list. The TV's list of speakers
  (the picker's rows) keeps such a speaker, and the pick looks the speaker up in the same memory. The memory ends when the discovery stops (the app
  leaves the screen), and a speaker that is found again takes its new record at once.
- **A launch that fails is tried once more** before the film falls back: the connection or the launch that returns false, or that is still not done at
  the start's 8 s, is repeated once, after 500 ms. Both tries log (`SOUND: launch on … (try 2)`). A second failure is `launch_failed`.
- **Measuring.** The 3 s to the first pong, the 8 s to PLAYING and the 8 s launch are not changed by this amendment. FR-21's `locked` report carries the
  steps, so a start on a real 4K film is read from the prod log, not from the generated clip. They are raised, or the double start of the sound
  stream (segment 0, then the real segment, which restarts ffmpeg) is fixed, only if the numbers show them too tight; the *As built* below says what was measured.

### FR-23 — Strings × en · da · fo (replaces nothing; adds)

| Key | en | da | fo |
|---|---|---|---|
| `sound.fail_unreachable` | {speaker} couldn't be reached — sound is on the TV | {speaker} kunne ikke nås — lyden er på TV'et | {speaker} kundi ikki røkkast — ljóðið er á sjónvarpinum |
| `sound.fail_no_answer` | {speaker} didn't answer — sound is on the TV | {speaker} svarede ikke — lyden er på TV'et | {speaker} svaraði ikki — ljóðið er á sjónvarpinum |
| `sound.fail_server` | The server couldn't make the sound for {speaker} — sound is on the TV | Serveren kunne ikke lave lyden til {speaker} — lyden er på TV'et | Ambætarin kundi ikki gera ljóðið til {speaker} — ljóðið er á sjónvarpinum |
| `sound.fail_not_playing` | {speaker} didn't start playing — sound is on the TV | {speaker} gik ikke i gang med at spille — lyden er på TV'et | {speaker} fór ikki at spæla — ljóðið er á sjónvarpinum |
| `sound.fail_not_listed` | {speaker} isn't in the list right now — sound is on the TV | {speaker} er ikke på listen lige nu — lyden er på TV'et | {speaker} er ikki á listanum beint nú — ljóðið er á sjónvarpinum |
| `sound.the_speaker` | The speaker | Højttaleren | Hátalarin |

(Drafts, like FR-14's; the design round may reword. The line's frame is `tv-sound-shared-09-fallback`, unchanged.)

### CI (this amendment)

- `SoundReportTest` (`:linuxX64Test`): the route, the log lines for each kind, an unknown kind refused, a body with extra fields read.
- `SoundFailureCauseTest` (`:ravilo-ui:desktopTest`): every cause has one group and a string key in en, da and fo.
- `RecentDevicesTest` (`:ravilo-ui:testDebugUnitTest`): a device is choosable for 30 s after it is lost, never after, never after a stop, and a re-find takes the new record.
- `SpeakerSoundHostTest` (`:ravilo-ui:testDebugUnitTest`): a pick of a speaker the list has just lost starts the sound; a pick of one never seen shows `not_listed`; each cause shows its group's line;
  a launch that fails once and then succeeds locks; one that fails twice is `launch_failed`; every failure and each lock is reported with the cause, the step and the timings.
- **What only a viewer can show:** that the Stue TV's films, on its own Play build, start on Stue (the QA row counts locks over at least 10 starts on real films and episodes, from *Audio & Subs* under a pause, and reads each cause line on screen **and** the `SOUND: failed` line in the prod log).

### As built (2026-12-27, DEB-10906)

- **TV.** `SoundFailureCause` / `SoundFailureGroup` (`:ravilo-ui` common) map each cause to its line; `SpeakerNotice(speaker, cause)` carries it and the screen draws
  `notice.key`, with *the speaker* for a pick of a Cast id the TV never saw by name. `SpeakerSoundHost.chooseSpeaker` no longer returns silently: `not_listed`
  shows the line, logs `SOUND: the picker chose …, which the TV has not seen in the last 30 s; the sound stays where it is`, reports, and does **not** move a sound
  that is already on another speaker. `UnavailableReason.NO_LOCK` is new (it was `NOT_PLAYING` after a PLAYING); `DropReason.FOLLOW_FAILED` is new (it was `LOST`).
- **Reports.** `TvSpeakerSound.reporter` (set per film beside `source`) takes a `SoundReport`; the host sends it on its own scope and a failure to send is one log line.
  One report per failure: `unavailable` when the engine gave up (steps known), `to_tv` for a failure before the launch (the pick, the request), `dropped` for FR-7's drops,
  and `locked` for the first lock of an engine. A start under *Try again* that fails is reported as `unavailable` and asks the question.
- **Server.** `POST /api/tv/sound/report` (`SoundReports.line`): one `SOUND: failed <kind> …` or `SOUND: locked …` line, fields cleaned of line breaks and capped at 200
  characters, device id from the token (not on the wire); an unknown `kind` is a 400, and an older TV never calls it.
- **Memory.** `RecentDevices` (30 s, `AndroidCastDiscovery.recent`): `device(id)` falls back to it, so a pick and the sound's picker (`soundSpeakersWithRecent`, the lost speaker's
  row kept at the end and dropped at its 30 s) survive the 2 s the list is rebuilt. The discovery's stop clears it. The names outlive the window.
- **Retry.** `SoundTiming.openRetryMs` (500 ms): `link.open()` is tried twice, each with `openMs`; both are logged.
- **Measured (2026-12-27, server side only).** The stereo copy's first segment on real 4K remuxes of 29, 35, 63 and 64 GB, with the command `AudioRenditionJobs` builds
  (`-ss` into the file, AAC stereo 48 kHz, in the prod container, three places per film: the start, a third, two thirds): **0.43–0.78 s** to the first segment (12 of 12 runs, median 0.6 s).
  So the double start the logs show (segment 0, then the real segment, which restarts ffmpeg ≈ 0.3 s later) costs about 0.6 s more, far inside the 8 s to PLAYING; the
  server is not what is slow, and **no limit is raised by this amendment**. What was **not** measured: launch → LOAD → pong → PLAYING on the speaker itself (no device access
  from this seat). `locked` reports carry those steps from the first start on a build with this change, and the QA row reads them from the prod log; a limit is raised
  from those numbers or not at all.
- **What was not done.** [DEB-10590](/DEB/issues/DEB-10590)'s fix is on `main` and not in the Stue TV's Play package (`1.85-31-gc8efedc66`); it reaches the TV only with a release,
  which is not this task's.

## Amendment 2026-12-27 (DEB-11088): the new video player is the default from v1.88

From v1.88, films and episodes on Android TV play in the new video player
(`a-calmer-video-player-behind-an-experimental-setting.md`, FR-17). It keeps *Sound plays on* as the Audio list's foot
row (FR-5 there) and *Speakers* last in the TV row while the sound is on a speaker (FR-2 and FR-14 there), so FR-1
and FR-7 hold as written.

- **FR-8** (play, pause, seek): the new TV row has no −10 s and +30 s (FR-2 there). Their job is Left and Right on
  the bar, which jump −10 s and +30 s and land 1.5 s after the last press (FR-3 there). That seek acts on the picture
  and the speaker together, as FR-6 says. In v1.88 the transport's −10/+30 holds only for the old player behind the
  *Old video player* switch (FR-18 there). From v1.89, which removes the old player (FR-19), the line reads *the
  D-pad, the remote's media keys and the bar's Left and Right*.
- **FR-8's volume readout** (amendment of 2026-12-23): it is drawn top right, and in the new player that is where the
  clock stands (FR-2 there). In the new player it stands under the clock, right-aligned to it (FR-20 there). When it
  shows and hides does not change.

## Amendment 2026-12-27 (DEB-11122): the Speakers button gives way before it covers ▶

FR-1's *Its label keeps its name and adds the place* holds whenever the new player's TV row has room for it. On a row
where *Speakers · {place}* would come within 16 dp of ▶, the button draws its glyph and the place alone. If that still
does not fit, the place is shortened with *…* (`a-calmer-video-player-behind-an-experimental-setting.md`, FR-21 there).
Its screen-reader name stays *Speakers · {place}*, and the panel still names the room in full (FR-22 there). The
button still appears and disappears with the speaker, so it still shows where the sound is.

## Amendment 2026-12-28 (DEB-11351): a pause or a play made on the speaker is the film's

Task: DEB-11351. The owner, 2026-12-28, on the Stue TV with the film's sound on the Stue speaker: *"when pausing the play
from the android notification while its playing and using an external speaker it got stuck in a loading screen"*. The
photo shows the new player's chrome with the loading ring in the middle of the picture and on ▶, and *Speakers · Stue* on
the row.

**What happened, read in the code (not on a device).** Android shows its own media controls for a Cast session on the
network, in the notification shade and the output switcher of any phone with Play services. Our receiver is a Cast session
like any other, and FR-4 keeps the media namespace's own commands working, so that notification's pause pauses the
receiver, and the receiver reports `PAUSED` on the sync channel (`ReceiverSync`). The TV's film still plays:
- `CastSyncClock.onPos` drops the lock on any report that is not `PLAYING`, so the picture has no clock and holds, with
  the player's buffering ring on screen;
- the engine reads `PAUSED` as nothing while the film plays (`SpeakerSoundEngine.onPos`): only `BUFFERING` starts FR-7's
  10 s stall, and the pings still answer, so no drop comes either.

The picture holds for as long as the speaker stays paused. Nothing in this spec said what a pause that the TV did not
ask for is. FR-5's *the speaker is never steered* still holds: the TV follows the speaker here too.

This amends FR-6, FR-7 and FR-13. The receiver and the wire do not change.

### FR-24 — A pause or a play made on the speaker is the film's

A speaker can be paused and played from outside the TV: Android's Cast controls on any phone on the network, Google Home,
a voice command, a touch on the speaker. The TV takes either as the viewer's own.

- **A pause made elsewhere pauses the film.** While the film plays and the speaker has reported `PLAYING` since the sound
  started (FR-6), a `PAUSED` report that the TV did not ask for pauses the film at the place the speaker stopped: its
  reported position less the delay (FR-5). The film is then paused exactly as by the remote's pause: the paused chrome,
  the session and Jellyfin report the pause as for any pause, and the picture holds that frame with no loading ring.
  - **Not the end.** A `PAUSED` report followed by `FINISHED` within 500 ms is the stream's end (amendment of
    2026-12-22, DEB-9924), not a pause. So the TV waits those 500 ms before it pauses the film; the picture holds for
    them as it does today.
  - A `PAUSED` report before the speaker's first `PLAYING` of a start is the LOAD's own, and is not this rule's (FR-6's 8 s
    still bound that start).
- **A play made elsewhere plays the film.** While the film is paused, a `PLAYING` report that the TV did not ask for plays
  the film on, re-locking as a play does (FR-6), when either:
  - the pause was made elsewhere (above); or
  - the sound had locked at least once before the film's pause, and the speaker has reported `PAUSED` since that pause.
  It acts once the speaker has said `PLAYING` for 500 ms, counted as the amendment of 2026-12-24 (DEB-10590) counts it.
  The picture releases at the matched position.
- **Otherwise DEB-10590's rule stands.** A speaker that plays under a pause it never took (a sound that started under a
  pause, a LOAD that played by itself) is still paused again and put back at the film's place.
- **A stop made elsewhere** (the notification's stop, *Stop casting*) closes the receiver. That is FR-7's drop
  (`receiver_stopped`), and its question, as before.
- **A seek made elsewhere** is not in this amendment.
- **The picture never holds for a speaker that is paused** while the film plays. If a speaker reports `PAUSED` and the TV
  cannot place it (no position, no lock), the film pauses where the picture stands.
- **Logging (FR-13).** `SOUND: Stue paused elsewhere at <pos> ms; the film pauses at <place> ms` and `SOUND: Stue played
  elsewhere at <pos> ms; the film plays from <place> ms`, once each.

### CI (this amendment)

`:ravilo-ui:testDebugUnitTest`:
- `SpeakerSoundEngineTest`: a locked sound whose speaker reports `PAUSED` with no `FINISHED` gives the event that pauses
  the film at its position less the delay, after 500 ms, with the line; a `PAUSED` followed by `FINISHED` inside 500 ms
  gives the end and no pause; a `PAUSED` before the first `PLAYING` of a start gives nothing; a `PLAYING` after a pause
  made elsewhere plays the film after 500 ms; a `PLAYING` after a TV pause the speaker took plays the film; a `PLAYING`
  under a paused start that never locked is still paused again and put back (DEB-10590's tests pass, with one change: the one that
  had the speaker report `PAUSED` after the TV's pause and then play on is exactly this amendment's *a TV pause the speaker took*, so its
  speaker now never takes the pause).
- `SpeakerSoundHostTest`: the event pauses the player (and a later one plays it), and the session reports paused; at
  least one of these fails on the code before the change.

### On-device proof (QA)

An Android TV with the film's sound on a Cast speaker, and any Android phone on the same network showing the speaker's
Cast controls. Pause from the phone's notification while the film plays: within 1 s the TV is paused with no loading
ring, and its time is within 1 s of the speaker's. Play from the notification: both play, in sync. Pause on the TV, play
from the notification: both play. Stop from the notification: FR-7's question. The TV's `SOUND:` lines for each.

## Amendment 2026-12-29 (DEB-11488): a server restart never silences the speaker, and a sound that dies says so

Task: DEB-11488. The owner, 2026-12-28 23:13 Danish time, on the Stue TV with the film's sound on the Stue speaker: *"after a
long while it just stopped playing any audio, while the video was continuing. After I just switched the audio to 'This TV'
and over to 'Stue' again, then it works all good."*

**What happened, read in the prod logs and the code (not on a device).**
- **The trigger was a deploy.** Prod's backend was recreated at 22:12:54–22:13:03 UTC. The proxy's log has the speaker
  asking for the sound's next segment four times in two seconds (22:12:59.7 → 22:13:01.6), each answered 502 (backend
  down), and nothing more from it: it gave up 1.5 s before the backend was back. The owner re-picked the speaker at
  22:13:41 (a new `POST /api/tv/sound`, locked 5.2 s later). The episode had played 16 minutes; the evening's speaker had
  played for about 90.
- **The receiver gave up at once.** A sound LOAD (`interceptSoundForTv`) gets none of the playback config a film's LOAD
  gets, so Shaka runs its defaults on it: about 10 s buffered ahead (the segment asked for was 10 s past the place heard)
  and a retry budget of about two seconds. Any outage of the server longer than that is a fatal Shaka error, and CAF
  unloads the media: the speaker is silent at once, with sound still in its buffer.
- **The receiver then told the TV the film had ended.** `MEDIA_FINISHED` with `endedReason` `ERROR` is reported on the
  sync channel as `FINISHED` (`SyncState.ofCafFinished`), and the receiver keeps answering pings.
- **The TV believed it and ran the picture on alone, muted.** The engine takes any `FINISHED` as the end with no check of
  where the film stands; `RemoteClockRenderer.isEnded()` turns true, so ExoPlayer runs the picture on its own clock. The
  TV's own sound stays off (it comes back only in `playOnTvAt`). The pongs keep the link alive, a stall needs `BUFFERING`,
  and FR-24 stands down once `finished` is set, so FR-7's drop never came. Re-picking the speaker minted a new sound and a
  new engine, which is why it fixed it.

This broke two promises already made: FR-6's *the picture never runs on with no sound for more than a frame* and FR-7's
*the receiver stops → the film pauses and the TV asks*. The same holes are open to any fatal error on the speaker (a
Wi-Fi drop to the server, a segment that never comes), and to every deploy while a film's sound plays on a speaker. A
deploy never waits for a viewer gap, so the speaker must ride it out.

This amends FR-4, FR-5, FR-7 and FR-13. **The wire does not change:** the receiver reports only states every TV already
reads, and FR-21 gains three `cause` words (a string, never an enum). The receiver ships with the backend, so FR-25 and
FR-26 reach every installed TV app, old ones included, at the next deploy; FR-27 needs a TV app release.

### FR-25 — The speaker holds two minutes of sound and rides out a server restart

On a sound-for-a-TV LOAD the receiver configures its player for the sound's own case, not Shaka's defaults:
- **Buffer ahead: 120 s** (`bufferingGoal`), and 10 s behind. The stream is 192 kb/s stereo, so that is under 3 MB, inside
  any speaker's quota. A restart of the server, which takes about ten seconds, is then never heard.
- **Retries: for at least 60 s** on a segment or the playlist, with backoff (for example 500 ms doubling, 8 attempts,
  20 s timeout each), before Shaka calls it fatal.
- The TV's lock, sync and delay are untouched: the buffer is ahead of the place heard and changes nothing about
  what is heard when.

### FR-26 — A sound that fails on the speaker is a stall, and the receiver asks for it again

In the sound-for-a-TV mode only, a fatal error on the receiver (Shaka's, CAF's `ERROR`, or `MEDIA_FINISHED` with
`endedReason` `ERROR`):
- is reported on the sync channel as **`BUFFERING`** at the last place heard, never as `FINISHED` and never as `PAUSED`.
  The TV already holds the picture for that (FR-7's stall), and an older TV app does the same;
- is followed by the receiver loading the same sound URL again at the last place heard, after 1 s, then 2 s, then every
  5 s, for as long as the sync channel stays armed. Its first `PLAYING` after that is an ordinary stall's end: the TV
  re-locks and sound and picture resume together (FR-6, FR-7);
- never ends the mode by itself. FR-7's 10 s bounds it from the TV's side: past that the TV drops, pauses, asks, and sends
  `stop`, and the receiver stops trying.
- `FINISHED` is reported only for an end that is the stream's own (`endedReason` `END_OF_STREAM`) or a `stop`.
- **Logging (FR-13), on the receiver's log channel:** `SOUND: the sound failed at <pos> ms (<error>); asking again in <s> s
  (attempt <n>)` and `SOUND: the sound plays again at <pos> ms after <ms> ms`.

### FR-27 — The TV never runs its picture on a speaker that is not playing

The TV checks what the speaker says, not only that it answers. While the film plays with its sound on a speaker:
- **A `FINISHED` before the end is a drop.** A `FINISHED` while the film stands more than 30 s before the sound's
  `duration_ms` is FR-7's drop with the cause `ended_early`: the film pauses at the place the speaker reached and the TV
  asks. It is never taken as the end, and the picture never runs on by itself. DEB-9924's end rule stands for a `FINISHED`
  inside the last 30 s.
- **No position while the speaker still answers is a stall.** Positions come every 200 ms while the speaker plays
  (FR-4). If none has come for 2 s while pongs still answer, the TV treats it as `BUFFERING` (FR-7's stall: the picture
  holds; 10 s more is a drop with the cause `no_position`). A `PLAYING` position ends it as a stall ends. FR-5's 30 s
  keep-last-lock stays only for the case where the pongs stop too (the link, not the speaker).
- **A position that stands still is a stall.** `PLAYING` reports whose position moves less than 0.5 s across 2 s of the
  receiver's time are a stall, and 10 s of that is a drop with the cause `position_frozen`. Today that case drops the lock
  on every report and holds the picture for ever with no question.
- **The picture never runs muted.** If the speaker's clock ends (`RemoteClockRenderer` ended) while the film has not, the
  film pauses there and FR-7's question comes; the TV's own sound is not left off under a picture that runs on its own
  clock.
- **Reports (FR-21).** The three drops are `kind` `dropped` with the causes above. Wire additive: three new strings in a
  string field.
- **Logging (FR-13):** `SOUND: Stue finished at <pos> ms, <ms> ms before the end; drop (ended_early)`,
  `SOUND: no position from Stue for 2 s (pongs answer); stall`, `SOUND: Stue's position stands at <pos> ms; stall`.

### CI (this amendment)

- **Receiver** (`:ravilo-cast` or `shared`, `jsTest`/`commonTest` for the pure parts): the sound LOAD's player config
  carries a 120 s buffering goal and a retry policy whose summed delays reach 60 s; the sync state for `MEDIA_FINISHED`
  `ERROR` in the sound mode is `BUFFERING`, for `END_OF_STREAM` `FINISHED`, for `INTERRUPTED` nothing; the retry schedule
  is 1 s, 2 s, then 5 s, and stops when disarmed.
- **TV** (`:ravilo-ui:testDebugUnitTest --tests '*SpeakerSound*'`): a locked sound whose speaker reports `FINISHED` 10 min
  before `duration_ms` gives a drop (`ended_early`) and a pause at its place, not the end; one inside the last 30 s gives
  the end as before (DEB-9924's tests pass); pongs with no position for 2 s give a stall, and 12 s give a drop
  (`no_position`); pongs and positions both stopping still keep the lock for 30 s (FR-5); `PLAYING` reports frozen at one
  position give a stall then a drop (`position_frozen`); a stall followed by `PLAYING` re-locks. At least one fails on the
  code before the change.

### On-device proof (QA)

An Android TV with a film's sound on a Cast speaker, a long play, and a restart of a **lab** backend (never prod's) the
TV is signed in to, mid-film: no gap is heard, the picture never stops, and the TV's log has no drop. Then the lab
backend held down for 3 minutes: the picture holds within 2 s of the sound stopping, FR-7's question comes, *Try again*
after the backend is back plays both in sync. The TV's and the receiver's `SOUND:` lines for each, and the proxy's
segment requests.

## Build slices

1. **Backend:** FR-3's stereo sound route, FR-11's `sound` field, FR-12's capability, and the room-op guard (FR-10's
   server half).
2. **The sync channel:** the common message shapes and clock estimator, the `CastSession` namespace, and the
   receiver's FR-4 (from the Phase 0 harness, armed by the LOAD mark instead of `syncHarness`).
3. **The TV engine:** the remote clock in the player, FR-6's handshake, FR-7's stall/drop, FR-8's volume and FR-13's
   logs. It is driven by a debug switch until slice 4. *Blocked by 2.*
4. **The TV panel:** FR-1, FR-2, FR-9's row and table, and FR-14's strings, from the design round. *Blocked by 1, 3
   and the round.*
5. **The gateway:** FR-10. The TV follows the receiver onto a group; the phone's relay acts for a film session.
   *Blocked by 4.*
6. **The defaults:** FR-16's automatic delay for a speaker whose R is known, with its two tables: R per speaker
   model, from leg F′'s gaps by the 2026-12-22 rule, and P per TV model. Layer 2 if leg A′ shows it follows the
   picture mode (amended 2026-12-21, DEB-9810, and 2026-12-22, DEB-9865). *Blocked by slice 9 and QA legs A′ and F′.*
7. **Without a microphone:** FR-15, FR-16's start-time parts and FR-18 (DEB-9813).
8. **Viewers teach the default:** FR-17 (DEB-9814). *Blocked by 6 and 7.* *Built 2026-12-24, see Slice 8 as built.*
9. **The speaker's queue:** FR-19, the end gap (DEB-9867). *Blocks 6.* *Amended 2026-12-22 (DEB-9924): the gap is
   read at the end's PAUSED report. Slice 6 waits for that build and its leg F′.*
10. **Riding out a restart:** FR-25 and FR-26 on the receiver (reach every TV at the next deploy), FR-27 on the TV
   (DEB-11488). One piece; the receiver half first if it is split.
