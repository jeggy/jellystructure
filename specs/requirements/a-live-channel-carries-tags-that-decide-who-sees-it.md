# A live channel carries tags, and an account's tag lists decide who sees it

Task: DEB-11491

> Owner, DEB-11491, 2026-12-28: *"How do I get these to my users? Currently users only get access to things through
> tags. But I can't add tags to these live channels/stations."*

**Owner's answers** (DEB-11491 decision bundle `e4251369`, 2026-12-29):
- **Tags per channel**, with the tag picker the Library and Music pages already use. This was chosen over one tag
  list for the whole lineup, and over letting Live TV skip the tag filter. Skipping the filter would have meant tuning
  under the server's key, which undoes DEB-2520.
- **Every channel starts untagged on release day.** The owner tags channels in the admin. No release and no migration
  changes who can watch what.

## Scope

Backend and admin. The label is `jellystructure-admin`.

- **Amends** `a-tag-filter-holds-on-every-ravilo-surface.md` (DEB-2518). Its owner's answer that tag-filtered viewers
  get *"no Live TV"* rested on *"no live channel carries a tag"*. That stops being true here, so a tag-filtered viewer
  gets the channels that carry one of their tags. The file carries a dated pointer to this one.
- **Amends** `songs-and-albums-carry-jellystructure-tags-and-a-tag-has-a-scope.md` (DEB-3701) FR-1 to FR-4: the scope
  gets a sixth group, *Live TV* (FR-4). The file carries a dated pointer to this one.
- **Fills in** Phase 147 §E (*"which channels each may see … rides the existing Phase 142 user policy"*) and R177's
  *"restricted viewers see only permitted channels"*. Both stay true. What changes is that the admin can now decide
  what "permitted" means for a channel. Phase 147 carries a dated pointer to this one.
- **Radio stations are channels.** Everything here applies to a station exactly as to a TV channel, including the
  Radio row on Music home.
- **The viewer's path does not change.** Since DEB-2520 the channel list, the guide and the Music-home Radio row ask
  Jellyfin which channels the viewer's account may see (`LiveTvService.visibleChannelIds`, the server key with
  `userId=`), and the tune runs under the viewer's own sign-in. A tag in Jellyfin therefore decides all four.
- **The constitution does not change.** The record of a channel's tags is jellystructure's (`livetv.json`), and
  Jellyfin holds a copy. That is invariant #6's shape. Nothing locks a Jellyfin field.
- **Clients:** none. Lists change length, and no `/api/tv` field is added, removed or retyped (FR-10).

## What is true today (read 2026-12-29)

**In jellystructure:**
- The lineup lives in `$dataDir/livetv.json` (`LiveTvStore`). It holds one `LiveTvChannelOverride` per Jellyfin
  channel id: `shown`, `number`, `order`, `display_name`, `category`, `kind`, `unavailable`, `is_new`, … Nothing in it
  is per user, and the *In Ravilo* switch applies to every viewer.
- `visibleChannelIds(device)` caches Jellyfin's answer per account for 2 minutes. The cache key is the account's
  libraries and tag lists.
- `JellyfinClient.updateItemTags` already sets one item's `Tags` with a read-modify-write. `MusicTagSync` uses it for
  songs (DEB-7166), and replaces only the tags `js-tags.json` defines: `had.filter { it !in ours } + wanted`.

**In Jellyfin 12.1** (read from the source, still to be measured, see Acceptance):
- A live channel is an ordinary item (`LiveTvChannel`). `POST /Items/{id}` with an administrator's key sets its
  `Tags`, and has no special case that refuses a channel.
- Jellyfin applies an account's allowed-tag and blocked-tag lists to channels as to any item. DEB-2518 measured that an
  account whose only allowed tag is the household's sees none of the channels.
- On a guide refresh, `GuideManager.GetChannel` replaces a channel's `Tags` **only when the tuner supplies some**
  (`if (channelInfo.Tags is not null) item.Tags = channelInfo.Tags`). The M3U reader never supplies any: `group-title`
  goes to `ChannelGroup`. All three of prod's tuners are M3U, so tags written onto a channel stay through a refresh.
- Jellyfin adds `Kids` to a channel by itself when its programmes are for children (`RefreshChannelsInternal`).
- A channel that Jellyfin recreates (a tuner removed and added again, a changed channel id) comes back as a new item,
  with a new id and no tags.

## Requirements

**FR-1 — A channel carries jellystructure tags.**
- `LiveTvChannelOverride` gains `js_tags`, a list of tag names. An absent list reads as empty, so an older
  `livetv.json` needs no migration.
- The names come from `js-tags.json` (`JsTagStore`), as on every other item. A name that is not defined there is
  refused.
- `js_tags` is the record. Jellyfin holds a copy (FR-5), and a failed send never undoes a tag.
- The tags do not depend on *In Ravilo*. A hidden channel keeps and sends its tags, so showing it later needs no second
  step. An *unavailable* channel keeps its tags in the record, and they are sent again if Jellyfin lists the same id
  again.

**FR-2 — The admin's channel lineup has a Tags column.**
- **Where.** *Ravilo → Live TV → Channel lineup*. The column sits between *Category* and *Guide*.
- **What each row shows.** The book row's shape (`mtBookRow`): one `chip` with a `tag-dot` per tag, each with a menu
  holding *Remove*, then a dashed *＋* chip.
  - The *＋* opens the tag dropdown the film detail page uses, offering only tags whose scope covers *Live TV*
    (FR-4).
  - A tag the channel already carries outside its tag's scope keeps its chip, drawn dashed and titled *outside this
    tag's scope* (DEB-3701 FR-3).
- **The help line** above the table gains one sentence: *Tags are sent to Jellyfin: an account with an allowed-tag
  list sees a channel only when it carries one of those tags, and an account with a blocked-tag list never sees one
  that carries a blocked tag.*
- **The search box** matches a channel's tag names as well as its name.
- **No new CSS.** The chip, the dot, the menu and the dropdown are classes `wf.css`/`app.css` already have. If the
  column cannot fit at 412 px, the row's tags wrap under the channel name. The admin's mobile rule
  (`check-mobile-css.sh`) holds.
- **Amendment, 2026-12-29 (DEB-11675): the tags sit under the channel name, at every width.** The lineup is a
  fixed-layout table whose seven measured widths and whose phone card's cell positions are written as `td:nth-child(n)`
  rules in `wf.css`. A *Tags* cell between *Category* and *Guide* renumbers *Guide* and *Status* and so breaks both, and
  drawing it properly is a design round, not "no new CSS". The wrap fallback above is therefore the layout: the chips are
  a second line in the *Channel* cell (`mtChannelRow`, the book row's markup), the table keeps its eight columns, and no
  CSS changes. A *Tags* column of its own is a design question for the owner.
- The admin renders the server's answer only. An add or a remove repaints the row from the response, never
  optimistically.

**FR-3 — The admin API.**
- `GET /tv/admin/livetv/channels` returns `js_tags` on each channel, as an optional field.
- `POST /tv/admin/livetv/channels/{id}/tags` with `{"tag": "…"}` adds one tag, and
  `DELETE /tv/admin/livetv/channels/{id}/tags/{tag}` removes one. Both answer the channel as `GET` returns it.
- **The server enforces the scope,** not only the picker. Adding a tag whose scope does not cover *Live TV* answers
  `409` with *‹tag› is not used for Live TV*. A removal is never refused.
- An unknown channel id answers `404`, and an undefined tag name answers `400`.
- These are admin-session routes, like the rest of `/tv/admin/livetv/`.

**FR-4 — The tag scope gets a Live TV group.**
- `TagScope.KEYS` gains `livetv` after `audiobooks`, labelled *Live TV*. Its items are live channels and radio
  stations.
- *Metadata → Tags*, *Used for* row: the chips read *All · Movies · TV · Music videos · Music · Audiobooks · Live TV*.
- A tag scoped *All* covers Live TV, so every tag that exists today with an empty scope is offered on channels at
  once. A tag with a narrower scope is offered on channels only after *Live TV* is ticked on it.
- The tag card's count includes channels. *View in library* is not offered for channels. The tags page says
  *‹n› live channels* on the card's count line instead.

**FR-5 — A channel's tags reach Jellyfin.**
- **How.** `JellyfinClient.updateItemTags`, with `MusicTagSync`'s rule: `had.filter { it !in definedTags } + wanted`.
  - Only the tags `js-tags.json` defines are jellystructure's to change on the channel.
  - Any other tag stays exactly as Jellyfin has it. That covers Jellyfin's own `Kids` and any tag set by hand in
    Jellyfin.
  - No field is locked.
- **When.** At once on every add or remove (FR-3), and on the two removals the tags page makes (below).
- **A tag definition is deleted** (`DELETE /api/tags/{name}`). The route strips the tag from every channel's record,
  beside its `musicTags?.strip(name)`, and removes it from each of those channels in Jellyfin at once. By then the name
  is no longer in `js-tags.json`, so that one send counts the deleted name as jellystructure's. Otherwise the rule above
  would keep it on the channel as a foreign tag.
- **A scope is narrowed and the operator removes the tag from what falls outside it** (DEB-3701 FR-4,
  `remove-outside-scope`). Channels count in the number the modal shows, and the removal takes the tag off them in the
  record and in Jellyfin.
- **Never to an unavailable channel.** It has no item in Jellyfin.

**FR-6 — Checked, and repaired.**
- **When it runs.** After every channel sync (the guide refresh and the admin's *Refresh from Jellyfin*), and on its
  own at most once an hour.
- **What it does.** A pass compares each available channel's record with the tags Jellyfin answers. Where they differ
  in the tags `js-tags.json` defines, it sends the difference the FR-5 way.
- **Failures.** A send that failed is found again on the next pass. It is never retried in a loop.
- **Logging.** A channel whose read answers `404` is counted, and the pass logs one line with the count, not one per
  channel (DEB-7316's shape).
- **Why.** This is what puts the tags back after anything in Jellyfin drops them. It also covers a backend that was
  down while the operator tagged.

**FR-7 — A viewer sees the change at once.**
- When a send in FR-5 or FR-6 answers *updated*, the per-account cache behind `visibleChannelIds` is dropped for every
  account. The next channel list, guide or Radio row asks Jellyfin again.
- Without this, the 2-minute cache would keep a newly tagged channel from a viewer, and keep a channel whose tag was
  just removed, because the cache key holds the account's tag lists and not the channel's.
- **Nothing else on the viewer's path changes.** `homeChannels`, `guide`, the Radio row and `tune` already ask Jellyfin
  per account. The tune's `404` for a channel the viewer cannot see stays as DEB-2520 built it. A tag removed during a
  programme does not end a tune already playing (DEB-3067's rule for *hide*).

**FR-8 — A recreated channel starts again, untagged.**
- A channel Jellyfin lists under a new id is a new channel to jellystructure. As Phase 147 C1 says, it arrives hidden
  and badged *new*. It carries no tags until the operator gives it some.
- The old id's row becomes *unavailable* and keeps its record, as today. Nothing tries to guess that the two are the
  same channel.

**FR-9 — Release day changes no one's access** (owner's answer).
- No build slice, migration or startup step writes a tag onto any channel.
- After the release, every account that saw no channels still sees none until the operator tags a channel.
- Every account with no tag lists still sees every shown channel, as today.

**FR-10 — The wire is unchanged.**
- `/api/tv` gains nothing and loses nothing.
- The admin channel payload gains the optional `js_tags`. A tag's `scopes` may now hold `livetv`: an older admin build
  ignores a key it does not know, and an older backend refuses it with the 400 it already gives an unknown key.
- `WireCompatTest` passes unchanged.

## Acceptance

**First, measured on a throwaway Jellyfin 12.1.0 container with an M3U tuner** (stand-in channels from a local file;
two throwaway accounts, one with the allowed list `[livetag]` and one with the blocked list `[livetag]`; the measurement
goes on the build task before the Kotlin is merged):
- **Untagged.** The allowed-list account lists 0 channels. The blocked-list account lists all of them.
- **Tagged.** After `updateItemTags` puts `livetag` on one channel:
  - the allowed-list account lists exactly that channel;
  - under that account's own token, `PlaybackInfo` and `LiveStreams/Open` succeed for that channel;
  - the blocked-list account no longer lists it.
- **Through a refresh.** After a guide refresh (*Refresh Guide* task), the tag is still on the channel, and the two
  accounts list as before.
- **Jellyfin's own tags.** A `Kids` tag Jellyfin put on a channel survives a jellystructure add and remove.

If the refresh drops the tag, FR-6's pass is what keeps it. The build task then says so, and the pass also runs right
after Jellyfin's guide-refresh task finishes.

**In tests:**
- `LiveTvStore` round-trips `js_tags`, and an older file without the field reads as empty.
- Through the admin routes: an out-of-scope add answers `409`, an undefined tag `400`, an unknown channel `404`, and a
  removal of an out-of-scope tag succeeds.
- The sync: a channel with `Kids` plus a hand-set tag keeps both while a js tag is added and removed. A record that
  matches Jellyfin posts nothing. An unavailable channel is never sent to.
- Deleting a tag definition takes it off a channel's record and out of Jellyfin's copy. Removing outside the scope
  counts and removes channels.
- An *updated* send drops the viewer-channel cache. The next `visibleChannelIds` asks Jellyfin.
- `TagScope`: `livetv` is a key, *Live TV* is its label, and an *All* tag applies to it.
- `WireCompatTest` is unchanged.

**On a device, by QA, after the release is on prod** (with `qa-viewer-sso`, whose only allowed tag is the household's):
- **Before.** With no channel tagged, the account sees no *On now* row, an empty guide and no Radio row on Music home.
- **Tagged.** After the operator tags one TV channel and one station in the admin, within a minute the account sees
  that channel in *On now* and in the guide, and that station in the Radio row. Both play.
- **Removed.** After the tag is removed, both leave the lists, and the one playing keeps playing to the end of that
  tune.
- **Unchanged.** The admin account sees every shown channel throughout.
