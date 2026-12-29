# Phase 147 — Live TV configuration in jellystructure (FR-LTV1)

> Jellyfin already supports **Live TV** (tuners + program guide, set up in Jellyfin). This phase lets
> jellystructure **surface that Live TV into Ravilo** and organize how it appears — it does **not** manage
> tuners or guide data. The operator picks which channels appear in Ravilo, sets their number, logo &
> order, chooses the guide refresh cadence, and handles the fact that Jellyfin's channel lineup changes
> over time. The TV-side viewing experience is **[Phase R177](../ravilo/requirements/phase-R177-livetv-viewing.md)**.
> Design mockup: **`design/app/livetv.html`** (new "Live TV" item in the Ravilo sidebar section, Phase 148).

## Goal
An admin can enable Live TV in Ravilo, curate the channel lineup (show/hide · number · logo · order ·
category), set the EPG refresh cadence, and see + resolve lineup changes — all against Jellyfin's Live
TV, which stays the source of truth for tuners and guide.

## Current state (verified)
- jellystructure has **no Live TV surface**. Ravilo streams library media through `/api/tv/**` brokered
  to Jellyfin; there is no channel/guide concept anywhere.
- Jellyfin exposes Live TV over its API: `GET /LiveTv/Channels`, `GET /LiveTv/Programs` (the guide),
  channel images, and a stream endpoint per channel. Tuners + guide are configured in **Jellyfin ▸ Live TV**.
- The constitution holds: jellystructure is the metadata/organization layer; Ravilo streams from Jellyfin.
  Live TV fits that model — jellystructure reads Jellyfin's channels/guide and stores only *presentation*
  overrides; the actual live stream is brokered like any other playback.

## Requirements

### A. Connection & status
1. A **Live TV** admin page (its own item in the Ravilo sidebar section — Phase 148) with a master
   **"Live TV in Ravilo"** enable toggle, a connection/status badge (reachable via Jellyfin), a
   **Test connection**, and a **Refresh from Jellyfin** action.
2. A status summary: channels discovered, channels shown in Ravilo, guide-data kind, last-synced time.
3. A persistent note that tuners + EPG are managed in Jellyfin; jellystructure never touches the tuner.

### B. Channel lineup (the core)
1. Read the channel list from Jellyfin and present it as an editable lineup. Per channel, jellystructure
   stores **presentation overrides keyed by the Jellyfin channel id** (never a positional index):
   `shown` (appears in Ravilo), `number`, `order`, `logo` (use Jellyfin's channel logo; allow an override),
   `category` (News · Sport · Kids · … — operator-assigned grouping, since Jellyfin categories are sparse).
2. UI: a table with drag/`▲▼` reorder, a **show-in-Ravilo** toggle, editable number, logo chip, category,
   and a per-channel **guide** indicator (has EPG data or not). Filters (all · shown · hidden · new ·
   unavailable) + search.
3. Channels are read-only facts from Jellyfin; only the overrides are jellystructure-owned. Nothing here
   edits Jellyfin.

### C. Lineup changes over time (required — the lineup is not static)
1. On each sync, diff Jellyfin's current channels against the stored overrides:
   - **New** channels (present in Jellyfin, no override yet) default to **hidden** and are badged
     "new since sync" — so the Ravilo layout never changes on its own when the provider adds channels.
   - **Removed** channels (an override exists but the channel is gone from Jellyfin) are flagged
     "no longer in Jellyfin" and offered for one-click removal from the layout; until removed they must
     degrade gracefully everywhere (guide/Home/player skip them).
2. A "Lineup changed" banner summarizes `N new · N unavailable` with **Show new** / **Remove missing**
   bulk actions.

### D. Guide (EPG)
1. **EPG source** selector (Jellyfin's guide by default; optional custom XMLTV URL) and a **refresh
   cadence** (15 min / hourly / 6 h / daily) governing how often jellystructure re-pulls now/next + the
   full schedule for Ravilo.
2. No guide *authoring* — jellystructure only chooses source + cadence and caches the result.

### E. Per-user access
1. Which users get Live TV, and which channels each may see, is a **Ravilo-config** concern (global vs
   per-user, like the rest of the Ravilo layout) — see Phase 148 / R177. This phase is the global lineup +
   connection; it only needs to expose the data the per-user layer filters.

### F. How Live TV surfaces in Ravilo (no top-nav tab)
1. Live TV is **not** exposed as a Ravilo top-nav tab. It's surfaced on the Ravilo **Home** — a Home
   **“On now”** row (with a configurable position) and/or a **Live TV collection** in the rail.
2. These placement controls live in the **Ravilo Home layout editor** (Phase 148, `?tab=layout` → a
   “Live TV on Home” section), **shown only when Live TV is enabled on this page**. Disabling Live TV here
   removes that section — and Live TV — from Home. This page owns the *connection + channel lineup*; the
   Home editor owns *placement*. The TV renders it per **R177 §A**.

## Non-goals
- **No tuner or guide management** — HDHomeRun / M3U / XMLTV setup stays in Jellyfin.
- **No DVR / recordings** in v1 (live viewing only).
- **No transcoding/stream config** — live playback is brokered through the existing playback path.
- No per-channel parental logic here (rides the existing Phase 142 user policy on the Ravilo side).

## Acceptance
- With Jellyfin Live TV connected, the Live TV page lists Jellyfin's channels; toggling show/hide, number,
  order, logo and category persists as overrides keyed by channel id and drives what Ravilo shows.
- Adding a channel in Jellyfin surfaces it as **new + hidden** (Ravilo unchanged until shown); removing one
  flags it **unavailable** and it disappears from Ravilo once pruned.
- EPG source + cadence are configurable; the guide Ravilo renders reflects them.
- Everything is read-only against Jellyfin; no tuner/guide edits originate here.
- Live TV surfaces per the placement config (Home “On now” row and/or a Live TV collection) — **never as a
  Ravilo top-nav tab**.

### Amendment 2026-10-27 — radio stations (DEB-2628)
Jellyfin's radio channels (`ChannelType: "Radio"`) sit in the same lineup as the TV channels, and arrive hidden and
badged *new* like any channel (C1). Each sync stores the channel's kind (`tv` or `radio`), so a restart never loses it.
- **B2:** the lineup table marks a station with a small radio mark beside its name.
- **B2:** the filters gain *Radio*.
- **A2:** the overview's counts include stations as channels.

The TV-facing endpoints send stations only to a client that asks with `radio=1`. See
[`radio-plays-beside-the-live-channels-and-on-music-home.md`](../ravilo/requirements/radio-plays-beside-the-live-channels-and-on-music-home.md)
FR-1 to FR-3 and FR-12.

### Amendment 2026-10-30 — the operator sets the kind (DEB-3039)
Jellyfin 12.1.0 lists every channel as `ChannelType: "TV"`, whatever the M3U says, so the sync cannot find the stations.
- **B2:** each lineup row has a **Type** control, *TV* or *Radio*. It is the one place a channel becomes a station.
- A sync seeds a channel's kind from Jellyfin's `ChannelType` only until the operator has set it; after that the
  operator's choice is kept across syncs and restarts.

See the radio spec's amendment of 2026-10-30 (DEB-3039).

### Amendment 2026-10-30 — now/next follows the clock (DEB-3067)
D1 has the cadence govern now/next as well as the full schedule. That cannot stand beside the radio spec's FR-10 (*"so
the title turns over on its own"*) or R177 B1 (the tile shows the *current* program): a one-hour cadence would leave a
finished programme on screen for up to an hour. The code is worse than D1. `lineup()` builds `current_program` from the
snapshot `sync()` took, and `sync()` runs only at backend start, on an admin page open and on *Refresh from Jellyfin*, so
DEB-3026 found a programme still current two hours after its end. Tróndur's decision, on DEB-3066:

- **D1, as amended:** the cadence governs the full schedule grid (`GET /tv/livetv/guide`) and nothing else. The admin's
  label, *Refresh the guide every*, already says that.
- **A programme that has ended is never served as the current one.** A programme whose `end_ms` is at or before now is
  `current_program: null`, whatever the snapshot holds. This binds every reader of `lineup()`: `/tv/livetv/channels`,
  `/tv/music/home` and the admin's channel list.
- **Now follows the clock: when the listed programme ends, we re-read it.** A read re-reads `/LiveTv/Channels` before it
  answers when the snapshot holds an ended programme, or holds no channels at all. A channel in a gap between programmes
  (next bullet) also triggers one when the snapshot is over 60 s old.
  - It happens on read, with no timer: when nobody is reading, nothing is on screen and Jellyfin is not called.
  - Concurrent readers share one re-read, and there is at most one every 5 s whatever triggered it.
  - It replaces the snapshot and nothing else: no lineup diff, no `lastSyncedAt`, no `notifyGlobalConfigChanged`. A
    programme ending is not a config change, and a push would make every client re-fetch on every hour. New and removed
    channels stay `sync()`'s.
  - If Jellyfin does not answer, the ended programme is still not served and the rest of the snapshot stands.
- **A gap between programmes keeps the guide.** `has_guide`, and so B2's guide indicator, stays true through a gap. The
  radio spec's amendment of 2026-10-30 (DEB-3067) defines it and what a gap reads on screen.
- **Not changed:**
  - The wire's shape. `current_program` is already nullable, and every client already draws its absence.
  - `next_program`, which the server has sent as null since this phase was built. R177's *next-up* and the radio
    player's *Next* line have never had anything to draw, and this amendment does not fill them.
  - A tile on a page that is left open. It is as fresh as its page's last read, and no client gains a timer for it.

### Amendment 2026-11-07 — `next_program` is filled (DEB-3561)
The DEB-3067 amendment above leaves `next_program` null, and says so. The radio spec's FR-8 draws a *Next* line under the
programme on now, and DEB-3030's QA found it never shown on a station that has a next programme in the guide. So the
server fills it. This supersedes that one *Not changed* bullet; the rest of that amendment stands.

- **`next_program` on `GET /tv/livetv/channels`** is the earliest programme Jellyfin lists that starts at or after the end of
  `current_program`, or after now when there is none (a gap). It is `null` when Jellyfin lists nothing later within the
  next 24 hours. The field was already on the wire and nullable; nothing is added, retyped or removed, so an installed
  client that ignores it is unaffected.
- **It comes from the same read as `has_guide`.** Every snapshot takes one `/LiveTv/Programs` call for all channels, not only
  those without a programme on now. It follows the clock as `current_program` does: `lineup()` picks it from what that read
  listed, and the re-read when a programme ends refreshes it. A Programs call Jellyfin does not answer leaves the last
  `next_program` as it was.
- **The client re-reads the lineup at every programme end**, not once: a station left on across several boundaries turns over
  each time, in the audio layout and in the Now/Next overlay.

### Amendment 2026-12-12 — the page on a phone, and the lineup fits its card on a desktop (DEB-8239)
On a phone the page was 894 px wide at both 412 and 375 px, so mobile Chrome zoomed the whole page out to about 45 %. The cause
is the B2 lineup table: eight columns, 859 px, with no scrolling parent. The round is
`design/incoming/2026-12-11-livetv-lineup-on-a-phone/` (commit `89d59dfc`). Its `lineup-round.css` is the source for every rule
below, sections 3 and 4A. On 2026-12-11 the owner picked **option A, a card per channel**, and agreed to fix the desktop
faults the round found in the same change.

**On a phone (`@media (max-width: 640px)`, the admin's existing narrow tier; no new breakpoint):**
- **B4 — the page is no wider than the screen.** At 375 and 412 px, `document.documentElement.scrollWidth` equals the
  viewport on this page, with the stand-in lineup or any longer one.
- **B5 — a card per channel.** Each lineup row is drawn as a card built from the same markup, with no second renderer.
  - The cells keep their DOM order and are placed on a grid of four columns, `68px 86px minmax(0,1fr) 44px`:
    - line 1: the logo and the name field, with the *In Ravilo* toggle in the right-hand rail;
    - line 2: `#` number and the category field;
    - line 3: the guide badge, the Type select and the *Shown*/*Hidden* word;
    - the ▲▼ pair is stacked in the rail across lines 2–3;
    - a line 4 appears only for *✦ New since sync*, or for *No longer in Jellyfin* with *Remove from layout*.
  - The column headings are not drawn. The `#` before the number is CSS punctuation, not a string.
- **B6 — thumb-sized, inside the lineup only.**
  - Every lineup text field, the Type select and the search field are 16 px text and at least 44 px tall, so iOS does not
    zoom on focus.
  - ▲ and ▼ (`.ord button`, not a `.btn`) are 44 × 44 px.
  - Nothing else is sized here. The filter chips, the toggle, and the lineup's and banner's buttons are shared `.chip`,
    `.toggle` and `.btn`, so they take the admin-wide touch tier of
    [`the-admin-is-sized-for-a-thumb-on-a-touch-screen.md`](the-admin-is-sized-for-a-thumb-on-a-touch-screen.md)
    (DEB-8244, `@media (pointer: coarse)`). Under that tier, a chip is 36 px to see with a 44 px hit area, by the owner's
    pick. The round drew the chips at 44 px as a stand-in, and FR-4 there supersedes it. No rule in this amendment sizes
    `.fchip`, `.toggle` or `.btn`.
- **B7 — a hidden channel is marked, not dimmed.**
  - Measured: the 0.5 fade puts a hidden row's name at 2.96:1 (light) and its *Hidden* word at 2.08:1, against a floor of
    4.5:1, and no opacity rescues the `--ink-soft` text.
  - On a phone, a hidden channel's card is therefore unfilled with a dashed edge, at full ink.
  - An unavailable channel's card carries the shipped `--bad` 10 % wash as its surface, with a `--bad` edge, at full ink.
  - The fenced `.lineup tr.off.new td { opacity: 1 }` (FR-12 of the radio spec) is unchanged.
- **B8 — an unavailable channel says so.** `renderLineupBody` adds `<span class="badge bad ltv-gone-say">No longer in
  Jellyfin</span>` before *Remove from layout*. The badge is `display: none` above 640 px, so the desktop does not change.
- **A4 — the rest of the page fits.**
  - The Guide card's inline `width:340px` becomes the class `ltv-guidecard`: 340 px above 640 px, the column's width below.
  - The search field takes the whole line.
  - The Source card's four readings are a 2 × 2 grid.
  - The *Lineup changed* banner wraps: its sentence on one line, its two buttons on the next.

**On a desktop (the owner agreed to these changing the desktop page):**
- **B9 — the lineup fits its card.**
  - At 1280 px and wider, no lineup column runs past the card's right edge. At 1280 it did: the table was 1045 px in a
    922 px card. The causes are the name `<input>` asking for its default 20-character width inside a table cell, and
    column widths that disagree with their content (Type is declared 86 px around a 110 px select).
  - Between 641 and 1279 px, the table may scroll sideways inside its card, but it never widens the page.
  - **The name field is never squeezed to make room (added 2026-12-12, after the first build, `435f89141`).**
    - At every width above 640 px, the channel name field is at least 200 px wide. On a station's row, the 200 px is the
      name's slot: the radio mark and the field together (the field itself is about 183 px). The mark is part of how a
      station's name reads, and shrinking Category to buy 17 px for the field alone would cost a field someone types into.
    - Between 641 and 1279 px, the table scrolls in the shape it has at 1280; it is not crushed to its minimum first.
    - Why: the first build set `.lineup .nameinput { width: 0 }`. That made the Channel column, the only `<th>` without a
      declared width, absorb the whole squeeze. The name field came out at 124 px at 1280, and at 42 px between 641 and
      about 1300, where a radio channel's name field was empty.
    - Part of the room comes from columns sized by their heading words rather than their controls. *Order* and *In Ravilo*
      render 62 and 81 px wide around 22 px buttons and a 25 px switch.
- **B10 — the lineup's hint says what the page does.** It reads *"Reorder with ▲▼ · toggle to show a channel in Ravilo ·
  category is a free-text label (Jellyfin doesn't provide one). Hidden channels stay in Jellyfin — they just don't appear on
  the TV."* Nothing on the page drags, at any width.
- **D3 — the Guide card's hint is a hint.** *"How often jellystructure re-pulls…"* is drawn in the shared hint style
  (`.field .hint`: .76rem, `--ink-soft`). Today it sits outside a `.field`, at body size.
- **Not changed:** the desktop's hidden-row fade. It fails 4.5:1 on a desktop too, but changing it changes the desktop's
  look, so it waits for a round of its own.

**Not changed anywhere:** the wire, the server, B2's controls and their behaviour, and the filters and search. The number
stays read-only, as it ships. B2's "editable number" has never been built; that gap is older than this amendment and is not
closed here.

### Amendment 2026-12-28 — a hidden channel on the desktop is marked, not dimmed (DEB-8330)

This replaces the *"Not changed: the desktop's hidden-row fade"* line of the 2026-12-12 amendment.
- Drawn in round DEB-11440 (`design/incoming/2026-12-28-admin-three-marks/`: `marks-round.css` §5 and `REPORT.md`).
  The rules below are its `:where(.m3-la)` rules, with the `:where()` dropped.
- The look is option **A**, the round's recommendation. The owner picked A on 2026-12-28 (decision `c329ef17`, bundle
  `0473aa21`), so B11 is built as written.

**Measured** by the round, composited over the card: the shipped `.5` fade puts a hidden row's name at 4.07 : 1 (dark) and
3.22 : 1 (light), and *Hidden* at 2.43 / 2.12. The `.55` fade on an unavailable row puts its name at 4.60 / 3.84. The floor
is 4.5 : 1, and no opacity value rescues *Hidden*.

- **B11 — on a desktop, a hidden or unavailable row is drawn at full ink, and marked.**
  - **No fade.** The `opacity` declarations go from `.lineup tr.off td` and `.lineup tr.removed td`. The unavailable row
    keeps its `--bad` 10 % wash. The phone's cards already set `opacity: 1`, so they are unchanged.
  - The fenced `.lineup tr.off.new td { opacity: 1 }` (FR-12 of the radio amendment) stays as it is. It is now
    redundant, and harmless.
  - **Hidden: a dashed rule down the row's left edge.** Above 640 px:
    ```css
    .lineup tr.off td:first-child {
      background-image: repeating-linear-gradient(180deg, var(--ink-soft) 0 5px, transparent 5px 9px);
      background-size: 3px 100%; background-repeat: no-repeat; background-position: left top;
    }
    ```
    - It is 3 px, 5 on and 4 off, in `--ink-soft`: 5.35 : 1 (dark) and 5.77 : 1 (light) against the card.
    - It is a background, not a border. Under `border-collapse`, a border on one row's first cell would shift that
      column in every row.
    - It outranks the hover rule (`.lineup tr:hover td`), so the rule stays drawn under the pointer.
    - A hidden channel that is still badged *new* carries the rule too, at full strength. It is hidden.
  - **Unavailable: a solid rule in the bad colour.** Above 640 px:
    - `.lineup tr.removed td:first-child { box-shadow: inset 3px 0 0 var(--bad); }`, which is 4.44 : 1 in dark.
    - In light, `--bad` is 2.40 : 1 on the wash, so the rule uses the light theme's shipped bad ink instead:
      `[data-theme="light"] .lineup tr.removed td:first-child { box-shadow: inset 3px 0 0 #ad3528; }` (5.56 : 1).
  - **Unavailable says so on a desktop too.** B8's `.ltv-gone-say` badge (*No longer in Jellyfin*) is shown above 640 px
    as well, with `margin-right: 8px`, because the Kotlin emits it with no space before *Remove from layout*. It
    wraps above the button, and the row grows by about 15 px.
  - **Tested on a 40-row lineup:** the dashed column picks out the hidden rows at a glance.
  - **Guards.** `check-mobile-css.sh` fences B8's `.ltv-gone-say { display: none; }`. That line is replaced by one
    for the badge shown at every width. A new line fences the dashed `.lineup tr.off td:first-child` rule. The
    phone's B7 line (`.lineup tr.removed td { opacity: 1; }`) stays.
- **Not changed:** the phone's cards (B5–B8), the wire, the filters, any wording, and every shown row.

**Acceptance (B11).** At 1280 px, in both themes, with the round's nine stand-in channels:
1. Every word in a hidden, a new and an unavailable row has a computed `opacity` of 1.
2. A hidden row shows the dashed left rule, including while hovered.
3. An unavailable row shows its solid left rule and *No longer in Jellyfin*.
4. At 412 px, the cards look as they did before.

## Scope
The admin half of Live TV. It is design-authored from `design/app/livetv.html`, and its viewing half is
[R177](../ravilo/requirements/phase-R177-livetv-viewing.md). Amended by DEB-2628, which adds radio stations to the lineup (A2, B2), by
DEB-3067, which takes now/next off the cadence (D1), and by DEB-8239, which lays the page out for a phone (A4, B4–B8) and makes the
desktop lineup fit its card (B9, B10, D3). The owner picked DEB-8239's layout on 2026-12-11. Amended by DEB-8330, which marks a
hidden or unavailable channel on the desktop without fading it (B11). Amended by DEB-11491, which gives each channel jellystructure tags that reach Jellyfin, so an account's tag lists decide
who sees it (§E, B: a Tags column).

## Amendment 2026-12-29 (DEB-11491) — a channel carries tags, and they decide who sees it

§E left *which channels each viewer may see* to the Phase 142 user policy, and the non-goals say there is no per-channel
parental logic here. Both still hold. Jellyfin's account policy still decides, and this page writes no per-user
setting. What changes is that a channel can now carry jellystructure tags. The lineup gains a *Tags* column (B), the
tags are sent to the channel in Jellyfin, and an account's allowed-tag and blocked-tag lists then act on it. Until
then, an account with an allowed-tag list saw no channel at all, because no channel carried a tag. The requirements are
in [`a-live-channel-carries-tags-that-decide-who-sees-it.md`](a-live-channel-carries-tags-that-decide-who-sees-it.md).
