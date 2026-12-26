# The admin makes a poster or backdrop from the video

Task: DEB-10826

> Owner, 2026-12-26: *"I would like to be able to generate posters and backdrops artwork. Maybe also some simple
> image editor, so i can put text on a generated poster … and decide where the text should be. Also be possible to
> generate multiple posters/artworks, so i can choose which one i want and then put some text with a font and color
> and maybe some color effect on the text."* Then: *"Image generator would be without AI (maybe AI as an additional
> feature, but most often it would be without). So image generator is just taking some random snapshot and providing
> cutting features for the proper ratios etc"*, and *"it would be nice if it can be mobile friendly and desktop
> friendly."*

## Scope

Admin frontend, plus two admin-only backend routes (FR-2). No Ravilo client change and no change to the Ravilo wire:
what the studio saves is an ordinary uploaded poster or backdrop, which Ravilo already serves from disk.

- **Who it is for.** Mostly items TMDB has no artwork for: home videos, films and series with no TMDB match, music
  videos, and series that auto-fetch fills from a broadcaster's page (their poster is the page's image, often 16:9, and they have
  no backdrop). Matched items get the studio too; nothing in it depends on a match.
- **Home videos are in** (owner, DEB-10826, 2026-12-26: *"Home videos are very much in scope"*). They need a change
  to `a-home-video-is-indexed-as-jellyfin-has-it.md`, whose FR-4 and FR-7 kept every artwork write and the artwork
  section away from them. That change is that spec's dated amendment of 2026-12-26:
  - only the admin ever writes a home video's picture;
  - its Artwork tab has *Make artwork*, *Upload* and *Clear* only;
  - nothing about it leaves the server.
- **No AI.** Every picture comes from the item's own video or its own image. Nothing leaves the server. An AI source
  may be added later as its own task; it would need a second provider (Anthropic makes no pictures, FR-270-1) and its
  own job card under the spending limit.
- **Replaces a hand job.** Seats have made this artwork by hand: DEB-2901, DEB-6195, DEB-7288 and DEB-9479. The owner's
  rules from those rounds carry over: several options to choose from, *"properly good, not okayish"*, never invented
  text, never text over a face. The first and third are enforced below. The second and fourth are left to the
  person making the artwork, who sees the result before saving.
- **The owner's numbered suggestions** (the investigation note on DEB-10826) that he has not yet picked are not in
  this spec. Each one he picks is added here as a dated amendment.
- **Design.** A new screen, so a design round comes before the build (`design/PROCESS.md`). The FRs fix what the
  screen does, and the round draws it.

## Requirements

### FR-1 — *Make artwork* on the Artwork tab

The Artwork tab of a film, series, music video or home video gains **Make artwork**. A home video's tab is the
one the home-video spec's amendment adds (*Make artwork*, *Upload*, *Clear*). It opens the studio for one target at a
time:

| Target | Ratio | Saved as |
|---|---|---|
| Poster | 2:3 | the item's poster, JPEG |
| Backdrop | 16:9 | the item's backdrop (`fanart`), JPEG |

When the item has no TMDB match, or is a home video, *Make artwork* is the tab's first action, ahead of the empty TMDB grid. When it is
matched, it sits with *Upload* and *Paste URL*.

The studio has three steps, always in this order: **Pick a picture → Crop → Text**, then *Save*. *Back* returns to
the previous step and keeps what was done in it. Closing the studio throws the draft away. It asks first only when
the Text step has a layer.

### FR-2 — Pick a picture: snapshots from the video

1. **Six snapshots at once.** Opening the studio cuts six frames from the item's video and shows them as a grid to
   pick from. For a series the six come from different episodes, spread across the series. For a film or music
   video they come from its one file.
2. **The rule that picks them** is the one auto-fetch already uses for episode stills (auto-fetch FR-9.4,
   `ProductionMediaTools.stills` and `stillWindow`). Only the middle 80 % of the runtime is used, and on anything
   longer than 150 s never the first or last minute, where title cards and credits sit. No frame is black (the
   `signalstats` luma check), and no two frames are within an eighth of the window of each other. The code is shared,
   not copied.
3. **More snapshots** cuts six more, at moments not used yet for this item in this studio session. The moments are
   random within the rule's window, so each press shows something new. The earlier snapshots stay in the grid
   above, so a good one is never lost by pressing again.
4. **Pick a moment** cuts one frame at a time the admin enters (`mm:ss` or `h:mm:ss`), and for a series also an
   episode. Seconds past the runtime are refused with a message; a field is never silently clamped.
5. **Other sources in the same grid.** The item's current poster and current backdrop, when present, and *Upload
   a picture* from the device. Each is cropped like a snapshot. This is how a broadcaster's 16:9 page image is
   turned into a 2:3 poster.
6. **Resolution.** A frame is cut at the source's resolution and never upscaled. Each tile shows its pixel size.
7. **Routes** (admin session only, never under `/api/tv/`):
   - `POST /api/media/{id}/artwork/snapshots` with `{ "count": 6, "exclude": [<seconds>…], "at": <seconds>?,
     "episode": "<filename>"? }`. It answers a list of `{ "token", "at", "episode"?, "width", "height" }`.
   - `GET /api/media/{id}/artwork/snapshots/{token}` answers the JPEG with `Cache-Control: no-store`.
   - Frames are written under the server's data directory, never under the media folder, where Jellyfin could pick
     them up. They are deleted when the studio saves or after one hour, whichever comes first.
   - Cutting goes through the same small gate as `Screengrabber` (two at a time) and runs at the lowest CPU and
     IO priority, so a studio session never takes a frame from a playing viewer (Phase 178).
   - A file that cannot be read answers `502` with a message the studio shows. An item with no video file answers
     `404`, and the grid offers only FR-2.5's sources.

### FR-3 — Crop to the target's ratio

1. **Fixed ratio.** The crop box is always exactly the target's ratio (FR-1). It starts as the largest box that
   fits, centred.
2. **Move and resize.**
   - With a mouse: drag the box, and drag a corner handle.
   - On touch: drag with one finger, and pinch to resize.
   - With a keyboard: the arrow keys move the box, and Shift with an arrow moves it further.

   The box never leaves the picture.
3. **Fill with blur.** As well as *Crop*, the step offers *Fit*. The whole picture goes in, and the empty bands are
   filled with the same picture, scaled to cover and blurred. This is how a 16:9 frame becomes a poster without
   losing its sides.
4. **The output size is shown** as the crop's pixel size at source resolution: for example *720 × 1080 from a 1080p
   frame*. It is never upscaled. Below 1000 × 1500 for a poster or 1920 × 1080 for a backdrop, a quiet note says
   *Smaller than a TMDB poster; fine for Ravilo*. The note is information, never a block.

### FR-4 — Text on the picture

1. **Layers.** *Add text* adds a layer whose text starts as the item's title, as stored. The admin may edit it or
   add more layers. The studio never fills in text of its own: no tagline, no year, nothing the admin did not type
   or the item did not already carry.
2. **Per layer:**
   - **Font.** A short set of open-licence (SIL OFL) display fonts, served from `design/app/fonts/` like the admin's
     own. No font is fetched from a third party at run time. The design round picks the set.
   - **Size** and **alignment** (left, centre, right).
   - **Colour:** a picker plus swatches.
   - **Effect:** none, shadow, outline, glow or gradient fill (two colours). Each effect has one strength control.
     That is the whole effect set.
3. **Placement.**
   - Drag the layer, by mouse or finger. Pinch or a handle resizes it.
   - It snaps to the horizontal centre and to the picture's safe margin (5 % of each edge), and shows the guide
     while it snaps.
   - Arrow keys nudge the selected layer.
4. **Delete** removes the selected layer. *Undo* steps back through the Text step's changes, at least 20 deep.

### FR-5 — Save

1. The browser draws the result at the crop's output size (FR-3.4): the picture, then the layers, in order. It
   saves a JPEG (quality 0.92) through the existing `POST /api/media/{id}/artwork/upload` with
   `type=poster|backdrop`.
2. That route's existing rules hold unchanged:
   - the file is written beside the media;
   - the `.manual` marker and `lockedArtwork` lock it against every automatic overwrite (Phase 133, Phase 151);
   - a film in a library root is refused (Phase 316);
   - Jellyfin is asked to refresh the item.
3. The tab is then redrawn from the route's answer, as after any upload, and the studio closes. The studio's frames
   are deleted (FR-2.7).
4. The item's history records `artwork_made` with the target and the source: the snapshot's moment and episode, or
   *current poster*, *current backdrop* or *upload*.

### FR-6 — Phone and desktop

1. **Desktop:** the picture in the middle, the step's controls beside it, and the three steps as a row above.
2. **Phone** (412 px wide and up):
   - The studio fills the screen.
   - One step is shown at a time, with the picture above its controls.
   - *Back* and *Next* (or *Save*) sit in a bar fixed to the bottom.
   - The snapshot grid has two columns.
3. **Touch** follows `the-admin-is-sized-for-a-thumb-on-a-touch-screen.md`: every control and crop handle has at
   least a 44 px hit area under `(pointer: coarse)`. Dragging the picture or a layer never scrolls the page, and
   pinching never zooms the page.
4. `scripts/check-mobile-css.sh` passes. A new component's classes go in `design/app/app.css`, as that file's rules
   require.

### FR-7 — What the admin draws

The studio's draft (the chosen picture, the crop, the layers) is input the admin is making, like a form field before
*Save*. Showing it is not derived or optimistic state. Everything else the tab shows as the item's artwork is still
the server's answer, and the studio never shows a picture as saved before the upload has answered `200`.

## Tests

- `ArtworkSnapshotRouteTest` (`linuxX64Test`):
  - six moments, all inside the window, pairwise at least an eighth of it apart;
  - `exclude` is honoured;
  - `at` past the runtime gives `400`;
  - a missing file gives `502`, and no video file gives `404`;
  - frames are written under the data directory and deleted on expiry;
  - a series' six come from more than one episode when it has more than one.
- `ArtworkCropTest` (`commonTest` or `wasmJsTest`): the crop maths (largest box, clamped moves, output size, never
  above source size) and *Fit*'s band sizes for 16:9 into 2:3.
- `ArtworkTextLayerTest`: a new layer's text is the stored title verbatim, snapping, and undo depth.
- **QA, on a phone and a desktop browser.** Make a poster for an unmatched item, and a poster and backdrop for a
  home video:
  - from a snapshot, with a title in a chosen font and effect;
  - see it in the admin and in Ravilo;
  - run a scan, and confirm it is not replaced.

## Non-goals

- AI-made pictures, and sending any picture off the server.
- Season posters, episode stills, logos and collections. The Artwork tab keeps its existing tools for these.
- Keeping the layers after *Save* for re-editing, and *Restore previous*. Both are owner's suggestion 7, not picked
  yet.
