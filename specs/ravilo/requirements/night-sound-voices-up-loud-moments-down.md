# Night sound: voices up, loud moments down, with one switch

Task: DEB-10059

> Owner, DEB-9818, 2026-12-22 07:43Z: *"Lets pick 'night sound' and 'The TV rests'"*. Night sound is pitch 3 of
> [DEB-9821](/DEB/issues/DEB-9821#document-pitches).

## Scope

**The viewer gets:** the fix for "whispered dialogue, then an explosion that wakes the house". One switch in the TV
player's *Audio & Subs* brings voices up and loud moments down. The TV remembers it.

**First slice (this file's FR-1 to FR-13, built on DEB-10062):**
- **The backend.** A sound filter in our own audio: our encoder's renditions (`EncoderPlan.kt`) and R291's audio
  renditions (`AudioRenditionJobs.kt`). It sits behind one optional field on the requests that make a stream.
- **The Android TV app.** The switch in *Audio & Subs*, remembered on the TV.
- **Stereo only.** When the filter is on, the picture is still copied where the TV can take it, and only the sound is
  re-made.

**Later slices (FR-14 to FR-16, each its own task):** the Samsung switch, the sound copy a Cast speaker plays, and 5.1
kept with Night sound on.

**Out:** Ravilo Web, the phone, the Mac and Linux apps and the Cast receiver as a picture player, which never send the
field. Live channels, radio, music and audiobooks are out too. Music already has *Even out volume* (FR-R322-9).

**Wire:** additive only. One optional boolean, `night_sound`, goes on the four requests that make a stream, and one on
the ticket. There is one new `/api/health` feature, `night_sound`. No enum gains a value. An old app gets today's sound
(FR-9). A new app against an old server shows no switch (FR-1).

**Not an owner question:** how strong the effect is. QA settles it by ear (FR-8, FR-13).

## What is there today

- **No film sound is levelled anywhere.** Each audio path either copies the file's own sound or re-encodes it as it
  is:
  - `encoderCommand` writes `-c:a:j copy` or `-c:a:j aac|ac3|eac3 -ac:a:j N`.
  - `renditionCommand` writes the same, with `-ac 2 -ar 48000` for DEB-8494's speaker copy.
- **Our encoder always re-encodes the picture.** Every rung is NVENC. Copying the picture is Jellyfin's job, and the
  server already composes around it:
  - With direct play off, Jellyfin's HLS transcode copies the video where the device profile takes the codec.
    `reencodesVideo` then reads false.
  - For a player that adapts, `videoCopyRoute` (DEB-4541 FR-1) keeps that copy when the device's take proves the path,
    and sends the play to our ladder otherwise.
  - On Jellyfin's master, R291 (`AudioRenditions`) adds this server's own audio renditions beside Jellyfin's video
    variant. It makes them from the file on this server's disk, `audio/{position}/main.m3u8`, 3 s segments,
    `-copyts`.
  - The Android TV declares `hls_audio_renditions` and `hls_adaptive`.
- **Turning direct play off for one negotiation** is already a lever: `noDirect` on `getPlaybackInfo` (DEB-3642 FR-4)
  sends `EnableDirectPlay:false, EnableDirectStream:false`.
- **Prior art.** Jellyfin 10.9 added a *NightmodeDialogue* downmix algorithm. It is one server-wide setting for every
  viewer, so it does not fit a per-room switch. Its centre-forward downmix is FR-8's starting point. Kodi, Plex and
  Apple TV all call the same thing a "night mode" or "reduce loud sounds" switch, with no strength setting for the
  viewer.

## Requirements

### FR-1 — The switch in *Audio & Subs* (Android TV)

- **Where:** a row in the player's *Audio & Subs*, after the audio tracks and above DEB-8494's *Sound plays on*.
  *Sound plays on* stays the row that ends the audio list.
- **What it shows:**
  - The label *Night sound*, with `on`/`off` on its right, where *Sound plays on* shows the place.
  - Under the label, the smaller line *Voices up, loud moments down*.
  - It is drawn with the same row shape, focus ring and type as *Sound plays on*, without the chevron.
- **Keys:** OK flips it. Up and Down move through the list as they do today.
- **When it is shown:** only for a film or an episode, and only when the server's `/api/health` lists `night_sound`
  (FR-3). Live TV, radio and music never show it.
- **Default:** Off.
- **No design round.** This is one row in an existing panel, drawn with an existing row's shape, and it has no state
  that other rows lack. If the builder needs anything the *Sound plays on* row does not have, that is a design question
  and goes back to Bárður. It is not a judgement call.

New strings (`i18n/en.json`, `da.json`, `fo.json`). `on` and `off` are the existing top-level keys.

| Key | en | da | fo |
|---|---|---|---|
| `sound.night` | Night sound | Natlyd | Náttarljóð |
| `sound.night_hint` | Voices up, loud moments down | Stemmer op, høje lyde ned | Røddir upp, hart ljóð niður |
| `sound.night_unavailable` | Not available for this title | Ikke tilgængelig for denne titel | Ikki tøkt fyri hetta heitið |

### FR-2 — The TV remembers it

The value is kept on the TV, for the TV, and not per profile. Night sound is about the room. Every profile on that TV
gets it.

- It survives an app restart and an app update. It lives in the device's own preferences, beside
  `PlaybackPrefsStore`'s.
- It is never written to the server and never synced to another device.

### FR-3 — The wire

All of these are additive. Each one is absent or false on every client that does not send it.

- **Requests that make a stream** get `@SerialName("night_sound") val nightSound: Boolean = false`. The value is the
  switch's state at the moment of the request. The four requests:
  - `PlaybackStartRequest`
  - `PlaybackRestreamRequest`
  - `PrewarmRequest`
  - `PreparePlaybackRequest`
- **`StreamTicket`** gets `@SerialName("night_sound") val nightSound: Boolean = false`. It is true only when the stream
  in the ticket carries the filter (FR-5).
- **`/api/health`** lists `night_sound` in `features` from the server that serves FR-5 to FR-8. It is
  `serverFeatures()` in `SoundStreams.kt`, with a constant `SERVER_FEATURE_NIGHT_SOUND` beside
  `SERVER_FEATURE_SPEAKER_SOUND`.

### FR-4 — Every stream the TV asks for carries it

The Android TV app sends its current FR-2 value on:
- every start: Play, Resume, Play from beginning, the next episode, and Up Next's autoplay;
- R292's return from the background;
- a start the TV makes for a play another device pushed to it (remote play, Cast Connect);
- every prewarm and every R381 prepare;
- every restream: an audio pick, a subtitle burn-in or un-burn, a picture version, a freeze recovery, and
  *not our encoder*.

A restream that forgot the field would silently switch Night sound off mid-film, and that is the defect this FR
exists to stop.

### FR-5 — The server: when the filter applies, and the route it takes

**The filter can apply** when all of these hold. The server decides this before it negotiates:
- the request has `night_sound = true`;
- the item is a film or an episode;
- its file is on this server's disk (`localFileOf`);
- the request's capabilities declare `hls_audio_renditions`.

**When it can apply:**
- The negotiation is made with direct play and direct stream off, the same lever as DEB-3642 FR-4 (`noDirect`).
  Jellyfin's answer then copies the picture wherever the device profile takes the codec.
- From there, today's routing is unchanged:
  - **A copied picture on a proven path** (`videoCopyRoute` keeps the copy) is served on Jellyfin's master with this
    server's filtered renditions (FR-7). The picture is not re-encoded.
  - **Anything that goes to our encoder** (a re-encoded picture, an unproven copy, a freeze recovery) gets the filter in
    our plan (FR-6).
  - **Our encoder falling back to Jellyfin** still gets FR-7's renditions on Jellyfin's master, because they are made
    from the file and not by the encoder.
- The ticket says `night_sound = true`.

**When it cannot apply:**
- The negotiation is exactly today's. Direct play stays allowed: Night sound never costs a transcode it cannot deliver.
- The ticket says `night_sound = false`.

**The log.** The `playback start:` line says `night sound on`, `night sound off`, or
`night sound unavailable (<why>)`. `<why>` is one of: `file not on this server's disk`, `no audio renditions`,
`not a film or episode`. `noteServed`'s encoder words include `night sound` when it is on.

### FR-6 — Our encoder's renditions

- `EncoderAudio` gets `val nightSound: Boolean = false`. A plan is stored across deploys (DEB-3100), and a stored plan
  without the field means what it meant before.
- **With `nightSound`, every audio rendition of the plan** (every track, not only the playing one) is:
  - AAC-LC, 2 channels, 48 kHz, 192 kb/s;
  - never a copy;
  - the master's audio family is `aac` whatever FR-313-5a would pick.
- `encoderCommand` writes FR-8's chain for that rendition as `-filter:a:j '<chain>'`, before its `-c:a:j aac -b:a:j
  192000 -ac:a:j 2 -ar:a:j 48000`. The video graph (`-filter_complex`) is untouched.
- The master's `CHANNELS` for the rendition is `"2"`.
- **Prewarm.** A prewarm made with the other value is never adopted, and the play registers its own job. `samePlay`
  already compares `audio`, which now carries the flag, so this needs no new code. It needs a test.

### FR-7 — R291's renditions on Jellyfin's master

- `RenditionSource` gets `val nightSound: Boolean = false`. `renditionCommand` with it writes AAC-LC, 2 channels,
  48 kHz, 192 kb/s, with FR-8's chain as `-af '<chain>'`. Everything that keeps the rendition on the file's clock stays
  as it is: `-copyts`, the 3 s grid, and the TS `-max_delay`. That is the picture's clock, so the sound stays in step.
- A night-sound stream's composed master lists **every audio track as this server's rendition, with a URI**:
  - the track the play is on is `DEFAULT=YES,AUTOSELECT=YES`;
  - that includes a file with one audio track, which today gets no renditions (R291's `audio.size >= 2` does not apply
    here);
  - Jellyfin's muxed audio in the video variant is never the default and is never what is heard.
- A night-sound rendition job and a plain one for the same track are two different jobs. They have different keys and
  never share segments.

### FR-8 — The filter, and the candidates QA compares

The chain is built by one pure function, `nightSoundFilter(channels: Int?, candidate)`, in a new
`src/linuxX64Main/kotlin/dev/jellystructure/tv/NightSound.kt`. FR-6 and FR-7 both call it. It has two parts.

**1. Downmix, centre forward** (from the track's channel count in our scan). The numbered channels are ffmpeg's native
order. 5.1 and 5.1(side) put the surrounds in the same places, and LFE is dropped.

| Channels | Downmix |
|---|---|
| 1–2 | none |
| 6 | `pan=stereo\|c0=c2+0.30*c0+0.30*c4\|c1=c2+0.30*c1+0.30*c5` |
| 8 | `pan=stereo\|c0=c2+0.30*c0+0.30*c4+0.30*c6\|c1=c2+0.30*c1+0.30*c5+0.30*c7` |
| any other, or unknown | `aformat=channel_layouts=stereo` (ffmpeg's own downmix) |

**2. Levelling, one of three candidates.**
- `threshold`, `makeup` and `limit` are linear, as ffmpeg takes them. The dB values are in brackets.
- `alimiter` runs with `level=0` (no automatic gain) and `latency=1` (its look-ahead compensated). If the build's
  ffmpeg lacks `latency`, the alignment test in FR-13 decides whether the shift is under one AAC frame.

| Candidate | Chain | In words |
|---|---|---|
| **N1 — gentle** | `acompressor=threshold=0.063:ratio=3:attack=20:release=250:makeup=2,alimiter=limit=0.891:level=0:latency=1` | Above −24 dB at 3:1, +6 dB back, ceiling −1 dB |
| **N2 — medium** (ships first) | `acompressor=threshold=0.031:ratio=6:attack=10:release=200:makeup=3,alimiter=limit=0.891:level=0:latency=1` | Above −30 dB at 6:1, +9.5 dB back, ceiling −1 dB |
| **N3 — strong** | `dynaudnorm=f=250:g=15:p=0.9:m=8,alimiter=limit=0.891:level=0:latency=1` | Levels every quarter second toward the loudest, up to 8× gain, ceiling −1 dB |

- **Which candidate is used is a single constant.** It ships as N2. QA picks by ear (FR-13). Changing the constant is a
  one-line commit that cites this FR, and the pick is written below as a dated note. It is not a spec amendment and not
  an owner question.
- **A rejected candidate.** Single-pass `loudnorm` resamples to 192 kHz inside, and its 3 s window ramps at the start of
  every job, which means after every seek.

### FR-9 — Old apps and other clients

- **A request without `night_sound`** (every app before this one; Samsung, the web, the phone, the Mac and the receivers
  in this slice) is negotiated and served exactly as today. Its ticket says `night_sound = false`.
- **The ticket field.** An old app ignores it.
- **The new feature.** An old app never reads it.

### FR-10 — Honest when it cannot

When the TV asked with `night_sound = true` and the ticket says `false`:
- the row keeps the viewer's value (it is still remembered, FR-2);
- the hint line reads `sound.night_unavailable` instead of `sound.night_hint`;
- nothing restreams on its own.

### FR-11 — Switching mid-film

**OK on the row:**
- stores the new value (FR-2);
- unless the current ticket already says that value, restreams at the player's current position with it. This is the
  same restream an audio pick uses (`restreamWithSub`, R284), with `night_sound` added. It keeps:
  - the audio track the viewer is on;
  - the subtitle, and a burned-in subtitle;
  - the picture version.

**The viewer sees** a short re-buffer at the same spot, and the panel stays open on the row.

**On a speaker.** While DEB-8494 sends the sound to a speaker, the row still switches and is still remembered. The TV's
own stream follows it, and the speaker's copy stays today's sound until FR-15.

**Switching Off.** Off on a stream that was a transcode only because of Night sound restreams. The new negotiation is
today's, so it may direct-play again.

### FR-12 — Proof in code

These cases are red before the build:
- **`EncoderPlanTest`:** a plan with `nightSound` writes `-filter:a:0 '<N2 chain>'`, stereo AAC at 48 kHz, and no
  `copy`. A stored plan's JSON without the field decodes as `false` and writes today's command byte for byte.
- **`AudioRenditionsTest`:** a night-sound master for a one-track file lists one rendition with a URI,
  `DEFAULT=YES`. A three-track file lists three, with the playing one the default. A plain master is unchanged.
- **A `renditionCommand` case:** the chain is there, and `-copyts` and the 3 s grid are unchanged.
- **`NightSoundTest`:** the downmix for 1, 2, 6, 8, 3 and null channels, and each candidate's chain.
- **`EncoderAlignmentTest`, extended:** a night-sound rendition of a 6-channel source lines up with the plain one.
  Each segment's first sample is within 21 ms (one AAC frame at 48 kHz). This covers the encoder job and the rendition
  job, from 0 and from a seek.
- **A wire round-trip** (`:shared`): each of the five classes decodes JSON without `night_sound` as `false`, and an
  old-shape body still decodes.
- **The negotiation** (PlaybackService): with `night_sound`, a direct-playable item is asked with `noDirect`. Without the
  field, or with no local file, the request is today's.
- **`:ravilo-ui:desktopTest`:**
  - the row's placement (above *Sound plays on*, and hidden without the feature or on live TV);
  - OK flips the value and asks for one restream with the new value;
  - no restream when the ticket already matches;
  - the unavailable line;
  - every restream path carries the field.

  The row's pure functions are tested the way `TvSoundChoiceTest` tests DEB-8494's.

### FR-13 — Proof on the TV (QA, Stue TV)

1. **Strength, by ear.** One 5.1 film with whispered dialogue next to loud action, and one stereo source. QA picks them
   from the library and does not name them anywhere in this repository.
   - Play the same two scenes with Off, N1, N2 and N3, at one TV volume, set so Off's whisper is just understood.
   - Record per candidate: is the whisper clearer, how loud does the loud moment get, and is there audible pumping?
   - Pick one candidate and say why. The build then sets the constant (FR-8).
2. **In step.** Lips match the voices with Night sound on: after a start, after a seek, after switching mid-film, on
   both routes (Jellyfin's picture copy and our encoder). The ticket's `encoder` field says which route was used.
3. **The picture is copied.** On a direct-playable file with a proven take, the log shows Jellyfin's copy kept and no
   job of ours re-encoding the picture.
4. **Server load per play.** This is a measurement, not a gate. On the production host, for the same film:
   - read the CPU seconds per minute of film of every process the play starts, from `/proc/<pid>/stat` across one
     minute of playback: Jellyfin's transcode or remux, our rendition job, our encoder job;
   - measure four plays: Off (direct play), On over the picture-copy route, Off over our encoder, On over our encoder.
   - Report the four numbers on the build task. The cost that matters is the direct play that becomes a remux plus an
     audio job.
5. **Old app.** The previous release's APK plays the same film exactly as before. There is no row, the stream is
   direct, and the sound is today's.

## Later slices

### FR-14 — The Samsung switch

The same row and the same FR-2 store, in the Tizen shell's *Audio & Subs*. Samsung sends `night_sound` on the requests
of FR-3. The server needs nothing new if the Samsung app declares `hls_audio_renditions` for that play. If it does not,
the slice says how its audio is carried.

### FR-15 — A Cast speaker's copy

DEB-8494's speaker copy (`SoundStreamRequest`, `stereoSound`) gets `night_sound` and the same chain. The speaker's copy
then follows the switch.

### FR-16 — 5.1 kept with Night sound on

For a device that plays 5.1, a levelling chain that keeps six channels: the centre raised and the same candidate's
levelling, with AAC 5.1 or AC-3 per FR-313-5a.

## Notes

*(Dated notes for FR-8's pick and FR-13's load numbers go here.)*
