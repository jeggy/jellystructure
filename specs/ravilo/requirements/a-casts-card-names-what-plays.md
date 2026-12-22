# A cast's card names what plays

Task: DEB-8622

> Owner, 2026-12-14, with a screenshot of a phone's *Afspiller nu* sheet for the Køkken hub during a QA run: *"Some qa
> is happening and i see this. But this is not showing enough information within the notification nor in Google Home
> app. Please investigate this and create these tasks, so it'll report everything properly"*

## Scope

Films and episodes played by `ravilo-cast` on any Cast receiver: a Chromecast, a Nest Hub, a TV's built-in Cast. The
work covers the media metadata the receiver reports to every Cast controller, and the two things that follow from it:
Ravilo's own phone card (R356) and Google's previous/next for an episode. The controllers that name what plays from that
metadata are Ravilo's own card on the sending phone, the Google Home app, and a sender's own cast dialog. Play services'
remote-control card on a phone that did not start the cast (`cast_rcn_media_session`) is not one of them: it names the
receiver app and the Cast device only, and only its controls are in scope (amendment 2026-12-22). Music and radio
already report a full song card (286 FR-286-3, FR-R356-4, DEB-2660) and are unchanged. The receiver's screens, the streams, the server's playback reporting and R384's countdown
are unchanged.

Wire: additive fields on `CastLoadData`, `CastEpisode` and `CastReceiverMessage` (FR-5). No route, migration or
string. The receiver ships with the backend, so a backend deploy delivers the receiver's half, and the senders' half
reaches users with the next client releases. No design surface: the card is the platform's.

## What happens today

The screenshot shows the title *Episode 8*, a generic bars placeholder where the picture belongs, the app's icon, a
seek bar, and previous and next greyed out. It shows no series, no season or episode number and no picture. The run
was the *Are you still watching?* QA on the Chromecast (DEB-5922). That run lets several episodes advance by
themselves.

Four gaps, read in `ravilo-cast` `Receiver.kt` and the senders:

1. **The receiver's own loads report a bare card.** A sender's LOAD carries typed metadata: `MOVIE` with title,
   subtitle (the kicker) and the landscape still as its image (`castLoadRequest` on Android, `castLoadMedia` on the
   Mac, web and R378 relay, FR-R245-11). The receiver's intercept keeps that object and only rewrites title and
   subtitle. But every load the receiver makes **itself** builds an empty `MediaInformation`: the next or previous
   episode (`loadEpisode`), a restream after an audio or subtitle change (`reload`), a recovery restream (DEB-3105).
   The intercept then falls back to `GenericMediaMetadata` with a title and the kicker, **and no image**. So after
   the first episode the card has no picture, and the same happens to a film after its first track change.
2. **Nothing names the series.** The metadata is never `TV_SHOW`. `seriesTitle`, `season` and `episode` are never set.
   The series appears only if the sender's kicker happened to include it. The kicker is built differently on each
   road. A series' Play sends `S01E08` (`episodeLabel()`) while the series name sits unused in `EpisodePlayContext`.
   *Play there* (`startLoad`) sends no kicker and no art at all. The server's relay (`relayLaunch`) puts the
   **series** name in the title and `S01E08` in the kicker, which loses the episode's name, and it sends no episode
   list. `CastLoadData` has no field for a series, season or episode number. Play services' sheet showed one line,
   the title. An episode with no name of its own is titled *Episode 8* (the scan's fallback), so that line alone says
   nothing. The senders also hand a film's or episode's `artUrl` over as they got it, without making it absolute,
   which a song's cover always is.
3. **A film says only its title.** There is no year or release date unless the kicker carries one.
4. **Google's previous/next do nothing on an episode.** The queue interceptors (`QUEUE_UPDATE`/`QUEUE_NEXT`/`QUEUE_PREV`)
   act only when `music` is true. For a film or episode the request passes through to CAF, whose queue holds one item,
   and the film commands (`FILM_COMMANDS`) advertise no `QUEUE_*`. So the controls are greyed out even when the
   receiver holds a next episode (`nextEpisode()`) and the Ravilo remote can skip to it (R354).

Ravilo's own card on the phone that started the cast (R356, `CastSessionRemote`) is built from the receiver's `status`
message (title, kicker, art). It inherits gap 2.

## Requirements

**FR-1 — Every load the receiver makes reports the same card a sender's LOAD would.** That covers the next and previous
episode, an auto-advance, a restream after an audio or subtitle change, a recovery restream and a resumed or
transferred session (R371). Each reports the full metadata of FR-2 to FR-4 for the item that now plays, never a bare
`GenericMediaMetadata`. A restream of the same item reports exactly what it reported before. One function builds the
metadata from `CastLoadData` (with the episode list's entry for the current index). The receiver, the Android sender
(`castLoadRequest`) and the Mac/web/relay sender (`castLoadMedia`) all use it, so all three say the same thing. That
function lives in `shared` and is unit-tested there.

**FR-2 — An episode is a TV show.** `metadataType` `TV_SHOW` (2), with:
- `title`: the episode's title;
- `seriesTitle`: the series' name;
- `season` and `episode`: the numbers, when known;
- `subtitle`: `episodeKickerOf(series, episodeCode(season, episode))`, for example *Series · S01E08*. That is the line
  Ravilo already shows elsewhere (`episodeKickerOf` moves from `ravilo-ui` to `shared` so the receiver can use it), and
  it serves a surface that reads only title and subtitle;
- `originalAirdate`: when known.

A missing part is left out, never sent as an empty string. When the series is unknown (an old sender, FR-5), the
subtitle is the sender's kicker, as today.

**FR-3 — A film is a movie.** `metadataType` `MOVIE` (1), with `title`, `subtitle` (the release year, or the sender's
kicker when the year is unknown) and `releaseDate` when known.

**FR-4 — The card always has a picture.** `images[0]` is the landscape still or backdrop FR-R245-11 already names
(for an episode, the episode's still, else the series' backdrop). `images[1]` is the portrait poster (for an episode,
the season poster R194 chose for the TV's session card, else the series poster), for a surface that wants one. Both
URLs are absolute and load **without a header or a cookie**, as a song's cover already does for Google Home
(FR-R356-4). On an episode change the images change with the episode. A picture that is not known is left out; the
card never goes back to no image at all while the previous item's image is known.

**FR-5 — The wire carries the parts (additive).** `CastLoadData` and `CastEpisode` gain the optional fields
`series_name`, `season`, `episode`, `year`, `air_date` and `poster_url`. `CastReceiverMessage` gains `series_name`.
Every road that starts a film or an episode fills them where it knows them, with the episode's own name as the
title: a series' Play and Shuffle, a film's Play, casting from inside the player, *Play there* (`startLoad`, which
today sends no kicker or art either), a move (`moveLoad`), the Android TV relay (R378) and the server's relay
(`relayLaunch`, from `SessionItem.seriesName`). An older receiver ignores them. A newer receiver with an older sender keeps today's title and
kicker, but still keeps the sender's type and image (FR-1). No field is removed or retyped.

**FR-6 — Ravilo's own phone card names the series too.** The phone that started the cast shows the same two lines as
FR-2 on its R356 card: the title, then the *Series · S01E08* subtitle. Both come from the receiver's `status`
(`series_name` plus the kicker). The picture stays the art it shows today.

**FR-7 — Google's previous and next skip episodes.** For an episode cast with an episode list, the receiver advertises
`QUEUE_NEXT` while a next entry exists and `QUEUE_PREV` while a previous one exists. A next or previous from Play
services' card, the Google Home app, the Assistant or a display's remote, arriving as `QUEUE_UPDATE` with `jump` or as
`QUEUE_NEXT`/`QUEUE_PREV`, does what the Ravilo remote's next and previous do (`loadEpisode(±1)`, R354). That includes
ending a countdown or an *Are you still watching?* ask the way a sender's next does (DEB-5843). A film, or an episode
with no list, advertises neither, and the controls stay greyed out. Each interceptor is registered on its own, as
today's music ones are, so a framework build that refuses one loses that feature and nothing else.

## Acceptance

CI: the `shared` unit tests for the FR-1 metadata builder, covering:
- an episode with every part;
- an episode with no series (an old sender);
- a film with and without a year;
- a restream, which keeps the same card;
- the next episode's card;
- images in order, and a missing one left out.

Wire round-trip tests prove that an old `CastLoadData` without the new fields still decodes (FR-5).

On devices, filed as one QA row when the last slice lands. Devices: an Android phone that is **not** the sender, the
Chromecast or the Nest Hub, and a sender (phone or Mac).

1. Cast an episode of a series with more than one episode left. The Google Home app's card shows the episode's title,
   *Series · S01E08* and a picture. (Play services' card on the non-sender phone reads the receiver app's name and the
   Cast device's name whatever the receiver reports; it is not read for a title — amendment 2026-12-22.)
2. Let it advance to the next episode by itself, then do an audio-track change. After each, Google Home's card and the
   sender's Ravilo card still show a picture and the series. The episode number and picture follow the new episode.
3. Google's ⏭ on the non-sender phone's card plays the next episode. ⏮ goes back. On the last episode, ⏭ is greyed out.
   A film shows both greyed out. Only the controls are read here, not the card's text.
4. Cast a film. Google Home's card shows its title, its year and a picture, and keeps them after a subtitle change.
5. On the sender phone, Ravilo's own card reads the same title and *Series · S01E08*.
6. Music on a speaker: the song card is unchanged (FR-R356-4).

## Amendment 2026-12-14 (DEB-8626, slice 2 — FR-2, FR-3, FR-4, FR-5, FR-6)

Slice 2 builds FR-5's wire and the roads that fill it. Three facts it settled that the text above leaves open:

- **`CastEpisode.poster_url` is written only where it changes along the list.** A season's episodes share one poster, and the
  episode list rides inside the 48 KB message (`CAST_MESSAGE_BUDGET_BYTES`), so a sender writes the poster on an entry only when
  it differs from the entry before. A reader takes the nearest earlier entry's (`castEpisodePoster`), then the load's `poster_url`.
  `series_name` stays on the load; an entry's own wins when a sender sets it. An entry carries its `season`, `episode` and `air_date`.
  A multi-episode file's entry has no `episode`, and its kicker stands for the code.
- **The server's session carries the card's parts.** A session's `title` for an episode is its series' (the remote's line, DEB-2667),
  so the episode's own name was not on the server to put in a relay's or a move's LOAD. `SessionItem` and `SessionView` gain one
  optional `card` object: `episode_title`, `season`, `episode`, `year`, `air_date`, `poster_url`, absent for music and books and from an
  older backend. Additive; `title`, `subtitle` and `series_name` are unchanged. `relayLaunch` and the app's `moveLoad` title an episode by
  `card.episode_title` and fall back to `title` when it is absent. The poster they send is the series' (the server does not know a
  season poster is on disk), a sender's own start sends the season's, else the series'.
- **The phone's own card (FR-6) reads the merged status.** `status.series_name` is kept until the next `status`, and the status' `kicker`
  is then *Series · S01E08* (`castShownKicker`: a kicker that already names the series is left alone, and with no series it is
  as the receiver said it). `ended` also carries `series_name`; nothing else does.

A film's `releaseDate` is the load's `air_date`; its `year` is the subtitle (FR-3). `images[1]` is left out when no poster is known, and
a card with a poster and no still lists the poster alone. The Android Cast SDK's `MediaMetadata` writes no `subtitle` for a `TV_SHOW`
and spells dates `yyyyMMdd`; the sender's own LOAD metadata is replaced by the receiver's intercept (FR-1), so the card every controller
shows is the receiver's, and what is asserted of the SDK's JSON is the series, the numbers, the date and the pictures.

What CI cannot prove, for the QA row: the receiver's `TvShowMediaMetadata` branch on a real CAF receiver, and what Play services'
card and the Google Home app draw from it.

## Amendment 2026-12-22 (DEB-10153) — Play services' card on a non-sender phone is not ours to fill

Play services' own remote-control card on a phone that did **not** start the cast (`com.google.android.gms`
`cast_rcn_media_session`, notification tag `CastRCN`) shows the receiver app's name and the Cast device's name, never the
song, the episode or a picture. Its ⏮/⏭ do reach the receiver (on a speaker they moved the song, DEB-9372), so acceptance 3
still reads FR-7's controls on it.

This is measured, not assumed. On 2026-12-22 (DEB-9372, DEB-10153) Ravilo's receiver reported a full song card in its
MEDIA_STATUS and Google Home on the same phone drew it, while the card read `Ravilo, null, null`: *Ravilo* and the
speaker's name. The control (DEB-10154) put Google's own Default Media Receiver (`CC1AD845`) in Ravilo's place, with a
song's title, artist, album and cover in its MEDIA_STATUS, and the card read `Default Media Receiver, null, null` and the
speaker's name. DEB-9497 had measured the same on 2026-12-20, and `a-speakers-next-song-keeps-the-phones-card.md` already
reads its acceptance 4 that way (its amendment 2026-12-20). R356 recorded the same text in 2026-10, for a song and for a
film cast to a TV (*What was found*, 1). No receiver or sender change can fill the card. The one lever is the phone's own
setting, which no app can change (FR-R356-12). The *Now playing* sheet in the owner's 2026-12-14 screenshot did show the
receiver's title; which phone started that cast is not recorded, so no acceptance step relies on the sheet.

So the surfaces that name what plays are Ravilo's own card on the sending phone (R356, FR-6), the Google Home app, and a
sender's own cast dialog. The *Scope* and *Acceptance* 1–4 above are narrowed to match. FR-1 to FR-5 are unchanged: the
receiver still reports the full card, because those surfaces read it. A QA row that reads this card's text for a title
records the limit and points here. It does not file a FAIL.
