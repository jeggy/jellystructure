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

Admin frontend plus admin-only backend routes, one new table (FR-11) and the recipe and history files under the data
directory (FR-14). No Ravilo client change and no change to the Ravilo wire: what the studio saves is an ordinary
poster, backdrop, logo, season poster or collection logo, which Ravilo already serves.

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
- **All nine of the owner's suggestions are in** (decision `e015f437`, 2026-12-26: *core plus all nine*). They are
  listed in the investigation note on DEB-10826.

  | Suggestion | Where |
  |---|---|
  | 1, the title saved as the logo | FR-8 |
  | 2, Ravilo-slot guides and preview | FR-9 |
  | 3, readable by default | FR-10 |
  | 4, styles you can reuse, and season posters | FR-11 |
  | 5, the *Artwork to make* list | FR-12 |
  | 6, fix a picture you already have | FR-13 |
  | 7, re-edit and restore | FR-14 |
  | 8, collection logos | FR-15 |

  **Suggestion 9 needs no work.** A Ravilo tile with no artwork already shows its title on its own gradient
  (`one-look-for-waiting-and-for-nothing-here.md` FR-6, DEB-5837; `TileTitleFallback` in `Tile.kt`). The
  investigation note was wrong to say it shows a blank tint.
- **Design.** Drawn in round DEB-10831 (`design/incoming/2026-12-26-artwork-studio/`, `d3eab63ce`): the studio on
  phone and desktop, the *Artwork to make* page, and the collection editor's logo maker. The FRs fix what the screens
  do, and the round's recommended frames are how they look. The round's own `REPORT.md` holds the class names, the
  contrast table and the en/da/fo strings. Its open questions were settled on 2026-12-26 (FR-4.2, FR-4.5, FR-6.5,
  FR-9.1).

## Requirements

### FR-1 — *Make artwork* on the Artwork tab

The Artwork tab of a film, series, music video or home video gains **Make artwork**. A home video's tab is the
one the home-video spec's amendment adds (*Make artwork*, *Upload*, *Clear*). It opens the studio for one target at a
time:

| Target | Ratio | Saved as |
|---|---|---|
| Poster | 2:3 | the item's poster, JPEG |
| Backdrop | 16:9 | the item's backdrop (`fanart`), JPEG |
| Logo | free, trimmed (FR-8) | the item's clearlogo, transparent PNG |
| Season poster (series only, FR-11) | 2:3 | that season's poster, JPEG |

Two more targets are reached from elsewhere: *Collection logo* from the collection editor (FR-15), and *Edit* on an
asset made here before (FR-14).

When the item has no TMDB match, or is a home video, *Make artwork* is the tab's first action, ahead of the empty TMDB
grid. When it is matched, it sits with *Upload* and *Paste URL*.

The studio has three steps, always in this order: **Pick a picture → Crop and fix → Text**, then *Save*. The *Logo*
and *Collection logo* targets have no picture, so they open on the Text step. *Back* returns to the previous step and
keeps what was done in it. Closing the studio throws the draft away. It asks first only when the draft has a crop
change, a fix or a layer.

### FR-2 — Pick a picture: snapshots from the video

1. **Six snapshots at once.** Opening the studio cuts six frames from the item's video and shows them as a grid to
   pick from. For a series the six come from different episodes, spread across the series. For a season poster they
   come from that season's episodes. For a film, music video or home video they come from its one file.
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
5. **Other sources in the same grid.**
   - The item's current poster and current backdrop, when present.
   - *Upload a picture* from the device.

   Each is cropped like a snapshot. This is how a broadcaster's 16:9 page image is turned into a 2:3 poster. The
   server copies each into the same token store as a snapshot (FR-2.7), so every source is handled one way from here
   on, and FR-14 can keep it.
6. **Resolution.** A frame is cut at the source's resolution and never upscaled. Each tile shows its pixel size.
7. **Routes** (admin session only, never under `/api/tv/`):
   - `POST /api/media/{id}/artwork/snapshots` with `{ "count": 6, "exclude": [<seconds>…], "at": <seconds>?,
     "episode": "<filename>"? }`. It answers a list of `{ "token", "at", "episode"?, "width", "height" }`.
   - `POST /api/media/{id}/artwork/snapshots/from` with `{ "asset": "poster|backdrop" }`, or a multipart `file`,
     copies the current picture or an upload into a token. Same answer shape. An upload that is not a JPEG, PNG or
     WebP by its signature (FR-192-1) is refused with `400`.
   - `GET /api/media/{id}/artwork/snapshots/{token}` answers the JPEG with `Cache-Control: no-store`.
   - Frames are written under the server's data directory, never under the media folder, where Jellyfin could pick
     them up. They are deleted when the studio saves or after one hour, whichever comes first.
   - Cutting goes through the same small gate as `Screengrabber` (two at a time) and runs at the lowest CPU and
     IO priority, so a studio session never takes a frame from a playing viewer (Phase 178).
   - A file that cannot be read answers `502` with a message the studio shows. An item with no video file answers
     `404`, and the grid offers only FR-2.5's sources.
   - **Detail the build fixed (2026-12-26, DEB-10841).** The request takes an additive `season` for a season poster's
     frames (FR-2.1). Every answer item also carries `source` (`snapshot`, `poster`, `backdrop` or `upload`, which FR-5.4
     records), and an enlarged one `enlarged: { factor, fromWidth, fromHeight }`. An `exclude` that is not empty makes the
     cut random (FR-2.3): no moment within a sixty-fourth of the window, and at least 2 s, of an excluded one. A moment the
     admin enters (`at`) is cut as asked, black or not, and a series' `at` needs its `episode` (`400` otherwise). A
     picture that is not a JPEG, PNG or WebP by its signature, or is over 30 MB, is refused (`400`, `413`); a PNG or WebP
     is converted to the token's JPEG. Tokens are held in memory: a restart deletes the directory's files with them.
   - **Amendment (2026-12-29, DEB-11494) — a cut is interactive work, and it has a ceiling.** The owner opened the studio on a
     4-minute 1080p film and every tile stayed on *Cutting…* (*"it just loads forever"*). Prod's log that evening has ten
     `POST …/artwork/snapshots` answers, all `200`, taking 39 s to 266 s. A deep check (Phase 254) was reading whole files
     on the same disk. The cause is the idle IO class (`ionice -c3`). This host's `mq-deadline` serves it only when no
     best-effort reader is waiting, so every cut queued behind the deep check, a scan or a download. Measured on prod's
     disk with the deep check running: one frame took 1.0–42.7 s at `ionice -c3` (ten cuts, typically 2–7 s) and
     0.45–0.70 s at `ionice -c2 -n7`. Six frames, each nudged past black frames and gated two at a time, add up to the
     minutes in the log. The rule above changes in three ways:
     1. **Priority.** Every ffmpeg run of the studio (a cut, an upload's conversion, *Enlarge*) runs at `nice -n 19` and the
        lowest **best-effort** IO priority, `ionice -c2 -n7`, never the idle class. An admin waiting at the grid outranks
        background batch work. The gate of two runs and the size of one cut (a seek plus one group of pictures, about
        half a second) bound what the studio can take from a viewer. Phase 178's deferral is for heavy steps and does not
        apply to a cut.
     2. **A ceiling per run.** One ffmpeg or ffprobe run of the studio is stopped after 20 s. A stopped cut counts as a cut
        that failed: the rule moves to the next nudge, as for a black frame.
     3. **A ceiling per request.** `POST …/artwork/snapshots` answers within 60 s with the frames cut so far. If it has none,
        it answers `502` with *"The video is slow to read right now. Try again in a minute."*, which the grid shows on the
        failed tile (FR-2.7's existing line). A cut still running at the ceiling is stopped, so a studio closed and opened
        again never queues behind its own earlier session for longer than that.

     No wire change: the answer's shape and statuses are the ones above.

### FR-3 — Crop and fix: the target's ratio

1. **Fixed ratio.** The crop box is always exactly the target's ratio (FR-1). It starts as the largest box that
   fits, centred.
2. **Move and resize.**
   - With a mouse: drag the box, and drag a corner handle.
   - On touch: drag with one finger, and pinch to resize.
   - With a keyboard: the arrow keys move the box, and Shift with an arrow moves it further.

   The box never leaves the picture.
3. **Fit.** As well as *Crop*, the step offers *Fit*. The whole picture goes in, and the empty bands are filled
   (FR-13.1 lists the fills; blur is the default). This is how a 16:9 frame becomes a poster without losing its sides.
4. **The output size is shown** as the crop's pixel size at source resolution: for example *720 × 1080 from a 1080p
   frame*. Nothing is upscaled unless the admin presses *Enlarge* (FR-13.2). Below 1000 × 1500 for a poster or
   1920 × 1080 for a backdrop, a quiet note says *Smaller than a TMDB poster; fine for Ravilo*. The note is
   information, never a block.
5. The step also holds FR-13's fixes.

### FR-4 — Text on the picture

1. **Layers.** *Add text* adds a layer whose text starts as the item's title, as stored. The admin may edit it or
   add more layers. The studio never fills in text of its own: no tagline, no year, nothing the admin did not type
   or the item did not already carry.
2. **Per layer:**
   - **Font.** The round's set, all SIL OFL: Space Grotesk, Bebas Neue, Archivo Black, Playfair Display and Caveat.
     - They are served from `design/app/fonts/` like the admin's own, with their licences beside them. No font is
       fetched from a third party at run time. The poster fonts are for the picture only and never style the admin.
     - **Each font file covers at least Latin-1 and Latin Extended-A.** The round's files are Latin-1 only. That covers
       Danish and Faroese, but not č, ć, š, ž or đ, and the library holds Serbian and Croatian titles. The files are
       re-subset at promotion.
     - A character the chosen font still lacks is never drawn in a fallback font without notice. The layer shows
       *This font has no "č"*.
   - **Size**, **alignment** (left, centre, right), **letter spacing** (−5 % to +40 % of the size) and **line
     height** for text of more than one line.
   - **Fill:** a solid colour, or a gradient of two colours at an angle. A picker plus FR-10's swatches.
   - **Edge:** none, shadow, outline or glow, in a colour, with one strength control.

     Fill and edge combine, so a gradient title with a shadow is one layer. That is the whole effect set.
3. **Placement.**
   - Drag the layer, by mouse or finger. Pinch or a handle resizes it.
   - It snaps to the horizontal centre and to the picture's safe margin (5 % of each edge), and shows the guide
     while it snaps.
   - Arrow keys nudge the selected layer.
4. **Delete** removes the selected layer. *Undo* steps back through the Text step's changes, at least 20 deep.
5. **A layer wider than the picture** wraps at the safe margin (FR-4.3), between words, and keeps its size.
   - A single word that is still wider than the margin shrinks the whole layer until that word fits, and the layer
     says *Shrunk to fit*.
   - A style applied to a long title therefore wraps it rather than running off the poster. The round found this
     with the stand-in style at 9 % of the height: any title of about twelve characters or more needs it.
   - **Amendment (2026-12-27, DEB-11138).** Pressing an alignment that differs from the layer's moves its anchor to the
     matching place: the horizontal centre for *Centre*, the left safe margin for *Left*, the right safe margin for
     *Right*. A wrapped box is never wider than the margins, so it then sits inside them; before, the anchor stayed
     where it was and a centred title at 50 % pressed *Left* ran from the middle to 116 % of the picture. Pressing the
     alignment the layer already has changes nothing, and the admin may still drag it anywhere. One press is one
     *Undo* step. A style's stored `x` is unchanged.

### FR-5 — Save

1. The browser draws the result at the crop's output size (FR-3.4). It draws the picture with its fixes, then the
   layers, in order, and encodes a JPEG (quality 0.92). The *Logo* and *Collection logo* targets are encoded as PNG
   instead.
   - Everything except a collection logo goes to `POST /api/media/{id}/artwork/studio`, a multipart request with
     `target` (`poster`, `backdrop`, `clearlogo` or `season:<n>`), the rendered `file`, and the `recipe` JSON
     (FR-14).
   - That route writes the file through **the same code as `POST …/artwork/upload`** (a season poster through the same
     code as `/{season}/poster/save`'s write and lock), so the rules below cannot drift apart. It then stores the
     recipe.
   - A collection logo saves as in FR-15.
2. That write's existing rules hold unchanged:
   - the file is written beside the media;
   - the `.manual` marker and `lockedArtwork` lock it against every automatic overwrite (Phase 133, Phase 151);
   - a film in a library root is refused (Phase 316);
   - Jellyfin is asked to refresh the item.
3. The tab is then redrawn from the route's answer, as after any upload, and the studio closes. The studio's frames
   are deleted (FR-2.7).
4. The item's history records `artwork_made` with the target and the source: the snapshot's moment and episode, or
   *current poster*, *current backdrop* or *upload*.
5. When FR-8's *Also save the text as the logo* is ticked, the logo goes as a second `studio` request after the
   picture's has answered `200`. If it fails, the picture stays saved and the studio says the logo did not save.

### FR-6 — Phone and desktop

1. **Desktop:** the picture in the middle, the step's controls in a **right-hand panel**, the FR-9.4 preview strip
   under the picture, and the three steps as a row above (owner, decision `7d61bcb7`, 2026-12-26: *A · Right-hand
   panel*; the round's `as-lean-d-*` frames).
2. **Phone** (412 px wide and up):
   - The studio fills the screen.
   - One step is shown at a time, with the picture above its controls.
   - On the Text step the controls are a **bottom sheet over the stage, with the picture fitted above it**. Dragged
     up, the sheet shrinks the picture to a strip that stays visible. It never covers the picture (owner, decision
     `8be2281d`, 2026-12-26: *A · Bottom sheet*; frames `as-lean-p-text` and `as-lean-p-text-up`).
   - *Preview* (FR-9.4) is a button in the top bar that opens a sheet.
   - *Back* and *Next* (or *Save*) sit in a bar fixed to the bottom.
   - The snapshot grid has two columns.
3. **Touch** follows `the-admin-is-sized-for-a-thumb-on-a-touch-screen.md`: every control and crop handle has at
   least a 44 px hit area under `(pointer: coarse)`. Dragging the picture or a layer never scrolls the page, and
   pinching never zooms the page.
4. `scripts/check-mobile-css.sh` passes. A new component's classes go in `design/app/app.css`, as that file's rules
   require.
5. **The phone Artwork tab** shows the asset rail as an **Asset** select, as the round drew it. The current picture,
   *Make artwork*, *Edit* and *Previous* are then on the first screen, not under a stack of every asset. Desktop keeps
   its rail.
6. **States the round did not draw** use the admin's existing patterns:
   - the ask-first when the studio closes with changes (FR-1) uses the admin's existing confirm dialog;
   - a logo that failed after the picture saved (FR-5.5) is a line in the save bar;
   - a missing template token (FR-11.2) is a line under the layer, in the warning ink of *Hard to read here*.

7. **A text box keeps focus when the keyboard opens** (amendment 2026-12-28, DEB-11283). On a phone the soft keyboard
   fires `window` `resize` events (the height changes, the width does not). The studio redraws on a resize because
   the picture and the panel are sized from the window, but a redraw replaces the text box under the viewer's
   finger, so focus is lost and the keyboard closes. While a text box, text area or select inside the studio has
   focus, a `resize` that leaves the window's **width** as it was does not redraw. A change of width (a turned
   phone, a resized desktop window) redraws as before, and so does any `resize` when nothing is being typed in.
   Measured on a Pixel 9 Pro, Chrome 158, prod `v1.87-0-g6ac8fa6df` (DEB-11155).

### FR-7 — What the admin draws

The studio's draft (the chosen picture, the crop, the layers) is input the admin is making, like a form field before
*Save*. Showing it is not derived or optimistic state. Everything else the tab shows as the item's artwork is still
the server's answer, and the studio never shows a picture as saved before the upload has answered `200`. The same
holds for the *Artwork to make* list (FR-12), the style list (FR-11) and *Previous* (FR-14): each is redrawn from the
server after every change.

### FR-8 — The title becomes the logo (suggestion 1)

1. **On a poster or backdrop with at least one text layer,** *Save* offers **Also save the text as the logo**. It is
   ticked by default when the item has no logo, and unticked when it has one.
2. **The logo is the text layers alone:**
   - drawn on a transparent canvas, with their fills and edges;
   - trimmed to their bounds plus 4 % padding;
   - drawn at a scale that makes it at least 800 px wide. Text is drawn from the font, never enlarged from pixels.

   It is a PNG saved as the item's clearlogo (FR-5.5). It then gets the same ink handling and the same lock as an
   uploaded logo (Phase 151, Phase 232).
3. **The *Logo* target** (FR-1) makes a logo with no picture. It opens on the Text step over a checkerboard and saves
   the same way.
4. **A backdrop with text:** the Text step says *The TV draws the logo over the backdrop. Text here may show twice.*
   The layers are still allowed.

### FR-9 — Ravilo's slots, drawn over the draft (suggestion 2)

1. **Guides.** The Crop and Text steps have *Guides*, on by default. Over the draft they outline what each Ravilo
   screen does to this target:
   - **Poster:** the tile's rounded corners, and the corners where a film's or series' tile draws its badges and
     ribbons (`Tile.kt`). Only those: the round's top-right plate is `RadioMarkPlate`, which only radio tiles draw
     (`RadioMusic.kt`), so it is not a poster guide.
   - **Backdrop:**
     - the TV hero's scrims, and the box where it draws the logo or title (`HeroScrims.kt`, `FocusDetailScrims.kt`);
     - the phone hero's crop;
     - the 640 px landscape tile.
   - **Season poster:** as the poster.
2. **One table of geometry.** The geometry lives in one table in the admin. Each line cites the Ravilo file and
   constant it copies. A Ravilo change that moves a scrim, a badge or the hero's crop updates that table in the same
   commit, and `ArtworkGuidesTest` holds the table's values. The round guessed two values, marked as guesses in its
   table: the TV logo box and the phone hero's crop. The build reads both from Ravilo's code
   (`FocusDetailScrims.kt` and the phone hero) and never copies the round's numbers.
3. **A warning on the layer.** A text layer that crosses a darkened, cropped or badge area is outlined in the warning
   colour, with *Hidden on the TV*, *Cut off on a phone* or *Under a badge*. It is a warning, never a block.
4. **Preview.** The draft is drawn small into its real slots:
   - a poster as a tile, at Ravilo's tile size;
   - a backdrop as the TV hero and the phone hero, with the item's logo where Ravilo draws it (the FR-8 draft logo
     when that is ticked);
   - a logo over the item's backdrop as the TV hero.

   The preview follows every change in the draft.

**Detail the build fixed (2026-12-27, DEB-10849).** The table is `ArtworkGuides` (commonMain), drawn by `ArtworkStudioGuides.kt`; *Edit*, *Previous* and the phone's *Asset* select are `ArtworkStudioHistory.kt` and `MediaDetail.kt`.
- **The two values the round guessed, read from Ravilo.** The phone hero is `PhoneLine.HERO` (`PhoneTitleRules.kt`) 330 dp tall across a 412 dp phone, `Crop`-centred: the middle 70.2 % of a 16:9 backdrop (the round drew 42 %). The TV hero is the screen less `HERO_PEEK` (`TitlePageTabs.kt`) in a 960 × 540 dp screen, with the backdrop aligned at `heroBackdropAlignment` (bias −0.48): it shows 7.2 % to 79.4 % of the picture's height. The scrims are `HeroScrims.detailTint` (to 62 % of the width) and `detailFloor` (from 45 % of the hero). The round's own `HeroScrims.tint`/`homeFloor` are Home's, not the title page's.
- **The TV logo box is placed by an estimate.** Its width, height and left edge are Ravilo's (`height(80.dp).widthIn(max = 360.dp)`, `screenPadH` 48 dp). Its height above the hero's foot depends on the meta line, flags, synopsis and buttons that Ravilo lays out at run time, so `TV_UNDER_LOGO_DP` (190 dp) stands for them. It only places the logo in the preview; no warning is read from it, and its zone is marked `estimate`.
- **What warns.** A zone with a warning is *Hidden on the TV* (the scrim, the floor, and the parts of the picture above and below the hero), *Cut off on a phone* (outside the phone's middle 70 %) or *Under a badge* (the tile's two top corner badges and its bottom-start quality and download marks). A layer must cross a zone by more than 0.5 % of the picture on both axes to be warned, and the TV warning is said first when it crosses more than one. *Guides* off hides the outlines and the warnings together.
- **The preview** is drawn from the draft's own pixels (the Text step's stage canvas, the crop's rectangle of the work picture on Crop), not laid out again. A *Logo* is previewed over the item's backdrop. The TV hero's logo is the draft's text when *Also save the text as the logo* is ticked, else the item's own logo, else the title in Ravilo's fallback face.
- **Edit** opens on the Text step with the recipe's crop, fit, fill, erases and layers; *Back* cuts the pick step's frames then. **Restore** has no ask-first: the file it replaces goes to *Previous*, so it can be undone from there.
- **Not testable in CI:** the canvas drawing of the guides and the preview, and the phone's *Asset* select. `ArtworkGuidesTest` holds every number in the table and the warnings read from it; the rest goes to the QA ticket on a real phone and desktop.

### FR-10 — Readable by default (suggestion 3)

1. **Swatches.** The colour picker offers six colours taken from the picture under the crop (median cut on a 64 × 64
   copy), plus white and black. The swatches change when the crop changes.
2. **Contrast.** For each layer, the studio measures the contrast between the layer's fill (for a gradient, its
   worse stop) and the average of the picture under the layer's box, using the WCAG contrast formula. Below 3 : 1,
   with no edge effect, the layer shows *Hard to read here* and an **Add shadow** button. The button sets a shadow at
   the default strength, and the warning goes.
3. **Letter spacing and line height** are part of every layer (FR-4.2).

### FR-11 — Styles, and season posters (suggestion 4)

1. **Save style** stores the selected layer's look under a name the admin types. A style holds:
   - the font, the fill and the edge;
   - the size, as a share of the picture's height;
   - letter spacing, line height and alignment;
   - the position, as a share of the picture;
   - a text template.
2. **Templates take only stored data:** `{title}`, `{year}`, `{season}` (the season's number) and `{season_name}`
   (its name, `SeasonNames`). A token with no stored value is left empty, and the studio says which one. Nothing else
   can be filled in.
3. **Apply style** in the Text step adds a layer with that look and its template filled in, or restyles the selected
   layer and keeps its text.
4. **Styles are global.** Any item can use any style, so a set of titles or a collection looks like one family.
5. **Storage.** A new table `artwork_style` (`id`, `name` unique, `spec` JSON, `created_at`), in the next schema
   version. Routes `GET /api/artwork/styles`, `POST /api/artwork/styles` (create, or replace by name),
   `DELETE /api/artwork/styles/{id}`. Admin session only.
   - **Detail the build fixed (2026-12-27, DEB-10843).** `id` is an integer key. `POST` takes `{ "name", "spec" }`: a name of 1 to 60
     characters after trimming, and `spec` a JSON object of at most 16 KB. The server stores the spec as given and reads one key in it,
     `template` (FR-11.1), a string. Every `{…}` in it must be `{title}`, `{year}`, `{season}` or `{season_name}`; any other (`{director}`, `{}`,
     `{Title}`) is `400` naming the token, and nothing is stored. A template with no braces, or no `template`, is fine. Saving under a name that
     exists replaces that style's spec and keeps its `id` and `created_at`. `GET` answers `[ { id, name, spec, created_at } ]` by name, the spec
     as the JSON object that was saved. `DELETE` is `204`, or `404` for an id that is not there. The table is `115.sqm`.
6. **Season posters.**
   - A series' Artwork tab gains *Make season poster* on each season.
   - *Make every season poster* walks the seasons in order. Each one opens the studio on that season, with the
     last style used in this walk applied. *Skip* moves to the next season, and the walk ends after the last.
   - A season poster is saved locked, as a picked season poster is today (Phase 151).

**Detail the build fixed (2026-12-27, DEB-10848).** The Text step, *Save*, the logo, styles and the season walk are `ArtworkStudioText.kt`, `ArtworkStudioStyles.kt`, `ArtworkStudioWalk.kt` and `ArtworkStudioSave.kt`; the maths is `ArtworkText` and `ArtworkContrast` in commonMain.
- **One drawing function.** The stage's canvas and the saved file are drawn by the same code (`renderWithText`), from the layers' laid-out lines, so the picture the admin sees is the one that is posted. Letter spacing is drawn character by character, because Safari has no `letterSpacing` on a canvas.
- **A layer's position.** `x` is its anchor (the centre for centred text, the left edge for left, the right edge for right) and `y` the top of its box, both as shares of the picture; `size` is a share of the picture's height. The recipe's `layers` is that list as stored, and a style is the same fields plus `template`.
- **Snapping** takes the nearest of the horizontal centre and the left and right safe margin on one axis, and the top and bottom margin on the other, within 1.5 % of the picture. The guide shows only while it holds. *Undo* is 50 deep, one drag or one slider gesture being one step.
- **Missing glyphs.** Every shipped face covers U+0020–007E, U+00A0–017F, the typographic quotes, en and em dash, ellipsis and euro. A character outside that is named under the layer (*This font has no "x"*); it is still drawn, by the browser's fallback, so the admin sees what would be saved.
- **Apply style** is two buttons on each style: *Add layer* (the template filled from stored data) and *Restyle selected* (the layer's own text kept). A token with no stored value is left empty and the layer names it.
- **A logo that fails after the picture** keeps the studio open with a line in the save bar, and the primary becomes *Save logo*; closing it then redraws the tab, since the picture is saved. The *Logo* target is the same studio with Back and the first two steps off, over a 1600 × 500 transparent canvas.
- **The season walk** applies the last style applied or saved in the walk to each next season's draft. *Save, then season n* saves and moves on, *Skip season* moves on without saving, *Stop* ends the walk and redraws the tab.
- **Not in this piece:** the guides, *Hidden on the TV* and the preview strip (FR-9), *Edit* and *Previous* (FR-14's admin side), and a way to delete a style from the admin (`DELETE /api/artwork/styles/{id}` is there).
- **Not testable in CI:** the canvas and the pointer, pinch and keyboard behaviour. Both were driven once in headless Chromium at 1440 px and at 412 px with touch, against mocked routes, and go to the QA ticket on a real phone and desktop.

### FR-12 — *Artwork to make* (suggestion 5)

1. **A page,** `#/artwork-missing`, linked from the Library as **Artwork to make (n)**, the way *Audio to label (n)*
   is (DEB-10766).
2. **What makes a problem:**
   - **No poster.**
   - **Not poster-shaped:** the poster's width ÷ height is more than 5 % off 2 : 3, read from the image header.
   - **No backdrop.**
   - **No logo.**
   - For a series, **seasons without a poster**, counted as one problem.
3. **Rows.** Each row shows:
   - a small current poster, the title and the kind;
   - one badge per problem;
   - **Make artwork**, which opens the studio on the target of the row's first problem.

   After a save, the page is read again from the server.
4. **Filters.**
   - Problem chips and kind chips, *Home videos* among them.
   - **No TMDB match or home video** is on by default. Turning it off shows matched items too.
   - Order: home videos and unmatched items first, then by title.
5. **Served by** `GET /api/media/health/artwork-missing`, like `GET /media/health/audio-editions`. Image sizes are
   read from the file header and cached by file size and modification time. No image is decoded to answer it.
6. **Home videos are listed** (the home-video spec's amendment, A-4). The *attention* filter, the Triage dock and
   every automatic sweep still leave them out.

   **Detail the build fixed (2026-12-27, DEB-10843).** The answer is `{ count, items }` (`?summary=1` gives the count and no items), each item
   `{ media_id, kind, title, year, tmdb_matched, problems, seasons }`. `kind` is the `MediaKind` name (`HOME_VIDEO` among them). `problems` holds
   `no_poster` or `poster_shape` (never both), `no_backdrop`, `no_logo` and `seasons_without_poster`, in that order, so the first is the target
   *Make artwork* opens; `seasons` lists the season numbers with no poster. The header is read from the file's first megabyte (JPEG, PNG and WebP);
   a poster whose size cannot be read is not called mis-shaped. Every kind is listed, music videos too, and the page's kind chips narrow them.

   **Build note (2026-12-27, DEB-10850).** `#/artwork-missing` is `ArtworkMissingPage.kt`, linked from the Library as *Artwork to make (n)* (the count is `?summary=1`).
   The problem and kind chips and the *No TMDB match or home video* switch (on by default; it keeps an item with no TMDB id and every home video) only hide rows of the one
   list the server sent, so nothing is derived. *Make artwork* reads the item and opens the studio on the first problem's target: `no_poster` and `poster_shape` open
   the poster, `no_backdrop` the backdrop, `no_logo` the *Logo* target and `seasons_without_poster` the first listed season. A save re-reads the list.

### FR-13 — Fix a picture you already have (suggestion 6)

1. **Fit fills,** for FR-3.3:
   - **blur**, the default: the picture scaled to cover, then blurred;
   - **colour**: one of FR-10's swatches;
   - **edge colours**: each band takes the average colour of the picture's nearest edge, fading towards the outside.
2. **Enlarge.**
   - **Enlarge ×1.5** and **Enlarge ×2** are offered when the picture is smaller than FR-3.4's minimum.
   - The server enlarges with ffmpeg's Lanczos filter (no new dependency) into a new token:
     `POST /api/media/{id}/artwork/snapshots/{token}/enlarge` with `{ "factor": 1.5|2 }`.
   - The request may carry `target` (`poster` or `backdrop`). The route refuses (`400`) a picture that already meets that
     target's minimum (FR-3.4), or with no target one that meets both (1920 × 1500), a `factor` other than 1.5 or 2, and
     a result more than 8192 px a side. It answers one item, as FR-2.7 does. Enlarging an enlarged picture keeps its first
     size in the label (*Enlarged ×3 from 720 × 1080*).
   - The tile and the size note then say *Enlarged ×2 from 720 × 1080*, and so does the item's history.
   - This is the one place anything is upscaled. It is pressed by the admin and always labelled (the owner's rule
     on DEB-6195: say which images are upscaled).
3. **Erase.**
   - The admin draws one or more rectangles over unwanted text or a logo baked into the picture.
   - Each rectangle is filled by a harmonic (Laplace) fill from its border: solved on a copy at a quarter of the size,
     scaled back, and given light grain to match. This is the method in `ARTWORK.md` that seats used by hand.
   - **Hold to compare** shows the picture without the erases.
   - Each erase is one undo step.
4. Fixes are kept in the draft and in the recipe (FR-14). They never change the source token.

### FR-14 — Re-edit and restore (suggestion 7)

1. **The recipe.** Each `studio` save stores a recipe for the item and target:
   - the source picture, copied from its token to `artwork-recipes/{itemId}/{target}/source.jpg` under the data
     directory;
   - the crop, the fit and its fill, the enlargement, the erases and the layers, as JSON.

   A new save replaces the recipe. *Clear* on the target deletes it.
2. **Edit.** An asset with a recipe shows **Edit** on the Artwork tab. It opens the studio on the Text step with
   everything restored, and every step can be changed.
3. **Previous.**
   - Before any admin write replaces or clears a poster, backdrop, logo or season poster, the old file is copied to
     `artwork-history/{itemId}/{target}/{epochMs}.{ext}` under the data directory. The admin writes are: a studio
     save, an upload, *Paste URL*, a TMDB candidate saved, and *Clear*. The copy carries whether it was manual, and
     its recipe if it had one.
   - The five newest are kept per target.
   - The Artwork tab shows **Previous (n)** as small pictures. **Restore** writes the chosen one back through the same
     write and lock path, and the current file goes into history first, so a restore can itself be undone.
4. **Storage stays bounded:** at most five files per target. An item that leaves the library loses its recipes and
   history with the rest of its records. None of it is ever under the media folder.
5. **Detail the build fixed (2026-12-26, DEB-10842).** Admin session only, under `/api/media/{id}/artwork`, none of it on the Ravilo wire:
   - `POST /studio` (multipart `target`, `file`, `recipe`) answers what `/upload` answers, the item's `ArtworkStatus`, for a season poster too.
     The file must be a JPEG, or a PNG for `clearlogo`, by its signature (`400`), and at most 30 MB (`413`). `recipe` is optional, a JSON object of
     at most 256 KB; the server stores it as given and reads one key, `source.token`, the token whose picture it copies to `source.jpg` before the
     save drops the session's tokens. With no recipe the old recipe goes (the file is no longer what it made). The write itself is
     `ArtworkAdminWrites.write`, which `POST …/artwork/upload`, the studio and a restore all call, and `/{asset}/clear` calls `clear`, so the
     marker, `lockedArtwork`, the Phase 316 refusal and the Jellyfin refresh are one piece of code.
   - `GET /recipes` lists the targets with a recipe. `GET /recipe/{target}` answers `{ target, recipe, source, savedAt }`, `source` a new
     snapshot token made from the kept picture (`404` when there is no recipe). A target in a path is `season:2` or `season-2`.
   - `GET /history` answers every target's previous files, `GET /history/{target}` one target's, newest first, each
     `{ id, at, ext, size, manual, hasRecipe }`. `GET /history/{target}/{id}` serves the picture. `POST /history/{target}/{id}/restore` answers as
     `/studio` does, and `404` for an entry that is gone.
   - A file is kept only once the write that replaces it has succeeded: a failed download keeps nothing. The entry beside it holds `.meta.json`
     (manual flag and recipe) and `.source.jpg`. A restore reads the entry, writes it **locked**, puts the file it replaced into history, and then
     drops the entry it restored, so it is current and not also listed. Restoring the oldest of five therefore loses nothing.
   - **Every other admin write also drops the target's recipe**: an upload, *Paste URL*, a TMDB candidate, a season poster candidate. The old
     file keeps its own recipe in history. *Edit* on an upload would otherwise reopen what something else made.
   - `artwork_made` records `target=<t> source=<snapshot at m:ss of <episode> | current poster | current backdrop | upload | none>`, with
     `(Enlarged ×n from W × H)` after it for an enlarged one (FR-13.2).
   - Removing a missing item (`DELETE /api/media/{id}`) purges its recipes and history.
   - A season poster has no *Clear* route today, so a season's history grows by the studio save, upload, *Paste URL* and a candidate only.

### FR-15 — Collection logos (suggestion 8)

1. **Where.** Ravilo Config's collection editor (`RaviloConfig.kt`, *✎ Edit on a collection*) gains **Make logo**
   beside *⬆ Upload*.
2. **The canvas.** It opens the studio's Text step on a transparent canvas with the tile's ratio (224 × 94) less the
   collection's `padding_logo`.
   - Behind it, the collection's `brand_color` is drawn with the tile's 8 % sheen and 6 % name watermark, as Ravilo
     draws them. This backdrop is preview only and is not saved.
   - Styles (FR-11), swatches and contrast (FR-10) work as for a poster.
3. **Save.** The logo is a PNG at three times the padded tile size, trimmed like FR-8. It goes through the editor's
   existing upload (`POST /api/tv/admin/channel-logos`), so the logo library and its rules hold unchanged. The editor
   then fills its logo field with the stored logo, as after any upload.
4. **The fill builder.**
   - Next to the `brand_color` field: two or three colour stops and an angle, with swatches taken from the logo's
     colours.
   - It writes the same `linear-gradient(…)` string the field takes today, and typing in the field still works.

   **Build note (2026-12-27, DEB-10850).**
   - *Make logo* opens the studio with a `CollLogoSpec` (`ArtworkStudioCollection.kt`), the *Logo* target with no item. The canvas is `CollectionLogoCanvas.size`: 224 × 94 less
     the `pad-logo-*` fields as they stand in the editor (unsaved ones included), × 3, never under 3 px a side.
   - The backdrop is CSS under the canvas, so it cannot reach the PNG: the field's brand fill, the tile's 8 % white sheen from the top-start and the first eight letters of the name at 6 %.
     It fills the padded canvas, not the whole tile, so the sheen and watermark sit a little differently from Ravilo's when the padding is large.
   - *Save logo* trims the text to its bounds plus 4 % at the canvas's own scale (so the file is never larger than the padded tile × 3) and hands the PNG to the editor's
     `RaviloApi.uploadChannelLogo`. On a refusal the studio stays open with the server's sentence; on success the logo field and the logo library are set as after an upload.
     *Make logo* has no *Also save the text as the logo* tick and no preview strip.
   - The fill builder is `CollectionFillBuilder.kt` over `CollectionFill` (commonMain): it opens on the field's string (a solid `#rrggbb` becomes a fill from it to 40 % of it; anything it
     cannot read opens on the default), and every change writes `linear-gradient(<angle>deg,<colour> <pos>%,…)` back into the field and its preview. Swatches are the logo's opaque colours.
   - Not testable in CI: the canvas and the pointer work, and the sheen against Ravilo's tile. They go to the QA ticket.

## Tests

- `ArtworkSnapshotRouteTest` (`linuxX64Test`):
  - six moments, all inside the window, pairwise at least an eighth of it apart;
  - `exclude` is honoured;
  - `at` past the runtime gives `400`;
  - a missing file gives `502`, and no video file gives `404`;
  - frames are written under the data directory and deleted on expiry;
  - a series' six come from more than one episode when it has more than one;
  - (DEB-11494) with a fake tool whose cuts never finish, the request answers within its ceiling: the frames cut so far,
    or `502` with the slow-read line when there are none; and the studio's ffmpeg lines carry `ionice -c2 -n7` and never
    `ionice -c3`.
- `StudioResizeTest` (`linuxX64Test`): a `resize` redraws unless a field has focus and the width is unchanged (FR-6.7).
- `ArtworkCropTest` (`commonTest` or `wasmJsTest`): the crop maths (largest box, clamped moves, output size, never
  above source size) and *Fit*'s band sizes for 16:9 into 2:3.
- `ArtworkTextLayerTest`:
  - a new layer's text is the stored title verbatim;
  - snapping and undo depth;
  - a style template with a missing token leaves it empty and names it.
- `ArtworkStudioRouteTest` (`linuxX64Test`):
  - a `studio` save writes the same file, marker and `lockedArtwork` as `upload` for each target;
  - it stores the recipe;
  - a following scan leaves the file in place;
  - `Clear` deletes the recipe;
  - history keeps five and restores with the lock, and a restore goes into history itself.
- `ArtworkStyleRouteTest`: create, replace by name, delete, and a name that is not unique.
- `ArtworkMissingRouteTest`:
  - each problem kind, including a 16:9 poster and seasons without a poster;
  - home videos are listed here but not in the *attention* filter;
  - the size cache is reused when the file is unchanged.
- `ArtworkGuidesTest`: the guide table's values.
- `ArtworkContrastTest`: the WCAG ratio and the swatch extraction on fixed pixel data.
- `ArtworkEraseTest`: a harmonic fill of a rectangle in a flat field gives that flat colour, and a fill between two
  colours gives a smooth ramp.
- **One click after typing (DEB-11153, 2026-12-27).** The Text step has no browser-driven test: the studio needs a
  video-backed item and a decoded frame, which the Playwright stack does not carry. A text box's `change` fires on the
  mousedown that takes focus away, and redrawing the panel then replaced the control under the pointer, so the first
  click on *Save poster*, *Guides* or the logo tick did nothing. The redraw now waits for the pointer to lift and the
  click to run, and the selected layer's row in *Layers* follows the text as it is typed. It restores FR-4's promise
  that a control does what it says on one press; QA proves it by typing a title and pressing *Save poster* once.
- **One tap after typing, on a touch (DEB-11282, 2026-12-28).** DEB-11153's wait was for the pointer to lift, and QA
  (DEB-11155, Pixel 9 Pro, Chrome 158) measured that it covers a mouse and not a touch: a touch fires `pointerup` at
  `touchend`, before the compatibility `mousedown` that blurs the text box, so the pointer was no longer held when
  `change` fired and the panel was redrawn before `mouseup` and `click`. A text box's `change` that arrives within
  500 ms of a pointer lifting now waits for the next `click` (or 600 ms, for a tap that lands on nothing) before the
  redraw. Not browser-testable in the Playwright stack for the reason above; it restores FR-4's one-press promise and
  QA proves it on a phone with touch.
- **QA, on a phone and a desktop browser:**
  - make a poster for an unmatched item from a snapshot, with a title in a chosen font, fill and edge, and save its
    text as the logo;
  - make a poster and a backdrop for a home video;
  - make every season poster of a series with one style;
  - erase a broadcaster's baked-in title, enlarge a small picture, and fit a 16:9 frame into a poster;
  - edit one again, then restore the previous one;
  - make a collection logo;
  - see each one in the admin and in Ravilo, run a scan, and confirm nothing is replaced.

## Non-goals

- AI-made pictures, and sending any picture off the server.
- Episode stills. The Artwork tab keeps its existing tools for them.
- A batch that makes artwork for many items at once without the admin picking each picture.
- Any Ravilo client change. Suggestion 9 already shipped (see *Scope*).
